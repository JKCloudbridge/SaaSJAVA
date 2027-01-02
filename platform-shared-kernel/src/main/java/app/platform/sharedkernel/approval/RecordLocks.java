package app.platform.sharedkernel.approval;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Whether a record is locked because an approval of it is pending (Sprint 24, ADR-0148). The record store asks this in
 * the one place every write passes ({@code RecordLockGuard}) and the approval module implements it: the same inversion
 * as
 * {@code ReferenceDirectory}, so {@code data} never depends on {@code approval}.
 *
 * <p>The lock is not a separate row. A record is locked exactly while an approval request for it is {@code PENDING}, so
 * a
 * lock cannot outlive its request, an unlock cannot be lost, and a crash cannot leave a record locked: the request
 * always
 * ends. Implementations answer for the organization of the thread's tenant context, in the caller's transaction, which
 * must have been opened after the context. They read the committed state at the moment of the statement, which is what
 * the caller relies on after it has taken the record's row lock (ADR-0148 decision 6).
 */
public interface RecordLocks {

    /**
     * The request attribute that marks a call made by the script of a custom page. A step opens nothing to such a
     * call: filling in and adding files during an approval are a person's own acts, like submitting (AP4, ADR-0335).
     */
    String PAGE_SCRIPT_REQUEST = "platform.approval.page-script";

    /** Whether the record is locked now. */
    boolean locked(String objectApiName, UUID recordId);

    /**
     * Which of the records are locked now.
     *
     * @param recordIds at most a few hundred identifiers of records of the object
     * @return the identifiers that are locked
     */
    Set<UUID> lockedAmong(String objectApiName, Collection<UUID> recordIds);

    /**
     * Whether the record is locked by exactly this request: the request is {@code PENDING} and is the request of the
     * record. The only write the lock lets through is the one of its owner (FA4A, ADR-0187): a hook of the engine
     * writing for the request that holds the lock. It is false for a request that ended, for another request, for a
     * record that is not locked and for a request of another record.
     */
    boolean ownedBy(String objectApiName, UUID recordId, UUID requestId);

    /**
     * A member who holds the override ability is about to change a locked record: the approval module records it in the
     * history of the request and in the audit trail (the member and the record, never a value). Called in the
     * transaction
     * of the change, so the record of the override exists exactly when the change does.
     *
     * @param userId the member who overrides
     */
    void overridden(String objectApiName, UUID recordId, UUID userId);

    /**
     * What the waiting step of a locked record lets a person do to it (AP4, ADR-0335): something only for a person who
     * holds an open task on the active step of the pending request, whose step says so, and who is active and
     * licensed. It grants no right: the caller asks the person's own rights as well.
     */
    default StepOpening openTo(String objectApiName, UUID recordId, UUID userId) {
        return StepOpening.NONE;
    }

    /**
     * The approver filled in open fields: one line in the history of the request and one audit record, in the
     * transaction of the change.
     *
     * @param fields the API names of the fields, never a value
     */
    default void fieldsFilled(String objectApiName, UUID recordId, UUID userId, Collection<String> fields) {
    }

    /** The approver added a file: one line in the history and one audit record, in the transaction of the upload. */
    default void fileAdded(String objectApiName, UUID recordId, UUID userId, UUID fileId) {
    }

    /**
     * What a step opens to one person.
     *
     * @param fields the fields, each with whether it is required to approve
     * @param mayAddFiles whether the person may add files
     */
    record StepOpening(Map<String, Boolean> fields, boolean mayAddFiles) {

        /** Nothing is opened. */
        public static final StepOpening NONE = new StepOpening(Map.of(), false);

        /** Copies the fields. */
        public StepOpening {
            fields = Map.copyOf(fields);
        }
    }
}
