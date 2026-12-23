package app.platform.inspection.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The financial year as the platform writes it (L1, ADR-0306): named by the calendar year it starts in, never mistaken
 * for a month, read as {@code 2026-27} on a screen when it does not start in January, and a fill-in's words for "a
 * fill-in exists already" follow what the context identifies it by. The choice of locations where no plant is published
 * to is the person's own departments, or all of them for a person who may choose any.
 */
class FinancialYearsTest {

    @Test
    void aYearIsWrittenByTheCalendarYearItStartsInAndIsNeverAMonth() {
        assertThat(FinancialYears.key(2026)).isEqualTo("FY2026");
        assertThat(FinancialYears.parse("FY2026")).hasValue(2026);
        assertThat(FinancialYears.parse("2026-05")).isEmpty();
        assertThat(FinancialYears.parse("FY26")).isEmpty();
        assertThat(FinancialYears.parse(null)).isEmpty();
        assertThat(FillPeriods.parse("FY2026")).as("everything that reads a month ignores a year").isEmpty();
    }

    @Test
    void aMonthFallsInTheYearThatStartedAtOrBeforeIt() {
        assertThat(FinancialYears.yearOf(YearMonth.of(2026, 3), 4)).isEqualTo(2025);
        assertThat(FinancialYears.yearOf(YearMonth.of(2026, 4), 4)).isEqualTo(2026);
        assertThat(FinancialYears.yearOf(YearMonth.of(2026, 12), 4)).isEqualTo(2026);
        assertThat(FinancialYears.yearOf(YearMonth.of(2026, 1), 1)).isEqualTo(2026);
    }

    @Test
    void aYearHasNotBegunBeforeItsFirstMonth() {
        assertThat(FinancialYears.hasNotBegun(2026, 4, YearMonth.of(2026, 3))).isTrue();
        assertThat(FinancialYears.hasNotBegun(2026, 4, YearMonth.of(2026, 4))).isFalse();
        assertThat(FinancialYears.hasNotBegun(2025, 4, YearMonth.of(2026, 3))).isFalse();
    }

    @Test
    void aYearIsReadAsTwoCalendarYearsUnlessItIsTheCalendarYear() {
        assertThat(FinancialYears.label("FY2026", 4)).isEqualTo("2026-27");
        assertThat(FinancialYears.label("FY2099", 4)).isEqualTo("2099-00");
        assertThat(FinancialYears.label("FY2026", 1)).isEqualTo("2026");
        assertThat(FinancialYears.label("2026-05", 4)).as("a month is read as it is").isEqualTo("2026-05");
    }

    @Test
    void theWordsOfATakenPeriodFollowWhatTheContextIdentifiesAFillInBy() {
        assertThat(FillIns.taken(TemplateContext.PLANT_MONTH))
                .isEqualTo("A fill-in for this document, this plant and this month exists already. "
                        + "Open it from the list.");
        assertThat(FillIns.taken(new TemplateContext(TemplateContext.Dimension.PLANT, TemplateContext.Grain.YEAR)))
                .contains("this plant and this financial year");
        assertThat(FillIns.taken(new TemplateContext(TemplateContext.Dimension.NONE, TemplateContext.Grain.YEAR)))
                .isEqualTo("A fill-in for this document and this financial year exists already. "
                        + "Open it from the list.");
        assertThat(FillIns.taken(new TemplateContext(TemplateContext.Dimension.PLANT, TemplateContext.Grain.NONE)))
                .isEqualTo("A fill-in for this document and this plant exists already. Open it from the list.");
    }

    @Test
    void aContextIsBuiltOnlyFromItsClosedWords() {
        assertThat(TemplateContext.of("plant", "year")).contains(new TemplateContext(
                TemplateContext.Dimension.PLANT, TemplateContext.Grain.YEAR));
        assertThat(TemplateContext.of("PLANT", "QUARTER")).isEmpty();
        assertThat(TemplateContext.of(null, "YEAR")).isEmpty();
        assertThat(TemplateContext.NONE.asksAnything()).isFalse();
        assertThat(TemplateContext.PLANT_MONTH.asksForPlant()).isTrue();
        assertThat(TemplateContext.PLANT_MONTH.asksForPeriod()).isTrue();
    }

    @Test
    void locationsAreTheOwnDepartmentsOrEveryLocationForAPersonWhoMayChooseAny() {
        Map<String, String> places = Map.of("PUNE", "Pune", "GOA", "Goa", "BAD CODE", "Elsewhere");

        assertThat(FillIns.locations(false, places, List.of("PUNE", "PUNE", "NOWHERE")))
                .extracting(FillInViews.FillInPlantChoice::plant).containsExactly("NOWHERE", "PUNE");
        assertThat(FillIns.locations(true, places, List.of()))
                .as("a code that is not a plant code is never offered").extracting(FillInViews.FillInPlantChoice::plant)
                .containsExactly("GOA", "PUNE");
        assertThat(FillIns.locations(false, places, List.of())).isEmpty();
    }

}
