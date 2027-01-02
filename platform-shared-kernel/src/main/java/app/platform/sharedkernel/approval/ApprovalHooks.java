package app.platform.sharedkernel.approval;

import java.util.List;
import java.util.UUID;

/**
 * What a module that owns an object may do inside the approval engine's own transaction when a request for a record of
 * that object is submitted, when a person is about to approve, and when the request ends (FA4A, ADR-0187; the need is
 * in ADR-0174 section 5 and ADR-0176 section 2). The approval module calls it and a business module implements it: the
 * same inversion as {@link RecordLocks}, so neither {@code approval} nor {@code data} ever depends on the module that
 * implements it.
 *
 * <p><strong>Found by object.</strong> A hook serves exactly one object, named by {@link #object()}. The engine
 * collects the hooks once at start; two for the same object stop the start and name the object. An object with no hook
 * costs one map lookup per call.
 *
 * <p><strong>Same transaction, all or nothing.</strong> Every call runs inside the transaction of the submit or the
 * decision. A refusal ({@link ApprovalHookRefusal}) or any other exception rolls the whole thing back: the decision,
 * its history, anything the hook wrote and any counter it took. A refusal is shown to the person as a conflict with
 * the hook's fixed words and recorded in the audit by its stable key; any other exception is a plain failure that
 * tells the person nothing (it reaches the error tracking as a failure without the exception's message).
 *
 * <p><strong>Facts only.</strong> A hook is handed identifiers, the object, the process and its version, the step's
 * position and name, the person and the outcome, and, at a step that asks for one (FA6G), the codes of the choice the
 * person sent. It is handed no comment and no value of the record: it reads the
 * record itself through the record store, and it writes only through the narrow writer of
 * {@link ApprovalHookWriter}.
 *
 * <p><strong>Time.</strong> A call is not interrupted when it is slow, but it is measured and a call over the
 * configured bound is counted and logged by identifiers (a hook holds the lock of the record while it runs; keep it
 * short).
 *
 * <p>Every method has a default that does nothing, so a hook implements only what it needs.
 */
public interface ApprovalHooks {

    /** The API name of the object this hook serves; of the first, when it serves several ({@link #objects()}). */
    String object();

    /**
     * The API names of every object this hook serves (FA13B, ADR-0226). One hook that serves the objects of several
     * applications of one kind is registered for each of them, and each call names the object it is about. Each name
     * is held to the same rules as {@link #object()}; two hooks for one object still stop the start.
     */
    default java.util.Collection<String> objects() {
        return List.of(object());
    }

    /**
     * Whether the record page offers its own Submit for approval for records of the object (AP5, ADR-0337). A module
     * that starts the review with a button of its own answers false; {@link #onSubmit} still judges every submit,
     * whoever asks for it. Such a record also shows why it was rejected above its form.
     */
    default boolean offersSubmit() {
        return true;
    }

    /**
     * Other words for the button that approves the last step, such as "Close NCR" (ADR-0338), or null for the ordinary
     * word. Only words: what approving does is unchanged.
     */
    default String approveLabel() {
        return null;
    }

    /** Other words for the button that rejects, such as "Send back", or null for the ordinary word. */
    default String rejectLabel() {
        return null;
    }

    /**
     * The API names of the fields {@link ApprovalHookWriter} may set; empty when the hook writes nothing. For an
     * object the platform itself defines, each must be a field only the platform writes (checked at start). For any
     * object, the writer refuses a name that is not in this list, on every call.
     */
    default List<String> writes() {
        return List.of();
    }

    /**
     * A request is about to be created for a record. Throw {@link ApprovalHookRefusal} to refuse; nothing is created.
     * The request does not exist yet, and the record is held but not locked (the lock is the request); the context
     * already carries the identifier the request will have.
     */
    default void onSubmit(SubmitContext context) {
    }

    /**
     * A person is about to approve their task (never called for a rejection). It runs after the person's standing and
     * task are checked and before the decision is applied, for every approval of every task, so a step that needs
     * everyone calls it once per person: the hook decides for itself whether it has anything to do. Throw
     * {@link ApprovalHookRefusal} to refuse; the task stays open and nothing changes. The writer is the one write the
     * hook may make to the record, and it works only until this method returns.
     */
    default void beforeApprove(DecisionContext context, ApprovalHookWriter writer) {
    }

