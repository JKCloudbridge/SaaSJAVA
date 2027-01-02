package app.platform.auditplan.internal;

import app.platform.data.DataRecord;
import app.platform.data.RecordButtons;
import app.platform.data.Records;
import app.platform.security.Ability;
import app.platform.security.Decisions;
import app.platform.security.ObjectAction;
import app.platform.security.Permissions;
import app.platform.security.RecordRef;
import app.platform.sharedkernel.directory.ReferenceDirectory;
import app.platform.sharedkernel.directory.ReferenceLabels;
import app.platform.sharedkernel.solution.RecordForms;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import app.platformapi.RecordButtonView;
import app.platformapi.RecordStartView;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Schedule and Cancel of an audit (AP2, ADR-0334). The plan creator presses them; what they change is written by the
 * platform through the record store, and who is told follows from those writes ({@link PlanNotices}). Start audit
 * (AP3) is the lead auditor's, for a scheduled audit with no check sheet to start, which would otherwise never become
 * In progress. Report (AP5) is the lead auditor's too: the auditees are told the summary is ready. Close audit (AP6,
 * ADR-0338) is the lead auditor's and the plan creator's, and Reopen is for somebody who may override an approval's
 * lock.
 */
@Component
class PlanButtons implements RecordButtons {

    private static final String SCHEDULE = "schedule";
    private static final String CANCEL = "cancel";
    private static final String START = "start";
    private static final String REPORT = "report";
    private static final String CLOSE = "close";
    private static final String REOPEN = "reopen";
    private static final int REASON_MAX = 255;
    private static final Set<String> CANCELLABLE = Set.of("Draft", PlanNames.SCHEDULED, "InProgress");

    private static final RecordButtonView SCHEDULE_BUTTON = new RecordButtonView(SCHEDULE, "Schedule",
            "Everyone named on the audit and its processes is told, by email too. Schedule it?", null);
    private static final RecordButtonView START_BUTTON = new RecordButtonView(START, "Start audit",
            "No process has a check sheet. The audit becomes In progress.", null);
    private static final RecordButtonView CANCEL_BUTTON = new RecordButtonView(CANCEL, "Cancel audit",
            "The audit and its processes are cancelled and its forms close. This cannot be undone.",
            "Reason for cancelling");
    private static final RecordButtonView REOPEN_BUTTON = new RecordButtonView(REOPEN, "Reopen audit",
            "The audit goes back to Follow-up. Forms that were sent stay sent.", "Reason for reopening");

    private final Records records;
    private final PlanRecords plans;
    private final PlanNotices notices;
    private final Decisions decisions;
    private final TenantContexts contexts;
    private final List<ReferenceDirectory> directories;
    private final List<ReferenceLabels> labels;
    private final ObjectProvider<RecordForms> forms;
    private final Permissions permissions;
    private final PlanPeople people;

    PlanButtons(Records records, PlanRecords plans, PlanNotices notices, Decisions decisions, TenantContexts contexts,
            List<ReferenceDirectory> directories, List<ReferenceLabels> labels, ObjectProvider<RecordForms> forms,
            Permissions permissions, PlanPeople people) {
        this.people = people;
        this.forms = forms;
        this.permissions = permissions;
        this.records = records;
        this.plans = plans;
        this.notices = notices;
        this.decisions = decisions;
        this.contexts = contexts;
        this.directories = directories;
        this.labels = labels;
    }

    @Override
    public String object() {
        return PlanNames.PLAN;
    }

    // Transactional: it reads the records around this one, and the press asks it outside a transaction otherwise.
    @Override
    @Transactional(readOnly = true)
    public List<RecordButtonView> offered(DataRecord plan) {
        Object status = plan.fields().get(PlanNames.STATUS);
        if (!(status instanceof String now)) {
            return List.of();
        }
        List<RecordButtonView> buttons = new ArrayList<>();
        if (PlanNames.SCHEDULED.equals(now) && isLead(plan) && noCheckSheet(plan.id())) {
            buttons.add(START_BUTTON);
        }
        if (PlanNames.IN_PROGRESS.equals(now) && isLead(plan)) {
            buttons.add(reportButton(plan.id()));
        }
        boolean reported = PlanNames.REPORTED.equals(now) || PlanNames.FOLLOW_UP.equals(now);
        if (reported && (isLead(plan) || mayDecide(plan))) {
            buttons.add(closeButton(plan));
        }
        if (PlanNames.CLOSED.equals(now) && mayOverride()) {
            buttons.add(REOPEN_BUTTON);
        }
        if (!mayDecide(plan)) {
            return buttons;
        }
        if ("Draft".equals(now)) {
            buttons.add(SCHEDULE_BUTTON);
        }
        if (CANCELLABLE.contains(now)) {
            buttons.add(CANCEL_BUTTON);
        }
        return buttons;
    }

