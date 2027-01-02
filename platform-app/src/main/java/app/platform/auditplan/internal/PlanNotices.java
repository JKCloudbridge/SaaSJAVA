package app.platform.auditplan.internal;

import app.platform.data.DataRecord;
import app.platform.sharedkernel.notice.NoticeKind;
import app.platform.sharedkernel.notice.NoticeRequest;
import app.platform.sharedkernel.notice.Notices;
import app.platform.tenant.TenantContexts;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * Who hears of a scheduled audit (AP2, ADR-0334). Called after a record is stored, in the transaction of the save, so
 * a change that is rolled back tells nobody and the mail is sent only after the commit. Each person hears once for one
 * save, and never the person who saved. Nothing else sends.
 */
@Component
class PlanNotices {

    private final PlanRecords records;
    private final Notices notices;
    private final TenantContexts contexts;

    PlanNotices(PlanRecords records, Notices notices, TenantContexts contexts) {
        this.records = records;
        this.notices = notices;
        this.contexts = contexts;
    }

    /** Whether an audit in this status has told its people, so that a change to them or their dates is told too. */
    static boolean live(Object status) {
        return PlanNames.SCHEDULED.equals(status) || "InProgress".equals(status);
    }

    /** Everyone the audit and its rows name. */
    Set<UUID> everyone(DataRecord plan) {
        Set<UUID> people = named(plan);
        rows(plan.id()).forEach(row -> people.addAll(of(row)));
        return people;
    }

    void planStored(DataRecord before, DataRecord after) {
        if (before == null) {
            return;
        }
        Object was = before.fields().get(PlanNames.STATUS);
        Object is = after.fields().get(PlanNames.STATUS);
        if (PlanNames.SCHEDULED.equals(is) && !live(was)) {
            tell(NoticeKind.RECORD_SCHEDULED, everyone(after), after.id(), after);
        } else if (PlanNames.CANCELLED.equals(is) && live(was)) {
            tell(NoticeKind.RECORD_UNSCHEDULED, everyone(after), after.id(), after);
        } else if (live(is)) {
            Set<UUID> rowPeople = new HashSet<>();
            rows(after.id()).forEach(row -> rowPeople.addAll(of(row)));
            difference(with(rowPeople, named(before)), with(rowPeople, named(after)), after.id(), after);
        }
    }

    void rowStored(DataRecord before, DataRecord after) {
        plan(after).ifPresent(plan -> {
            Set<UUID> others = others(plan, after.id());
            Set<UUID> was = with(others, before == null ? Set.of() : of(before));
            Set<UUID> is = with(others, of(after));
            difference(was, is, plan.id(), after);
            if (moved(before, after)) {
                Set<UUID> told = of(after);
                told.removeIf(person -> !was.contains(person));
                tell(NoticeKind.RECORD_SCHEDULE_CHANGED, told, plan.id(), after);
            }
        });
    }

    void rowRemovedOrRestored(DataRecord row) {
        plan(row).ifPresent(plan -> {
            Set<UUID> without = others(plan, row.id());
            Set<UUID> with = with(without, of(row));
            difference(row.deleted() ? with : without, row.deleted() ? without : with, plan.id(), row);
        });
    }

    /**
     * The check sheets of the audit are all done (AP3): the lead auditor is told, once for the audit, and not when they
     * finished the last one themselves.
     */
    void allFormsDone(DataRecord plan) {
        PlanRecords.id(plan.fields().get(PlanNames.FIRST_AUDITOR))
                .filter(lead -> !lead.equals(contexts.require().userId()))
                .ifPresent(lead -> notices.notify(new NoticeRequest(NoticeKind.RECORD_WORK_DONE, lead, PlanNames.PLAN,
                        plan.id(), java.util.Map.of(), "forms-done:" + plan.id())));
    }

    /** The summary report is ready (AP5): every auditee of the audit and its processes hears once, but the reporter. */
    void reported(DataRecord plan, List<DataRecord> rows) {
        Set<UUID> auditees = new HashSet<>();
        PlanNames.AUDITEES.forEach(field -> PlanRecords.id(plan.fields().get(field)).ifPresent(auditees::add));
        rows.stream().filter(row -> !PlanNames.CANCELLED.equals(row.fields().get(PlanNames.STATUS)))
                .forEach(row -> PlanRecords.id(row.fields().get(PlanNames.AUDITEE)).ifPresent(auditees::add));
        auditees.remove(contexts.require().userId());
        auditees.forEach(person -> notices.notify(new NoticeRequest(NoticeKind.RECORD_REPORTED, person, PlanNames.PLAN,
                plan.id(), java.util.Map.of("tab", PlanNames.SUMMARY_TAB), "reported:" + plan.id())));
    }

