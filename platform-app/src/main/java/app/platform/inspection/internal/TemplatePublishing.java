package app.platform.inspection.internal;

import app.platform.data.BackgroundRecords;
import app.platform.data.BackgroundWriteException;
import app.platform.data.BackgroundWrites;
import app.platform.data.BackgroundWrites.Assignment;
import app.platform.data.BackgroundWrites.Source;
import app.platform.data.BackgroundWrites.Value;
import app.platform.data.DataRecord;
import app.platform.data.NumberSeries;
import app.platform.data.RecordShares;
import app.platform.inspection.internal.DepartmentAudiences.Resolved;
import app.platform.inspection.internal.TemplateAccess.Caller;
import app.platform.inspection.internal.TemplateViews.AudienceDepartment;
import app.platform.inspection.internal.TemplateViews.AudienceLocation;
import app.platform.inspection.internal.TemplateViews.AudienceOptionsView;
import app.platform.inspection.internal.TemplateViews.AudiencePick;
import app.platform.inspection.internal.TemplateOptionStore.Options;
import app.platform.inspection.internal.TemplateViews.PublishTemplateRequest;
import app.platform.inspection.internal.TemplateViews.SheetOptionsRequest;
import app.platform.inspection.internal.TemplateViews.SuggestedAudience;
import app.platform.inspection.internal.TemplateViews.TemplateAudience;
import app.platform.inspection.internal.TemplateViews.TemplateLifecycle;
import app.platform.inspection.internal.TemplateViews.TemplateLifecycleView;
import app.platform.inspection.internal.TemplateViews.UnpublishedPlace;
import app.platform.inspection.internal.TemplateViews.VersionReview;
import app.platform.security.Ability;
import app.platform.security.Grantee;
import app.platform.security.GroupMembers;
import app.platform.sharedkernel.approval.RecordLocks;
import app.platform.sharedkernel.audit.AuditOutcome;
import app.platform.sharedkernel.audit.AuditRecord;
import app.platform.sharedkernel.audit.AuditRecorder;
import app.platform.sheets.SheetLifecycle;
import app.platform.sheets.SheetMoveRefusal;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Publishing a template to the people of a department, taking it back, and retiring it (FA4, ADR-0188). Each act is one
 * transaction: the version moves, the shares are made or removed and the memory of them is written together, or none of
 * it happens.
 *
 * <p><strong>The access.</strong> Publishing is a read share of the header record to the group an administrator keeps
 * for the pair of location and department; the shares are the access and {@link PublicationStore} is the memory, so
 * taking the template back removes exactly the shares the publish made and never one somebody gave by hand. The people
 * who publish need the ability {@code sheets.publish}, which is a different thing from approving; they need no right
 * on the mapping object and no right to share, because the cluster decided the act. A template in review can be
 * published (its shares are not its record, ADR-0148 decision 2).
 *
 * <p><strong>What is never written down</strong>: a name, a number, a location, a department or a group. The audit
 * records and the metrics carry the template's identifier, version numbers and counts.
 */
@Service
@Transactional
class TemplatePublishing {

    private static final String RETIRED_WORDS = "This template is retired.";

    private final TemplateAccess access;
    private final PublicationStore store;
    private final SheetLifecycle sheets;
    private final RecordShares shares;
    private final DepartmentAudiences audiences;
    private final BackgroundRecords records;
    private final BackgroundWrites writes;
    private final GroupMembers groups;
    private final AuditRecorder audit;
    private final TenantContexts contexts;
    private final MeterRegistry meters;
    private final NumberSeries numbers;
    private final ChangeRequestCounts requestCounts;
    private final AudienceSuggestions suggestions;
    private final TemplateOptionStore optionStore;
    private final TemplateRevisions revisions;
    private final RecordLocks locks;
    private final QualityHomeStore home;
    private final RecordSets sets;
    private final DocumentPublishedNotices publishedNotices;
    private final TemplateReadGraph readGraph;
    private final PlantPublicationStore plants;

