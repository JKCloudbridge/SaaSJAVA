package app.platform.data;

import java.util.List;

/**
 * One page of the answer to a {@link RecordGrouping}. Every value is text, as the storage holds it: a number is its
 * digits with no trailing zeros, a day is {@code yyyy-MM-dd}, a month {@code yyyy-MM}, a year {@code yyyy}, a time is
 * UTC. A missing value is null, never zero and never an empty text.
 *
 * @param groups the groups of the page, in the order asked
 * @param nextCursor where the next page starts, or null when this is the last
 * @param limit the page size that was used
 * @param atLeast true when the question reached the bound on the groups it may return over all its pages and more
 *        existed, so what was returned is "at least" the answer (nothing is cut in silence)
 */
public record GroupResult(List<Group> groups, String nextCursor, int limit, boolean atLeast) {

    /**
     * One group.
     *
     * @param keys the value of each key, in the order of the question; null for "no value"
     * @param totals the value of each total, in the order of the question; null where the group has none
     */
    public record Group(List<String> keys, List<String> totals) {

        /** Copies the lists (they may hold nulls). */
        public Group {
            keys = java.util.Collections.unmodifiableList(new java.util.ArrayList<>(keys));
            totals = java.util.Collections.unmodifiableList(new java.util.ArrayList<>(totals));
        }

        /** Prints the sizes only: the values are the organization's data. */
        @Override
        public String toString() {
            return "Group[" + keys.size() + " keys, " + totals.size() + " totals]";
        }
    }

    /** Copies the list. */
    public GroupResult {
        groups = List.copyOf(groups);
    }

    /** Prints the size only. */
    @Override
    public String toString() {
        return "GroupResult[" + groups.size() + " groups]";
    }
}
