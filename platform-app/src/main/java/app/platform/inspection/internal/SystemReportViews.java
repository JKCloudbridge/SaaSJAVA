package app.platform.inspection.internal;

import app.platform.inspection.internal.ReportViews.DatasetColumnView;
import java.util.List;

/**
 * What a system dataset offers a report builder (R4 follow-up, ADR-0318). Every record starts {@code SystemReport} so
 * the generated client never has two schemas of one simple name.
 */
final class SystemReportViews {

    private SystemReportViews() {
    }

    /**
     * One table of a system dataset.
     *
     * @param name the name a report's question gives (the table of a {@code SYSTEM} report)
     * @param label the table in words
     * @param columns the columns the answer has, a dimension first and then the totals; the chart of a report names
     *        these
     */
    public record SystemReportTableView(String name, String label, List<DatasetColumnView> columns) {
    }

    /**
     * A system dataset the application has.
     *
     * @param name {@code MANAGEMENT} or {@code QUALITY}: the object a {@code SYSTEM} report names
     * @param label the dataset in words
     * @param tables its tables
     */
    public record SystemReportDatasetView(String name, String label, List<SystemReportTableView> tables) {
    }
}