    TemplatePublishing(TemplateAccess access, PublicationStore store, SheetLifecycle sheets, RecordShares shares,
            DepartmentAudiences audiences, BackgroundRecords records, BackgroundWrites writes, GroupMembers groups,
            AuditRecorder audit, TenantContexts contexts, MeterRegistry meters, NumberSeries numbers,
            ChangeRequestCounts requestCounts, AudienceSuggestions suggestions, TemplateOptionStore optionStore,
            TemplateRevisions revisions, RecordLocks locks, QualityHomeStore home, RecordSets sets,
            DocumentPublishedNotices publishedNotices, PlantPublicationStore plants, TemplateReadGraph readGraph) {
        this.readGraph = readGraph;
        this.plants = plants;
        this.sets = sets;
        this.publishedNotices = publishedNotices;
        this.home = home;
        this.revisions = revisions;
        this.locks = locks;
        this.suggestions = suggestions;
        this.optionStore = optionStore;
        this.access = access;
        this.store = store;
        this.sheets = sheets;
        this.shares = shares;
        this.audiences = audiences;
        this.records = records;
        this.writes = writes;
        this.groups = groups;
        this.audit = audit;
        this.contexts = contexts;
        this.meters = meters;
        this.numbers = numbers;
        this.requestCounts = requestCounts;
    }

    /** The lifecycle of one template with what a screen may offer the caller. */
    @Transactional(readOnly = true)
    TemplateLifecycleView lifecycle(RecordSet set, UUID templateId) {
        Caller caller = access.visible(set, templateId);
        return view(set, caller, templateId, header(set, templateId));
    }

    /** What the publish dialog offers; needs the ability to publish. */
    @Transactional(readOnly = true)
    AudienceOptionsView audienceOptions(RecordSet set) {
        access.require(Ability.SHEETS_PUBLISH);
        return forSet(set.withoutPublishOptions(), audiences.options());
    }

    /**
     * An application that publishes to places alone (MC1, ADR-0257) offers each location with the one department that
     * receives its templates, and only the locations where that department is part of the setup. Other applications
     * see the lists as they are.
     */
    static AudienceOptionsView forSet(RecordSet set, AudienceOptionsView all) {
        if (!set.placesOnly()) {
            return all;
        }
        String fixed = set.placeDepartment();
        List<AudienceLocation> places = new ArrayList<>();
        for (AudienceLocation location : all.locations()) {
            List<AudienceDepartment> only = location.departments().stream()
                    .filter(department -> department.value().equals(fixed)).toList();
            if (!only.isEmpty()) {
                places.add(new AudienceLocation(location.value(), location.label(), only));
            }
        }
        return new AudienceOptionsView(places, true, fixed);
    }

    /** The group of each pick; for a set that publishes to places alone only the fixed department is accepted. */
    private List<Resolved> resolvePicks(RecordSet application, List<AudiencePick> picks) {
        RecordSet set = application.withoutPublishOptions();
        if (set.placesOnly()) {
            for (int index = 0; index < picks.size(); index++) {
                if (!set.placeDepartment().equals(picks.get(index).department())) {
                    throw ApiException.validation("audiences[" + index + "]", "Choose a place to publish to.");
                }
            }
        }
        return audiences.resolve(picks);
    }

    /**
     * What the popup of an approval step that asks for an audience offers (FA6G, ADR-0200): the same lists as the
     * publish dialog. The approver needs no ability to publish, only to see the template; the lists are the
     * organization's own words and nothing about the template or its groups.
     */
    @Transactional(readOnly = true)
    AudienceOptionsView suggestionOptions(RecordSet set, UUID templateId) {
        access.visible(set, templateId);
        return forSet(set.withoutPublishOptions(), audiences.options());
    }

    /**
     * What publishing a version would take away from other templates (X1, ADR-0322): counts only, asked by the people
     * who may publish before they do. The version is the one publish would make current when none is named.
     */
    @Transactional(readOnly = true)
    TemplateViews.PublishCheckView check(RecordSet set, UUID templateId, Integer versionNo) {
        access.require(set, templateId, Ability.SHEETS_PUBLISH);
        SheetLifecycle.Summary summary = summary(set, templateId);
        int wanted = versionNo != null ? versionNo : summary.approved() > 0 ? summary.approved() : summary.active();
        if (wanted <= 0 || wanted == summary.active()) {
            return new TemplateViews.PublishCheckView(0, 0);
        }
        int[] removed = readGraph.removedFor(set, templateId, wanted);
        return new TemplateViews.PublishCheckView(removed[0], removed[1]);
    }

