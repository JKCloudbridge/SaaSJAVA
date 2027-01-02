package app.platform.auditplan.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.platform.data.DataRecord;
import app.platform.sharedkernel.approval.ApprovalHookRefusal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What Send and Submit of an NCR ask for (ADR-0337), and the history of changes after sending. */
class NcrChecksTest {

    private static final LocalDate TODAY = LocalDate.parse("2027-01-10");

    private static DataRecord ncr(Map<String, Object> fields) {
        Instant now = Instant.parse("2027-01-01T00:00:00Z");
        UUID id = UUID.randomUUID();
        return new DataRecord(id, "NonConformity", null, id, fields, 1, now, id, now, id, null, null);
    }

    @Test
    void sendSaysEverythingThatIsMissingAtOnce() {
        assertThat(NcrButtons.missing(ncr(Map.of()), TODAY)).hasSize(5);
        assertThat(NcrButtons.missing(ncr(Map.of("auditeeId", "a", "statement", "s", "objectiveEvidence", "e",
                "clause", "c", "targetDate", "2027-01-09")), TODAY))
                .containsExactly("The target date cannot be in the past.");
        assertThat(NcrButtons.missing(ncr(Map.of("auditeeId", "a", "statement", "s", "objectiveEvidence", "e",
                "clause", "c", "targetDate", "2027-01-10")), TODAY)).isEmpty();
    }

    @Test
    void submitAsksTheAuditeeTheThreeAnswersWhileSentOrSentBack() {
        Map<String, Object> answered = Map.of("auditeeId", "a", "status", "SentBack", "rootCause", "r",
                "disposition", "d", "correctiveAction", "c");
        NcrApprovalHooks.refuse(ncr(answered), "a");

        assertThatThrownBy(() -> NcrApprovalHooks.refuse(ncr(answered), "b")).isInstanceOf(ApprovalHookRefusal.class);
        assertThatThrownBy(() -> NcrApprovalHooks.refuse(ncr(answered), null))
                .isInstanceOf(ApprovalHookRefusal.class);
        assertThatThrownBy(() -> NcrApprovalHooks.refuse(ncr(Map.of("auditeeId", "a", "status", "Draft",
                "rootCause", "r", "disposition", "d", "correctiveAction", "c")), "a"))
                .isInstanceOf(ApprovalHookRefusal.class);
        assertThatThrownBy(() -> NcrApprovalHooks.refuse(ncr(Map.of("auditeeId", "a", "status", "Sent",
                "rootCause", "r", "disposition", " ", "correctiveAction", "c")), "a"))
                .isInstanceOf(ApprovalHookRefusal.class);
    }

    @Test
    void theHistoryKeepsTheNewestLinesWithinTheField() {
        assertThat(NcrButtons.history(null, "first")).isEqualTo("first");
        assertThat(NcrButtons.history("first", "second")).isEqualTo("first\nsecond");
        String full = NcrButtons.history("x".repeat(3990), "a newer line");
        assertThat(full).isEqualTo("a newer line");
    }
}
