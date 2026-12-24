package app.platform.inspection.internal;

import java.util.List;

/**
 * What the approval dataset of the report engine sends and receives (R1D, ADR-0313). Every name starts with
 * {@code ApprovalReport}: the contract generator makes one schema of two classes with the same simple name. The
 * request prints a marker.
 */
public final class ApprovalReportViews {

    private ApprovalReportViews() {
    }

    /**
     * One dataset (or, for a template, the pattern of one dataset for each template).
     *
     * @param kind {@code TEMPLATE}, {@code OBJECT} or {@code APPROVAL}
     * @param id the object's API name, or null for the kinds that have no single name
     * @param label what people read
     * @param datasetPath where its description is read (a {@code {name}} is to be filled in)
     * @param queryPath where its questions are asked
     */
    public record ReportDatasetEntryView(String kind, String id, String label, String datasetPath,
            String queryPath) {
    }

    /**
     * One thing the requests can be grouped by or totalled as.
     *
     * @param name the stable name to send back
     * @param label what people read
     * @param type {@code TEXT} or {@code NUMBER}
     */
    public record ApprovalReportPartView(String name, String label, String type) {
    }

    /**
     * What the approval dataset offers.
     *
     * @param keys what the requests can be grouped by
     * @param totals what can be worked out for each group
     * @param statuses the states a request can be in, for a condition
     * @param maxKeys the most keys of a question
     */
    public record ApprovalReportDatasetView(List<ApprovalReportPartView> keys, List<ApprovalReportPartView> totals,
            List<String> statuses, int maxKeys) {

        /** Copies the lists. */
        public ApprovalReportDatasetView {
            keys = List.copyOf(keys);
            totals = List.copyOf(totals);
            statuses = List.copyOf(statuses);
        }
    }

    /**
     * The question.
     *
     * @param statuses only requests in these states, or none for all
     * @param keys what to group by, none for one row
     * @param totals at least one
     */
    public record ApprovalReportRequest(List<String> statuses, List<String> keys, List<String> totals) {

        /** Prints nothing typed. */
        @Override
        public String toString() {
            return "ApprovalReportRequest[redacted]";
        }
    }

    /**
     * One column of an answer.
     *
     * @param name the key or total it is
     * @param role {@code KEY} or {@code TOTAL}
     * @param type {@code TEXT} or {@code NUMBER}
     */
    public record ApprovalReportColumnView(String name, String role, String type) {
    }

    /**
     * The table a question gave.
     *
     * @param columns the keys then the totals
     * @param rows the groups; a cell is text, null for no value
     * @param atLeast whether more groups existed than the bound allows
     */
    public record ApprovalReportResultView(List<ApprovalReportColumnView> columns, List<List<String>> rows,
            boolean atLeast) {

        /** Copies the lists (a cell may be null). */
        public ApprovalReportResultView {
            columns = List.copyOf(columns);
            rows = rows.stream().map(row -> java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(row))).toList();
        }

        /** Prints the sizes only. */
        @Override
        public String toString() {
            return "ApprovalReportResultView[" + columns.size() + " columns, " + rows.size() + " rows]";
        }
    }
}
