package app.platform.auditplan.internal;

import app.platform.data.DataRecord;
import app.platform.data.RecordQuery;
import app.platform.data.RecordWords;
import app.platform.data.Records;
import app.platform.data.QueryFilter;
import app.platform.sharedkernel.mail.MailDetails;
import app.platform.sharedkernel.solution.ApplicationSettings;
import app.platformapi.ApiException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The lines of a mail about a scheduled audit (AP2, ADR-0334), when the organization switched them on: made as the
 * recipient when the mail is sent, and never a cell of a form.
 */
@Component
class PlanMailDetails implements MailDetails {

    private static final int PAGE = 200;

    private final ApplicationSettings settings;
    private final RecordWords words;
    private final Records records;

    PlanMailDetails(ApplicationSettings settings, RecordWords words, Records records) {
        this.settings = settings;
        this.words = words;
        this.records = records;
    }

    @Override
    public boolean serves(String object) {
        return PlanNames.PLAN.equals(object);
    }

    @Override
    public List<String> lines(String object, UUID planId, UUID userId) {
        if (settings.value(PlanNames.APPLICATION, "emailDetails").orElse(0) != 1) {
            return List.of();
        }
        Map<String, String> plan = words.read(PlanNames.PLAN, planId, userId, List.of(PlanNames.NUMBER,
                PlanNames.PLANT, PlanNames.STANDARD, PlanNames.START, "openingDate", "openingTime", "openingVenue"));
        if (plan.isEmpty()) {
            return List.of();
        }
        List<String> lines = new ArrayList<>();
        line(lines, "IA No.", plan.get(PlanNames.NUMBER));
        line(lines, "Plant", plan.get(PlanNames.PLANT));
        line(lines, "Standard", plan.get(PlanNames.STANDARD));
        line(lines, "Start date", plan.get(PlanNames.START));
        line(lines, "Opening meeting", joined(", ", plan.get("openingDate"), plan.get("openingTime"),
                plan.get("openingVenue")));
        List<String> own = ownProcesses(planId, userId);
        if (!own.isEmpty()) {
            lines.add("Your processes:");
            lines.addAll(own);
        }
        return lines;
    }

    /**
     * The check sheets of the audit (AP3): a process is opened for its auditor and auditee on that line of the tab, an
     * audit for an auditor of one of its processes on the tab, which takes them to their own. Anybody else keeps the
     * record.
     */
    @Override
    public Optional<String> page(String object, UUID recordId, UUID userId) {
        String me = userId.toString();
        if (PlanNames.ROW.equals(object)) {
            return words.as(userId, PlanNames.ROW, () -> readable(recordId)).flatMap(found -> found)
                    .filter(row -> me.equals(row.fields().get(PlanNames.AUDITOR))
                            || me.equals(row.fields().get(PlanNames.AUDITEE)))
                    .flatMap(row -> PlanRecords.id(row.fields().get(PlanNames.PLAN_ID))
                            .map(plan -> checkSheets(plan) + "&row=" + row.id()));
        }
        if (PlanNames.PLAN.equals(object) && !ownRows(recordId, userId, false).isEmpty()) {
            return Optional.of(checkSheets(recordId));
        }
        return Optional.empty();
    }

    private static String checkSheets(UUID planId) {
        return "/records/" + PlanNames.PLAN + "/" + planId + "?tab=" + PlanNames.CHECK_TAB;
    }

    private Optional<DataRecord> readable(UUID rowId) {
        try {
            return Optional.of(records.get(PlanNames.ROW, rowId));
        } catch (ApiException unreadable) {
            return Optional.empty();
        }
    }

    /** The processes of the audit the person audits, and with {@code asAuditee} those they are audited in. */
    private List<UUID> ownRows(UUID planId, UUID userId, boolean asAuditee) {
        String me = userId.toString();
        return words.as(userId, PlanNames.ROW, () -> records.query(PlanNames.ROW, new RecordQuery(
                        QueryFilter.on(PlanNames.PLAN_ID, QueryFilter.Op.EQ, planId.toString()), List.of(), null,
                        List.of(), PAGE, null))
                .records().stream().map(found -> found.record())
                .filter(row -> me.equals(row.fields().get(PlanNames.AUDITOR))
                        || asAuditee && me.equals(row.fields().get(PlanNames.AUDITEE)))
                .map(row -> row.id()).toList()).orElse(List.of());
    }

    private List<String> ownProcesses(UUID planId, UUID userId) {
        List<UUID> mine = ownRows(planId, userId, true);
        List<String> lines = new ArrayList<>();
        for (UUID row : mine) {
            Map<String, String> values = words.read(PlanNames.ROW, row, userId,
                    List.of(PlanNames.PROCESS, PlanNames.PROCESS_DATE, PlanNames.PROCESS_TIME));
            String when = joined(" at ", values.get(PlanNames.PROCESS_DATE), values.get(PlanNames.PROCESS_TIME));
            lines.add("- " + joined(": ", values.get(PlanNames.PROCESS), when));
        }
        return lines;
    }

    private static void line(List<String> lines, String label, String value) {
        if (value != null && !value.isBlank()) {
            lines.add(label + ": " + value);
        }
    }

    private static String joined(String between, String... parts) {
        return String.join(between, java.util.Arrays.stream(parts).filter(part -> part != null && !part.isBlank())
                .toList());
    }
}
