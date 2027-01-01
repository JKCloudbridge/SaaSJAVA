package app.platform.security.internal;

import app.platform.security.Admission;
import app.platform.security.DataAccess;
import app.platform.security.GroupMembers;
import app.platform.security.ObjectAction;
import app.platform.security.ObjectCatalog;
import app.platform.security.Permissions;
import app.platform.security.RecordAccess;
import app.platform.security.RecordSecurity;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Reads what record-level security needs and hands it to {@link RecordAccessResolver} (Sprint 17, ADR-0115). The
 * answer is kept in the {@link SecurityCache} under the organization's security version: the defaults, the rules, the
 * role tree, the members' roles, the groups, the permissions and the memberships all carry the version trigger, so a
 * change of any of them is the answer of the next question on every instance. The explicit shares of single records are
 * not read here (the statement reads them), which is why sharing a record does not touch the version.
 *
 * <p>The answer is never computed for a member who cannot read the object, and the work of reading the hierarchy, the
 * groups and the rules is skipped when the answer is "every record" whatever they say (a default of Public
 * Read/Write, or "modify all").
 */
@Service
class DefaultRecordSecurity implements RecordSecurity {

    private static final Logger LOG = LoggerFactory.getLogger(DefaultRecordSecurity.class);

    private final Permissions permissions;
    private final ObjectCatalog catalogue;
    private final SharingStore store;
    private final ObjectSharing sharing;
    private final GroupMembers groups;
    private final AccessWork work;
    private final SecurityVersions versions;
    private final SecurityCache cache;
    private final SecurityProperties properties;
    private final CriterionCodec codec;
    private final Counter truncated;

    DefaultRecordSecurity(Permissions permissions, ObjectCatalog catalogue, SharingStore store,
            ObjectSharing sharing, GroupMembers groups, AccessWork work, SecurityVersions versions,
            SecurityCache cache, SecurityProperties properties, CriterionCodec codec, MeterRegistry meters) {
        this.permissions = permissions;
        this.catalogue = catalogue;
        this.store = store;
        this.sharing = sharing;
        this.groups = groups;
        this.work = work;
        this.versions = versions;
        this.cache = cache;
        this.properties = properties;
        this.codec = codec;
        this.truncated = Counter.builder("platform.security.records.truncated").register(meters);
    }

    @Override
    public RecordAccess accessTo(UUID membershipId, String object) {
        if (membershipId == null || object == null) {
            return RecordAccess.nothing(object);
        }
        return work.run(() -> cache.get(
                new SecurityCache.Key(work.tenant(), membershipId, SecurityCache.Kind.RECORD_ACCESS, object),
                versions.read(), () -> compute(membershipId, object)));
    }

    private RecordAccess compute(UUID membershipId, String object) {
        Optional<ObjectCatalog.ObjectInfo> info = catalogue.object(object);
        if (info.isEmpty() || !permissions.data(membershipId).allows(object, ObjectAction.READ)) {
            return RecordAccess.nothing(object);
        }
        Optional<Gathered> gathered = gather(membershipId, info.get(), false);
        if (gathered.isEmpty()) {
            return RecordAccess.nothing(object);
        }
        RecordAccess access = RecordAccessResolver.resolve(gathered.get().facts());
        if (access.truncated()) {
            truncated.increment();
            LOG.warn("A description of what a member may reach was cut at the bound of owners (object {}); raise "
                    + "platform.security.records.max-owners or use a group-based sharing rule", object);
        }
        return access;
    }

    /** What was read about a member and an object: the facts, the setting and the active policies of the object. */
    record Gathered(RecordAccessResolver.Facts facts, ObjectSharing.Setting setting,
            List<SharingStore.RuleRow> policies) {
    }