    /** The audit was closed (AP6): everyone of it hears once, but the person who closed it. In the product only. */
    void closed(DataRecord plan) {
        Set<UUID> people = everyone(plan);
        people.add(plan.ownerId());
        people.remove(contexts.require().userId());
        people.forEach(person -> notices.notify(new NoticeRequest(NoticeKind.RECORD_CLOSED, person, PlanNames.PLAN,
                plan.id(), java.util.Map.of(), "closed:" + plan.id() + ":" + plan.version())));
    }

    /** An NCR was sent to the person, or they were named on one that is open (AP5). Nothing of it is said. */
    void given(DataRecord ncr, UUID person) {
        if (!person.equals(contexts.require().userId())) {
            notices.notify(new NoticeRequest(NoticeKind.RECORD_GIVEN, person, PlanNames.NCR, ncr.id(),
                    java.util.Map.of(), "given:" + ncr.id() + ":" + ncr.version()));
        }
    }

    /** The target date of an NCR moved (AP5). */
    void moved(DataRecord ncr, UUID person) {
        if (!person.equals(contexts.require().userId())) {
            notices.notify(new NoticeRequest(NoticeKind.RECORD_SCHEDULE_CHANGED, person, PlanNames.NCR, ncr.id(),
                    java.util.Map.of(), "moved:" + ncr.id() + ":" + ncr.version()));
        }
    }

    private void difference(Set<UUID> was, Set<UUID> is, UUID planId, DataRecord saved) {
        Set<UUID> added = new HashSet<>(is);
        added.removeAll(was);
        Set<UUID> gone = new HashSet<>(was);
        gone.removeAll(is);
        tell(NoticeKind.RECORD_SCHEDULED, added, planId, saved);
        tell(NoticeKind.RECORD_TAKEN_OFF, gone, planId, saved);
    }

    /** The audit of a row, when it has told its people. */
    private java.util.Optional<DataRecord> plan(DataRecord row) {
        return records.find(PlanNames.PLAN, row.fields().get(PlanNames.PLAN_ID))
                .filter(plan -> live(plan.fields().get(PlanNames.STATUS)));
    }

    /** Everyone the audit names without the row. */
    private Set<UUID> others(DataRecord plan, UUID rowId) {
        Set<UUID> people = named(plan);
        rows(plan.id()).stream().filter(row -> !row.id().equals(rowId)).forEach(row -> people.addAll(of(row)));
        return people;
    }

    private List<DataRecord> rows(UUID planId) {
        return records.of(PlanNames.ROW, PlanNames.PLAN_ID, planId);
    }

    /** A new or changed day or time of a row that has one. */
    private static boolean moved(DataRecord before, DataRecord after) {
        return Stream.of(PlanNames.PROCESS_DATE, PlanNames.PROCESS_TIME).anyMatch(field -> !Objects.equals(
                before == null ? null : before.fields().get(field), after.fields().get(field)));
    }

    private static Set<UUID> named(DataRecord plan) {
        Set<UUID> people = new HashSet<>();
        Stream.of(PlanNames.AUDITORS, PlanNames.AUDITEES, PlanNames.OBSERVERS).flatMap(List::stream)
                .forEach(field -> PlanRecords.id(plan.fields().get(field)).ifPresent(people::add));
        return people;
    }

    private static Set<UUID> of(DataRecord row) {
        Set<UUID> people = new HashSet<>();
        PlanRecords.id(row.fields().get(PlanNames.AUDITOR)).ifPresent(people::add);
        PlanRecords.id(row.fields().get(PlanNames.AUDITEE)).ifPresent(people::add);
        return people;
    }

    private static Set<UUID> with(Set<UUID> some, Set<UUID> more) {
        Set<UUID> all = new HashSet<>(some);
        all.addAll(more);
        return all;
    }

    /** The version of the saved record makes the key, so a repeat of the same save tells nobody twice. */
    private void tell(NoticeKind kind, Set<UUID> people, UUID planId, DataRecord saved) {
        UUID saver = contexts.require().userId();
        people.stream().filter(person -> !person.equals(saver)).forEach(person -> notices.notify(new NoticeRequest(
                kind, person, PlanNames.PLAN, planId, java.util.Map.of(),
                "schedule:" + kind.name() + ":" + saved.id() + ":" + saved.version())));
    }
}
