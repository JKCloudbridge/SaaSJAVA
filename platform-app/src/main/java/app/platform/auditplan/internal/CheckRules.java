package app.platform.auditplan.internal;

import app.platform.data.DataRecord;
import app.platform.data.RecordWriteRule;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * A monthly check takes its plant, kind and standard from the NCR above it, and its plan creator is whoever owns the
 * audit while they are a member (AP6, ADR-0338). The auditee is copied when the check is made, if they are still a
 * member, and is then the check's own: giving the check to another person names them.
 */
@Component
class CheckRules implements RecordWriteRule {

    private final PlanRecords records;
    private final PlanPeople people;

    CheckRules(PlanRecords records, PlanPeople people) {
        this.records = records;
        this.people = people;
    }

    @Override
    public String object() {
        return PlanNames.CHECK;
    }

    @Override
    public Set<String> writes() {
        return Set.of(PlanNames.PLANT, PlanNames.AUDITEE, PlanNames.PLAN_CREATOR, PlanNames.KIND, PlanNames.STANDARD);
    }

    @Override
    public Changes prepare(String object, DataRecord current, Map<String, Object> merged, Set<String> editable,
            boolean platform) {
        DataRecord ncr = records.find(PlanNames.NCR, merged.get(PlanNames.NCR_ID)).orElse(null);
        if (ncr == null) {
            return Changes.none();
        }
        Map<String, Object> copies = new LinkedHashMap<>();
        if (current == null) {
            copies.put(PlanNames.AUDITEE, people.active(ncr.fields().get(PlanNames.AUDITEE)).map(Objects::toString)
                    .orElse(null));
        }
        copies.put(PlanNames.PLANT, ncr.fields().get(PlanNames.PLANT));
        copies.put(PlanNames.KIND, ncr.fields().get(PlanNames.KIND));
        copies.put(PlanNames.STANDARD, ncr.fields().get(PlanNames.STANDARD));
        records.find(PlanNames.PLAN, ncr.fields().get(PlanNames.PLAN_ID)).ifPresent(plan -> copies.put(
                PlanNames.PLAN_CREATOR, people.active(plan.ownerId().toString()).map(Objects::toString).orElse(null)));
        return PlanRecords.contribute(merged, copies);
    }

    /** "Change owner" names the person a check waits for, while it waits for an answer. */
    @Override
    public void ownerChanged(DataRecord before, DataRecord after) {
        if (Set.of(PlanNames.DUE, PlanNames.SENT_BACK).contains(String.valueOf(after.fields().get(PlanNames.STATUS)))) {
            records.bring(after, Map.of(PlanNames.AUDITEE, after.ownerId().toString()));
        }
    }
}