    /**
     * Makes an approved version the one in use for the people of the departments, or changes who the version in use is
     * published to. Every pair is resolved before anything is shared.
     *
     * @throws ApiException {@code NOT_FOUND} (not visible), {@code FORBIDDEN} (no ability), {@code VALIDATION_ERROR}
     *         (a pair that has no group, several, a removed group or one with no members; the place names the pair),
     *         {@code CONFLICT} (retired, nothing to publish, the version is not approved)
     */
    TemplateLifecycleView publish(RecordSet set, UUID templateId, PublishTemplateRequest request) {
        Caller caller = access.require(set, templateId, Ability.SHEETS_PUBLISH);
        store.lock(templateId);
        DataRecord header = header(set, templateId);
        if (retired(header)) {
            refuse("publish", "retired");
            throw new ApiException(ErrorCode.CONFLICT, RETIRED_WORDS + " It cannot be published.");
        }
        SheetLifecycle.Summary summary = summary(set, templateId);
        int wanted = request.versionNo() != null ? request.versionNo()
                : summary.approved() > 0 ? summary.approved() : summary.active();
        if (wanted <= 0) {
            refuse("publish", "nothing_to_publish");
            throw new ApiException(ErrorCode.CONFLICT, "There is no approved revision of this template to publish.");
        }
        PublishScope scope = scopeOf(set, caller, templateId, wanted);
        checkScope(scope, request.audiences());
        List<Resolved> resolved = resolve(set, request);
        int replaced = 0;
        if (wanted != summary.active()) {
            try {
                readGraph.admit(set, templateId, wanted, caller.userId());
                replaced = sheets.publish(set.template(), templateId, wanted, caller.userId());
            } catch (SheetMoveRefusal refusal) {
                refuse("publish", refusal.reason().name().toLowerCase(Locale.ROOT));
                throw new ApiException(ErrorCode.CONFLICT, refusal.getMessage());
            }
            int revision = stampRevision(set, templateId, wanted);
            home.recordEvent(set.template(), templateId, revision > 0 ? "REVISED" : "PUBLISHED", wanted, revision,
                    caller.userId());
            publishedNotices.tell(set, header, caller.userId(), wanted);
        }
        Counts counts = shareWith(set, caller.userId(), templateId, wanted, resolved,
                scope.limited() ? scope.locations() : null);
        Options options = changedOptions(templateId, request.viewOnly(), request.allowDownload(), caller);
        audit.record(base(set, "inspection.template.published", caller, templateId).with("version_no",
                Integer.toString(wanted)).with("replaced", Integer.toString(replaced))
                .with("audiences", Integer.toString(resolved.size())).with("shares_made",
                        Integer.toString(counts.made())).with("shares_ended", Integer.toString(counts.ended()))
                .with("limited", Boolean.toString(scope.limited())).with("kept", Integer.toString(counts.kept()))
                .with("view_only", Boolean.toString(options.viewOnly()))
                .with("allow_download", Boolean.toString(options.allowDownload())));
        meters.counter("platform.inspection.template", "act", "publish", "result", "ok").increment();
        return view(set, caller, templateId, header(set, templateId));
    }

    /**
     * The result of publishing a revised sheet.
     *
     * @param revision the revision number the version now has
     * @param replaced the number of the version that was replaced, or 0
     * @param sharesMade how many shares the publish made
     */
    record Published(int revision, int replaced, int sharesMade) {
    }

    /**
     * Makes the revised sheet of a change request the revision in use, in the transaction of the last approval (FA8,
     * ADR-0202). The caller has decided the act: it holds the Publisher policy and the version is the approved copy.
     * The
     * revision number is the database's (the next after the highest before it), the audience and the two options are
     * those of the window of the last approval, and the template record keeps the revision and the moment, which only
     * this path and {@link #publish} write.
     *
     * @throws ApiException {@code VALIDATION_ERROR} (a department with no group, several, a removed group or one with
     * no
     *         members)
     * @throws SheetMoveRefusal when the version is not an approved one
     */
    Published publishRevised(RecordSet set, UUID templateId, int versionNo, UUID actor, List<AudiencePick> picks,
            boolean viewOnly, boolean allowDownload) {
        store.lock(templateId);
        List<Resolved> resolved = resolvePicks(set, picks);
        readGraph.admit(set, templateId, versionNo, actor);
        int replaced = sheets.publish(set.template(), templateId, versionNo, actor);
        // The last approval of a change request is not limited (FA15, ADR-0265): the choice made there is the publish.
        Counts counts = shareWith(set, actor, templateId, versionNo, resolved, null);
        optionStore.set(templateId, new Options(viewOnly, allowDownload), actor);
        int revision = stampRevision(set, templateId, versionNo);
        home.recordEvent(set.template(), templateId, revision > 0 ? "REVISED" : "PUBLISHED", versionNo, revision,
                actor);
        publishedNotices.tell(set, header(set, templateId), actor, versionNo);
        audit.record(base(set, "inspection.template.published", actor, templateId)
                .with("version_no", Integer.toString(versionNo)).with("replaced", Integer.toString(replaced))
                .with("audiences", Integer.toString(resolved.size()))
                .with("shares_made", Integer.toString(counts.made()))
                .with("shares_ended", Integer.toString(counts.ended()))
                .with("view_only", Boolean.toString(viewOnly)).with("allow_download", Boolean.toString(allowDownload)));
        meters.counter("platform.inspection.template", "act", "publish", "result", "ok").increment();
        return new Published(revision, replaced, counts.made());
    }

