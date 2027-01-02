package app.platform.auditplan.internal;

import app.platform.data.DataRecord;
import app.platform.data.RecordButtons;
import app.platform.data.Records;
import app.platform.sharedkernel.approval.ApprovalDecisions;
import app.platform.sharedkernel.approval.ApprovalStartRefusal;
import app.platform.sharedkernel.approval.ApprovalStarter;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import app.platformapi.RecordButtonView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The buttons of a monthly check (AP6, ADR-0338). The auditee submits it ({@link CheckApprovalHooks} judges it). When
 * an accepted check says the action does not hold, the plan creator makes a new NCR from it: a draft of the auditor,
 * in the same audit, which goes back to Follow-up. Nothing is made without a person.
 */
@Component
class CheckButtons implements RecordButtons {

    private static final String SUBMIT = "submit";
    private static final String NEW_NCR = "new-ncr";
    private static final String STALE = "The monthly check has changed. Reload it.";

    private static final RecordButtonView SUBMIT_BUTTON = new RecordButtonView(SUBMIT, "Submit",
            "The plan creator reviews it, and it is locked until they decide. Submit it?", null);
    private static final RecordButtonView NCR_BUTTON = new RecordButtonView(NEW_NCR, "New NCR from this check",
            "A new NCR is made as a draft for the auditor, and the audit goes back to Follow-up. Make it?", null);

    private final Records records;
    private final PlanRecords plans;
    private final PlanPeople people;
    private final PlanNotices notices;
    private final TenantContexts contexts;
    private final PlanDays days;
    private final ObjectProvider<ApprovalDecisions> approvals;
    private final ObjectProvider<ApprovalStarter> starter;

    CheckButtons(Records records, PlanRecords plans, PlanPeople people, PlanNotices notices, TenantContexts contexts,
            PlanDays days, ObjectProvider<ApprovalDecisions> approvals, ObjectProvider<ApprovalStarter> starter) {
        this.records = records;
        this.plans = plans;
        this.people = people;
        this.notices = notices;
        this.contexts = contexts;
        this.days = days;
        this.approvals = approvals;
        this.starter = starter;
    }

    @Override
    public String object() {
        return PlanNames.CHECK;
    }

    // Transactional: it reads the records around this one, and the press asks it outside a transaction otherwise.
    @Override
    @Transactional(readOnly = true)
    public List<RecordButtonView> offered(DataRecord check) {
        String me = asking();
        String status = String.valueOf(check.fields().get(PlanNames.STATUS));
        if (me == null) {
            return List.of();
        }
        List<RecordButtonView> buttons = new ArrayList<>();
        if (Set.of(PlanNames.DUE, PlanNames.SENT_BACK).contains(status) && me.equals(
                check.fields().get(PlanNames.AUDITEE)) && !waiting(check)) {
            buttons.add(SUBMIT_BUTTON);
        }
        if (PlanNames.ACCEPTED.equals(status) && PlanNames.DOES_NOT_HOLD.equals(check.fields().get(PlanNames.RESULT))
                && me.equals(check.fields().get(PlanNames.PLAN_CREATOR)) && ncr(check).filter(this::followed)
                        .isEmpty() && ncr(check).isPresent()) {
            buttons.add(NCR_BUTTON);
        }
        return buttons;
    }

    @Override
    @Transactional
    public List<String> press(String key, UUID checkId, String reason) {
        records.get(PlanNames.CHECK, checkId);
        DataRecord check = plans.hold(PlanNames.CHECK, checkId)
                .filter(found -> offered(found).stream().anyMatch(button -> button.key().equals(key)))
                .orElseThrow(() -> new ApiException(ErrorCode.CONFLICT, STALE));
        if (SUBMIT.equals(key)) {
            submit(check);
            return List.of();
        }
        return newNcr(check);
    }

    private void submit(DataRecord check) {
        try {
            starter.getObject().startForPerson(PlanNames.CHECK, check.id(), contexts.require().userId());
        } catch (ApprovalStartRefusal refused) {
            throw new ApiException(ErrorCode.CONFLICT, "no_process".equals(refused.reason())
                    ? "No approval process fits this monthly check, so it cannot be submitted. Ask your administrator "
                            + "to set one up." : refused.words());
        }
    }

    private List<String> newNcr(DataRecord check) {
        DataRecord old = ncr(check).orElseThrow(() -> new ApiException(ErrorCode.CONFLICT, STALE));
        // Held, then looked at again, so that two presses make one NCR.
        DataRecord plan = PlanRecords.id(old.fields().get(PlanNames.PLAN_ID)).flatMap(plans::hold)
                .orElseThrow(() -> new ApiException(ErrorCode.CONFLICT, STALE));
        if (followed(old)) {
            throw new ApiException(ErrorCode.CONFLICT, STALE);
        }
        // The auditor of the old NCR, else the lead auditor, else the plan creator takes the new one.
        UUID auditor = people.active(old.fields().get(PlanNames.AUDITOR))
                .or(() -> people.active(plan.fields().get(PlanNames.FIRST_AUDITOR))).orElse(plan.ownerId());
        if (PlanNames.CLOSED.equals(plan.fields().get(PlanNames.STATUS))) {
            plans.set(plan, Map.of(PlanNames.STATUS, PlanNames.FOLLOW_UP));
        }
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(PlanNames.PLAN_ID, plan.id().toString());
        values.put(PlanNames.ROW_ID, old.fields().get(PlanNames.ROW_ID));
        values.put(PlanNames.AUDITOR, auditor.toString());
        values.put(PlanNames.AUDITEE, people.active(old.fields().get(PlanNames.AUDITEE)).map(UUID::toString)
                .orElse(null));
        values.put(PlanNames.STANDARD, old.fields().get(PlanNames.STANDARD));
        values.put(PlanNames.NCR_DATE, days.today().toString());
        values.put(PlanNames.PREVIOUS_NCR, old.id().toString());
        DataRecord made = plans.make(PlanNames.NCR, auditor, values, "followup");
        notices.given(made, auditor);
        return List.of(made.fields().get(PlanNames.NCR_NUMBER) + " was made as a draft for "
                + people.name(auditor.toString()) + ".");
    }

    private java.util.Optional<DataRecord> ncr(DataRecord check) {
        return plans.find(PlanNames.NCR, check.fields().get(PlanNames.NCR_ID));
    }

    /** Whether a newer NCR was made from this one already. */
    private boolean followed(DataRecord old) {
        return PlanRecords.id(old.fields().get(PlanNames.PLAN_ID)).map(plan ->
                plans.of(PlanNames.NCR, PlanNames.PLAN_ID, plan).stream()
                        .anyMatch(ncr -> old.id().toString().equals(ncr.fields().get(PlanNames.PREVIOUS_NCR))))
                .orElse(true);
    }

    private boolean waiting(DataRecord check) {
        ApprovalDecisions decided = approvals.getIfAvailable();
        return decided != null && decided.pendingRequest(PlanNames.CHECK, check.id()).isPresent();
    }

    private String asking() {
        return contexts.current().filter(context -> context.userId() != null)
                .map(context -> context.userId().toString()).orElse(null);
    }
}
