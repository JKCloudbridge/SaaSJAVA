package app.platform.auditplan.internal;

import app.platform.data.DataRecord;
import app.platform.data.RecordButtons;
import app.platform.data.Records;
import app.platform.sharedkernel.approval.ApprovalDecisions;
import app.platform.sharedkernel.approval.ApprovalStartRefusal;
import app.platform.sharedkernel.approval.ApprovalStarter;
import app.platform.sharedkernel.directory.ReferenceLabels;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import app.platformapi.RecordButtonView;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The buttons of an NCR (AP5, ADR-0337). The auditor sends a draft and may move the target date until it is closed; the
 * auditee submits their answer to the auditor ({@link NcrApprovalHooks} judges it); the lead auditor or the plan
 * creator may name another auditee or auditor on an open one. What changes after sending is
 * written on the record, with the reason, and the person it concerns is told. Each button is offered by the same rule
 * it is refused by; nothing is offered while an approval waits.
 */
@Component
class NcrButtons implements RecordButtons {

    private static final String SEND = "send";
    private static final String MOVE_DATE = "move-date";
    private static final String NAME_AUDITEE = "name-auditee";
    private static final String NAME_AUDITOR = "name-auditor";
    private static final String SUBMIT = "submit";
    private static final String STALE = "The NCR has changed. Reload it.";
    private static final int REASON_MAX = 255;
    private static final int HISTORY_MAX = 4000;
    private static final Set<String> OPEN = Set.of(PlanNames.SENT, PlanNames.SENT_BACK, PlanNames.ANSWERED);

    private static final RecordButtonView SEND_BUTTON = new RecordButtonView(SEND, "Send",
            "The auditee is told. After this the finding cannot be changed. Send it?", null);
    private static final RecordButtonView SUBMIT_BUTTON = new RecordButtonView(SUBMIT, "Submit to the auditor",
            "The answer goes to the auditor and the NCR is locked until they decide. Submit it?", null);
    private static final RecordButtonView DATE_BUTTON = new RecordButtonView(MOVE_DATE, "Move target date",
            "The auditee is told.", "Reason", PlanNames.TARGET_DATE);
    private static final RecordButtonView AUDITEE_BUTTON = new RecordButtonView(NAME_AUDITEE, "Change auditee",
            "The new auditee is told and answers from now on.", "Reason", PlanNames.AUDITEE);
    private static final RecordButtonView AUDITOR_BUTTON = new RecordButtonView(NAME_AUDITOR, "Change auditor",
            "The new auditor is told and verifies from now on.", "Reason", PlanNames.AUDITOR);

    private final Records records;
    private final PlanRecords plans;
    private final PlanNotices notices;
    private final TenantContexts contexts;
    private final ObjectProvider<ApprovalDecisions> approvals;
    private final ObjectProvider<ApprovalStarter> starter;
    private final List<ReferenceLabels> labels;
    private final Clock clock;
    private final ZoneId zone;

    NcrButtons(Records records, PlanRecords plans, PlanNotices notices, TenantContexts contexts,
            ObjectProvider<ApprovalDecisions> approvals, ObjectProvider<ApprovalStarter> starter,
            List<ReferenceLabels> labels, Clock clock,
            @Value("${platform.data.time-zone:UTC}") ZoneId zone) {
        this.records = records;
        this.plans = plans;
        this.notices = notices;
        this.contexts = contexts;
        this.approvals = approvals;
        this.starter = starter;
        this.labels = labels;
        this.clock = clock;
        this.zone = zone;
    }

    @Override
    public String object() {
        return PlanNames.NCR;
    }

    // Transactional: it reads the records around this one, and the press asks it outside a transaction otherwise.
    @Override
    @Transactional(readOnly = true)
    public List<RecordButtonView> offered(DataRecord ncr) {
        String me = asking();
        String status = String.valueOf(ncr.fields().get(PlanNames.STATUS));
        if (me == null) {
            return List.of();
        }
        boolean auditor = me.equals(ncr.fields().get(PlanNames.AUDITOR));
        if (PlanNames.DRAFT.equals(status)) {
            return auditor ? List.of(SEND_BUTTON) : List.of();
        }
        if (!OPEN.contains(status) || waiting(ncr)) {
            return List.of();
        }
        List<RecordButtonView> buttons = new ArrayList<>();
        if (!PlanNames.ANSWERED.equals(status) && me.equals(ncr.fields().get(PlanNames.AUDITEE))) {
            buttons.add(SUBMIT_BUTTON);
        }
        if (auditor) {
            buttons.add(DATE_BUTTON);
        }
        if (decides(ncr, me)) {
            buttons.add(AUDITEE_BUTTON);
            buttons.add(AUDITOR_BUTTON);
        }
        return buttons;
    }