    /** "New NCR", on the audit and on the line of a process, for an auditor while the audit takes NCRs (AP5). */
    @Override
    public List<RecordStartView> starts(DataRecord plan, DataRecord row) {
        boolean auditor = contexts.current().filter(context -> context.membershipId() != null
                        && context.userId() != null)
                .map(context -> PlanNames.TAKES_NCRS.contains(String.valueOf(plan.fields().get(PlanNames.STATUS)))
                        && decisions.can(context.membershipId(), PlanNames.NCR, ObjectAction.CREATE).allowed()
                        && plans.auditorOf(plan, context.userId().toString()))
                .orElse(false);
        if (!auditor) {
            return List.of();
        }
        Map<String, String> values = new LinkedHashMap<>();
        values.put(PlanNames.PLAN_ID, plan.id().toString());
        if (row != null) {
            values.put(PlanNames.ROW_ID, row.id().toString());
        }
        return List.of(new RecordStartView(PlanNames.NCR, PlanNames.PLAN_ID, "New NCR", values));
    }

    @Override
    @Transactional
    public List<String> press(String key, UUID planId, String reason) {
        records.get(PlanNames.PLAN, planId);
        // Held, then judged again: two presses at the same moment schedule once.
        DataRecord plan = plans.hold(planId)
                .filter(found -> offered(found).stream().anyMatch(button -> button.key().equals(key)))
                .orElseThrow(() -> new ApiException(ErrorCode.CONFLICT, "The audit has changed. Reload it."));
        List<DataRecord> rows = plans.of(PlanNames.ROW, PlanNames.PLAN_ID, planId).stream()
                .sorted(Comparator.comparingLong((DataRecord row) -> ProcessList.order(
                        row.fields().get(PlanNames.ORDER))).thenComparing(DataRecord::createdAt))
                .toList();
        if (SCHEDULE.equals(key)) {
            return schedule(plan, rows);
        }
        if (START.equals(key)) {
            plans.set(plan, Map.of(PlanNames.STATUS, PlanNames.IN_PROGRESS));
            return List.of();
        }
        if (REPORT.equals(key)) {
            report(plan, rows);
            return List.of();
        }
        if (CLOSE.equals(key)) {
            close(plan);
            return List.of();
        }
        if (REOPEN.equals(key)) {
            plans.set(plan, Map.of(PlanNames.STATUS, PlanNames.FOLLOW_UP, PlanNames.REOPEN_REASON, reason(reason)));
            return List.of();
        }
        cancel(plan, rows, reason);
        return List.of();
    }

    /** The audit is reported, or in follow-up when NCRs went out before the report, and the auditees are told. */
    private void report(DataRecord plan, List<DataRecord> rows) {
        if (plan.fields().get(PlanNames.SUMMARY_FILL) == null) {
            throw new ApiException(ErrorCode.CONFLICT, "Start the form on the tab Summary report first.");
        }
        boolean sent = plans.of(PlanNames.NCR, PlanNames.PLAN_ID, plan.id()).stream()
                .anyMatch(ncr -> !PlanNames.DRAFT.equals(ncr.fields().get(PlanNames.STATUS)));
        plans.set(plan, Map.of(PlanNames.STATUS, sent ? PlanNames.FOLLOW_UP : PlanNames.REPORTED));
        notices.reported(plan, rows);
    }

    private RecordButtonView reportButton(UUID planId) {
        String open = checkSheetsNotDone(planId);
        return new RecordButtonView(REPORT, "Report", "Every auditee is told that the summary report is ready."
                + (open.isEmpty() ? "" : " Check sheets not done: " + open + "."), null);
    }

    /** What is not as it should be is said when Close is pressed, and refuses nothing. */
    private RecordButtonView closeButton(DataRecord plan) {
        String open = checkSheetsNotDone(plan.id());
        String count = forms.stream().findFirst()
                .flatMap(one -> one.warning(PlanNames.PLAN, plan.id(), PlanNames.SUMMARY_TAB)).orElse(null);
        return new RecordButtonView(CLOSE, "Close audit", "The plan and the summary report are sent as they are, and "
                + "nothing of the audit can be changed afterwards. Only the monthly checks go on."
                + (open.isEmpty() ? "" : " Warning: check sheets not done: " + open + ".")
                + (count == null ? "" : " Warning: " + count), null);
    }

