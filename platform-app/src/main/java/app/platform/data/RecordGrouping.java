package app.platform.data;

import java.util.List;

/**
 * A closed question that counts and totals the records of one object by group (R1D, ADR-0311): "how many records of
 * each status and plant", "the average score of each plant in each month". It is the grouping twin of
 * {@link RecordQuery} and passes the same stages (shape, fields, operators and values, record security, plan,
 * statement, execution) with the same rules: a field the person may not read does not exist, a field with no complete
 * index is allowed only on an object small enough to be read whole (ADR-0105), and record security is added by the same
 * builder as for a list (ADR-0115, ADR-0118). It is never SQL and never an expression.
 *
 * <p>A group is the set of live records that have the same value in every key. A record with no value in a key is in
 * the group of "no value", which comes last. A group with no records does not exist. Records in the recycle bin are
 * never counted.
 *
 * @param filter the conditions, as for a query, or null for every record the person may read
 * @param keys up to three fields to group by; none for one group of everything that matches
 * @param totals one to eight totals worked out for each group
 * @param order the order of the groups, up to three terms; the keys not named follow in their own order, so the order
 * is
 *        always total; empty means the keys in the order given
 * @param limit the page size; 0 for the default
 * @param cursor the cursor of the previous page of this same question, or null for the first page
 */
public record RecordGrouping(QueryFilter filter, List<Key> keys, List<Total> totals, List<Order> order, int limit,
        String cursor) {

    /** How a total is worked out. */
    public enum Aggregate {
        /** The records of the group; takes no field. */
        COUNT,
        /** The sum of a number field; a group in which no record holds a value has none. */
        SUM,
        /** The average of a number field, to ten decimals, half up; a group with no value has none. */
        AVERAGE,
        /** The smallest value of a number field. */
        SMALLEST,
        /** The largest value of a number field. */
        LARGEST,
        /** The number of different values a field holds in the group (a record with no value is not counted). */
        COUNT_DISTINCT
    }

    /** How a day or a time is cut into groups (UTC). */
    public enum Grain {
        /** One group for each day. */
        DAY,
        /** One group for each month. */
        MONTH,
        /** One group for each year. */
        YEAR
    }

    /**
     * One field the groups are made by.
     *
     * @param field the field's API name
     * @param grain how a day or a time is cut, or null for the value itself (only a day or a time takes one)
     */
    public record Key(String field, Grain grain) {

        /** A key with no grain. */
        public Key(String field) {
            this(field, null);
        }
    }

    /**
     * One total.
     *
     * @param field the field it is worked out over, or null for a count of records
     * @param aggregate how
     */
    public record Total(String field, Aggregate aggregate) {

        /** A count of the records of the group. */
        public static Total count() {
            return new Total(null, Aggregate.COUNT);
        }
    }

    /**
     * One term of the order.
     *
     * @param total true when the term is a total, false when it is a key
     * @param index the position of the key or total in its list, from 0
     * @param descending whether the largest comes first (a group with no value is last either way)
     */
    public record Order(boolean total, int index, boolean descending) {
    }

    /** Copies the lists. */
    public RecordGrouping {
        keys = keys == null ? List.of() : List.copyOf(keys);
        totals = totals == null ? List.of() : List.copyOf(totals);
        order = order == null ? List.of() : List.copyOf(order);
    }

    /** Prints the shape only: a filter holds values the organization typed. */
    @Override
    public String toString() {
        return "RecordGrouping[" + keys.size() + " keys, " + totals.size() + " totals]";
    }
}
