package app.platform.data.internal;

import app.platform.metadata.Metadata;
import app.platform.metadata.ObjectDefinition;
import app.platform.security.Ability;
import app.platform.security.Admission;
import app.platform.security.Grantee;
import app.platform.security.Permissions;
import app.platform.security.RecordAction;
import app.platform.security.RecordExplanations;
import app.platform.security.RecordMatcher;
import app.platform.security.RecordReason;
import app.platform.security.ShareLevel;
import app.platform.security.ShareTargets;
import app.platformapi.AccessExplanationView;
import app.platformapi.AccessReasonView;
import app.platformapi.AccessRightsView;
import app.platformapi.AccessSourceView;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Why can this person see this record?" (ADR-0324). The reasons come from the security module; each is tested against
 * the one record with {@link RecordMatcher}, which runs the statement a list runs. There is no rule here, so the answer
 * cannot disagree with what the person gets.
 *
 * <p>Asked by someone who may manage sharing and can read the record themselves. An open approval task that shows the
 * record's content is not listed: it gives no access (ADR-0189).
 */
@Service
@Transactional(readOnly = true)
class RecordAccessExplainer {

    private static final String APPLIES = "APPLIES";
    private static final String NOT_MET = "NOT_MET";
    private static final AccessRightsView NOTHING = new AccessRightsView(false, false, false, false, false);

    private final RecordAuthorization authorization;
    private final Permissions permissions;
    private final RecordExplanations explanations;
    private final RecordMatcher matcher;
    private final ShareStore shares;
    private final ShareTargets targets;

    private final Metadata metadata;

    RecordAccessExplainer(RecordAuthorization authorization, Permissions permissions,
            RecordExplanations explanations, RecordMatcher matcher, ShareStore shares, ShareTargets targets,
            Metadata metadata) {
        this.metadata = metadata;
        this.authorization = authorization;
        this.permissions = permissions;
        this.explanations = explanations;
        this.matcher = matcher;
        this.shares = shares;
        this.targets = targets;
    }

