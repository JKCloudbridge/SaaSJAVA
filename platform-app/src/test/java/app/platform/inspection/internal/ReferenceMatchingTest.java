package app.platform.inspection.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.inspection.internal.ReferenceMatching.Plan;
import app.platform.inspection.internal.TemplateContext.Grain;
import app.platform.sharedkernel.solution.OtherSheetReads.Outcome;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The table of which fill-in of another template a reference means (X1, ADR-0322 decision 2): every cell of it, both
 * ways, with no database and no person.
 */
class ReferenceMatchingTest {

    private static final int APRIL = 4;
    private static final int JANUARY = 1;

    private static Plan plan(String target, Integer targetStart, boolean targetPlant, Grain source,
            boolean sourcePlant, String period, int month, int position) {
        return ReferenceMatching.plan(target, targetStart, targetPlant, source, sourcePlant, APRIL, period, month,
                position);
    }

    @Test
    void monthReadsTheSameMonthOfTheSamePlant() {
        Plan plan = plan("2026-05", APRIL, true, Grain.MONTH, true, "DEFAULT", 0, 0);

        assertThat(plan.outcome()).isEqualTo(Outcome.FOUND);
        assertThat(plan.matchPlant()).isTrue();
        assertThat(plan.periods()).containsExactly("2026-05");
    }

    @Test
    void aMonthReadsTheYearThatContainsItByTheYearsOwnStartMonth() {
        assertThat(plan("2026-03", APRIL, true, Grain.YEAR, true, "DEFAULT", 0, 0).periods()).containsExactly("FY2025");
        assertThat(plan("2026-04", APRIL, true, Grain.YEAR, true, "DEFAULT", 0, 0).periods()).containsExactly("FY2026");
    }

    @Test
    void aYearReadsTheSameYear() {
        Plan plan = plan("FY2026", APRIL, true, Grain.YEAR, true, "DEFAULT", 0, 0);

        assertThat(plan.periods()).containsExactly("FY2026");
    }

    @Test
    void aYearReadsTheMonthOfItsColumnOrANamedMonth() {
        // A year that starts in April: month 1 is April 2026 and month 10 is January 2027.
        assertThat(plan("FY2026", APRIL, true, Grain.MONTH, true, "COLUMN", 0, 1).periods())
                .containsExactly("2026-04");
        assertThat(plan("FY2026", APRIL, true, Grain.MONTH, true, "COLUMN", 0, 10).periods())
                .containsExactly("2027-01");
        assertThat(plan("FY2026", APRIL, true, Grain.MONTH, true, "MONTH", 12, 0).periods())
                .containsExactly("2027-03");
        assertThat(plan("FY2026", JANUARY, true, Grain.MONTH, true, "MONTH", 12, 0).periods())
                .containsExactly("2026-12");
    }

    @Test
    void aYearReadsTheTwelveMonthsAsATotal() {
        Plan plan = plan("FY2026", APRIL, true, Grain.MONTH, true, "YEAR", 0, 0);

        assertThat(plan.total()).isTrue();
        assertThat(plan.periods()).hasSize(12).startsWith("2026-04").endsWith("2027-03");
    }

    @Test
    void aYearReadingAMonthWithNoChoiceFindsNothing() {
        assertThat(plan("FY2026", APRIL, true, Grain.MONTH, true, "DEFAULT", 0, 0).outcome()).isEqualTo(Outcome.NONE);
    }

    @Test
    void aMonthChoiceThatIsNotMeaningfulFindsNothing() {
        assertThat(plan("2026-05", APRIL, true, Grain.MONTH, true, "COLUMN", 0, 3).outcome()).isEqualTo(Outcome.NONE);
        assertThat(plan("FY2026", APRIL, true, Grain.YEAR, true, "MONTH", 4, 0).outcome()).isEqualTo(Outcome.NONE);
    }

    @Test
    void aColumnOrMonthOutOfRangeFindsNothing() {
        assertThat(plan("FY2026", APRIL, true, Grain.MONTH, true, "COLUMN", 0, 0).outcome()).isEqualTo(Outcome.NONE);
        assertThat(plan("FY2026", APRIL, true, Grain.MONTH, true, "COLUMN", 0, 13).outcome()).isEqualTo(Outcome.NONE);
        assertThat(plan("FY2026", APRIL, true, Grain.MONTH, true, "MONTH", 13, 0).outcome()).isEqualTo(Outcome.NONE);
    }

