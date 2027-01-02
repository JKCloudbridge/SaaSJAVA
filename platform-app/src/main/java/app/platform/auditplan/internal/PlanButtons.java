package app.platform.auditplan.internal;

import app.platform.data.DataRecord;
import app.platform.data.RecordButtons;
import app.platform.data.Records;
import app.platform.security.Decisions;
import app.platform.security.ObjectAction;
import app.platform.security.RecordRef;
import app.platform.sharedkernel.directory.ReferenceDirectory;
import app.platform.sharedkernel.directory.ReferenceLabels;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import app.platformapi.RecordButtonView;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Schedule and Cancel of an audit (AP2, ADR-0334). The plan creator presses them; what they change is written by the
 * platform through the record store, and who is told follows from those writes ({@link PlanNotices}). Start audit
 * (AP3) is the lead auditor's, for a scheduled audit with no check sheet to start, which would otherwise never become
 * In progress.
 */
@Component
class PlanButtons implements RecordButtons {

    private static final String SCHEDULE = "schedule";
    private static final String CANCEL = "cancel";
    private static final String START = "start";
    private static final int REASON_MAX = 255;
    private static final Set<String> CANCELLABLE = Set.of("Draft", PlanNames.SCHEDULED, "InProgress");

    private static final RecordButtonView SCHEDULE_BUTTON = new RecordButtonView(SCHEDULE, "Schedule",
            "Everyone named on the audit and its processes is told, by email too. Schedule it?", null);
    private static final RecordButtonView START_BUTTON = new RecordButtonView(START, "Start audit",
            "No process has a check sheet. The audit becomes In progress.", null);
    private static final RecordButtonView CANCEL_BUTTON = new RecordButtonView(CANCEL, "Cancel audit",
            "The audit and its processes are cancelled and its forms close. This cannot be undone.",
            "Reason for cancelling");

    private final Records records;
    private final PlanRecords plans;
    private final PlanNotices notices;
    private final Decisions decisions;
    private final TenantContexts contexts;
    private final List<ReferenceDirectory> directories;
    private final List<ReferenceLabels> labels;

    PlanButtons(Records records, PlanRecords plans, PlanNotices notices, Decisions decisions, TenantContexts contexts,
            List<ReferenceDirectory> directories, List<ReferenceLabels> labels) {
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

    @Override
    public List<RecordButtonView> offered(DataRecord plan) {
        Object status = plan.fields().get(PlanNames.STATUS);
        if (!(status instanceof String now)) {
            return List.of();
        }
        List<RecordButtonView> buttons = new ArrayList<>();
        if (PlanNames.SCHEDULED.equals(now) && isLead(plan) && noCheckSheet(plan.id())) {
            buttons.add(START_BUTTON);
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
        cancel(plan, rows, reason);
        return List.of();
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
        if (reason == null || reason.isBlank() || reason.strip().length() > REASON_MAX) {
            throw ApiException.validation("reason", "Give a reason of at most " + REASON_MAX + " characters.");
        }
        rows.forEach(row -> plans.set(row, Map.of(PlanNames.STATUS, PlanNames.CANCELLED)));
        plans.set(plan, Map.of(PlanNames.STATUS, PlanNames.CANCELLED, PlanNames.CANCEL_REASON, reason.strip()));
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
