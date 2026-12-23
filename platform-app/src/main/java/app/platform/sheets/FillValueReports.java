package app.platform.sheets;

import app.platform.sharedkernel.reporting.RecordFragment;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Totals and rows over the values that the labels of fill-ins keep (R1, ADR-0307, ADR-0308). The module that owns the
 * value table answers a closed question and nothing else: which sheet, which labels, which dimensions to group by,
 * which measures to total, which conditions, in what order and how many. There is no text of a person in a question
 * that becomes part of a statement; the statement is made of fixed fragments, with every name and value a parameter.
 *
 * <p><strong>Who may see a value is not decided here.</strong> The caller gives the fill-ins the person may read as a
 * {@link RecordFragment} (made by the record store with the statement builder of its lists) and every statement counts
 * only values of those fill-ins. There is no way to ask without one.
 *
 * <p>Every number, date and text comes back as text, the digits as they are kept, so no rounding by a number type of
 * the browser can happen. The module knows no business word: a context is "a dimension", whatever the cluster calls it.
 * Nothing here is ever logged: the values and the names are the organization's.
 */
public interface FillValueReports {

    /** What a total is made over. */
    enum Aggregate {
        /** The sum of the numbers. */
        SUM,
        /** The sum divided by how many numbers, rounded half up to ten decimals. */
        AVERAGE,
        /** The smallest number. */
        SMALLEST,
        /** The largest number. */
        LARGEST,
        /** The value with the latest period (a value with no period is the oldest), then the latest written. */
        LATEST,
        /** How many values there are. */
        COUNT,
        /** How many fill-ins hold a value. */
        COUNT_DISTINCT;

        /** Whether the total is a number that can be put in order. */
        public boolean ordered() {
            return this != LATEST;
        }
    }

    /** The two kinds of value a label keeps: its own and, for a series, those of its target line. */
    enum Part {
        VALUE, TARGET
    }

    /** What the totals are grouped by. */
    enum Dimension {
        /** The value of the context of the fill-in (today a plant). */
        CONTEXT,
        /** The month, as its first day. */
        MONTH,
        /** The financial year, as the calendar year it starts in. */
        FINANCIAL_YEAR,
        /** The label, by the identifier of the first label of its chain of continued labels. */
        LABEL,
        /** The name of the point of a series over a dimension. */
        POINT
    }

    /**
     * A label in the question.
     *
     * @param id the identifier the values are kept under (one label of a chain of continued labels)
     * @param root the identifier of the first label of the chain, which names the group
     */
    record LabelRef(String id, String root) {

        private static final String SHAPE = "[a-z][a-z0-9]{7,19}";

        /** Checks the shape of both. */
        public LabelRef {
            if (id == null || !id.matches(SHAPE) || root == null || !root.matches(SHAPE)) {
                throw new IllegalArgumentException("A label is named by its permanent identifier.");
            }
        }
    }

