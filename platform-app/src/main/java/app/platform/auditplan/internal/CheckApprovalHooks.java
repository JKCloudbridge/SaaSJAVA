package app.platform.auditplan.internal;

import app.platform.data.DataRecord;
import app.platform.sharedkernel.approval.ApprovalHookRefusal;
import app.platform.sharedkernel.approval.ApprovalHooks;
import app.platform.sharedkernel.approval.ApprovalOutcome;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * The review of a monthly check by the plan creator, through the organization's approval process (AP6, ADR-0338). Only
 * the auditee of the check submits it, once they have said whether the action holds.
 */
@Component
class CheckApprovalHooks implements ApprovalHooks {

    private final PlanRecords records;
    private final PlanDays days;

    CheckApprovalHooks(PlanRecords records, PlanDays days) {
        this.records = records;
        this.days = days;
    }

    @Override
    public String object() {
        return PlanNames.CHECK;
    }

    @Override
    public boolean offersSubmit() {
        return false;
    }

    @Override
    public String approveLabel() {
        return "Accept";
    }

    @Override
    public String rejectLabel() {
        return "Send back";
    }

    @Override
    public void onSubmit(SubmitContext context) {
        DataRecord check = records.find(PlanNames.CHECK, context.recordId().toString())
                .orElseThrow(() -> new ApprovalHookRefusal("check_gone", "This monthly check does not exist."));
        if (context.submitter() == null
                || !context.submitter().toString().equals(check.fields().get(PlanNames.AUDITEE))) {
            throw new ApprovalHookRefusal("check_not_auditee", "Only the auditee of the check submits it.");
        }
        if (!Set.of(PlanNames.DUE, PlanNames.SENT_BACK).contains(String.valueOf(
                check.fields().get(PlanNames.STATUS)))) {
            throw new ApprovalHookRefusal("check_not_open", "The monthly check is not waiting for an answer.");
        }
        if (check.fields().get(PlanNames.RESULT) == null) {
            throw new ApprovalHookRefusal("check_no_result", "Say whether the action holds first.");
        }
        records.set(check, Map.of(PlanNames.STATUS, PlanNames.SUBMITTED,
                PlanNames.SUBMITTED_ON, days.today().toString()));
    }

    @Override
    public void onEnded(EndContext context) {
        String status = context.outcome() == ApprovalOutcome.APPROVED ? PlanNames.ACCEPTED
                : context.outcome() == ApprovalOutcome.REJECTED ? PlanNames.SENT_BACK : PlanNames.DUE;
        records.find(PlanNames.CHECK, context.recordId().toString())
                .ifPresent(check -> records.set(check, Map.of(PlanNames.STATUS, status)));
    }
}
