package app.platform.security.internal;

import app.platform.security.Admission;
import app.platform.security.CurrentUserCriterion;
import app.platform.security.Grantee;
import app.platform.security.RecordAccess;
import app.platform.security.RecordAction;
import app.platform.security.RecordReason;
import app.platform.security.RecordReason.Because;
import app.platform.security.ShareLevel;
import app.platformapi.QueryFilterNode;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The rules of record-level security as one pure function (Sprint 17, ADR-0116, ADR-0118, ADR-0324): which records a
 * member may read, change, delete, remove for good and manage, from facts the caller has already read. No database, no
 * cache, no clock: a unit test and a property test run it with generated facts, and the integration tests hold the
 * statements of the data module to the same meaning.
 *
 * <p>The function first lists the <em>reasons</em> ({@link RecordReason}), each with what it gives for every action,
 * and then takes the union. There is nothing in the answer that is not in a reason, which is what makes an explanation
 * that tests the reasons one by one agree with the decision. A member who may not read the object has no reason at all.
 *
 * <ul>
 *   <li><strong>Modify all</strong> gives everything. <strong>View all</strong> gives read.</li>
 *   <li>The <strong>default</strong> Public Read gives read; Public Read/Write gives everything.</li>
 *   <li>The <strong>owner</strong> may do everything with their own records.</li>
 *   <li>The <strong>hierarchy</strong>, when the object grants access using it, gives read of the records owned by the
 *       people below, and change (never delete) when its level is read and change.</li>
 *   <li>A <strong>record level policy</strong> gives read; change at its second level; delete at its third. It never
 *       gives removal for good.</li>
 *   <li>A <strong>share</strong> gives read, or change. It never gives delete.</li>
 *   <li>Reading the <strong>parent</strong> record gives read, for an object that says so (ADR-0330).</li>
 * </ul>
 *
 * <p><strong>Manage</strong> (give the record to another owner, share it by hand) is what a member may change for a
 * reason other than being named in the record: every "current user" comparison counts as false there. The results are
 * contained in each other by construction: purge in delete, delete in edit, edit in read, manage in edit.
 */
final class RecordAccessResolver {

    private RecordAccessResolver() {
    }

    /**
     * One active record level policy that reaches the member, with the people or the condition it names. A condition is
     * kept as it was written; "the current user" is bound here, for this member.
     */
    record Rule(UUID id, PolicyAccess level, Set<UUID> owners, QueryFilterNode criterion) {

        /** Copies the set. */
        Rule {
            owners = owners == null ? Set.of() : Set.copyOf(owners);
        }

        /** A policy that gives the records of these owners. */
        static Rule ofOwners(UUID id, PolicyAccess level, Set<UUID> owners) {
            return new Rule(id, level, owners, null);
        }

        /** A policy that gives the records that meet the condition. */
        static Rule ofCriterion(UUID id, PolicyAccess level, QueryFilterNode criterion) {
            return new Rule(id, level, Set.of(), criterion);
        }
    }

    /**
     * What the resolution needs to know.
     *
     * @param object the object key
     * @param canRead whether the member may read the object at all
     * @param viewAll whether the member holds "view all" on the object
     * @param modifyAll whether the member holds "modify all" on the object
     * @param defaultAccess the organization-wide default of the object
     * @param hierarchy whether the object grants access using the hierarchy
     * @param hierarchyChanges whether that access is read and change, not read alone
     * @param user the member's user (the owner of their records)
     * @param groups every public group the member is in, directly or through nested groups
     * @param role the member's own role, or null when they have none
     * @param roleChain the member's own role and every role above it (empty without a role): a share to "a role and
     *        the roles below it" reaches the member when its role is one of these
     * @param subordinates the users below the member in the role tree
     * @param rules the active policies that reach the member
     * @param maxOwners the bound on one set of owners
     * @param parent what reading the parent records gives ({@code Nothing} for an object that follows no parent)
     */
    record Facts(String object, boolean canRead, boolean viewAll, boolean modifyAll, SharingDefault defaultAccess,
            boolean hierarchy, boolean hierarchyChanges, UUID user, Set<UUID> groups, UUID role, Set<UUID> roleChain,
            Set<UUID> subordinates, List<Rule> rules, int maxOwners, Admission parent) {

        /** An object that follows no parent. */
        Facts(String object, boolean canRead, boolean viewAll, boolean modifyAll, SharingDefault defaultAccess,
                boolean hierarchy, boolean hierarchyChanges, UUID user, Set<UUID> groups, UUID role,
                Set<UUID> roleChain, Set<UUID> subordinates, List<Rule> rules, int maxOwners) {
            this(object, canRead, viewAll, modifyAll, defaultAccess, hierarchy, hierarchyChanges, user, groups, role,
                    roleChain, subordinates, rules, maxOwners, Admission.nothing());
        }

        /** Copies what is given. */
        Facts {
            groups = Set.copyOf(groups);
            roleChain = Set.copyOf(roleChain);
            subordinates = Set.copyOf(subordinates);
            rules = List.copyOf(rules);
        }
    }