    private String checkSheetsNotDone(UUID planId) {
        return plans.of(PlanNames.ROW, PlanNames.PLAN_ID, planId).stream()
                .filter(row -> row.fields().get(PlanNames.CHECK_FORM) != null
                        && !PlanNames.DONE.equals(row.fields().get(PlanNames.STATUS))
                        && !PlanNames.CANCELLED.equals(row.fields().get(PlanNames.STATUS)))
                .map(row -> String.valueOf(row.fields().get(PlanNames.PROCESS))).collect(Collectors.joining(", "));
    }

    /**
     * Sends the plan and the summary and closes the audit, in one transaction: everything that stands in the way is
     * said at once, and then nothing of it happens.
     */
    private void close(DataRecord plan) {
        List<DataRecord> ncrs = plans.of(PlanNames.NCR, PlanNames.PLAN_ID, plan.id());
        List<String> problems = new ArrayList<>(notClosed(ncrs, people::name));
        Map<String, List<String>> places = new LinkedHashMap<>();
        if (plan.fields().get(PlanNames.SUMMARY_FILL) == null) {
            problems.add("Start the form on the tab Summary report first.");
        }
        forms.getObject().send(PlanNames.PLAN, plan.id(), List.of(PlanNames.PLAN_TAB, PlanNames.SUMMARY_TAB),
                contexts.require().userId()).forEach(unsent -> {
                    problems.add(unsent.label() + ": " + unsent.words());
                    if (unsent.place() != null) {
                        places.put("form." + unsent.tab() + "." + unsent.place(), List.of(unsent.words()));
                    }
                });
        if (!problems.isEmpty()) {
            throw new ApiException(ErrorCode.CONFLICT,
                    "The audit cannot be closed yet. " + String.join(" ", problems), places);
        }
        plans.set(plan, Map.of(PlanNames.STATUS, PlanNames.CLOSED));
        notices.closed(plan);
    }

    /**
     * What the NCRs still lack: the open ones by number, and the drafts by how many each auditor has, which is said
     * even to somebody who cannot open a draft.
     */
    static List<String> notClosed(List<DataRecord> ncrs, Function<Object, String> names) {
        List<String> problems = new ArrayList<>();
        String open = ncrs.stream()
                .filter(ncr -> !Set.of(PlanNames.DRAFT, PlanNames.CLOSED)
                        .contains(String.valueOf(ncr.fields().get(PlanNames.STATUS))))
                .map(ncr -> String.valueOf(ncr.fields().get(PlanNames.NCR_NUMBER))).sorted()
                .collect(Collectors.joining(", "));
        if (!open.isEmpty()) {
            problems.add("These NCRs are not closed: " + open + ".");
        }
        Map<String, Long> drafts = ncrs.stream()
                .filter(ncr -> PlanNames.DRAFT.equals(ncr.fields().get(PlanNames.STATUS)))
                .collect(Collectors.groupingBy(ncr -> names.apply(ncr.fields().get(PlanNames.AUDITOR)), TreeMap::new,
                        Collectors.counting()));
        if (!drafts.isEmpty()) {
            problems.add("Draft NCRs must be sent or deleted by their auditor: " + drafts.entrySet().stream()
                    .map(one -> one.getValue() + " of " + one.getKey()).collect(Collectors.joining(", ")) + ".");
        }
        return problems;
    }

    private boolean mayOverride() {
        return contexts.current().filter(context -> context.membershipId() != null)
                .map(context -> permissions.has(context.membershipId(), Ability.APPROVALS_OVERRIDE_LOCK))
                .orElse(false);
    }

    private static String reason(String typed) {
        if (typed == null || typed.isBlank() || typed.strip().length() > REASON_MAX) {
            throw ApiException.validation("reason", "Give a reason of at most " + REASON_MAX + " characters.");
        }
        return typed.strip();
    }

