package app.platform.auditplan.internal;

import app.platform.data.DataRecord;
import app.platform.data.RecordWriteRule;
import app.platform.security.Decisions;
import app.platform.security.ObjectAction;
import app.platform.security.RecordRef;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/** One process of an audit: who may add it, what it takes from the audit, and what its NCRs take from it. */
@Component
class PlanRowRules implements RecordWriteRule {

    private static final String NOT_YOURS = "Only somebody who may change the audit can add a process to it.";
    private static final String OWN_WORK = "The same person cannot be auditor and auditee of one process.";

    private final PlanRecords records;
    private final Decisions decisions;
    private final TenantContexts contexts;

    PlanRowRules(PlanRecords records, Decisions decisions, TenantContexts contexts) {
        this.records = records;
        this.decisions = decisions;
        this.contexts = contexts;
    }

    @Override
    public String object() {
        return PlanNames.ROW;
    }

    @Override
    public Set<String> writes() {
        return Set.of(PlanNames.PLANT);
    }

    @Override
    public Changes prepare(String object, DataRecord current, Map<String, Object> merged, Set<String> editable,
            boolean platform) {
        DataRecord plan = records.find(PlanNames.PLAN, merged.get(PlanNames.PLAN_ID)).orElse(null);
        if (plan == null) {
            return Changes.none();
        }
        // Reading the audit is enough to link a record to it, which is not enough to add to its programme.
        if (current == null && !platform && !mayChange(plan)) {
            throw new ApiException(ErrorCode.FORBIDDEN, NOT_YOURS);
        }
        Object auditor = merged.get(PlanNames.AUDITOR);
        if (auditor != null && auditor.equals(merged.get(PlanNames.AUDITEE))) {
            throw ApiException.validation(PlanNames.AUDITEE, OWN_WORK);
        }
        return PlanRecords.contribute(merged,
                Collections.singletonMap(PlanNames.PLANT, plan.fields().get(PlanNames.PLANT)));
    }

    @Override
    public Map<String, Object> startingValues(String object, Map<String, Object> values, LocalDate today) {
        Map<String, Object> starting = new LinkedHashMap<>();
        records.find(PlanNames.PLAN, values.get(PlanNames.PLAN_ID)).ifPresent(plan -> {
            // The audit's first people, except where that would make somebody audit their own process.
            Object auditor = values.getOrDefault(PlanNames.AUDITOR, plan.fields().get(PlanNames.FIRST_AUDITOR));
            Object auditee = values.getOrDefault(PlanNames.AUDITEE, plan.fields().get(PlanNames.FIRST_AUDITEE));
            if (auditor != null && !auditor.equals(values.get(PlanNames.AUDITEE))) {
                starting.put(PlanNames.AUDITOR, auditor);
            }
            if (auditee != null && !auditee.equals(auditor)) {
                starting.put(PlanNames.AUDITEE, auditee);
            }
        });
        return starting;
    }

    @Override
    public void stored(DataRecord before, DataRecord after) {
        if (before == null || PlanRecords.changed(before, after, PlanNames.AUDITOR)
                || PlanRecords.changed(before, after, PlanNames.AUDITEE)) {
            records.shareWithRowPeople(after.fields().get(PlanNames.PLAN_ID), after.updatedBy());
        }
        if (!PlanRecords.changed(before, after, PlanNames.DEPARTMENT)) {
            return;
        }
        Map<String, Object> department = Collections.singletonMap(PlanNames.DEPARTMENT,
                after.fields().get(PlanNames.DEPARTMENT));
        PlanRecords.id(after.fields().get(PlanNames.PLAN_ID)).ifPresent(plan ->
                records.of(PlanNames.NCR, PlanNames.PLAN_ID, plan).stream()
                        .filter(ncr -> after.id().toString().equals(ncr.fields().get(PlanNames.ROW_ID)))
                        .forEach(ncr -> records.bring(ncr, department)));
    }

    @Override
    public void removedOrRestored(DataRecord row) {
        records.shareWithRowPeople(row.fields().get(PlanNames.PLAN_ID), row.updatedBy());
    }

    private boolean mayChange(DataRecord plan) {
        return contexts.current().filter(context -> context.membershipId() != null)
                .map(context -> decisions.can(context.membershipId(), PlanNames.PLAN, ObjectAction.UPDATE,
                        new RecordRef(plan.id())).allowed())
                .orElse(false);
    }
}
