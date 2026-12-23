package app.platform.inspection.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A cursor carries any text of the organization without confusing its own fields (R1, ADR-0308). */
class ReportCursorTest {

    @Test
    void anyValueSurvivesTheRoundTripIncludingTheOnesThatLookLikeTheFormat() {
        List<String> values = Arrays.asList("plant-01", null, "", "12:abc;~;", "\u00e9\u4e2d\n\"';", "5:x;", null);
        ReportCursor cursor = new ReportCursor("0123456789abcdef", 120, values);

        ReportCursor back = ReportCursor.decode(cursor.encode()).orElseThrow();

        assertThat(back.signature()).isEqualTo("0123456789abcdef");
        assertThat(back.returned()).isEqualTo(120);
        assertThat(back.values()).containsExactlyElementsOf(values);
    }

    @Test
    void textThatIsNotACursorIsRefusedWithoutAnError() {
        for (String garbage : Arrays.asList(null, "", "!!!", "abc", Base64.getUrlEncoder().withoutPadding()
                .encodeToString("3:abc;".getBytes()), Base64.getUrlEncoder().withoutPadding()
                .encodeToString("99:abc;1:1;".getBytes()), Base64.getUrlEncoder().withoutPadding()
                .encodeToString("3:abc;x:1;".getBytes()), "A".repeat(9_000))) {
            assertThat(ReportCursor.decode(garbage)).as(String.valueOf(garbage)).isEmpty();
        }
    }

    @Test
    void itPrintsNothingOfWhatItHolds() {
        assertThat(new ReportCursor("sig", 1, List.of("plant-01")).toString()).doesNotContain("plant-01");
    }
}