    @Test
    void aSourceWithAPlantNeedsAPlantOnTheOneThatReads() {
        assertThat(plan("2026-05", APRIL, false, Grain.MONTH, true, "DEFAULT", 0, 0).outcome()).isEqualTo(Outcome.NONE);
    }

    @Test
    void aSourceWithNoPlantSkipsThePlantWhateverTheReaderHas() {
        assertThat(plan("2026-05", APRIL, true, Grain.MONTH, false, "DEFAULT", 0, 0).matchPlant()).isFalse();
        assertThat(plan("2026-05", APRIL, false, Grain.MONTH, false, "DEFAULT", 0, 0).matchPlant()).isFalse();
    }

    @Test
    void aSourceWithNoPeriodIsTheSingleOneOrTheLatest() {
        Plan monthReader = plan("2026-05", APRIL, true, Grain.NONE, true, "DEFAULT", 0, 0);
        Plan yearReader = plan("FY2026", APRIL, true, Grain.NONE, true, "DEFAULT", 0, 0);
        Plan noPeriodReader = plan(null, null, true, Grain.NONE, true, "DEFAULT", 0, 0);

        assertThat(List.of(monthReader, yearReader, noPeriodReader)).allSatisfy(plan -> {
            assertThat(plan.outcome()).isEqualTo(Outcome.FOUND);
            assertThat(plan.periods()).isEmpty();
            assertThat(plan.latestPeriod()).isFalse();
        });
    }

    @Test
    void aReaderWithNoPeriodReadsTheLatestPeriodOfASourceThatHasOne() {
        assertThat(plan(null, null, true, Grain.MONTH, true, "DEFAULT", 0, 0).latestPeriod()).isTrue();
        assertThat(plan(null, null, true, Grain.YEAR, true, "DEFAULT", 0, 0).latestPeriod()).isTrue();
    }

    @Test
    void aPeriodThatIsNeitherAMonthNorAYearFindsNothing() {
        assertThat(plan("soon", APRIL, true, Grain.MONTH, true, "DEFAULT", 0, 0).outcome()).isEqualTo(Outcome.NONE);
        assertThat(plan("2026-5", APRIL, true, Grain.MONTH, true, "DEFAULT", 0, 0).outcome()).isEqualTo(Outcome.NONE);
    }

    @Test
    void theGrainOfAStoredPeriodIsReadFromItsShape() {
        assertThat(ReferenceMatching.grainOf(null)).isEqualTo(Grain.NONE);
        assertThat(ReferenceMatching.grainOf("2026-05")).isEqualTo(Grain.MONTH);
        assertThat(ReferenceMatching.grainOf("FY2026")).isEqualTo(Grain.YEAR);
        assertThat(ReferenceMatching.grainOf("2026-13")).isNull();
        assertThat(ReferenceMatching.grainOf("FY26")).isNull();
    }

    @Test
    void financialYearsThatStartInDifferentMonthsDoNotLineUp() {
        assertThat(ReferenceMatching.yearsLineUp("FY2026", APRIL, "FY2026", APRIL)).isTrue();
        assertThat(ReferenceMatching.yearsLineUp("FY2026", APRIL, "FY2026", JANUARY)).isFalse();
        assertThat(ReferenceMatching.yearsLineUp("FY2026", APRIL, "FY2026", null)).isFalse();
    }

    @Test
    void aMonthLinesUpWithAYearByTheMonthThatYearWasStartedWith() {
        assertThat(ReferenceMatching.yearsLineUp("2026-05", APRIL, "FY2026", APRIL)).isTrue();
        assertThat(ReferenceMatching.yearsLineUp("2026-02", APRIL, "FY2025", JANUARY)).isFalse();
        assertThat(ReferenceMatching.yearsLineUp("2026-02", APRIL, "FY2025", APRIL)).isTrue();
    }

    @Test
    void aMonthSourceAlwaysLinesUp() {
        assertThat(ReferenceMatching.yearsLineUp("FY2026", APRIL, "2026-05", null)).isTrue();
        assertThat(ReferenceMatching.yearsLineUp(null, null, null, null)).isTrue();
    }

    @Test
    void theTwelveMonthsOfAYearAreInOrderAcrossTheCalendarYear() {
        assertThat(ReferenceMatching.monthsOfYear(2026, 11)).containsExactly("2026-11", "2026-12", "2027-01",
                "2027-02", "2027-03", "2027-04", "2027-05", "2027-06", "2027-07", "2027-08", "2027-09", "2027-10");
    }
}