    /**
     * Saves the revision now in use and the moment it was published on the template record, through the one reviewed
     * path of the platform writes. A record locked by a waiting approval is left as it is: the revision number is the
     * sheet own and the screens read it from there when the record does not say.
     */
    private int stampRevision(RecordSet set, UUID templateId, int versionNo) {
        int revision = revisions.of(set, templateId, versionNo);
        if (!locks.locked(set.template(), templateId)) {
            writes.update(Source.solution("revision", templateId), set.template(), templateId, List.of(
                    new Assignment(Templates.REVISION, new Value.Literal(TemplateRevisions.show(revision))),
                    new Assignment(Templates.LAST_REVISED_AT, new Value.Literal(Instant.now().toString()))));
        }
        return revision;
    }

    /** Takes the template back from the people: the version in use is approved again and its shares are removed. */
    TemplateLifecycleView unpublish(RecordSet set, UUID templateId) {
        Caller caller = access.require(set, templateId, Ability.SHEETS_PUBLISH);
        store.lock(templateId);
        DataRecord header = header(set, templateId);
        int version;
        try {
            version = sheets.unpublish(set.template(), templateId, caller.userId());
            readGraph.release(templateId, caller.userId());
        } catch (SheetMoveRefusal refusal) {
            refuse("unpublish", refusal.reason().name().toLowerCase(Locale.ROOT));
            throw new ApiException(ErrorCode.CONFLICT, "This template is not published.");
        }
        int ended = 0;
        for (PublicationStore.Row row : store.live(templateId)) {
            store.revoke(row.id(), "unpublished", caller.userId());
            // A share the plants still hold is theirs to keep (MC2A, ADR-0260): unpublishing here never takes the
            // document away from the plant heads.
            if (row.madeShare() && !plants.holdsGroup(templateId, row.groupId())
                    && shares.revoke(set.template(), templateId,
                            new Grantee(Grantee.Kind.GROUP, row.groupId()), caller.userId())) {
                ended++;
            }
        }
        home.recordEvent(set.template(), templateId, "UNPUBLISHED", version, null, caller.userId());
        audit.record(base(set, "inspection.template.unpublished", caller, templateId).with("version_no",
                Integer.toString(version)).with("shares_ended", Integer.toString(ended)));
        meters.counter("platform.inspection.template", "act", "unpublish", "result", "ok").increment();
        return view(set, caller, templateId, header);
    }

    /**
     * Sets the two options of the template's sheet without publishing again (FA7, ADR-0201): view only (nobody can
     * start a fill-in from it) and allow download. The people who hold the right to publish may change them at any
     * time, also while a revision is waiting for approval, because the options are not part of what is approved.
     * Audited by the template's identifier and the two yes or no values, never by a name.
     */
    TemplateLifecycleView setOptions(RecordSet set, UUID templateId, SheetOptionsRequest request) {
        Caller caller = access.require(set, templateId, Ability.SHEETS_PUBLISH);
        store.lock(templateId);
        DataRecord header = header(set, templateId);
        Options options = new Options(request.viewOnly(), request.allowDownload());
        optionStore.set(templateId, options, caller.userId());
        audit.record(base(set, "inspection.template.options.changed", caller, templateId)
                .with("view_only", Boolean.toString(options.viewOnly()))
                .with("allow_download", Boolean.toString(options.allowDownload())));
        meters.counter("platform.inspection.template", "act", "options", "result", "ok").increment();
        return view(set, caller, templateId, header);
    }

