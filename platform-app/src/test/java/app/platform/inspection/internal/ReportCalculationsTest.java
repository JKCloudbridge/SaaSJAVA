package app.platform.inspection.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionCalculated;
import app.platform.inspection.internal.ReportViews.DatasetColumnView;
import app.platform.inspection.internal.ReportViews.ReportResultView;
import app.platform.sheets.MeasureFormulas;
import app.platform.sheets.MeasureFormulas.Compiled;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Calculated measures worked out after the totals of a page (R1C, ADR-0310): the columns and rows they add, a group
 * with no value or a division by zero, and the page's own parts that they never touch. No database.
 */
class ReportCalculationsTest {

    private static final ReportProperties LIMITS = ReportProperties.standard();
    private static final MeasureFormulas FORMULAS = MeasureFormulas.create();

    private static ReportResultView page() {
        List<DatasetColumnView> columns = List.of(
                new DatasetColumnView("PLANT", "DIMENSION", "TEXT", null, null, null),
                new DatasetColumnView("MONTH", "DIMENSION", "MONTH", null, null, null),
                new DatasetColumnView("m0", "TOTAL", "NUMBER", "lbl00001", "VALUE", "AVERAGE"),
                new DatasetColumnView("m1", "TOTAL", "NUMBER", "lbl00002", "VALUE", "SUM"));
        List<List<String>> rows = List.of(
                Arrays.asList("PLANT1", "2026-05", "90", "85"),
                Arrays.asList("PLANT2", "2026-05", "70", "0"),
                Arrays.asList("PLANT3", "2026-05", null, "85"),
                Arrays.asList("PLANT4", null, "60.5", null));
        return new ReportResultView(columns, rows, true, "next-place", false);
    }

    private static List<Compiled> compile(String... formulas) {
        return ReportCalculations.compile(Arrays.stream(formulas)
                .map(formula -> new ReportDefinitionCalculated(formula, null)).toList(), 2, LIMITS, FORMULAS);
    }

    @Test
    void eachFormulaAddsOneColumnAndOneCellToEveryRowAndTheRestOfThePageIsUntouched() {
        ReportResultView page = page();

        ReportResultView worked = ReportCalculations.add(page, compile("@{m0}-@{m1}", "@{m0}-85"));

        assertThat(worked.columns()).extracting(DatasetColumnView::name).containsExactly("PLANT", "MONTH", "m0", "m1",
                "c0", "c1");
        assertThat(worked.columns().get(4).role()).isEqualTo("CALCULATED");
        assertThat(worked.columns().get(4).type()).isEqualTo("NUMBER");
        assertThat(worked.rows().get(0)).containsExactly("PLANT1", "2026-05", "90", "85", "5", "5");
        assertThat(worked.rows().get(1)).containsExactly("PLANT2", "2026-05", "70", "0", "70", "-15");
        assertThat(worked.more()).isTrue();
        assertThat(worked.next()).isEqualTo("next-place");
        assertThat(worked.atLeast()).isFalse();
        assertThat(page.columns()).as("the page given is not changed").hasSize(4);
        assertThat(worked.rows()).hasSameSizeAs(page.rows());
    }

    @Test
    void aGroupWithNoValueForATotalAFormulaReadsHasNoneAndADivisionByZeroHasNone() {
        ReportResultView worked = ReportCalculations.add(page(), compile("@{m0}/@{m1}", "@{m0}-85"));

        assertThat(worked.rows().get(0).subList(4, 6)).containsExactly("1.05882352941176", "5");
        assertThat(worked.rows().get(1).get(4)).as("division by zero is no value, not zero and not an error")
                .isNull();
        assertThat(worked.rows().get(1).get(5)).isEqualTo("-15");
        assertThat(worked.rows().get(2).subList(4, 6)).as("no value for the first total").containsExactly(null, null);
        assertThat(worked.rows().get(3).get(4)).as("no value for the second total").isNull();
        assertThat(worked.rows().get(3).get(5)).as("only the first total is read").isEqualTo("-24.5");
    }

    @Test
    void noFormulaLeavesThePageExactlyAsItWas() {
        ReportResultView page = page();

        assertThat(ReportCalculations.add(page, List.of())).isSameAs(page);
    }

    @Test
    void theWorkIsDoneOnWhatThePageShowsSoAScaleIsAlreadyIn() {
        // A page whose first total was scaled to percent points: the formula reads 90, not 0.9.
        ReportResultView scaled = new ReportResultView(
                List.of(new DatasetColumnView("PLANT", "DIMENSION", "TEXT", null, null, null),
                        new DatasetColumnView("m0", "TOTAL", "NUMBER", "lbl00001", "VALUE", "AVERAGE")),
                List.of(Arrays.asList("PLANT1", "90")), false, null, false);

        ReportResultView worked = ReportCalculations.add(scaled, ReportCalculations.compile(
                List.of(new ReportDefinitionCalculated("@{m0}-85", null)), 1, LIMITS, FORMULAS));

        assertThat(worked.rows().get(0)).containsExactly("PLANT1", "90", "5");
    }

    @Test
    void aFormulaThatReadsATotalTheDefinitionLacksIsRefusedAtCompileAndNeverRuns() {
        List<ReportDefinitionCalculated> bad = new ArrayList<>(List.of(new ReportDefinitionCalculated("@{m4}", null)));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> ReportCalculations.compile(bad, 2, LIMITS, FORMULAS))
                .isInstanceOf(MeasureFormulas.Refused.class);
    }
}