    /**
     * The sheet and the conditions on its values that every question has.
     *
     * @param fillObject the object of the headers of the fill-ins
     * @param ownerObject the object that owns the sheet
     * @param owner the record that owns the sheet
     * @param labels the labels asked about (at least one, at most 100)
     * @param contexts the contexts to keep, or empty for every one
     * @param from the first month to keep, or null
     * @param before the first month not to keep, or null
     * @param years the financial years to keep (the calendar year each starts in), or empty for every one
     * @param revisions the version numbers of the sheet to keep, or empty for every one
     * @param points the points to keep, or empty for every one
     * @param least the smallest number to keep, or null (a value that is not a number is then left out)
     * @param most the largest number to keep, or null
     * @param everyLabel for rows only: the labels listed are every label of the sheet, so the statement need not
     *        restrict by label (it lets the database walk the rows in the order of their month and stop at the page)
     */
    record Scope(String fillObject, String ownerObject, UUID owner, List<LabelRef> labels, List<String> contexts,
            LocalDate from, LocalDate before, List<Integer> years, List<Integer> revisions, List<String> points,
            BigDecimal least, BigDecimal most, boolean everyLabel) {

        /** A scope that restricts by the labels listed. */
        public Scope(String fillObject, String ownerObject, UUID owner, List<LabelRef> labels, List<String> contexts,
                LocalDate from, LocalDate before, List<Integer> years, List<Integer> revisions, List<String> points,
                BigDecimal least, BigDecimal most) {
            this(fillObject, ownerObject, owner, labels, contexts, from, before, years, revisions, points, least,
                    most, false);
        }

        private static final int MAX_LABELS = 100;
        private static final int MAX_VALUES = 1_000;

        /** Checks the shape and copies the lists. */
        public Scope {
            if (fillObject == null || !fillObject.matches("[A-Z][A-Za-z0-9_]{0,59}") || ownerObject == null
                    || !ownerObject.matches("[A-Z][A-Za-z0-9_]{0,59}") || owner == null) {
                throw new IllegalArgumentException("A question names its sheet.");
            }
            labels = copy(labels);
            contexts = copy(contexts);
            years = copy(years);
            revisions = copy(revisions);
            points = copy(points);
            if (labels.isEmpty() || labels.size() > MAX_LABELS) {
                throw new IllegalArgumentException("A question names between one and a hundred labels.");
            }
            if (contexts.size() > MAX_VALUES || years.size() > MAX_VALUES || revisions.size() > MAX_VALUES
                    || points.size() > MAX_VALUES) {
                throw new IllegalArgumentException("A condition has a bounded number of values.");
            }
            if (least != null && most != null && least.compareTo(most) > 0) {
                throw new IllegalArgumentException("The smallest number is not above the largest.");
            }
        }

        private static <T> List<T> copy(List<T> list) {
            return list == null ? List.of() : List.copyOf(list);
        }
    }

    /**
     * One total.
     *
     * @param label the first label of the chain it is made over, or null for every label of the question
     * @param part the part of the values it is made over
     * @param aggregate how the values are put together
     */
    record Measure(String label, Part part, Aggregate aggregate) {

        /** Checks that everything is stated. */
        public Measure {
            if (part == null || aggregate == null || (label != null && !label.matches("[a-z][a-z0-9]{7,19}"))) {
                throw new IllegalArgumentException("A measure states its part, its total and its label if any.");
            }
        }
    }

    /**
     * One key of the order of the groups: a dimension or a measure.
     *
     * @param dimension the dimension, or null
     * @param measure the position of the measure, or null
     * @param descending the direction; a group with no value comes last either way
     */
    record Order(Dimension dimension, Integer measure, boolean descending) {

        /** Checks that it is exactly one of the two. */
        public Order {
            if ((dimension == null) == (measure == null) || (measure != null && measure < 0)) {
                throw new IllegalArgumentException("An order key is a dimension or a measure.");
            }
        }
    }

