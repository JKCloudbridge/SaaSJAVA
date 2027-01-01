package app.platform.auditplan.internal;

import app.platform.data.DataRecord;
import app.platform.data.RecordWriteRule;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/** A non-conformity report: who may create it, what it takes from the audit and the process, and its checks. */
@Component
class NcrRules implements RecordWriteRule {

    private static final String NOT_AN_AUDITOR = "Only an auditor of this audit can create an NCR for it.";
    private static final String OTHER_PLAN = "This process belongs to another audit.";

    private final PlanRecords records;
    private final TenantContexts contexts;

    NcrRules(PlanRecords records, TenantContexts contexts) {
        this.records = records;
        this.contexts = contexts;
    }

    @Override
    public String object() {
        return PlanNames.NCR;
    }

    @Override
    public Set<String> writes() {
        return Set.of(PlanNames.PLANT, PlanNames.DEPARTMENT);
    }

    @Override
    public Changes prepare(String object, DataRecord current, Map<String, Object> merged, Set<String> editable,
            boolean platform) {
        DataRecord plan = records.find(PlanNames.PLAN, merged.get(PlanNames.PLAN_ID)).orElse(null);
        if (plan == null) {
            return Changes.none();
        }
        if (current == null && !platform && !auditorOf(plan)) {
            throw new ApiException(ErrorCode.FORBIDDEN, NOT_AN_AUDITOR);
        }
        DataRecord row = records.find(PlanNames.ROW, merged.get(PlanNames.ROW_ID)).orElse(null);
        if (row != null && !plan.id().toString().equals(row.fields().get(PlanNames.PLAN_ID))) {
            throw ApiException.validation(PlanNames.ROW_ID, OTHER_PLAN);
        }
        Map<String, Object> copies = new LinkedHashMap<>();
        copies.put(PlanNames.PLANT, plan.fields().get(PlanNames.PLANT));
        copies.put(PlanNames.DEPARTMENT, row == null ? null : row.fields().get(PlanNames.DEPARTMENT));
        return PlanRecords.contribute(merged, copies);
    }

    @Override
    public Map<String, Object> startingValues(String object, Map<String, Object> values, LocalDate today) {
        Map<String, Object> starting = new LinkedHashMap<>();
        starting.put(PlanNames.NCR_DATE, today.toString());
        records.find(PlanNames.ROW, values.get(PlanNames.ROW_ID))
                .map(row -> row.fields().get(PlanNames.AUDITEE))
                .ifPresent(auditee -> starting.put(PlanNames.AUDITEE, auditee));
        return starting;
    }

    @Override
    public void stored(DataRecord before, DataRecord after) {
        if (!PlanRecords.changed(before, after, PlanNames.AUDITEE)
                && !PlanRecords.changed(before, after, PlanNames.PLANT)) {
            return;
        }
        Map<String, Object> copies = new LinkedHashMap<>();
        copies.put(PlanNames.AUDITEE, after.fields().get(PlanNames.AUDITEE));
        copies.put(PlanNames.PLANT, after.fields().get(PlanNames.PLANT));
        records.of(PlanNames.CHECK, PlanNames.NCR_ID, after.id()).forEach(check -> records.bring(check, copies));
    }

    /** Whether the person asking is one of the audit's auditors, or the auditor of one of its processes. */
    private boolean auditorOf(DataRecord plan) {
        return contexts.current().filter(context -> context.userId() != null).map(context -> {
            String user = context.userId().toString();
            return PlanNames.AUDITORS.stream().anyMatch(field -> user.equals(plan.fields().get(field)))
                    || records.of(PlanNames.ROW, PlanNames.PLAN_ID, plan.id()).stream()
                            .anyMatch(row -> user.equals(row.fields().get(PlanNames.AUDITOR)));
        }).orElse(false);
    }
}
