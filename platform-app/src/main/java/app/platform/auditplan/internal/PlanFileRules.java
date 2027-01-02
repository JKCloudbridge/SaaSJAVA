package app.platform.auditplan.internal;

import app.platform.data.DataRecord;
import app.platform.sharedkernel.files.RecordFileRefusal;
import app.platform.sharedkernel.files.RecordFileRules;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Component;

/** The files of a closed audit and of its processes are fixed with it (AP6, ADR-0338). */
@Component
class PlanFileRules implements RecordFileRules {

    private final PlanRecords records;

    PlanFileRules(PlanRecords records) {
        this.records = records;
    }

    @Override
    public String object() {
        return PlanNames.PLAN;
    }

    @Override
    public Collection<String> objects() {
        return List.of(PlanNames.PLAN, PlanNames.ROW);
    }

    @Override
    public void check(Change change) {
        DataRecord plan = PlanNames.ROW.equals(change.object())
                ? records.find(PlanNames.ROW, change.recordId().toString())
                        .flatMap(row -> records.find(PlanNames.PLAN, row.fields().get(PlanNames.PLAN_ID)))
                        .orElse(null)
                : records.find(PlanNames.PLAN, change.recordId().toString()).orElse(null);
        if (PlanRules.closed(plan)) {
            throw new RecordFileRefusal(RecordFileRefusal.Kind.CONFLICT, PlanRules.CLOSED_AUDIT);
        }
    }
}
