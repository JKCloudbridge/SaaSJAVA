package app.platform.auditplan.internal;

import app.platform.data.DataRecord;
import app.platform.data.RecordWriteRule;
import app.platformapi.ApiException;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/** The people of an audit, and what changes below it when it changes. */
@Component
class PlanRules implements RecordWriteRule {

    private static final String DRAFT = "Draft";
    private static final String CLOSED = "Closed";

    private final PlanRecords records;

    PlanRules(PlanRecords records) {
        this.records = records;
    }

    @Override
    public String object() {
        return PlanNames.PLAN;
    }

    @Override
    public Set<String> writes() {
        return Set.of();
    }

    @Override
    public Changes prepare(String object, DataRecord current, Map<String, Object> merged, Set<String> editable,
            boolean platform) {
        // Somebody may be auditor and auditee of one audit (of different processes), never twice in one role.
        oncePerRole(merged, PlanNames.AUDITORS, "an auditor");
        oncePerRole(merged, PlanNames.AUDITEES, "an auditee");
        oncePerRole(merged, PlanNames.OBSERVERS, "an observer");
        return Changes.none();
    }

    private static void oncePerRole(Map<String, Object> merged, List<String> fields, String role) {
        Set<Object> named = new HashSet<>();
        for (String field : fields) {
            if (merged.get(field) != null && !named.add(merged.get(field))) {
                throw ApiException.validation(field, "This person is already named as " + role + ".");
            }
        }
    }

    /**
     * A First party audit has at least one auditor and one auditee; other parties have theirs outside the system. An
     * audit with no record type is a First party audit.
     */
    @Override
    public Set<String> requiredFields(String object, String recordType) {
        return recordType == null || PlanNames.FIRST_PARTY.equals(recordType)
                ? Set.of(PlanNames.FIRST_AUDITOR, PlanNames.FIRST_AUDITEE) : Set.of();
    }

    /** The kind is fixed with the party once the audit is no longer a draft, the people once it is closed. */
    @Override
    public Set<String> lockedFields(DataRecord current) {
        Set<String> locked = new LinkedHashSet<>();
        if (typeLocked(current)) {
            locked.add(PlanNames.KIND);
        }
        if (CLOSED.equals(current.fields().get(PlanNames.STATUS))) {
            locked.addAll(PlanNames.AUDITORS);
            locked.addAll(PlanNames.AUDITEES);
            locked.addAll(PlanNames.OBSERVERS);
        }
        return locked;
    }

    @Override
    public boolean typeLocked(DataRecord current) {
        Object status = current.fields().get(PlanNames.STATUS);
        return status != null && !DRAFT.equals(status);
    }

    @Override
    public String lockedWords() {
        return "A scheduled audit keeps its party and kind, and a closed audit its people.";
    }

    @Override
    public void stored(DataRecord before, DataRecord after) {
        if (!PlanRecords.changed(before, after, PlanNames.PLANT)) {
            return;
        }
        // A monthly check takes its plant from its NCR, whose own rule passes it on.
        Map<String, Object> plant = Collections.singletonMap(PlanNames.PLANT, after.fields().get(PlanNames.PLANT));
        records.of(PlanNames.ROW, PlanNames.PLAN_ID, after.id()).forEach(row -> records.bring(row, plant));
        records.of(PlanNames.NCR, PlanNames.PLAN_ID, after.id()).forEach(ncr -> records.bring(ncr, plant));
    }

    /** The plan creator of a monthly check is whoever owns the audit, and the owner needs no share of it. */
    @Override
    public void ownerChanged(DataRecord before, DataRecord after) {
        Map<String, Object> creator = new HashMap<>();
        creator.put(PlanNames.PLAN_CREATOR, after.ownerId().toString());
        records.of(PlanNames.NCR, PlanNames.PLAN_ID, after.id()).forEach(ncr ->
                records.of(PlanNames.CHECK, PlanNames.NCR_ID, ncr.id())
                        .forEach(check -> records.bring(check, creator)));
        records.shareWithRowPeople(after.id().toString(), after.updatedBy());
    }
}
