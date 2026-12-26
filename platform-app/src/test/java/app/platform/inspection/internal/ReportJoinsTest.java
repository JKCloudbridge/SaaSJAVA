package app.platform.inspection.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionJoin;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionMeasure;
import app.platform.inspection.internal.ReportViews.DatasetColumnView;
import app.platform.inspection.internal.ReportViews.ReportResultView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The match of an added template to the first one: on plant and month, a left match, none is never zero. */
class ReportJoinsTest {

    private static final ReportDefinitionJoin JOIN = new ReportDefinitionJoin("00000000-0000-0000-0000-000000000001",
            List.of(new ReportDefinitionMeasure("lbl00002", null, "SUM", null, null),
                    new ReportDefinitionMeasure("lbl00003", null, "AVERAGE", null, null)));

    private static ReportResultView table(boolean first, List<List<String>> rows) {
        List<DatasetColumnView> columns = new ArrayList<>(List.of(
                new DatasetColumnView("PLANT", "DIMENSION", "TEXT", null, null, null),
                new DatasetColumnView("MONTH", "DIMENSION", "MONTH", null, null, null)));
        columns.add(new DatasetColumnView("m0", "TOTAL", "NUMBER", "x", null, "SUM"));
        if (!first) {
            columns.add(new DatasetColumnView("m1", "TOTAL", "NUMBER", "y", null, "AVERAGE"));
        }
        return new ReportResultView(columns, rows, false, null, false);
    }

    private static List<String> row(String... cells) {
        return new ArrayList<>(Arrays.asList(cells));
    }

    @Test
    void everyGroupOfTheFirstTemplateIsKeptAndTheAddedTotalsSitBesideItsOwn() {
        ReportResultView first = table(true, List.of(row("P1", "2026-01", "88"), row("P1", "2026-02", "90"),
                row("P2", "2026-01", "70")));
        ReportResultView added = table(false, List.of(row("P1", "2026-02", "55", "0.5"), row("P2", "2026-01", "60",
                null), row("P3", "2026-01", "10", "1")));

        ReportResultView merged = ReportJoins.merge(first, JOIN, added);

        assertThat(merged.columns()).extracting(DatasetColumnView::name).containsExactly("PLANT", "MONTH", "m0", "j0",
                "j1");
        assertThat(merged.columns().get(3).role()).isEqualTo("JOINED");
        assertThat(merged.rows()).containsExactly(row("P1", "2026-01", "88", null, null),
                row("P1", "2026-02", "90", "55", "0.5"), row("P2", "2026-01", "70", "60", null));
    }

    @Test
    void aTemplateThePersonCannotReadGivesEmptyColumnsAndNeverZero() {
        ReportResultView first = table(true, List.of(row("P1", "2026-01", "88")));

        ReportResultView merged = ReportJoins.merge(first, JOIN, null);

        assertThat(merged.rows()).containsExactly(row("P1", "2026-01", "88", null, null));
        assertThat(merged.columns()).hasSize(5);
    }

    @Test
    void aGroupWithNoPlantOrNoMonthMeetsNothing() {
        ReportResultView first = table(true, List.of(row(null, "2026-01", "88")));
        ReportResultView added = table(false, List.of(row(null, "2026-01", "55", "1")));

        assertThat(ReportJoins.merge(first, JOIN, added).rows()).containsExactly(row(null, "2026-01", "88", null,
                null));
    }

    @Test
    void theWordOfThePlanIsOneMoreDimensionAndAGroupWithNoWordHasNone() {
        ReportDefinitionJoin withWords = new ReportDefinitionJoin("00000000-0000-0000-0000-000000000001",
                List.of(new ReportDefinitionMeasure("lbl00002", null, "SUM", null, null)), true);
        ReportResultView first = table(true, List.of(row("P1", "2026-01", "88"), row("P2", "2026-01", "70")));

        ReportResultView merged = ReportJoins.merge(first, withWords, null,
                java.util.Map.of(ReportJoins.key("P2", "2026-01"), "Plan owed"));

        assertThat(merged.columns()).extracting(DatasetColumnView::name).containsExactly("PLANT", "MONTH", "m0", "j0",
                "PLAN");
        assertThat(merged.columns().get(4).role()).isEqualTo("DIMENSION");
        assertThat(merged.rows()).containsExactly(row("P1", "2026-01", "88", null, null),
                row("P2", "2026-01", "70", null, "Plan owed"));
    }
}