    private List<String> schedule(DataRecord plan, List<DataRecord> rows) {
        List<String> missing = missing(plan, rows);
        if (!missing.isEmpty()) {
            throw new ApiException(ErrorCode.CONFLICT,
                    "The audit cannot be scheduled yet. " + String.join(" ", missing));
        }
        // The rows first: the people are told by the write of the audit, which then finds them scheduled.
        rows.forEach(row -> plans.set(row, Map.of(PlanNames.STATUS, PlanNames.SCHEDULED)));
        plans.set(plan, Map.of(PlanNames.STATUS, PlanNames.SCHEDULED));
        return notes(plan, rows);
    }

    private void cancel(DataRecord plan, List<DataRecord> rows, String reason) {
        String why = reason(reason);
        rows.forEach(row -> plans.set(row, Map.of(PlanNames.STATUS, PlanNames.CANCELLED)));
        plans.set(plan, Map.of(PlanNames.STATUS, PlanNames.CANCELLED, PlanNames.CANCEL_REASON, why));
    }

    /** Everything that is still missing, so that one press says it all. */
    static List<String> missing(DataRecord plan, List<DataRecord> rows) {
        List<String> missing = new ArrayList<>();
        need(missing, plan, PlanNames.START, "Give the start date.");
        need(missing, plan, PlanNames.PLANT, "Choose the plant.");
        need(missing, plan, PlanNames.FIRST_AUDITOR, "Name Auditor 1.");
        need(missing, plan, PlanNames.FIRST_AUDITEE, "Name Auditee 1.");
        need(missing, plan, PlanNames.PLAN_FILL, "Start the form on the tab Audit plan.");
        if (rows.isEmpty()) {
            missing.add("Add at least one process.");
        }
        for (DataRecord row : rows) {
            List<String> gaps = new ArrayList<>();
            need(gaps, row, PlanNames.PROCESS_DATE, "date");
            need(gaps, row, PlanNames.AUDITOR, "auditor");
            need(gaps, row, PlanNames.AUDITEE, "auditee");
            String process = String.valueOf(row.fields().get(PlanNames.PROCESS));
            if (!gaps.isEmpty()) {
                missing.add(process + " needs: " + String.join(", ", gaps) + ".");
            } else if (!PlanRules.within(plan.fields(), String.valueOf(row.fields().get(PlanNames.PROCESS_DATE)))) {
                missing.add("The date of " + process + " lies outside the dates of the audit.");
            }
        }
        return missing;
    }

    private static void need(List<String> missing, DataRecord record, String field, String words) {
        if (record.fields().get(field) == null) {
            missing.add(words);
        }
    }

    private List<String> notes(DataRecord plan, List<DataRecord> rows) {
        List<String> notes = new ArrayList<>();
        String unchecked = rows.stream().filter(row -> row.fields().get(PlanNames.CHECK_FORM) == null)
                .map(row -> String.valueOf(row.fields().get(PlanNames.PROCESS))).collect(Collectors.joining(", "));
        if (!unchecked.isEmpty()) {
            notes.add("No check sheet is chosen yet for: " + unchecked + ".");
        }
        ReferenceDirectory members = directories.stream().filter(one -> "User".equals(one.object())).findFirst()
                .orElse(null);
        Set<UUID> inactive = members == null ? Set.of() : notices.everyone(plan).stream()
                .filter(person -> !members.exists(person)).collect(Collectors.toSet());
        if (!inactive.isEmpty()) {
            Map<UUID, String> names = labels.stream().filter(one -> "User".equals(one.object())).findFirst()
                    .map(one -> one.labels(inactive)).orElse(Map.of());
            inactive.forEach(person -> notes.add(names.getOrDefault(person, "Somebody")
                    + " gets no email: the account is not active."));
        }
        return notes;
    }

    private boolean isLead(DataRecord plan) {
        return contexts.current().filter(context -> context.userId() != null)
                .map(context -> context.userId().toString().equals(plan.fields().get(PlanNames.FIRST_AUDITOR)))
                .orElse(false);
    }

    private boolean noCheckSheet(UUID planId) {
        return plans.of(PlanNames.ROW, PlanNames.PLAN_ID, planId).stream()
                .allMatch(row -> row.fields().get(PlanNames.CHECK_FORM) == null);
    }

    /** The plan creator, who may change the audit. */
    private boolean mayDecide(DataRecord plan) {
        return contexts.current().filter(context -> context.membershipId() != null)
                .map(context -> plan.ownerId().equals(context.userId()) && decisions.can(context.membershipId(),
                        PlanNames.PLAN, ObjectAction.UPDATE, new RecordRef(plan.id())).allowed())
                .orElse(false);
    }
}
