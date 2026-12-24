package app.platform.inspection.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.inspection.internal.ApprovalReportViews.ApprovalReportColumnView;
import app.platform.inspection.internal.ApprovalReportViews.ApprovalReportResultView;
import app.platform.inspection.internal.ObjectReportViews.ObjectReportColumnView;
import app.platform.inspection.internal.ObjectReportViews.ObjectReportResultView;
import app.platform.inspection.internal.ReportViews.ReportResultView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The one table every dataset kind gives a saved report (R2, ADR-0315): the answers of the object and approval datasets
 * become a {@link ReportResultView}, so a screen holds one code path. No database.
 */
class ReportDatasetRunsTest {

    @Test
    void anObjectAnswerBecomesTheTableOfASavedReportWithItsMonthsTyped() {
        List<List<String>> rows = new ArrayList<>();
        rows.add(Arrays.asList("2026-10", "SUBMITTED", "12"));
        rows.add(Arrays.asList(null, "APPROVED", null));
        ObjectReportResultView answer = new ObjectReportResultView(List.of(
                new ObjectReportColumnView("k0", "KEY", "createdAt", "TEXT", "MONTH", null),
                new ObjectReportColumnView("k1", "KEY", "status", "TEXT", null, null),
                new ObjectReportColumnView("t0", "TOTAL", null, "NUMBER", null, "COUNT")), rows, true, "next", false);

        ReportResultView table = ReportDatasetRuns.fromObject(answer);

        assertThat(table.columns()).extracting(ReportViews.DatasetColumnView::name).containsExactly("k0", "k1", "t0");
        assertThat(table.columns()).extracting(ReportViews.DatasetColumnView::role)
                .containsExactly("DIMENSION", "DIMENSION", "TOTAL");
        assertThat(table.columns()).extracting(ReportViews.DatasetColumnView::type)
                .containsExactly("MONTH", "TEXT", "NUMBER");
        assertThat(table.columns().get(2).aggregate()).isEqualTo("COUNT");
        assertThat(table.columns().get(0).label()).isEqualTo("createdAt");
        assertThat(table.rows()).hasSize(2);
        assertThat(table.rows().get(1).get(0)).as("no value stays no value, never zero").isNull();
        assertThat(table.rows().get(1).get(2)).isNull();
        assertThat(table.more()).isTrue();
        assertThat(table.next()).isEqualTo("next");
        assertThat(table.atLeast()).isFalse();
    }

    @Test
    void anApprovalAnswerBecomesTheTableOfASavedReportAndItsTwoMonthKeysAreMonths() {
        List<List<String>> rows = new ArrayList<>();
        rows.add(Arrays.asList("2026-11", "PENDING", "3"));
        ApprovalReportResultView answer = new ApprovalReportResultView(List.of(
                new ApprovalReportColumnView("STARTED_MONTH", "KEY", "TEXT"),
                new ApprovalReportColumnView("STATUS", "KEY", "TEXT"),
                new ApprovalReportColumnView("COUNT", "TOTAL", "NUMBER")), rows, true);

        ReportResultView table = ReportDatasetRuns.fromApproval(answer);

        assertThat(table.columns()).extracting(ReportViews.DatasetColumnView::type)
                .containsExactly("MONTH", "TEXT", "NUMBER");
        assertThat(table.columns()).extracting(ReportViews.DatasetColumnView::role)
                .containsExactly("DIMENSION", "DIMENSION", "TOTAL");
        assertThat(table.more()).isFalse();
        assertThat(table.next()).isNull();
        assertThat(table.atLeast()).isTrue();
    }
}