    /** The options after a publish: the two values the request carries, and the old one for a value it leaves out. */
    private Options changedOptions(UUID templateId, Boolean viewOnly, Boolean allowDownload, Caller caller) {
        Options before = optionStore.find(templateId);
        Options wanted = new Options(viewOnly != null ? viewOnly : before.viewOnly(),
                allowDownload != null ? allowDownload : before.allowDownload());
        if (viewOnly != null || allowDownload != null) {
            optionStore.set(templateId, wanted, caller.userId());
        }
        return wanted;
    }

    /**
     * Retires the template for good: the header is marked, the version in use ends as retired, nothing is deleted, the
     * number stays with it and is never given again, and the people it was published to still read it. Refused while a
     * version is waiting for approval (the header is locked then).
     */
    TemplateLifecycleView retire(RecordSet set, UUID templateId) {
        Caller caller = access.require(set, templateId, Ability.SHEETS_RETIRE);
        store.lock(templateId);
        DataRecord header = header(set, templateId);
        if (retired(header)) {
            refuse("retire", "already_retired");
            throw new ApiException(ErrorCode.CONFLICT, RETIRED_WORDS);
        }
        try {
            writes.update(Source.solution("retire", templateId), set.template(), templateId,
                    List.of(new Assignment(Templates.RETIRED, new Value.Literal("true"))));
        } catch (BackgroundWriteException refused) {
            refuse("retire", refused.reason().key());
            throw new ApiException(ErrorCode.CONFLICT, refused.reason() == BackgroundWriteException.Reason.RECORD_LOCKED
                    ? "A revision of this template is waiting for approval. Recall it or let the approval finish, "
                            + "then retire the template."
                    : "The template could not be retired right now.");
        }
        int version = sheets.retire(set.template(), templateId, caller.userId());
        readGraph.release(templateId, caller.userId());
        home.recordEvent(set.template(), templateId, "RETIRED", version, null, caller.userId());
        audit.record(base(set, "inspection.template.retired", caller, templateId).with("version_no",
                Integer.toString(version)));
        meters.counter("platform.inspection.template", "act", "retire", "result", "ok").increment();
        return view(set, caller, templateId, header(set, templateId));
    }

    // ---- the audience ----

    private List<Resolved> resolve(RecordSet set, PublishTemplateRequest request) {
        return resolvePicks(set, request.audiences());
    }

    /**
     * What the person may publish to, for the version being published (FA15, ADR-0265). A person who holds the ability
     * to publish to any location is never limited and the suggestion is not read for them.
     */
    private PublishScope scopeOf(RecordSet set, Caller caller, UUID templateId, int versionNo) {
        if (access.has(caller, Ability.SHEETS_PUBLISH_ANY_LOCATION)) {
            return PublishScope.unlimited();
        }
        UUID reviewed = sheets.reviewRequests(set.template(), templateId).get(versionNo);
        return PublishScope.of(false, suggestions.forVersion(reviewed, templateId));
    }

    /** Refuses a publish outside the scope, in fixed words that name the pick by its place and repeat no code. */
    private void checkScope(PublishScope scope, List<AudiencePick> picks) {
        if (scope.noneLeft()) {
            refuse("publish", "none_left");
            throw new ApiException(ErrorCode.CONFLICT, PublishScope.NONE_LEFT);
        }
        List<Integer> outside = scope.outside(picks);
        if (!outside.isEmpty()) {
            refuse("publish", "outside_scope");
            Map<String, List<String>> fields = new LinkedHashMap<>();
            outside.forEach(index -> fields.put("audiences[" + index + "]", List.of(PublishScope.OUTSIDE)));
            throw ApiException.validation(fields);
        }
    }