    /** The decision, and the reasons it is the union of. */
    record Resolution(RecordAccess access, List<RecordReason> reasons) {
    }

    /** Resolves the admissions of the facts. */
    static RecordAccess resolve(Facts facts) {
        return explain(facts).access();
    }

    /**
     * Resolves the admissions and keeps the reasons. When a set of owners is cut at the bound, the reasons are cut to
     * the same owners, so that no reason says more than the decision does.
     */
    static Resolution explain(Facts facts) {
        if (!facts.canRead()) {
            return new Resolution(RecordAccess.nothing(facts.object()), List.of());
        }
        List<RecordReason> reasons = reasons(facts);
        Map<RecordAction, Admission> decided = new EnumMap<>(RecordAction.class);
        boolean truncated = false;
        for (RecordAction action : RecordAction.values()) {
            Admission union = Admission.anyOf(reasons.stream().map(reason -> reason.admitting(action)).toList());
            Bounded owners = bounded(ownersIn(union), facts.user(), facts.maxOwners());
            if (owners.cut()) {
                truncated = true;
                union = restrict(union, owners.owners());
                reasons = restrict(reasons, action, owners.owners());
            }
            decided.put(action, union);
        }
        return new Resolution(new RecordAccess(facts.object(), decided.get(RecordAction.READ),
                decided.get(RecordAction.EDIT), decided.get(RecordAction.DELETE), decided.get(RecordAction.PURGE),
                decided.get(RecordAction.MANAGE), truncated), reasons);
    }

    private static List<RecordReason> reasons(Facts facts) {
        List<RecordReason> reasons = new ArrayList<>();
        if (facts.modifyAll()) {
            reasons.add(reason(Because.MODIFY_ALL, null, Admission.everything(), RecordAction.values()));
        }
        if (facts.viewAll()) {
            reasons.add(reason(Because.VIEW_ALL, null, Admission.everything(), RecordAction.READ));
        }
        if (facts.defaultAccess() == SharingDefault.PUBLIC_READ) {
            reasons.add(reason(Because.DEFAULT, null, Admission.everything(), RecordAction.READ));
        } else if (facts.defaultAccess() == SharingDefault.PUBLIC_READ_WRITE) {
            reasons.add(reason(Because.DEFAULT, null, Admission.everything(), RecordAction.values()));
        }
        reasons.add(reason(Because.OWNER, null, new Admission.OwnedBy(Set.of(facts.user())), RecordAction.values()));
        if (facts.hierarchy() && !facts.subordinates().isEmpty()) {
            Admission theirs = new Admission.OwnedBy(facts.subordinates());
            reasons.add(facts.hierarchyChanges()
                    ? reason(Because.HIERARCHY, null, theirs, RecordAction.READ, RecordAction.EDIT,
                            RecordAction.MANAGE)
                    : reason(Because.HIERARCHY, null, theirs, RecordAction.READ));
        }
        if (!(facts.parent() instanceof Admission.Nothing)) {
            reasons.add(reason(Because.PARENT, null, facts.parent(), RecordAction.READ));
        }
        facts.rules().forEach(rule -> reasons.add(policy(facts, rule)));
        reasons.add(shares(facts));
        return reasons;
    }

    private static RecordReason reason(Because because, UUID rule, Admission admission, RecordAction... actions) {
        Map<RecordAction, Admission> gives = new EnumMap<>(RecordAction.class);
        for (RecordAction action : actions) {
            gives.put(action, admission);
        }
        return new RecordReason(because, rule, gives);
    }

