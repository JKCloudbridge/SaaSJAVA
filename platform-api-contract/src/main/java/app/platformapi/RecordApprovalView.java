package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * The approval panel of one record (Sprint 24, ADR-0152): whether the record is locked, the request that is pending or
 * the last one that ended, which processes the caller could submit it under, and what the caller may do now. The record
 * must be readable by the caller; otherwise it is answered as a record that does not exist.
 *
 * @param available whether the object has any approval process (the panel is drawn only then, or when a request exists)
 * @param locked whether the record is locked by a pending request
 * @param current the request that is pending, or the latest one that ended, or null when there was never one
 * @param processes the active processes of the object whose entry criteria the record meets, which the caller may
 *        submit it under; empty when none fits or the caller may not submit
 * @param notSubmittableReason a stable key saying why the caller cannot submit although the object has a process
 *        ({@code feature_off}, {@code already_pending}, {@code no_process_applies}, {@code not_editable}), or null
 * @param actions what the caller may do now
 * @param yourStep what the waiting step lets the caller do to the record (AP4, ADR-0335), or null when it opens
 *        nothing to the caller
 * @param returnedReason why the latest request was rejected, for a record submitted by its own button (AP5), to a
 *        caller who may read the request's history; null otherwise
 * @param approveLabel other words for approving the step that is waiting (ADR-0338), or null
 * @param rejectLabel other words for rejecting, or null
 */
public record RecordApprovalView(@NotNull Boolean available, @NotNull Boolean locked, ApprovalInstanceView current,
        @NotNull List<ApprovalChoiceView> processes, String notSubmittableReason,
        @NotNull ApprovalActionsView actions, YourStepView yourStep, String returnedReason, String approveLabel,
        String rejectLabel) {

    /** Copies the list. */
    public RecordApprovalView {
        processes = List.copyOf(processes);
    }

    /** A panel with nothing that came back. */
    public RecordApprovalView(Boolean available, Boolean locked, ApprovalInstanceView current,
            List<ApprovalChoiceView> processes, String notSubmittableReason, ApprovalActionsView actions,
            YourStepView yourStep) {
        this(available, locked, current, processes, notSubmittableReason, actions, yourStep, null, null, null);
    }

    /**
     * What the waiting step opens to the caller.
     *
     * @param openFields the fields the caller may fill in now
     * @param mayAddFiles whether the caller may add files now; they cannot be removed
     */
    public record YourStepView(@NotNull List<ApprovalOpenFieldSpec> openFields, @NotNull Boolean mayAddFiles) {

        /** Copies the list. */
        public YourStepView {
            openFields = List.copyOf(openFields);
        }
    }

    /** One process the record could be submitted under.
     *
     * @param apiName the process
     * @param label its label
     */
    public record ApprovalChoiceView(@NotNull String apiName, @NotNull String label) {
    }
}
