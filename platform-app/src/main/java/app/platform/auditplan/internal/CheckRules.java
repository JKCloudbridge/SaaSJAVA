package app.platform.auditplan.internal;

import app.platform.data.DataRecord;
import app.platform.data.RecordWriteRule;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/** A monthly check takes its plant and its people from the NCR and the audit above it. */
@Component
class CheckRules implements RecordWriteRule {

    private final PlanRecords records;

    CheckRules(PlanRecords records) {
        this.records = records;
    }

    @Override
    public String object() {
        return PlanNames.CHECK;
    }

    @Override
    public Set<String> writes() {
        return Set.of(PlanNames.PLANT, PlanNames.AUDITEE, PlanNames.PLAN_CREATOR);
    }

    @Override
    public Changes prepare(String object, DataRecord current, Map<String, Object> merged, Set<String> editable,
            boolean platform) {
        DataRecord ncr = records.find(PlanNames.NCR, merged.get(PlanNames.NCR_ID)).orElse(null);
        if (ncr == null) {
            return Changes.none();
        }
        Map<String, Object> copies = new LinkedHashMap<>();
        copies.put(PlanNames.PLANT, ncr.fields().get(PlanNames.PLANT));
        copies.put(PlanNames.AUDITEE, ncr.fields().get(PlanNames.AUDITEE));
        records.find(PlanNames.PLAN, ncr.fields().get(PlanNames.PLAN_ID))
                .ifPresent(plan -> copies.put(PlanNames.PLAN_CREATOR, plan.ownerId().toString()));
        return PlanRecords.contribute(merged, copies);
    }
}
