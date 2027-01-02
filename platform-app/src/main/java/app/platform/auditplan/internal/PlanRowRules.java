package app.platform.auditplan.internal;

import app.platform.data.DataRecord;
import app.platform.data.RecordWriteRule;
import app.platform.security.Decisions;
import app.platform.security.ObjectAction;
import app.platform.security.RecordRef;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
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
    private final PlanNotices notices;

    PlanRowRules(PlanRecords records, Decisions decisions, TenantContexts contexts, PlanNotices notices) {
        this.notices = notices;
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
        return Set.of(PlanNames.PLANT, PlanNames.STATUS);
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
        // The rows of a closed audit are closed with it, whoever writes (ADR-0338).
        if (PlanRules.closed(plan)) {
            throw new ApiException(ErrorCode.CONFLICT, PlanRules.CLOSED_AUDIT);
        }
        Object status = plan.fields().get(PlanNames.STATUS);
        if (current == null && PlanNames.CANCELLED.equals(status)) {
            throw new ApiException(ErrorCode.CONFLICT, "No process can be added to a cancelled audit.");
        }
        Object auditor = merged.get(PlanNames.AUDITOR);
        if (auditor != null && auditor.equals(merged.get(PlanNames.AUDITEE))) {
            throw ApiException.validation(PlanNames.AUDITEE, OWN_WORK);
        }
        // A new or moved date lies within the audit; moving the audit is allowed and warns about the rows (ADR-0333).
        if (merged.get(PlanNames.PROCESS_DATE) instanceof String day && (current == null
                || !day.equals(current.fields().get(PlanNames.PROCESS_DATE)))
                && !PlanRules.within(plan.fields(), day)) {
            throw ApiException.validation(PlanNames.PROCESS_DATE, "The date lies outside the dates of the audit.");
        }
        Map<String, Object> copies = new LinkedHashMap<>();
        copies.put(PlanNames.PLANT, plan.fields().get(PlanNames.PLANT));
        if (current == null) {
            copies.put(PlanNames.STATUS, PlanNotices.live(status) ? PlanNames.SCHEDULED : "Planned");
        }
        return PlanRecords.contribute(merged, copies);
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
            // A new row goes to the end of the list.
            long last = records.of(PlanNames.ROW, PlanNames.PLAN_ID, plan.id()).stream()
                    .map(row -> row.fields().get(PlanNames.ORDER)).filter(Number.class::isInstance)
                    .mapToLong(order -> ((Number) order).longValue()).max().orElse(0);
            // A number field takes a BigDecimal and nothing else.
            starting.put(PlanNames.ORDER, BigDecimal.valueOf(last + 10));
        });
        return starting;
    }

    @Override
    public void stored(DataRecord before, DataRecord after) {
        notices.rowStored(before, after);
        if (before != null && PlanRecords.changed(before, after, PlanNames.STATUS)) {
            progressed(after);
        }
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

    /**
     * The first check sheet started makes the audit In progress; when every process that has a check sheet is done,
     * the lead auditor is told. The audit is not moved further by this: the lead auditor does that (AP5).
     */
    private void progressed(DataRecord row) {
        Object is = row.fields().get(PlanNames.STATUS);
        if (!PlanNames.IN_PROGRESS.equals(is) && !PlanNames.DONE.equals(is)) {
            return;
        }
        PlanRecords.id(row.fields().get(PlanNames.PLAN_ID)).flatMap(records::hold).ifPresent(plan -> {
            if (PlanNames.SCHEDULED.equals(plan.fields().get(PlanNames.STATUS))) {
                records.set(plan, Map.of(PlanNames.STATUS, PlanNames.IN_PROGRESS));
            }
            if (PlanNames.DONE.equals(is) && allDone(records.of(PlanNames.ROW, PlanNames.PLAN_ID, plan.id()))) {
                notices.allFormsDone(plan);
            }
        });
    }

    /** Whether every process with a check sheet is done, and there is at least one. */
    static boolean allDone(List<DataRecord> rows) {
        List<DataRecord> withSheet = rows.stream()
                .filter(row -> row.fields().get(PlanNames.CHECK_FORM) != null
                        && !PlanNames.CANCELLED.equals(row.fields().get(PlanNames.STATUS)))
                .toList();
        return !withSheet.isEmpty() && withSheet.stream()
                .allMatch(row -> PlanNames.DONE.equals(row.fields().get(PlanNames.STATUS)));
    }

    @Override
    public void removedOrRestored(DataRecord row) {
        if (PlanRules.closed(records.find(PlanNames.PLAN, row.fields().get(PlanNames.PLAN_ID)).orElse(null))) {
            throw new ApiException(ErrorCode.CONFLICT, PlanRules.CLOSED_AUDIT);
        }
        notices.rowRemovedOrRestored(row);
        records.shareWithRowPeople(row.fields().get(PlanNames.PLAN_ID), row.updatedBy());
    }

    private boolean mayChange(DataRecord plan) {
        return contexts.current().filter(context -> context.membershipId() != null)
                .map(context -> decisions.can(context.membershipId(), PlanNames.PLAN, ObjectAction.UPDATE,
                        new RecordRef(plan.id())).allowed())
                .orElse(false);
    }
}
