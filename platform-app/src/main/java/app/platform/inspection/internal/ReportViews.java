package app.platform.inspection.internal;

import java.util.List;

/**
 * What the report engine answers (R1, ADR-0308): what a template offers a report, and the table a question gives. All
 * of it comes from the server so that no screen holds a list of fields, comparisons or ways of totalling. A number
 * travels as the digits kept, as text.
 */
public final class ReportViews {

    private ReportViews() {
    }

    /**
     * One field of the dataset of a template.
     *
     * @param name the name a question uses
     * @param role {@code DIMENSION}, {@code TOTAL} or {@code CONDITION}
     * @param type {@code TEXT}, {@code MONTH}, {@code FINANCIAL_YEAR}, {@code LABEL}, {@code NUMBER} or
     *        {@code STATUS}
     * @param comparisons the comparisons a condition on it takes, from the engine's own list
     */
    public record ReportFieldView(String name, String role, String type, List<String> comparisons) {
    }

    /**
     * One label of the template as a report sees it: a chain of labels that continue each other is one.
     *
     * @param id the identifier of the first label of the chain, which a question names
     * @param name the name of the newest label, or null for one the Revision in use no longer has
     * @param display the text people read, or null for one the Revision in use no longer has
     * @param kind {@code CELL}, {@code SERIES} or {@code LIST}, or null for one the Revision in use no longer has
     * @param removed whether the Revision in use no longer has the label (its values are still there)
     * @param unit the unit its reporting details give, or null
     * @param totalBy how its details say to total it ({@code SUM}, {@code AVERAGE}, {@code SMALLEST},
     *        {@code LARGEST}, {@code LATEST}), or null
     * @param better {@code UP} or {@code DOWN}, or null
     * @param targetLabel the label whose values are its target, as the identifier of its chain, or null
     */
    public record ReportLabelView(String id, String name, String display, String kind, boolean removed, String unit,
            String totalBy, String better, String targetLabel) {
    }

    /**
     * What a template offers a report.
     *
     * @param revision the number of the Revision in use, or 0
     * @param fields the dimensions, totals and conditions
     * @param labels the labels
     * @param aggregates every way of totalling the engine knows
     * @param statuses the statuses a condition may name
     * @param defaultStatuses the statuses counted when none is named
     * @param maxGroups the most groups or rows one question returns
     * @param maxPageSize the largest page
     */
    public record ReportDatasetView(int revision, List<ReportFieldView> fields, List<ReportLabelView> labels,
            List<String> aggregates,
            List<String> statuses, List<String> defaultStatuses, int maxGroups, int maxPageSize, String statusNote) {
    }

    /**
     * One column of an answer.
     *
     * @param name {@code PLANT}, {@code MONTH}... for a dimension, {@code m0}, {@code m1}... for a total
     * @param role {@code DIMENSION} or {@code TOTAL}
     * @param type {@code TEXT}, {@code MONTH}, {@code FINANCIAL_YEAR}, {@code LABEL} or {@code NUMBER}
     * @param label the label of a total, or null
     * @param part {@code VALUE} or {@code TARGET} for a total, or null
     * @param aggregate the way the total was made, or null for a dimension
     */
    public record DatasetColumnView(String name, String role, String type, String label, String part,
            String aggregate) {
    }

    /**
     * The table a question gave.
     *
     * @param columns what each column is
     * @param rows the rows; a cell is text, null for no value
     * @param more whether another page follows
     * @param next the cursor of the next page, or null
     * @param atLeast whether the answer stopped at the bound of one question: there is more than it holds
     */
    public record ReportResultView(List<DatasetColumnView> columns, List<List<String>> rows, boolean more, String next,
            boolean atLeast) {

        /** Copies the lists (a null cell is allowed). */
        public ReportResultView {
            columns = List.copyOf(columns);
            rows = rows.stream().map(row -> java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(row))).toList();
        }

        /** Prints the sizes only: the cells are the organization's. */
        @Override
        public String toString() {
            return "ReportResultView[" + columns.size() + " columns, " + rows.size() + " rows]";
        }
    }
}
