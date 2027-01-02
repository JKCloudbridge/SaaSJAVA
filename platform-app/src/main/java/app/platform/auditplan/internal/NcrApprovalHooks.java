package app.platform.auditplan.internal;

import app.platform.data.DataRecord;
import app.platform.sharedkernel.approval.ApprovalHookWriter;
import app.platform.sharedkernel.solution.ApplicationSettings;
import java.math.BigDecimal;
import app.platform.sharedkernel.approval.ApprovalHookRefusal;
import app.platform.sharedkernel.approval.ApprovalHooks;
import app.platform.sharedkernel.approval.ApprovalOutcome;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * The review of an NCR's answer by the organization's approval process (AP5, ADR-0337). Only the auditee submits it,
 * from the button or any other door, once the three answers are written; it is then Answered, a rejection sends it back
 * and a withdrawal leaves it sent. The last approval closes it (AP6, ADR-0338), never while the action is said not to
 * be effective; how many monthly checks follow is what the application's setting says at that moment.
 */
@Component
class NcrApprovalHooks implements ApprovalHooks {

    private static final String NOT_EFFECTIVE = "An action that did not work cannot be closed. Send it back.";

    private final PlanRecords records;
    private final ApplicationSettings settings;
    private final PlanDays days;

    NcrApprovalHooks(PlanRecords records, ApplicationSettings settings, PlanDays days) {
        this.records = records;
        this.settings = settings;
        this.days = days;
    }

    @Override
    public String object() {
        return PlanNames.NCR;
    }

    @Override
    public boolean offersSubmit() {
        return false;
    }

    @Override
    public String approveLabel() {
        return "Close NCR";
    }

    @Override
    public String rejectLabel() {
        return "Send back";
    }

    @Override
    public void beforeApprove(DecisionContext context, ApprovalHookWriter writer) {
        records.find(PlanNames.NCR, context.recordId().toString())
                .filter(ncr -> PlanNames.NOT_EFFECTIVE.equals(ncr.fields().get(PlanNames.EFFECTIVE)))
                .ifPresent(ncr -> {
                    throw new ApprovalHookRefusal("ncr_not_effective", NOT_EFFECTIVE);
                });
    }

    @Override
    public void onSubmit(SubmitContext context) {
        DataRecord ncr = records.find(PlanNames.NCR, context.recordId().toString())
                .orElseThrow(() -> new ApprovalHookRefusal("ncr_gone", "This NCR does not exist."));
        refuse(ncr, context.submitter() == null ? null : context.submitter().toString());
        records.set(ncr, Map.of(PlanNames.STATUS, PlanNames.ANSWERED));
    }

    /** Refuses in words when the person may not submit this NCR now. */
    static void refuse(DataRecord ncr, String submitter) {
        if (submitter == null || !submitter.equals(ncr.fields().get(PlanNames.AUDITEE))) {
            throw new ApprovalHookRefusal("ncr_not_auditee", "Only the auditee of the NCR submits it.");
        }
        if (!Set.of(PlanNames.SENT, PlanNames.SENT_BACK).contains(String.valueOf(
                ncr.fields().get(PlanNames.STATUS)))) {
            throw new ApprovalHookRefusal("ncr_not_open", "The NCR is not waiting for an answer.");
        }
        if (Stream.of(PlanNames.ROOT_CAUSE, PlanNames.DISPOSITION, PlanNames.CORRECTIVE_ACTION)
                .anyMatch(field -> !(ncr.fields().get(field) instanceof String text) || text.isBlank())) {
            throw new ApprovalHookRefusal("ncr_no_answer",
                    "Write the root cause, disposition and corrective action first.");
        }
    }

    @Override
    public void onEnded(EndContext context) {
        records.find(PlanNames.NCR, context.recordId().toString()).ifPresent(ncr -> {
            if (context.outcome() == ApprovalOutcome.APPROVED) {
                int months = settings.value(PlanNames.APPLICATION, PlanNames.CHECK_MONTHS_SETTING).orElse(0);
                records.set(ncr, Map.of(PlanNames.STATUS, PlanNames.CLOSED,
                        PlanNames.CLOSED_ON, days.today().toString(),
                        PlanNames.CHECK_MONTHS, BigDecimal.valueOf(months)));
                return;
            }
            records.set(ncr, Map.of(PlanNames.STATUS, context.outcome() == ApprovalOutcome.REJECTED
                    ? PlanNames.SENT_BACK : PlanNames.SENT));
        });
    }
}
