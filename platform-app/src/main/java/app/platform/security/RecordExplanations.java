package app.platform.security;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Why a person does or does not reach the records of an object (ADR-0324): the reasons of the very decision that
 * {@link RecordSecurity} makes, read fresh and complete. The security module cannot see one record, so the caller tests
 * each reason against the record with {@link RecordMatcher}, which runs the statement a list runs; there is no second
 * interpretation that could disagree.
 *
 * <p>Whoever asks must already be allowed to (the ability to manage sharing); this contract does not check it.
 */
public interface RecordExplanations {

    /**
     * The explanation for a person, in the organization of the tenant context.
     *
     * @param userId the person asked about
     * @param object the object key
     * @return empty for a person who is not a member of the organization, or an object the catalogue does not know
     */
    Optional<Explanation> explain(UUID userId, String object);

    /**
     * What a member holds on an object and why records of it are theirs.
     *
     * @param membershipId the member
     * @param mayRead whether their access policies let them read records of the object
     * @param mayUpdate the same for changing
     * @param mayDelete the same for deleting; never for an object that keeps its records
     * @param defaultAccess the default of the object: {@code PRIVATE}, {@code PUBLIC_READ} or
     *        {@code PUBLIC_READ_WRITE}
     * @param hierarchy whether the object grants access using the hierarchy
     * @param hierarchyChanges whether that access is read and change
     * @param access the decision: which records they reach for each action, before the object rights above
     * @param reasons the reasons the decision is the union of
     * @param policies every active record level policy of the object, also those not meant for this person
     * @param viewAll what gives "view all" on the object; empty when nothing does
     * @param modifyAll what gives "modify all" on the object; empty when nothing does
     */
    record Explanation(UUID membershipId, boolean mayRead, boolean mayUpdate, boolean mayDelete,
            String defaultAccess, boolean hierarchy, boolean hierarchyChanges, RecordAccess access,
            List<RecordReason> reasons, List<Policy> policies, List<Source> viewAll, List<Source> modifyAll) {

        /** Copies the lists. */
        public Explanation {
            reasons = List.copyOf(reasons);
            policies = List.copyOf(policies);
            viewAll = List.copyOf(viewAll);
            modifyAll = List.copyOf(modifyAll);
        }
    }

    /**
     * One record level policy of the object.
     *
     * @param id the policy, as a reason names it
     * @param name its name
     * @param reaches whether the policy is meant for this person
     */
    record Policy(UUID id, String name, boolean reaches) {

        @Override
        public String toString() {
            return "Policy[" + id + "]";
        }
    }

    /**
     * Where a permission on the object comes from.
     *
     * @param kind {@code PROFILE}, {@code ACCESS_POLICY} or {@code INDIVIDUAL_GRANT}
     * @param name the profile's or the access policy's name; null for an individual grant
     */
    record Source(String kind, String name) {

        @Override
        public String toString() {
            return "Source[" + kind + "]";
        }
    }
}
