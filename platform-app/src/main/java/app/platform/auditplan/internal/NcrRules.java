package app.platform.auditplan.internal;

import app.platform.data.DataRecord;
import app.platform.data.RecordWriteRule;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * A non-conformity report: who may create it and from when, what it takes from the audit and the process, who it may
 * name, and what follows when it is sent. Who writes which of its fields is declared in the object's file (ADR-0337).
 */
@Component
class NcrRules implements RecordWriteRule {

    private static final String NOT_AN_AUDITOR = "Only an auditor of this audit can create an NCR for it.";
    private static final String NOT_NOW = "An NCR is created from the time the audit is in progress until it is "
            + "closed.";
    private static final String OTHER_PLAN = "This process belongs to another audit.";
    static final String NOT_NAMED = "Choose somebody named on the audit or one of its processes.";
    static final String NOT_ITS_AUDITOR = "Choose an auditor of this audit.";
    static final String OWN_WORK = "The same person cannot be auditor and auditee of one NCR.";

    private final PlanRecords records;
    private final PlanNotices notices;
    private final TenantContexts contexts;

    NcrRules(PlanRecords records, PlanNotices notices, TenantContexts contexts) {
        this.records = records;
        this.notices = notices;
        this.contexts = contexts;
    }

    @Override
    public String object() {
        return PlanNames.NCR;
    }

    @Override
    public Set<String> writes() {
        return Set.of(PlanNames.PLANT, PlanNames.DEPARTMENT, PlanNames.KIND, PlanNames.MONTH_OF);
    }

    @Override
    public Changes prepare(String object, DataRecord current, Map<String, Object> merged, Set<String> editable,
            boolean platform) {
        DataRecord plan = records.find(PlanNames.PLAN, merged.get(PlanNames.PLAN_ID)).orElse(null);
        if (plan == null) {
            return Changes.none();
        }
        if (current == null && !platform) {
            if (!records.auditorOf(plan, asking())) {
                throw new ApiException(ErrorCode.FORBIDDEN, NOT_AN_AUDITOR);
            }
            if (!PlanNames.TAKES_NCRS.contains(String.valueOf(plan.fields().get(PlanNames.STATUS)))) {
                throw new ApiException(ErrorCode.CONFLICT, NOT_NOW);
            }
        }
        DataRecord row = records.find(PlanNames.ROW, merged.get(PlanNames.ROW_ID)).orElse(null);
        if (row != null && !plan.id().toString().equals(row.fields().get(PlanNames.PLAN_ID))) {
            throw ApiException.validation(PlanNames.ROW_ID, OTHER_PLAN);
        }
        if (!platform) {
            checkPeople(plan, current, merged);
        }
        Map<String, Object> copies = new LinkedHashMap<>();
        copies.put(PlanNames.PLANT, plan.fields().get(PlanNames.PLANT));
        copies.put(PlanNames.DEPARTMENT, row == null ? null : row.fields().get(PlanNames.DEPARTMENT));
        // Copies that Home filters by, which a report cannot read across a link.
        copies.put(PlanNames.KIND, plan.fields().get(PlanNames.KIND));
        copies.put(PlanNames.MONTH_OF, PlanRecords.month(merged.get(PlanNames.NCR_DATE)));
        return PlanRecords.contribute(merged, copies);
    }

    /** The people a member names: the auditee one of the audit's, the auditor one of its auditors, never the same. */
    private void checkPeople(DataRecord plan, DataRecord current, Map<String, Object> merged) {
        Object auditee = merged.get(PlanNames.AUDITEE);
        Object auditor = merged.get(PlanNames.AUDITOR);
        boolean newAuditee = current == null || !Objects.equals(current.fields().get(PlanNames.AUDITEE), auditee);
        boolean newAuditor = current == null || !Objects.equals(current.fields().get(PlanNames.AUDITOR), auditor);
        if (auditee != null && (newAuditee || newAuditor) && auditee.equals(auditor)) {
            throw ApiException.validation(PlanNames.AUDITEE, OWN_WORK);
        }
        if (auditee != null && newAuditee && !notices.everyone(plan).stream().map(UUID::toString)
                .anyMatch(auditee::equals)) {
            throw ApiException.validation(PlanNames.AUDITEE, NOT_NAMED);
        }
        if (auditor != null && newAuditor && !records.auditorOf(plan, auditor)) {
            throw ApiException.validation(PlanNames.AUDITOR, NOT_ITS_AUDITOR);
        }
    }

    @Override
    public Map<String, Object> startingValues(String object, Map<String, Object> values, LocalDate today) {
        Map<String, Object> starting = new LinkedHashMap<>();
        starting.put(PlanNames.NCR_DATE, today.toString());
        records.find(PlanNames.ROW, values.get(PlanNames.ROW_ID))
                .map(row -> row.fields().get(PlanNames.AUDITEE))
                .ifPresent(auditee -> starting.put(PlanNames.AUDITEE, auditee));
        records.find(PlanNames.PLAN, values.get(PlanNames.PLAN_ID))
                .map(plan -> plan.fields().get(PlanNames.STANDARD))
                .ifPresent(standard -> starting.put(PlanNames.STANDARD, standard));
        return starting;
    }

    @Override
    public void stored(DataRecord before, DataRecord after) {
        if (before != null && PlanRecords.changed(before, after, PlanNames.STATUS)
                && PlanNames.SENT.equals(after.fields().get(PlanNames.STATUS))) {
            followUp(after);
        }
        if (!PlanRecords.changed(before, after, PlanNames.AUDITEE)
                && !PlanRecords.changed(before, after, PlanNames.PLANT)) {
            return;
        }
        records.of(PlanNames.CHECK, PlanNames.NCR_ID, after.id()).forEach(check -> {
            Map<String, Object> copies = new LinkedHashMap<>();
            copies.put(PlanNames.PLANT, after.fields().get(PlanNames.PLANT));
            // A check that was sent or accepted keeps the person who answered it.
            if (PlanNames.DUE.equals(check.fields().get(PlanNames.STATUS))
                    || PlanNames.SENT_BACK.equals(check.fields().get(PlanNames.STATUS))) {
                copies.put(PlanNames.AUDITEE, after.fields().get(PlanNames.AUDITEE));
            }
            records.bring(check, copies);
        });
    }

    /** The first NCR sent after the report moves the audit to Follow-up. */
    private void followUp(DataRecord ncr) {
        PlanRecords.id(ncr.fields().get(PlanNames.PLAN_ID)).flatMap(records::hold)
                .filter(plan -> PlanNames.REPORTED.equals(plan.fields().get(PlanNames.STATUS)))
                .ifPresent(plan -> records.set(plan, Map.of(PlanNames.STATUS, PlanNames.FOLLOW_UP)));
    }

    /** A draft that was deleted does not come back into a closed audit. */
    @Override
    public void removedOrRestored(DataRecord ncr) {
        if (!ncr.deleted() && PlanRules.closed(
                records.find(PlanNames.PLAN, ncr.fields().get(PlanNames.PLAN_ID)).orElse(null))) {
            throw new ApiException(ErrorCode.CONFLICT, PlanRules.CLOSED_AUDIT);
        }
    }

    private String asking() {
        return contexts.current().filter(context -> context.userId() != null)
                .map(context -> context.userId().toString()).orElse(null);
    }
}
