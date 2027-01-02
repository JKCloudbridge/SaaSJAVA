package app.platform.auditplan.internal;

import app.platform.data.DataRecord;
import app.platform.data.RecordUpkeep;
import app.platform.metadata.Metadata;
import app.platform.sharedkernel.notice.NoticeKind;
import app.platform.sharedkernel.notice.NoticeRequest;
import app.platform.sharedkernel.notice.Notices;
import app.platformapi.QueryFilterNode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Makes the monthly check of each closed NCR when its month begins (AP6, ADR-0338). One NCR is one transaction that
 * holds the NCR's row while it looks at the checks it has, so two servers never make a month twice, and a server that
 * was stopped makes every month it missed. The auditee gets one notice and one mail for the month, whatever the number
 * of checks. A check whose auditee or plan creator has left the organization is emptied of that person, so that an
 * administrator finds it and names another.
 */
@Component
class MonthlyChecks implements RecordUpkeep {

    private static final Logger LOG = LoggerFactory.getLogger(MonthlyChecks.class);
    /** The longest a check can still be due after closing: the setting's limit and a month. */
    private static final int OLDEST_MONTHS = 37;

    private final Metadata metadata;
    private final PlanRecords records;
    private final PlanPeople people;
    private final Notices notices;
    private final PlanDays days;
    private final TransactionTemplate transaction;

    MonthlyChecks(Metadata metadata, PlanRecords records, PlanPeople people, Notices notices, PlanDays days,
            PlatformTransactionManager transactions) {
        this.metadata = metadata;
        this.records = records;
        this.people = people;
        this.notices = notices;
        this.days = days;
        this.transaction = new TransactionTemplate(transactions);
    }

    @Override
    public void run() {
        // An organization without the feature has no such object, and nothing is done for it.
        if (metadata.object(PlanNames.CHECK).isEmpty()) {
            return;
        }
        LocalDate today = days.today();
        List<UUID> closed = transaction.execute(status -> records.closedWithChecks(today.minusMonths(OLDEST_MONTHS)))
                .stream().map(DataRecord::id).toList();
        closed.forEach(id -> safely(() -> make(id, today)));
        List<UUID> open = transaction.execute(status -> records.openChecks()).stream().map(DataRecord::id).toList();
        open.forEach(id -> safely(() -> unname(id)));
    }

    private void safely(Runnable work) {
        try {
            transaction.executeWithoutResult(status -> work.run());
        } catch (RuntimeException failure) {
            // The type only: a message can quote data. The next run tries again.
            LOG.warn("A monthly check could not be brought up to date ({})", failure.getClass().getSimpleName());
        }
    }

    private void make(UUID ncrId, LocalDate today) {
        DataRecord ncr = records.holdNcr(ncrId).orElse(null);
        if (ncr == null || ncr.deleted() || !PlanNames.CLOSED.equals(ncr.fields().get(PlanNames.STATUS))) {
            return;
        }
        List<DataRecord> checks = records.of(PlanNames.CHECK, PlanNames.NCR_ID, ncrId);
        // A check that did not hold, once accepted, ends the checks of this NCR: a new NCR takes over.
        boolean over = checks.stream().anyMatch(check -> PlanNames.ACCEPTED.equals(check.fields().get(
                PlanNames.STATUS)) && PlanNames.DOES_NOT_HOLD.equals(check.fields().get(PlanNames.RESULT)));
        LocalDate closedOn = day(ncr.fields().get(PlanNames.CLOSED_ON));
        // A cancelled audit is not followed up.
        boolean cancelled = records.find(PlanNames.PLAN, ncr.fields().get(PlanNames.PLAN_ID))
                .map(plan -> PlanNames.CANCELLED.equals(plan.fields().get(PlanNames.STATUS))).orElse(true);
        Object count = ncr.fields().get(PlanNames.CHECK_MONTHS);
        if (over || cancelled || closedOn == null || !(count instanceof Number months)) {
            return;
        }
        Set<String> existing = checks.stream().map(check -> String.valueOf(check.fields().get(PlanNames.MONTH)))
                .collect(Collectors.toSet());
        MonthlyPlan.missing(closedOn, months.intValue(), today, existing).forEach(month -> create(ncr, month, today));
    }

    private void create(DataRecord ncr, YearMonth month, LocalDate today) {
        DataRecord plan = records.find(PlanNames.PLAN, ncr.fields().get(PlanNames.PLAN_ID)).orElse(null);
        UUID auditee = people.active(ncr.fields().get(PlanNames.AUDITEE)).orElse(null);
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(PlanNames.NCR_ID, ncr.id().toString());
        values.put(PlanNames.MONTH, month.toString());
        values.put(PlanNames.MONTH_OF, month.toString());
        values.put(PlanNames.DUE_DATE, month.atEndOfMonth().toString());
        UUID owner = auditee != null ? auditee : plan == null ? ncr.ownerId() : plan.ownerId();
        DataRecord check = records.make(PlanNames.CHECK, owner, values, "check");
        if (auditee != null) {
            // One key for the month: several checks, and several runs, make one notice and one mail.
            notices.notify(new NoticeRequest(NoticeKind.RECORD_CHECKS_DUE, auditee, PlanNames.CHECK, check.id(),
                    Map.of(), "checks-due:" + YearMonth.from(today)));
        }
    }

    /** Empties an open check of a person who is no longer a member; the checks' own rule does the plan creator. */
    private void unname(UUID checkId) {
        records.find(PlanNames.CHECK, checkId.toString()).ifPresent(check -> {
            Object auditee = check.fields().get(PlanNames.AUDITEE);
            Object creator = check.fields().get(PlanNames.PLAN_CREATOR);
            boolean auditeeGone = auditee != null && people.active(auditee).isEmpty();
            boolean creatorGone = creator != null && people.active(creator).isEmpty();
            if (auditeeGone || creatorGone) {
                Map<String, Object> values = new LinkedHashMap<>();
                if (auditeeGone) {
                    values.put(PlanNames.AUDITEE, null);
                }
                if (creatorGone) {
                    values.put(PlanNames.PLAN_CREATOR, null);
                }
                records.bring(check, values);
            }
        });
    }

    private static LocalDate day(Object value) {
        if (value instanceof String text) {
            try {
                return LocalDate.parse(text);
            } catch (DateTimeParseException notADay) {
                return null;
            }
        }
        return null;
    }

    static QueryFilterNode closedSince(LocalDate since) {
        return new QueryFilterNode("AND", List.of(
                new QueryFilterNode("EQ", null, PlanNames.STATUS, List.of(PlanNames.CLOSED)),
                new QueryFilterNode("GT", null, PlanNames.CHECK_MONTHS, List.of(BigDecimal.ZERO)),
                new QueryFilterNode("GTE", null, PlanNames.CLOSED_ON, List.of(since.toString()))), null, null);
    }
}