    @Override
    @Transactional
    public List<String> press(String key, UUID ncrId, String reason) {
        return press(key, ncrId, reason, null);
    }

    @Override
    @Transactional
    public List<String> press(String key, UUID ncrId, String reason, String value) {
        records.get(PlanNames.NCR, ncrId);
        // Held, then judged again: two presses at the same moment act once.
        DataRecord ncr = plans.holdNcr(ncrId)
                .filter(found -> offered(found).stream().anyMatch(button -> button.key().equals(key)))
                .orElseThrow(() -> new ApiException(ErrorCode.CONFLICT, STALE));
        switch (key) {
            case SEND -> send(ncr);
            case SUBMIT -> submit(ncr);
            case MOVE_DATE -> moveDate(ncr, reason(reason), value);
            case NAME_AUDITEE -> name(ncr, PlanNames.AUDITEE, reason(reason), value);
            case NAME_AUDITOR -> name(ncr, PlanNames.AUDITOR, reason(reason), value);
            default -> throw new ApiException(ErrorCode.CONFLICT, STALE);
        }
        return List.of();
    }

    private void send(DataRecord ncr) {
        List<String> missing = missing(ncr, today());
        if (!missing.isEmpty()) {
            throw new ApiException(ErrorCode.CONFLICT, "The NCR cannot be sent yet. " + String.join(" ", missing));
        }
        plans.set(ncr, Map.of(PlanNames.STATUS, PlanNames.SENT, PlanNames.SENT_ON, today().toString()));
        PlanRecords.id(ncr.fields().get(PlanNames.AUDITEE)).ifPresent(auditee -> notices.given(ncr, auditee));
    }

    /** Starts the review by the auditor. The hook judges who and what, and moves the status. */
    private void submit(DataRecord ncr) {
        try {
            starter.getObject().startForPerson(PlanNames.NCR, ncr.id(), contexts.require().userId());
        } catch (ApprovalStartRefusal refused) {
            throw new ApiException(ErrorCode.CONFLICT, "no_process".equals(refused.reason())
                    ? "No approval process fits this NCR, so it cannot be submitted. Ask your administrator to set "
                            + "one up." : refused.words());
        }
    }

    /** What a draft still needs before it can be sent, all of it in one answer. */
    static List<String> missing(DataRecord ncr, LocalDate today) {
        List<String> missing = new ArrayList<>();
        need(missing, ncr, PlanNames.AUDITEE, "Choose the auditee.");
        need(missing, ncr, PlanNames.STATEMENT, "Write the statement of non-conformity.");
        need(missing, ncr, PlanNames.EVIDENCE, "Write the objective evidence.");
        need(missing, ncr, PlanNames.CLAUSE, "Give the clause.");
        need(missing, ncr, PlanNames.TARGET_DATE, "Give the target date.");
        if (ncr.fields().get(PlanNames.TARGET_DATE) instanceof String day && day.compareTo(today.toString()) < 0) {
            missing.add("The target date cannot be in the past.");
        }
        return missing;
    }

    private static void need(List<String> missing, DataRecord ncr, String field, String words) {
        Object value = ncr.fields().get(field);
        if (value == null || value instanceof String text && text.isBlank()) {
            missing.add(words);
        }
    }

    private void moveDate(DataRecord ncr, String reason, String value) {
        LocalDate date = date(value);
        if (date.isBefore(today())) {
            throw ApiException.validation("value", "The target date cannot be in the past.");
        }
        Object before = ncr.fields().get(PlanNames.TARGET_DATE);
        if (date.toString().equals(before)) {
            throw ApiException.validation("value", "This is the target date already.");
        }
        write(ncr, PlanNames.TARGET_DATE, date.toString(),
                "Target date moved from " + before + " to " + date + ".", reason);
        PlanRecords.id(ncr.fields().get(PlanNames.AUDITEE)).ifPresent(auditee -> notices.moved(ncr, auditee));
    }

