package app.platform.inspection.internal;

import java.time.YearMonth;
import java.util.OptionalInt;
import java.util.regex.Pattern;

/**
 * The financial year as the platform writes it (L1, ADR-0306). A year is written {@code FY<year>}, named by the
 * calendar year it <em>starts</em> in, so {@code FY2026} with a start month of April is April 2026 to March 2027 and,
 * with a start month of January, the calendar year 2026. The start month is the organization's, copied into a fill-in
 * when it is started and never changed there, so the same text means the same twelve months for ever. The text is
 * never mistaken for a month: it does not match {@code YYYY-MM}, so everything that reads a month ignores a year.
 *
 * <p>Pure: no clock and no store. The screens show a year as {@code 2026-27} (or {@code 2026} when it is the calendar
 * year); that is words only, made here so there is one rule.
 */
final class FinancialYears {

    private static final Pattern SHAPE = Pattern.compile("FY([0-9]{4})");

    private FinancialYears() {
    }

    /** The text a year is written as. */
    static String key(int startYear) {
        return "FY" + String.format("%04d", startYear);
    }

    /** The year a text names, or empty when it is not a year written as {@code FY<year>}. */
    static OptionalInt parse(String text) {
        if (text == null) {
            return OptionalInt.empty();
        }
        java.util.regex.Matcher match = SHAPE.matcher(text);
        return match.matches() ? OptionalInt.of(Integer.parseInt(match.group(1))) : OptionalInt.empty();
    }

    /** The year a month falls in, as the calendar year the year starts in. */
    static int yearOf(YearMonth month, int startMonth) {
        return month.getMonthValue() >= startMonth ? month.getYear() : month.getYear() - 1;
    }

    /** Whether the year has not begun in the month given (its first month is later). */
    static boolean hasNotBegun(int startYear, int startMonth, YearMonth now) {
        return YearMonth.of(startYear, startMonth).isAfter(now);
    }

    /**
     * What a person reads for a period: {@code 2026-27} for a year that starts in a month after January, {@code 2026}
     * for a calendar year, and a month as it is written. Anything else is returned as it is.
     */
    static String label(String period, int startMonth) {
        OptionalInt year = parse(period);
        if (year.isEmpty()) {
            return period;
        }
        if (startMonth == 1) {
            return Integer.toString(year.getAsInt());
        }
        return year.getAsInt() + "-" + String.format("%02d", (year.getAsInt() + 1) % 100);
    }
}
