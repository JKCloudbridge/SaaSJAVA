package app.platform.inspection.internal;

import app.platformapi.QueryFilterNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What the object datasets of the report engine send and receive (R1D, ADR-0312). Like the views of R1 they live here,
 * not in the contract module, and every name starts with {@code ObjectReport}: the contract generator makes one schema
 * of two classes with the same simple name. Everything is for a screen to draw and never to decide; the request records
 * print a marker, because a filter value, a field or a cursor is the organization's text.
 */
public final class ObjectReportViews {

    private ObjectReportViews() {
    }

    /**
     * One field of an object as a report may use it.
     *
     * @param name the API name
     * @param label what people read
     * @param type the field type
     * @param role {@code DIMENSION} (group by it), {@code MEASURE} (a number to total) or {@code NONE} (a field no
     *        report can use, such as a long text); advice by the type, never a limit: the engine accepts any
     *        comparable field as a key
     * @param comparisons the comparisons a condition on it accepts
     * @param grains how a day or a time may be cut (empty for other fields)
     * @param totals the ways of totalling the field is offered for
     */
    public record ObjectReportFieldView(String name, String label, String type, String role,
            List<String> comparisons, List<String> grains, List<String> totals) {

        /** Copies the lists. */
        public ObjectReportFieldView {
            comparisons = List.copyOf(comparisons);
            grains = List.copyOf(grains);
            totals = List.copyOf(totals);
        }
    }

    /**
     * The bounds of a question.
     *
     * @param maxKeys the most fields to group by
     * @param maxTotals the most totals
     * @param maxOrder the most terms of the order
     */
    public record ObjectReportLimitsView(int maxKeys, int maxTotals, int maxOrder) {
    }

    /**
     * What an object offers a report.
     *
     * @param object the API name
     * @param label the label of one record
     * @param pluralLabel the label of many
     * @param narrowed whether the answers are narrowed to the records of the application asked (the objects several
     *        applications share)
     * @param fields the fields the caller may read; one they may not read is absent
     * @param limits the bounds of a question
     */
    public record ObjectReportDatasetView(String object, String label, String pluralLabel, boolean narrowed,
            List<ObjectReportFieldView> fields, ObjectReportLimitsView limits) {

        /** Copies the list. */
        public ObjectReportDatasetView {
            fields = List.copyOf(fields);
        }
    }

    /**
     * One field to group by.
     *
     * @param field its API name
     * @param grain {@code DAY}, {@code MONTH} or {@code YEAR} for a day or a time, else null
     */
    public record ObjectReportKeyRequest(String field, String grain) {

        /** Prints nothing typed. */
        @Override
        public String toString() {
            return "ObjectReportKeyRequest[redacted]";
        }
    }

    /**
     * One total.
     *
     * @param field the field it is worked out over, or null for a count of records
     * @param aggregate {@code COUNT}, {@code SUM}, {@code AVERAGE}, {@code SMALLEST}, {@code LARGEST} or
     *        {@code COUNT_DISTINCT}
     */
    public record ObjectReportTotalRequest(String field, String aggregate) {

        /** Prints nothing typed. */
        @Override
        public String toString() {
            return "ObjectReportTotalRequest[redacted]";
        }
    }

    /**
     * One term of the order.
     *
     * @param total true for a total, false (or missing) for a key
     * @param index its position in its list, from 0
     * @param descending whether the largest comes first
     */
    public record ObjectReportOrderRequest(Boolean total, Integer index, Boolean descending) {

        /** Prints nothing typed. */
        @Override
        public String toString() {
            return "ObjectReportOrderRequest[redacted]";
        }
    }

    /**
     * The question.
     *
     * @param filter the conditions, as for a list of records, or null
     * @param keys one to three fields to group by
     * @param totals one to eight totals
     * @param order up to three terms; the keys not named follow
     * @param limit the page size, or null for the default
     * @param cursor the cursor of the previous page of this same question, or null
     */
    public record ObjectReportRequest(QueryFilterNode filter, List<ObjectReportKeyRequest> keys,
            List<ObjectReportTotalRequest> totals, List<ObjectReportOrderRequest> order, Integer limit,
            String cursor) {

        /** Prints nothing typed. */
        @Override
        public String toString() {
            return "ObjectReportRequest[redacted]";
        }
    }

    /**
     * One column of an answer.
     *
     * @param name {@code k0}, {@code k1}... for a key, {@code t0}, {@code t1}... for a total
     * @param role {@code KEY} or {@code TOTAL}
     * @param field the field of a key, or of a total over a field; null for a count of records
     * @param type {@code NUMBER} for a total and a number key, {@code TEXT} for the rest
     * @param grain the grain of a key, or null
     * @param aggregate the way a total was made, or null for a key
     */
    public record ObjectReportColumnView(String name, String role, String field, String type, String grain,
            String aggregate) {
    }

    /**
     * The table a question gave.
     *
     * @param columns what each column is: the keys, then the totals
     * @param rows the groups; a cell is text, null for no value
     * @param more whether another page follows
     * @param next the cursor of the next page, or null
     * @param atLeast whether the answer stopped at the bound of one question: there are more groups than it holds
     * @param opens for each row, the filter of the object's list that shows exactly its records (AP6, ADR-0338), a
     *        null entry meaning every record; null when a list cannot be opened for these rows
     */
    public record ObjectReportResultView(List<ObjectReportColumnView> columns, List<List<String>> rows, boolean more,
            String next, boolean atLeast, List<QueryFilterNode> opens) {

        /** Copies the lists (a null cell and a null filter are allowed). */
        public ObjectReportResultView {
            columns = List.copyOf(columns);
            rows = rows.stream().map(row -> Collections.unmodifiableList(new ArrayList<>(row))).toList();
            opens = opens == null ? null : Collections.unmodifiableList(new ArrayList<>(opens));
        }

        /** A table no list is opened from. */
        public ObjectReportResultView(List<ObjectReportColumnView> columns, List<List<String>> rows, boolean more,
                String next, boolean atLeast) {
            this(columns, rows, more, next, atLeast, null);
        }

        /** Prints the sizes only: the cells are the organization's. */
        @Override
        public String toString() {
            return "ObjectReportResultView[" + columns.size() + " columns, " + rows.size() + " rows]";
        }
    }
}
