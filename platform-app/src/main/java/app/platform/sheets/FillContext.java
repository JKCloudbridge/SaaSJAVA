package app.platform.sheets;

/**
 * What identifies a fill-in besides its sheet (L1, ADR-0306): the value of one dimension (the module that owns the
 * header gives it its meaning, today a plant) and the period it is for. The sheets module knows only that there is a
 * dimension and a period. All of it is written once when the fill-in starts and copied onto every value kept for a
 * report, so that a total by dimension and period needs no join.
 *
 * @param dimension the value of the dimension, or null when the fill-in has none
 * @param period the period: a month as {@code YYYY-MM}, a financial year as {@code FYYYYY} (named by the calendar
 *        year in which it starts), or null when the fill-in has no period
 * @param periodStartMonth the first month of the financial year as it was when the fill-in started (1 to 12), or null
 *        when there is no period
 */
public record FillContext(String dimension, String period, Integer periodStartMonth) {

    /** A fill-in with no dimension and no period. */
    public static final FillContext NONE = new FillContext(null, null, null);

    /** Prints a marker: a dimension value is the organization's. */
    @Override
    public String toString() {
        return "FillContext[redacted]";
    }
}