    /**
     * The explanation for one person and one record.
     *
     * @throws ApiException {@code NOT_FOUND} for a record the caller cannot read, {@code FORBIDDEN} for a caller who
     *         may not manage sharing, {@code VALIDATION_ERROR} for a person who is not a member
     */
    AccessExplanationView explain(String objectApiName, UUID id, UUID userId) {
        RecordGate.Passed passed = authorization.forRead(objectApiName, id);
        if (!permissions.has(passed.membershipId(), Ability.SHARING_MANAGE)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        String object = passed.object().apiName();
        RecordExplanations.Explanation explained = explanations.explain(userId, object)
                .orElseThrow(() -> ApiException.validation("userId", "Is not a member of this organization."));
        AccessRightsView reached = rights(object, id, action -> explained.access().forAction(action));
        AccessRightsView result = new AccessRightsView(explained.mayRead() && reached.read(),
                explained.mayUpdate() && reached.change(), explained.mayDelete() && reached.delete(),
                explained.mayDelete() && reached.removeForGood(), explained.mayUpdate() && reached.manage());
        List<AccessReasonView> reasons = explained.mayRead() ? reasons(object, id, explained) : List.of();
        return new AccessExplanationView(userId, explained.mayRead(), explained.mayUpdate(), explained.mayDelete(),
                explained.defaultAccess(), explained.hierarchy(), explained.hierarchyChanges() ? "READ_WRITE" : "READ",
                result, reasons, explained.access().truncated());
    }

    private List<AccessReasonView> reasons(String object, UUID id, RecordExplanations.Explanation explained) {
        List<AccessReasonView> reasons = new ArrayList<>();
        reasons.add(flag(object, id, explained, RecordReason.Because.MODIFY_ALL, explained.modifyAll()));
        reasons.add(flag(object, id, explained, RecordReason.Because.VIEW_ALL, explained.viewAll()));
        reasons.add(mechanism(object, id, explained, RecordReason.Because.DEFAULT, NOT_MET));
        reasons.add(mechanism(object, id, explained, RecordReason.Because.OWNER, NOT_MET));
        reasons.add(mechanism(object, id, explained, RecordReason.Because.HIERARCHY,
                explained.hierarchy() ? NOT_MET : "OFF"));
        metadata.object(object).map(found -> found.behaviour().parent())
                .ifPresent(link -> reasons.add(parent(object, id, explained, link.object())));
        for (RecordExplanations.Policy policy : explained.policies().stream()
                .sorted(Comparator.comparing(RecordExplanations.Policy::name, String.CASE_INSENSITIVE_ORDER))
                .toList()) {
            AccessRightsView gives = explained.reasons().stream()
                    .filter(reason -> policy.id().equals(reason.rule())).findFirst()
                    .map(reason -> rights(object, id, reason::admitting)).orElse(NOTHING);
            String status = !policy.reaches() ? "NOT_FOR_PERSON" : gives.read() ? APPLIES : NOT_MET;
            reasons.add(new AccessReasonView("POLICY", policy.name(), status, gives, List.of()));
        }
        reasons.addAll(sharesFor(object, id, explained));
        return reasons;
    }

    /** Reading through the parent record: the parent's object is named, never the parent record. */
    private AccessReasonView parent(String object, UUID id, RecordExplanations.Explanation explained,
            String parentObject) {
        AccessRightsView gives = gives(object, id, explained, RecordReason.Because.PARENT);
        String label = metadata.object(parentObject).map(ObjectDefinition::label).orElse(null);
        return new AccessReasonView(RecordReason.Because.PARENT.name(), label, gives.read() ? APPLIES : NOT_MET, gives,
                List.of());
    }

    /** "Modify all" or "view all": held or not, and from where. */
    private AccessReasonView flag(String object, UUID id, RecordExplanations.Explanation explained,
            RecordReason.Because because, List<RecordExplanations.Source> sources) {
        AccessRightsView gives = gives(object, id, explained, because);
        List<AccessSourceView> from = sources.stream()
                .map(source -> new AccessSourceView(source.kind(), source.name())).toList();
        return new AccessReasonView(because.name(), null, gives.read() ? APPLIES : "NOT_HELD", gives, from);
    }

    private AccessReasonView mechanism(String object, UUID id, RecordExplanations.Explanation explained,
            RecordReason.Because because, String otherwise) {
        AccessRightsView gives = gives(object, id, explained, because);
        return new AccessReasonView(because.name(), null, gives.read() ? APPLIES : otherwise, gives, List.of());
    }

    private AccessRightsView gives(String object, UUID id, RecordExplanations.Explanation explained,
            RecordReason.Because because) {
        return explained.reasons().stream().filter(reason -> reason.because() == because).findFirst()
                .map(reason -> rights(object, id, reason::admitting)).orElse(NOTHING);
    }

    private AccessRightsView rights(String object, UUID id,
            Function<RecordAction, Admission> admission) {
        return new AccessRightsView(matcher.admits(object, id, admission.apply(RecordAction.READ)),
                matcher.admits(object, id, admission.apply(RecordAction.EDIT)),
                matcher.admits(object, id, admission.apply(RecordAction.DELETE)),
                matcher.admits(object, id, admission.apply(RecordAction.PURGE)),
                matcher.admits(object, id, admission.apply(RecordAction.MANAGE)));
    }

    /** Each share of the record that addresses the person, tested as the statement tests it. */
    private List<AccessReasonView> sharesFor(String object, UUID id, RecordExplanations.Explanation explained) {
        Set<Grantee> mine = explained.reasons().stream()
                .filter(reason -> reason.because() == RecordReason.Because.SHARE)
                .map(reason -> reason.admitting(RecordAction.READ))
                .filter(Admission.SharedWith.class::isInstance)
                .flatMap(admission -> ((Admission.SharedWith) admission).grantees().stream())
                .collect(Collectors.toSet());
        List<ShareStore.ShareRow> rows = shares.shares(id).stream().filter(row -> {
            Grantee.Kind kind = Grantee.Kind.ofName(row.granteeType());
            return kind != null && mine.contains(new Grantee(kind, row.granteeId()));
        }).toList();
        if (rows.isEmpty()) {
            return List.of(new AccessReasonView("SHARE", null, NOT_MET, NOTHING, List.of()));
        }
        Map<UUID, String> roles = targets.roleLabels(rows.stream()
                .filter(row -> row.granteeType().startsWith("ROLE")).map(ShareStore.ShareRow::granteeId).toList());
        Map<UUID, String> groups = targets.groupLabels(rows.stream()
                .filter(row -> "GROUP".equals(row.granteeType())).map(ShareStore.ShareRow::granteeId).toList());
        return rows.stream().map(row -> {
            Set<Grantee> one = Set.of(new Grantee(Grantee.Kind.ofName(row.granteeType()), row.granteeId()));
            boolean read = matcher.admits(object, id, new Admission.SharedWith(one, ShareLevel.READ));
            boolean change = matcher.admits(object, id, new Admission.SharedWith(one, ShareLevel.READ_WRITE));
            String name = roles.getOrDefault(row.granteeId(), groups.get(row.granteeId()));
            return new AccessReasonView("SHARE", name, read ? APPLIES : NOT_MET,
                    new AccessRightsView(read, change, false, false, change), List.of());
        }).toList();
    }
}
