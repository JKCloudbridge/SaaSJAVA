package app.platform.auditplan.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.data.DataRecord;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What Schedule finds missing, all of it in one answer. */
class PlanButtonsTest {

    private static DataRecord record(String object, Map<String, Object> fields) {
        Instant now = Instant.parse("2027-01-01T00:00:00Z");
        UUID id = UUID.randomUUID();
        return new DataRecord(id, object, null, id, fields, 1, now, id, now, id, null, null);
    }

    @Test
    void anEmptyAuditIsMissingEverything() {
        assertThat(PlanButtons.missing(record("Audit", Map.of()), List.of())).hasSize(6)
                .contains("Give the start date.", "Start the form on the tab Audit plan.", "Add at least one process.");
    }

    @Test
    void aRowNamesWhatItLacksAndADateOutsideTheAuditRefuses() {
        DataRecord audit = record("Audit", Map.of("startDate", "2027-02-01", "endDate", "2027-02-03", "plant", "P1",
                "auditor1Id", "a", "auditee1Id", "b", "planFillId", "f"));
        DataRecord gaps = record("AuditProcess", Map.of("process", "Purchase", "auditorId", "a"));
        DataRecord late = record("AuditProcess", Map.of("process", "Stores", "auditorId", "a", "auditeeId", "b",
                "processDate", "2027-03-01"));

        assertThat(PlanButtons.missing(audit, List.of(gaps, late))).containsExactly(
                "Purchase needs: date, auditee.", "The date of Stores lies outside the dates of the audit.");
    }
}