    /**
     * The request ended. It runs once, after the request's status is saved (so the record is no longer locked) and
     * before the outcome updates of the process are applied. There is no writer: the record is no longer the request's
     * to change here, and the outcome updates are the process's own way to set fields at the end.
     */
    default void onEnded(EndContext context) {
    }

    /**
     * A request is about to be created.
     *
     * @param requestId the identifier the request will have
     * @param object the object
     * @param recordId the record
     * @param process the API name of the process
     * @param processVersion the number of the definition the request is pinned to
     * @param submitter the person who submits, or null when the platform submits (a workflow)
     * @param lastStepSkippable whether the last step of the process is marked "skip when nobody can decide it" (FA8,
     *        ADR-0202): a hook that acts at the last approval can refuse a process whose last step may vanish
     */
    record SubmitContext(UUID requestId, String object, UUID recordId, String process, int processVersion,
            UUID submitter, boolean lastStepSkippable) {

        /** A submit of a process whose last step is not skippable (the shape before FA8). */
        public SubmitContext(UUID requestId, String object, UUID recordId, String process, int processVersion,
                UUID submitter) {
            this(requestId, object, recordId, process, processVersion, submitter, false);
        }
    }

    /**
     * A person is about to approve.
     *
     * @param requestId the request
     * @param object the object
     * @param recordId the record
     * @param process the API name of the process
     * @param processVersion the number of the definition the request is pinned to
     * @param requestVersion the version of the request as the person read it
     * @param stepPosition the position of the active step, from 1
     * @param stepName the name of the active step
     * @param approver the person who approves (the person holding the task, a delegate included)
     * @param asksForChoice whether the process says this step needs a choice from the person (FA6G, ADR-0200)
     * @param choices the choice the person sent with the approval: pairs of codes, empty when none; only meaningful
     *        when {@code asksForChoice} is true. The engine neither reads nor judges them, never logs them, and a
     *        hook must not either
     */
    record DecisionContext(UUID requestId, String object, UUID recordId, String process, int processVersion,
            long requestVersion, int stepPosition, String stepName, UUID approver, boolean asksForChoice,
            List<Choice> choices, boolean endsRequest) {

        /** Copies the list. */
        public DecisionContext {
            choices = List.copyOf(choices);
        }

        /** A decision that does not end the request (the shape before FA8). */
        public DecisionContext(UUID requestId, String object, UUID recordId, String process, int processVersion,
                long requestVersion, int stepPosition, String stepName, UUID approver, boolean asksForChoice,
                List<Choice> choices) {
            this(requestId, object, recordId, process, processVersion, requestVersion, stepPosition, stepName,
                    approver, asksForChoice, choices, false);
        }

        /** A decision at a step that asks for no choice (the shape before FA6G). */
        public DecisionContext(UUID requestId, String object, UUID recordId, String process, int processVersion,
                long requestVersion, int stepPosition, String stepName, UUID approver) {
            this(requestId, object, recordId, process, processVersion, requestVersion, stepPosition, stepName,
                    approver, false, List.of());
        }
    }

    /**
     * One pair of a choice sent with an approval. The values are codes of the organization's own lists, so they print
     * as redacted.
     *
     * @param key what the pair is about
     * @param value the code chosen
     */
    record Choice(String key, String value) {

        @Override
        public String toString() {
            return "Choice[redacted]";
        }
    }

    /**
     * A request ended.
     *
     * @param requestId the request
     * @param object the object
     * @param recordId the record
     * @param process the API name of the process
     * @param processVersion the number of the definition the request was pinned to
     * @param requestVersion the version of the request as it was before it ended
     * @param outcome how it ended
     * @param endedBy the person whose act ended it (the last approver, the one who rejected, recalled or cancelled), or
     *        null when the platform did
     */
    record EndContext(UUID requestId, String object, UUID recordId, String process, int processVersion,
            long requestVersion, ApprovalOutcome outcome, UUID endedBy) {
    }
}
