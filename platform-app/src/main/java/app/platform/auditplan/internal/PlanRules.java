package app.platform.auditplan.internal;

import app.platform.data.DataRecord;
import app.platform.data.RecordWriteRule;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;

/** The people of an audit, and what changes below it when it changes. */
@Component
class PlanRules implements RecordWriteRule {

    private static final String DRAFT = "Draft";
    static final String CLOSED_AUDIT = "A closed audit can no longer be changed.";

    private final PlanRecords records;
    private final PlanNotices notices;

    PlanRules(PlanRecords records, PlanNotices notices) {
        this.records = records;
        this.notices = notices;
    }

    @Override
    public String object() {
        return PlanNames.PLAN;
    }

    @Override
    public Set<String> writes() {
        return Set.of(PlanNames.MONTH_OF);
    }

    /** Whether there is an audit and it is closed. */
    static boolean closed(DataRecord plan) {
        return plan != null && PlanNames.CLOSED.equals(plan.fields().get(PlanNames.STATUS));
    }

    @Override
    public Changes prepare(String object, DataRecord current, Map<String, Object> merged, Set<String> editable,
            boolean platform) {
        // Somebody may be auditor and auditee of one audit (of different processes), never twice in one role.
        oncePerRole(merged, PlanNames.AUDITORS, "an auditor");
        oncePerRole(merged, PlanNames.AUDITEES, "an auditee");
        oncePerRole(merged, PlanNames.OBSERVERS, "an observer");
        // Judged when a date is given or changed: a record that already says otherwise is not blocked by other edits.
        if (current == null || dateChanged(current, merged, PlanNames.START)
                || dateChanged(current, merged, PlanNames.END)) {
            if (merged.get(PlanNames.START) instanceof String start && merged.get(PlanNames.END) instanceof String end
                    && end.compareTo(start) < 0) {
                throw ApiException.validation(PlanNames.END, "The end date cannot be before the start date.");
            }
        }
        Map<String, Object> copies = new HashMap<>();
        // The month of the audit, which Home filters by.
        copies.put(PlanNames.MONTH_OF, PlanRecords.month(merged.get(PlanNames.START)));
        return PlanRecords.contribute(merged, copies);
    }

    private static boolean dateChanged(DataRecord current, Map<String, Object> merged, String field) {
        return !Objects.equals(current.fields().get(field), merged.get(field));
    }

    /** Whether a day lies within the dates the audit has; days are stored as year-month-day. */
    static boolean within(Map<String, Object> plan, String day) {
        return !(plan.get(PlanNames.START) instanceof String start && day.compareTo(start) < 0)
                && !(plan.get(PlanNames.END) instanceof String end && day.compareTo(end) > 0);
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
        if (closed(current)
                || PlanNames.CANCELLED.equals(current.fields().get(PlanNames.STATUS))) {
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
        return "A scheduled audit keeps its party and kind, and a closed or cancelled audit its people.";
    }

    @Override
    public void stored(DataRecord before, DataRecord after) {
        notices.planStored(before, after);
        if (!PlanRecords.changed(before, after, PlanNames.PLANT)) {
            return;
        }
        // A monthly check takes its plant from its NCR, whose own rule passes it on.
        Map<String, Object> plant = Collections.singletonMap(PlanNames.PLANT, after.fields().get(PlanNames.PLANT));
        records.of(PlanNames.ROW, PlanNames.PLAN_ID, after.id()).forEach(row -> records.bring(row, plant));
        records.of(PlanNames.NCR, PlanNames.PLAN_ID, after.id()).forEach(ncr -> records.bring(ncr, plant));
    }

    /** A fill-in is a kept record, so an audit whose form was started is cancelled and never deleted. */
    @Override
    public void removedOrRestored(DataRecord audit) {
        if (audit.deleted() && (audit.fields().get(PlanNames.PLAN_FILL) != null
                || audit.fields().get(PlanNames.SUMMARY_FILL) != null)) {
            throw new ApiException(ErrorCode.CONFLICT,
                    "A form was started in this audit. Cancel the audit instead of deleting it.");
        }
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
