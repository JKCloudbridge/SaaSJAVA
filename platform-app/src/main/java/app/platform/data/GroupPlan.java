package app.platform.data;

import app.platform.data.QueryPlan.Node;
import app.platform.data.QueryPlan.Source;
import app.platform.data.RecordGrouping.Aggregate;
import app.platform.data.RecordGrouping.Grain;
import java.util.List;

/**
 * A grouping question after it was checked and planned: what the storage turns into one parameterized statement
 * (R1D, ADR-0311). Like {@link QueryPlan} every name in it comes from the metadata catalogue or from this platform and
 * every value is a parameter; the condition record-level security demands is already part of {@code where}.
 *
 * @param objectApiName the object
 * @param where the conditions every counted record meets, or null for none
 * @param keys the keys, at least one
 * @param totals the totals, at least one
 * @param order the whole order of the groups: the terms asked and then the keys not named, so that it is total
 * @param after the values of the order terms of the last group of the previous page (a missing value is null), or null
 *        for the first page
 * @param limit how many groups to return (the storage is asked for one more than a page to learn whether more follow)
 */
public record GroupPlan(String objectApiName, Node where, List<PlanKey> keys, List<PlanTotal> totals,
        List<PlanOrder> order, List<String> after, int limit) {

    /**
     * One key.
     *
     * @param source where its value is read from
     * @param grain how a day or a time is cut, or null
     */
    public record PlanKey(Source source, Grain grain) {
    }

    /**
     * One total.
     *
     * @param aggregate how it is worked out
     * @param source where the value is read from, or null for a count of records
     */
    public record PlanTotal(Aggregate aggregate, Source source) {
    }

    /**
     * One term of the order.
     *
     * @param total whether it is a total (otherwise a key)
     * @param index its position in its list
     * @param descending whether the largest comes first
     */
    public record PlanOrder(boolean total, int index, boolean descending) {
    }

    /** Copies the lists (the cursor values may hold nulls). */
    public GroupPlan {
        keys = List.copyOf(keys);
        totals = List.copyOf(totals);
        order = List.copyOf(order);
        after = after == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(after));
    }

    /** Prints the shape only. */
    @Override
    public String toString() {
        return "GroupPlan[" + keys.size() + " keys, " + totals.size() + " totals]";
    }
}
