package app.platform.data;

import java.util.List;
import java.util.UUID;

/**
 * How the platform's own automation changes records (Sprint 23, ADR-0139): the one reviewed place where background work
 * writes. It runs <strong>the whole write pipeline</strong> of {@link Records} (shape, record type, type, required,
 * relationship, unique, validation rules, formulas) and stores through the same code (links, typed copies, unique mask,
 * search index, audit record and {@code record.*} event); it skips only what is about <em>who</em>: the member gate,
 * the object and field permissions and the record-level permission. The actor is the platform.
 *
 * <p>It changes no owner, share or version on its own account: an update bumps the version as every update does, a
 * created record gets the owner it is given, and no share is made. A record in the recycle bin is read-only.
 *
 * <p>Reachable only from the {@code workflow} and {@code approval} modules, and inside {@code approval} only from the
 * engine and its hook writer (an architecture test): no controller, import, bulk path or business module uses it. A
 * hook of a business module writes through the narrow {@code ApprovalHookWriter} the engine hands it, never through
 * this interface (ADR-0187). Must be called inside the transaction of the step and the organization's own tenant
 * context.
 *
 * <p>A refusal is a {@link BackgroundWriteException} with a stable reason; it never carries a value, a rule's message
 * or a field name that is not shaped like one (ADR-0089, ADR-0091).
 */
public interface BackgroundWrites {

    /**
     * The chain of workflow executions that led to a write (ADR-0140). It travels in the event of the write, as
     * identifiers and a number only, so the handler can continue it.
     *
     * @param root the first cause: the event of a person's write, or the execution a schedule firing started
     * @param depth how many workflow executions are in the chain including the one that writes
     * @param workflows the workflows in the chain including the one that writes
     */
    record Chain(UUID root, int depth, List<UUID> workflows) {

        /** Copies the list. */
        public Chain {
            workflows = List.copyOf(workflows);
        }
    }

    /** The callers that may write as the platform (ADR-0139, ADR-0149, ADR-0187). */
    enum Kind {
        /** A workflow action. */
        WORKFLOW,
        /** The outcome update of an approval. */
        APPROVAL,
        /**
         * The write of an approval hook for the request that holds the lock of the record (FA4A, ADR-0187). It is the
         * only kind the lock lets through, and only for the pending request that owns it.
         */
        APPROVAL_HOOK,
        /**
         * An act of a shipped solution's own module that sets a field only the platform writes, for instance retiring
         * what it keeps (FA4, ADR-0188). It passes no lock: a record locked by a pending approval refuses it like a
         * workflow. */
        SOLUTION,
        /**
         * A change an external system sent through the receiver of a connection (Sprint 28, ADR-0222). The record
         * lock refuses it like a workflow, and its events carry the connection in the chain so that the change is
         * not sent back.
         */
        INTEGRATION
    }

    /**
     * Who is writing, for the audit record and the event.
     *
     * @param kind who writes: a workflow or an approval
     * @param name the API name of the workflow or of the approval process
     * @param execution the execution of the workflow, or the approval request
     * @param chain the chain the write belongs to; null for the outcome of a request a person submitted (the first
     *        workflow it triggers starts a chain)
     */
    record Source(Kind kind, String name, UUID execution, Chain chain) {

        /** A write of a workflow. */
        public Source(String workflow, UUID execution, Chain chain) {
            this(Kind.WORKFLOW, workflow, execution, chain);
        }

        /** The outcome update of an approval request. */
        public static Source approval(String process, UUID request, Chain chain) {
            return new Source(Kind.APPROVAL, process, request, chain);
        }

        /**
         * The write of a hook, for the request that holds the lock of the record: the lock is passed only when
         * {@code request} is the pending request of the record (ADR-0187).
         */
        public static Source approvalHook(String process, UUID request, Chain chain) {
            return new Source(Kind.APPROVAL_HOOK, process, request, chain);
        }

        /**
         * An act of a solution's module, such as {@code retire}; {@code subject} is the record it is about.
         */
        public static Source solution(String act, UUID subject) {
            return new Source(Kind.SOLUTION, act, subject, null);
        }

        /**
         * A write of a connection's receiver. The connection is put in the chain, so the events of the write say
         * who made it and the sender does not send the change back to that connection (ADR-0222).
         *
         * @param connection the identifier of the connection
         * @param change the identifier of this inbound change
         */
        public static Source integration(UUID connection, UUID change) {
            return new Source(Kind.INTEGRATION, "inbound", change, new Chain(change, 1, List.of(connection)));
        }

        /** The API name of the workflow, or of the approval process. */
        public String workflow() {
            return name;
        }
    }

    /** What a field is set to. */
    sealed interface Value {

        /**
         * A literal written as text the way a field's default value is.
         *
         * @param text the text
         */
        record Literal(String text) implements Value {

            @Override
            public String toString() {
                return "Literal[redacted]";
            }
        }

        /**
         * A value copied from another record's field, as it is stored; null empties the target.
         *
         * @param stored the stored value, or null
         */
        record Copied(Object stored) implements Value {

            @Override
            public String toString() {
                return "Copied[redacted]";
            }
        }
    }

    /**
     * One field to set.
     *
     * @param field the API name of the field
     * @param value what to set it to
     */
    record Assignment(String field, Value value) {
    }

    /**
     * Creates a record.
     *
     * @param ownerId the owner the record gets
     * @param assignments the fields to set (a copy of nothing leaves the field out)
     * @return the record as stored
     * @throws BackgroundWriteException when the pipeline refuses it
     */
    DataRecord create(Source source, String objectApiName, UUID ownerId, List<Assignment> assignments);

    /**
     * Changes a live record (a copy of nothing empties the field).
     *
     * @return the record as stored
     * @throws BackgroundWriteException when the record is gone or in the recycle bin, or the pipeline refuses it
     */
    DataRecord update(Source source, String objectApiName, UUID recordId, List<Assignment> assignments);

    /**
     * Gives a record to another member, as the platform (AP2, ADR-0333): for a module that has decided it, such as
     * handing over a draft fill-in. The new owner is the caller's to check.
     */
    default DataRecord reassign(Source source, String objectApiName, UUID recordId, UUID newOwner) {
        throw new UnsupportedOperationException("Not answered here");
    }
}