    /**
     * Reads the facts of a member for an object.
     *
     * @param complete whether to read everything, even what cannot change the answer: an explanation names every
     *        reason, not only enough of them
     * @return the facts, or empty for a member who holds no access
     */
    Optional<Gathered> gather(UUID membershipId, ObjectCatalog.ObjectInfo info, boolean complete) {
        String object = info.key();
        Optional<SharingStore.Viewer> viewer = store.viewer(membershipId);
        if (viewer.isEmpty()) {
            return Optional.empty();
        }
        DataAccess data = permissions.data(membershipId);
        boolean canRead = data.allows(object, ObjectAction.READ);
        boolean modifyAll = data.allows(object, ObjectAction.MODIFY_ALL);
        boolean viewAll = data.allows(object, ObjectAction.VIEW_ALL);
        ObjectSharing.Setting setting = sharing.setting(info);
        SharingDefault defaultAccess = setting.defaultAccess();
        UUID user = viewer.get().userId();
        int maxOwners = properties.records().maxOwners();

        if (!complete && (modifyAll || defaultAccess == SharingDefault.PUBLIC_READ_WRITE)) {
            return Optional.of(new Gathered(new RecordAccessResolver.Facts(object, canRead, viewAll, modifyAll,
                    defaultAccess, setting.hierarchy(), setting.hierarchyChanges(), user, Set.of(), null, Set.of(),
                    Set.of(), List.of(), maxOwners), setting, List.of()));
        }
        Set<UUID> memberGroups = groups.groupsOf(membershipId);
        UUID role = viewer.get().roleId();
        // The member's role and the roles above it: asked once, for the shares to "a role and the roles below it" and
        // for the policies aimed at a role and its subordinates.
        Set<UUID> roleChain = role == null ? Set.of() : store.rolesAboveOrSelf(role);
        // When every record is read anyway, the people below only matter if the hierarchy also lets them be changed.
        boolean readsAll = viewAll || defaultAccess != SharingDefault.PRIVATE;
        boolean lookBelow = setting.hierarchy() && role != null
                && (complete || !readsAll || setting.hierarchyChanges());
        Set<UUID> subordinates = lookBelow ? store.usersBelow(role) : Set.of();
        List<SharingStore.RuleRow> active = sharing.activeRules(info);
        List<RecordAccessResolver.Rule> rules = rulesReaching(active, role, roleChain, memberGroups);
        // The parent's answer comes from this same function, so a parent's parent is followed too.
        ObjectCatalog.ParentLink link = info.parent();
        Admission parent = link == null ? Admission.nothing() : Admission.through(link.field(), link.object(),
                accessTo(membershipId, link.object()).read(), link.when());
        return Optional.of(new Gathered(new RecordAccessResolver.Facts(object, canRead, viewAll, modifyAll,
                defaultAccess, setting.hierarchy(), setting.hierarchyChanges(), user, memberGroups, role, roleChain,
                subordinates, rules, maxOwners, parent), setting, active));
    }

    /** The policies that reach a member with this role and these groups, with their people. */
    private List<RecordAccessResolver.Rule> rulesReaching(List<SharingStore.RuleRow> candidates, UUID role,
            Set<UUID> rolesAbove, Set<UUID> memberGroups) {
        List<RecordAccessResolver.Rule> reaching = new ArrayList<>();
        for (SharingStore.RuleRow rule : candidates) {
            if (!reaches(rule, role, rolesAbove, memberGroups)) {
                continue;
            }
            // A level this release does not know is read as the lowest one.
            PolicyAccess level = PolicyAccess.ofKey(rule.accessLevel()).orElse(PolicyAccess.READ);
            switch (rule.kind()) {
                case "OWNER" -> reaching.add(RecordAccessResolver.Rule.ofOwners(rule.id(), level,
                        "ROLE".equals(rule.sourceType()) ? store.usersInRole(rule.sourceId())
                                : store.usersInSubtree(rule.sourceId())));
                case "GROUP" -> reaching.add(RecordAccessResolver.Rule.ofOwners(rule.id(), level,
                        store.usersInGroup(rule.sourceId())));
                case "CRITERIA" -> {
                    try {
                        reaching.add(RecordAccessResolver.Rule.ofCriterion(rule.id(), level,
                                codec.read(rule.criterion())));
                    } catch (RuntimeException e) {
                        // A stored condition this release cannot read gives nothing: it fails closed. The text is not
                        // logged (it belongs to the organization).
                        LOG.warn("A sharing rule's condition could not be read and gives no access (rule {})",
                                rule.id());
                    }
                }
                default -> LOG.warn("A sharing rule of an unknown kind gives no access (rule {})", rule.id());
            }
        }
        return reaching;
    }

    static boolean reaches(SharingStore.RuleRow rule, UUID role, Set<UUID> rolesAbove, Set<UUID> memberGroups) {
        return switch (rule.targetType()) {
            case "EVERYONE" -> true;
            case "GROUP" -> memberGroups.contains(rule.targetId());
            case "ROLE" -> role != null && role.equals(rule.targetId());
            case "ROLE_AND_SUBORDINATES" -> rolesAbove.contains(rule.targetId());
            default -> false;
        };
    }
}