    /**
     * Totals by dimensions.
     *
     * @param scope the sheet and the conditions
     * @param dimensions what to group by (up to three, each once)
     * @param measures what to total (from one to eight)
     * @param order the order of the groups (up to two keys; the dimensions not named follow in their own order)
     * @param limit how many groups to return at most (1 to 1,000)
     * @param after the values of the keys of the last group of the previous page, in the order of {@link #keys()}, or
     *        null for the first page
     */
    record Totals(Scope scope, List<Dimension> dimensions, List<Measure> measures, List<Order> order, int limit,
            List<String> after) {

        /** Checks the shape and copies the lists. */
        public Totals {
            dimensions = dimensions == null ? List.of() : List.copyOf(dimensions);
            measures = measures == null ? List.of() : List.copyOf(measures);
            order = order == null ? List.of() : List.copyOf(order);
            after = after == null ? null : new ArrayList<>(after);
            if (scope == null || dimensions.size() > 3 || new HashSet<>(dimensions).size() != dimensions.size()
                    || measures.isEmpty() || measures.size() > 8 || order.size() > 2 || limit < 1 || limit > 1_000) {
                throw new IllegalArgumentException("The question is outside its bounds.");
            }
            Set<Object> seen = new HashSet<>();
            for (Order key : order) {
                Object id = key.dimension() != null ? key.dimension() : Integer.valueOf(key.measure());
                if (!seen.add(id)) {
                    throw new IllegalArgumentException("A key is named once.");
                }
                if (key.dimension() != null && !dimensions.contains(key.dimension())) {
                    throw new IllegalArgumentException("A group is ordered only by what it is grouped by.");
                }
                if (key.measure() != null && (key.measure() >= measures.size()
                        || !measures.get(key.measure()).aggregate().ordered())) {
                    throw new IllegalArgumentException("A group is ordered by a total that is a number.");
                }
            }
            if (after != null && after.size() != keys(dimensions, order, measures.size()).size()) {
                throw new IllegalArgumentException("The place to continue from does not fit the order.");
            }
        }

        /** The keys that put the groups in order and tell one from the next: the order given, then the rest. */
        public List<Order> keys() {
            return keys(dimensions, order, measures.size());
        }

        private static List<Order> keys(List<Dimension> dimensions, List<Order> order, int measures) {
            List<Order> keys = new ArrayList<>(order);
            for (Dimension dimension : dimensions) {
                if (order.stream().noneMatch(key -> dimension.equals(key.dimension()))) {
                    keys.add(new Order(dimension, null, false));
                }
            }
            return keys;
        }
    }

    /**
     * Values one by one, in the order of their month then of their identifier.
     *
     * @param scope the sheet and the conditions
     * @param part the part of the values to list
     * @param limit how many rows to return at most (1 to 1,000)
     * @param afterPeriod the month (first day) of the last row of the previous page, or null
     * @param afterId the identifier of the last row of the previous page, or null for the first page
     * @param afterUndated whether the last row of the previous page had no month
     */
    record Rows(Scope scope, Part part, int limit, LocalDate afterPeriod, UUID afterId, boolean afterUndated) {

        /** Checks the bounds. */
        public Rows {
            if (scope == null || part == null || limit < 1 || limit > 1_000
                    || (afterId == null && (afterPeriod != null || afterUndated))
                    || (afterPeriod != null && afterUndated)) {
                throw new IllegalArgumentException("The question is outside its bounds.");
            }
        }
    }

    /**
     * What came back. A total is text of the digits as kept; a group with no value for a measure has none (null).
     *
     * @param columns the name of each column: a dimension's name, {@code m0}, {@code m1}... for the measures, or for
     *        rows {@code fill}, {@code context}, {@code month}, {@code label}, {@code point}, {@code part},
     *        {@code value}, {@code revision}, {@code id}
     * @param rows the rows, never more than the limit
     * @param more whether another page follows
     */
    record Result(List<String> columns, List<List<String>> rows, boolean more) {

        /** Copies the lists (a null cell is allowed, so the copy is not a {@code List.copyOf}). */
        public Result {
            columns = List.copyOf(columns);
            rows = rows.stream().map(row -> java.util.Collections.unmodifiableList(new ArrayList<>(row))).toList();
        }

        /** Prints the sizes only: the cells are the organization's. */
        @Override
        public String toString() {
            return "Result[" + columns.size() + " columns, " + rows.size() + " rows]";
        }
    }

    /**
     * Totals of the values of the fill-ins the person may read.
     *
     * @param query the question
     * @param visible the fill-ins the person may read; it must be for the question's fill object
     */
    Result totals(Totals query, RecordFragment visible);

    /**
     * The values of the fill-ins the person may read, one row each.
     *
     * @param query the question
     * @param visible the fill-ins the person may read; it must be for the question's fill object
     */
    Result rows(Rows query, RecordFragment visible);
}