    /**
     * Brings the shares to the groups asked for. A group published to and not asked for any more is taken back; a group
     * asked for that is not yet published to is shared with; a group in both stays and its row follows the version.
     *
     * <p>With a scope (a person limited to the locations of a suggestion) only the rows of those locations are judged:
     * a row of another location is never taken back, whoever published it, and only follows the version, because the
     * new version is the one everybody sees (FA15, ADR-0265).
     *
     * @param scope the locations whose rows may change, or null for the whole audience
     */
    private Counts shareWith(RecordSet set, UUID actor, UUID templateId, int version, List<Resolved> resolved,
            Set<String> scope) {
        Map<UUID, Resolved> desired = new LinkedHashMap<>();
        resolved.forEach(one -> desired.putIfAbsent(one.groupId(), one));
        int made = 0;
        int ended = 0;
        int kept = 0;
        Set<UUID> already = new HashSet<>();
        for (PublicationStore.Row row : store.live(templateId)) {
            if (desired.containsKey(row.groupId())) {
                already.add(row.groupId());
                if (row.versionNo() != version) {
                    store.moveVersion(row.id(), version, actor);
                }
            } else if (scope != null && !scope.contains(row.location())) {
                kept++;
                if (row.versionNo() != version) {
                    store.moveVersion(row.id(), version, actor);
                }
            } else {
                store.revoke(row.id(), "changed", actor);
                if (row.madeShare() && !plants.holdsGroup(templateId, row.groupId())
                        && shares.revoke(set.template(), templateId,
                                new Grantee(Grantee.Kind.GROUP, row.groupId()), actor)) {
                    ended++;
                }
            }
        }
        for (Resolved one : desired.values()) {
            if (already.contains(one.groupId())) {
                continue;
            }
            RecordShares.Granted granted = shares.grantRead(set.template(), templateId,
                    new Grantee(Grantee.Kind.GROUP, one.groupId()), actor);
            boolean madeIt = granted == RecordShares.Granted.CREATED;
            store.insert(templateId, version, one.pick().location(), one.pick().department(), one.groupId(), madeIt,
                    actor);
            if (madeIt) {
                made++;
            }
        }
        return new Counts(made, ended, kept);
    }

    private record Counts(int made, int ended, int kept) {
    }

    // ---- the view ----

    private TemplateLifecycleView view(RecordSet set, Caller caller, UUID templateId, DataRecord header) {
        boolean retired = retired(header);
        SheetLifecycle.Summary summary = summary(set, templateId);
        Map<String, String> locationLabels = null;
        Map<String, String> departmentLabels = null;
        List<TemplateAudience> audience = new ArrayList<>();
        for (PublicationStore.Row row : store.live(templateId)) {
            if (locationLabels == null) {
                locationLabels = audiences.labels(Templates.LOCATION);
                departmentLabels = audiences.labels(Templates.DEPARTMENT);
            }
            audience.add(new TemplateAudience(row.location(), row.department(),
                    locationLabels.getOrDefault(row.location(), row.location()),
                    departmentLabels.getOrDefault(row.department(), row.department()), row.versionNo(),
                    row.publishedAt(), groups.exists(row.groupId())));
        }
        boolean mayPublish = access.has(caller, Ability.SHEETS_PUBLISH);
        boolean mayRetire = access.has(caller, Ability.SHEETS_RETIRE);
        boolean somethingToPublish = summary.approved() > 0 || summary.active() > 0;
        boolean mayPublishNow = mayPublish && somethingToPublish;
        int waiting = requestCounts.waiting(set, caller, List.of(templateId)).getOrDefault(templateId, 0);
        Optional<String> whole = Optional.empty();
        Optional<String> start = Optional.empty();
        if (Templates.isBlank(header.fields().get(Templates.NUMBER)) && !retired) {
            whole = numbers.known(set.series(), header.fields());
            start = whole.isPresent() ? whole : numbers.prefix(set.series(), header.fields());
        }
        List<VersionReview> reviews = reviews(set, templateId);
        List<SuggestedAudience> suggested = List.of();
        int dropped = 0;
        PublishScope scope = PublishScope.unlimited();
        List<UnpublishedPlace> unpublished = List.of();
        if (mayPublishNow && !retired) {
            int next = summary.approved() > 0 ? summary.approved() : summary.active();
            UUID reviewed = reviews.stream().filter(review -> review.versionNo() == next)
                    .map(VersionReview::requestId).findFirst().orElse(null);
            AudienceSuggestions.Held held = suggestions.forVersion(reviewed, templateId);
            suggested = suggestedViews(held.places());
            dropped = held.dropped();
            scope = PublishScope.of(access.has(caller, Ability.SHEETS_PUBLISH_ANY_LOCATION), held);
            unpublished = unpublishedPlaces(held.places(), audience);
        }
        Optional<TemplateSendRule.Block> send = TemplateSendRule.blocked(summary, retired);
        Options options = optionStore.find(templateId);
        Object number = header.fields().get(Templates.NUMBER);
        return new TemplateLifecycleView(templateId, retired, lifecycle(summary, retired), audience,
                mayPublishNow && !retired, mayPublish && summary.active() > 0,
                mayRetire && !retired, start.orElse(null), whole.isPresent(), waiting, reviews, suggested, dropped,
                Templates.isBlank(number) ? null : number.toString(), options.viewOnly(), options.allowDownload(),
                options.allowDownload() || mayPublish, mayPublish,
                Templates.revisionShown(header.fields(), summary.active()), Templates.lastRevisedAt(header.fields()),
                send.isEmpty(), send.map(TemplateSendRule.Block::words).orElse(null),
                sets.footerDate(header.fields().get(Templates.APPLICATION)), scope.limited(), scope.noneLeft(),
                unpublished);
    }