    /** Names another auditee or auditor; the one before loses the right to change the NCR, and the record says so. */
    private void name(DataRecord ncr, String field, String reason, String value) {
        UUID person = PlanRecords.id(value).orElseThrow(
                () -> ApiException.validation("value", "Choose a person."));
        String other = PlanNames.AUDITEE.equals(field) ? PlanNames.AUDITOR : PlanNames.AUDITEE;
        if (person.toString().equals(ncr.fields().get(field))) {
            throw ApiException.validation("value", "This person is named already.");
        }
        if (person.toString().equals(ncr.fields().get(other))) {
            throw ApiException.validation("value", NcrRules.OWN_WORK);
        }
        DataRecord plan = plan(ncr);
        boolean auditee = PlanNames.AUDITEE.equals(field);
        if (auditee && !notices.everyone(plan).contains(person)) {
            throw ApiException.validation("value", NcrRules.NOT_NAMED);
        }
        if (!auditee && !plans.auditorOf(plan, person.toString())) {
            throw ApiException.validation("value", NcrRules.NOT_ITS_AUDITOR);
        }
        write(ncr, field, person.toString(), (auditee ? "Auditee" : "Auditor") + " changed from "
                + nameOf(ncr.fields().get(field)) + " to " + nameOf(person.toString()) + ".", reason);
        notices.given(ncr, person);
    }

    /** The new value and one line of the history, in one save. */
    private void write(DataRecord ncr, String field, String value, String what, String reason) {
        String line = today() + " " + nameOf(asking()) + ": " + what + " Reason: " + reason;
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(field, value);
        values.put(PlanNames.CHANGES, history(ncr.fields().get(PlanNames.CHANGES), line));
        plans.set(ncr, values);
    }

    /** The lines so far with the new one; the oldest give way when the field is full. */
    static String history(Object before, String line) {
        String all = before instanceof String text && !text.isEmpty() ? text + "\n" + line : line;
        while (all.length() > HISTORY_MAX && all.indexOf('\n') >= 0) {
            all = all.substring(all.indexOf('\n') + 1);
        }
        return all.length() > HISTORY_MAX ? all.substring(0, HISTORY_MAX) : all;
    }

    private static String reason(String typed) {
        if (typed == null || typed.isBlank() || typed.strip().length() > REASON_MAX) {
            throw ApiException.validation("reason", "Give a reason of at most " + REASON_MAX + " characters.");
        }
        return typed.strip().replaceAll("\\s+", " ");
    }

    private static LocalDate date(String value) {
        try {
            return LocalDate.parse(value == null ? "" : value);
        } catch (DateTimeParseException notADay) {
            throw ApiException.validation("value", "Give a date.");
        }
    }

    private String nameOf(Object person) {
        return PlanRecords.id(person).map(id -> labels.stream().filter(one -> "User".equals(one.object()))
                .findFirst().map(one -> one.labels(Set.of(id)).get(id)).orElse(null)).orElse("nobody");
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(zone));
    }

    private DataRecord plan(DataRecord ncr) {
        return plans.find(PlanNames.PLAN, ncr.fields().get(PlanNames.PLAN_ID))
                .orElseThrow(() -> new ApiException(ErrorCode.CONFLICT, STALE));
    }

    /** The lead auditor or the plan creator. */
    private boolean decides(DataRecord ncr, String me) {
        return plans.find(PlanNames.PLAN, ncr.fields().get(PlanNames.PLAN_ID))
                .map(plan -> me.equals(plan.fields().get(PlanNames.FIRST_AUDITOR))
                        || me.equals(plan.ownerId().toString()))
                .orElse(false);
    }

    private boolean waiting(DataRecord ncr) {
        ApprovalDecisions decided = approvals.getIfAvailable();
        return decided != null && decided.pendingRequest(PlanNames.NCR, ncr.id()).isPresent();
    }

    private String asking() {
        return contexts.current().filter(context -> context.userId() != null)
                .map(context -> context.userId().toString()).orElse(null);
    }
}