    /** What one policy gives: by the owners it names, or by its condition with the current user bound. */
    private static RecordReason policy(Facts facts, Rule rule) {
        Admission named = Admission.nothing();
        Admission otherwise = Admission.nothing();
        if (rule.criterion() != null) {
            named = new Admission.Meets(rule.id(),
                    CurrentUserCriterion.bind(rule.criterion(), facts.user()));
            otherwise = CurrentUserCriterion.asFalse(rule.criterion())
                    .<Admission>map(left -> new Admission.Meets(rule.id(), left)).orElse(Admission.nothing());
        } else if (!rule.owners().isEmpty()) {
            named = new Admission.OwnedBy(rule.owners());
            otherwise = named;
        }
        Map<RecordAction, Admission> gives = new EnumMap<>(RecordAction.class);
        gives.put(RecordAction.READ, named);
        if (rule.level().changes()) {
            gives.put(RecordAction.EDIT, named);
            gives.put(RecordAction.MANAGE, otherwise);
        }
        if (rule.level().deletes()) {
            gives.put(RecordAction.DELETE, named);
        }
        return new RecordReason(Because.POLICY, rule.id(), gives);
    }

    private static RecordReason shares(Facts facts) {
        Set<Grantee> grantees = granteesOf(facts);
        Admission read = new Admission.SharedWith(grantees, ShareLevel.READ);
        Admission change = new Admission.SharedWith(grantees, ShareLevel.READ_WRITE);
        return new RecordReason(Because.SHARE, null,
                Map.of(RecordAction.READ, read, RecordAction.EDIT, change, RecordAction.MANAGE, change));
    }

    /**
     * Whom the member is, for a share: their user, each of their groups, their own role as a role alone, and each role
     * of their chain as "a role and the roles below it" (ADR-0178). A member with no role matches no role share. The
     * statement compares these pairs with the kind and identifier of each stored share.
     */
    static Set<Grantee> granteesOf(Facts facts) {
        Set<Grantee> grantees = new TreeSet<>();
        grantees.add(Grantee.user(facts.user()));
        facts.groups().forEach(group -> grantees.add(Grantee.group(group)));
        if (facts.role() != null) {
            grantees.add(Grantee.role(facts.role()));
        }
        facts.roleChain().forEach(role -> grantees.add(Grantee.roleAndSubordinates(role)));
        return grantees;
    }

    /** A set of owners after the bound, and whether it was cut. */
    record Bounded(Set<UUID> owners, boolean cut) {
    }

    /**
     * Keeps at most {@code max} owners: the member's own identifier always, then the others in identifier order. A cut
     * set admits fewer records than the rules say and never more (ADR-0115, point 3).
     */
    static Bounded bounded(Set<UUID> owners, UUID own, int max) {
        if (owners.size() <= max) {
            return new Bounded(owners, false);
        }
        Set<UUID> kept = new TreeSet<>();
        kept.add(own);
        for (UUID owner : new TreeSet<>(owners)) {
            if (kept.size() >= max) {
                break;
            }
            kept.add(owner);
        }
        return new Bounded(kept, true);
    }

    /** The owners of the owner part of a union. */
    private static Set<UUID> ownersIn(Admission admission) {
        return switch (admission) {
            case Admission.OwnedBy owned -> owned.owners();
            case Admission.AnyOf anyOf -> anyOf.parts().stream()
                    .filter(part -> part instanceof Admission.OwnedBy)
                    .flatMap(part -> ((Admission.OwnedBy) part).owners().stream())
                    .collect(Collectors.toSet());
            default -> Set.of();
        };
    }

    /** The same admission with no owner outside those kept. */
    private static Admission restrict(Admission admission, Set<UUID> kept) {
        return switch (admission) {
            case Admission.OwnedBy owned -> {
                Set<UUID> left = new TreeSet<>(owned.owners());
                left.retainAll(kept);
                yield left.isEmpty() ? Admission.nothing() : new Admission.OwnedBy(left);
            }
            case Admission.AnyOf anyOf -> Admission.anyOf(anyOf.parts().stream()
                    .map(part -> restrict(part, kept)).toList());
            default -> admission;
        };
    }

    private static List<RecordReason> restrict(List<RecordReason> reasons, RecordAction action, Set<UUID> kept) {
        return reasons.stream().map(reason -> {
            Map<RecordAction, Admission> gives = new EnumMap<>(RecordAction.class);
            gives.putAll(reason.gives());
            gives.computeIfPresent(action, (key, admission) -> restrict(admission, kept));
            return new RecordReason(reason.because(), reason.rule(), gives);
        }).toList();
    }
}