    /**
     * The locations the approval chose that no department of is published to yet, so that nobody forgets one (FA15,
     * ADR-0265). Each location appears once, in the order the approval chose them.
     */
    private List<UnpublishedPlace> unpublishedPlaces(List<AudienceChoices.Place> places,
            List<TemplateAudience> audience) {
        if (places.isEmpty()) {
            return List.of();
        }
        Set<String> published = new HashSet<>();
        audience.forEach(one -> published.add(one.location()));
        Map<String, String> labels = audiences.labels(Templates.LOCATION);
        Map<String, UnpublishedPlace> missing = new LinkedHashMap<>();
        for (AudienceChoices.Place place : places) {
            if (!published.contains(place.location())) {
                missing.putIfAbsent(place.location(), new UnpublishedPlace(place.location(),
                        labels.getOrDefault(place.location(), place.location())));
            }
        }
        return List.copyOf(missing.values());
    }

    private List<SuggestedAudience> suggestedViews(List<AudienceChoices.Place> places) {
        if (places.isEmpty()) {
            return List.of();
        }
        Map<String, String> locationLabels = audiences.labels(Templates.LOCATION);
        Map<String, String> departmentLabels = audiences.labels(Templates.DEPARTMENT);
        return places.stream().map(place -> new SuggestedAudience(place.location(),
                locationLabels.getOrDefault(place.location(), place.location()), place.department(),
                place.department() == null ? null
                        : departmentLabels.getOrDefault(place.department(), place.department()))).toList();
    }

    private List<VersionReview> reviews(RecordSet set, UUID templateId) {
        return sheets.reviewRequests(set.template(), templateId).entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> new VersionReview(entry.getKey(), entry.getValue())).toList();
    }

    static TemplateLifecycle lifecycle(SheetLifecycle.Summary summary, boolean retired) {
        return new TemplateLifecycle(stateOf(summary, retired), summary.active(), summary.approved(),
                summary.inReview(), summary.draft(), summary.retired(), summary.highest());
    }

    /** The state of a template as one word, from the latest thing that happened to it. */
    static String stateOf(SheetLifecycle.Summary summary, boolean retired) {
        if (retired) {
            return "RETIRED";
        }
        if (summary.active() > 0) {
            return "ACTIVE";
        }
        if (summary.approved() > 0) {
            return "APPROVED";
        }
        if (summary.inReview() > 0) {
            return "IN_REVIEW";
        }
        return summary.draft() > 0 ? "DRAFT" : "NONE";
    }

    // ---- helpers ----

    private DataRecord header(RecordSet set, UUID templateId) {
        return records.find(set.template(), templateId)
                .orElseThrow(() -> ApiException.notFound("This template does not exist."));
    }

    private static boolean retired(DataRecord header) {
        return Boolean.TRUE.equals(header.fields().get(Templates.RETIRED));
    }

    private SheetLifecycle.Summary summary(RecordSet set, UUID templateId) {
        return sheets.summaries(set.template(), List.of(templateId)).getOrDefault(templateId,
                new SheetLifecycle.Summary(0, 0, 0, 0, 0, 0, 0));
    }

    private AuditRecord base(RecordSet set, String type, Caller caller, UUID templateId) {
        return base(set, type, caller.userId(), templateId);
    }

    private AuditRecord base(RecordSet set, String type, UUID actor, UUID templateId) {
        return AuditRecord.of(type, AuditOutcome.SUCCESS).forUser(actor)
                .inTenant(contexts.require().tenantId()).onObject(set.template(), templateId.toString());
    }

    private void refuse(String act, String reason) {
        meters.counter("platform.inspection.template", "act", act, "result", reason).increment();
    }
}
