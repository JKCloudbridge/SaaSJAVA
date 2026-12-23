package app.platform.inspection.internal;

import java.util.List;

/**
 * A question to the report engine, as it arrives (R1, ADR-0308): totals of labels of one template by dimensions, or
 * its values one by one. It is closed: every word is one of a fixed list that the server describes, every label is a
 * permanent identifier, every value is data. There is no expression, no name of a column, no text that becomes part
 * of a statement. Nothing in it is ever logged or audited.
 *
 * <p>Every part is optional and is judged by {@link ReportStages}, which answers in fixed words with the place of
 * what is wrong; a list that is missing is empty.
 *
 * @param kind {@code TOTALS} (the default) or {@code ROWS}
 * @param dimensions what to group by: {@code PLANT}, {@code MONTH}, {@code FINANCIAL_YEAR}, {@code LABEL},
 *        {@code POINT}
 * @param measures what to total
 * @param filters the conditions
 * @param sort the order of the groups (at most two keys)
 * @param pageSize how many groups or rows to return, or null for the default
 * @param cursor where the previous page ended, or null for the first page
 */
public record ReportQuery(String kind, List<String> dimensions, List<ReportMeasure> measures,
        ReportFilters filters, List<ReportSort> sort,
        Integer pageSize, String cursor) {

    public ReportQuery {
        dimensions = dimensions == null ? List.of() : java.util.Collections.unmodifiableList(
                new java.util.ArrayList<>(dimensions));
        measures = measures == null ? List.of() : java.util.Collections.unmodifiableList(
                new java.util.ArrayList<>(measures));
        sort = sort == null ? List.of() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sort));
        filters = filters == null ? ReportFilters.NONE : filters;
    }

    /** Prints a marker: nothing of the question is ever printed, a log included. */
    @Override
    public String toString() {
        return "ReportQuery[redacted]";
    }

    /**
     * One total.
     *
     * @param label the permanent identifier of a label of the template, or null for every label the question reads
     * @param part {@code VALUE} (the default) or {@code TARGET}
     * @param aggregate {@code SUM}, {@code AVERAGE}, {@code SMALLEST}, {@code LARGEST}, {@code LATEST}, {@code COUNT},
     *        {@code COUNT_DISTINCT}, or null for the way the label's reporting details say
     * @param scale {@code 1} or {@code 100}, or null for 1 (R1C, ADR-0309): the number a total gives is multiplied by
     *        it, so a label that keeps 0.90 can be shown as 90; a count takes no scale
     */
    public record ReportMeasure(String label, String part, String aggregate, Integer scale) {

        /** A total with no scale, as R1 asked it. */
        public ReportMeasure(String label, String part, String aggregate) {
            this(label, part, aggregate, null);
        }

        /** Prints a marker: a label or a part typed by a person is never printed. */
        @Override
        public String toString() {
            return "ReportMeasure[redacted]";
        }
    }

    /**
     * The conditions. A list that is missing means "every".
     *
     * @param plants the plants (values of the context of the fill-ins)
     * @param fromMonth the first month, {@code yyyy-MM}
     * @param toMonth the last month, {@code yyyy-MM}
     * @param financialYears financial years as {@code FY2026}, named by the calendar year they start in
     * @param labels the labels to read (permanent identifiers); the labels of the measures are read besides
     * @param revisions the numbers of the Revisions of the sheet
     * @param points the points of series over a dimension
     * @param statuses the statuses of the fill-ins; none means {@code APPROVED} only, which the platform applies
     * @param valueFrom the smallest number to read
     * @param valueTo the largest number to read
     */
    public record ReportFilters(List<String> plants, String fromMonth, String toMonth, List<String> financialYears,
            List<String> labels, List<Integer> revisions, List<String> points, List<String> statuses,
            String valueFrom, String valueTo) {

        /** No condition at all. */
        static final ReportFilters NONE = new ReportFilters(null, null, null, null, null, null, null, null, null, null);

        public ReportFilters {
            plants = copy(plants);
            financialYears = copy(financialYears);
            labels = copy(labels);
            revisions = copy(revisions);
            points = copy(points);
            statuses = copy(statuses);
        }

        private static <T> List<T> copy(List<T> list) {
            return list == null ? List.of() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(list));
        }

        /** Prints a marker: every value is the organization's text. */
        @Override
        public String toString() {
            return "ReportFilters[redacted]";
        }
    }

    /**
     * One key of the order.
     *
     * @param key a dimension of the question, or {@code m0}, {@code m1}... for a total
     * @param descending the direction; a group with no value comes last either way
     */
    public record ReportSort(String key, boolean descending) {

        /** Prints a marker: a key is the engine's own word but the record is never printed whole. */
        @Override
        public String toString() {
            return "ReportSort[redacted]";
        }
    }
}
