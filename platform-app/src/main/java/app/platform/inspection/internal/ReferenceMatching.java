package app.platform.inspection.internal;

import app.platform.inspection.internal.TemplateContext.Grain;
import app.platform.sharedkernel.solution.OtherSheetReads.Outcome;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * Which fill-in of another template a reference means (X1, ADR-0322 decision 2): the one table, fixed by the platform,
 * of the period of the template that reads against the period of the template that is read. Pure: no store, no clock,
 * no person. The caller asks the record store for what this says and only that, so the person's own access still
 * decides which of them they may read.
 *
 * <p>The plant rule is the same everywhere: when the source has a plant the reading fill-in must have one and they must
 * be equal; when the source has none the plant is skipped. A period is a month ({@code YYYY-MM}) or a financial year
 * ({@code FYyyyy}, named by the calendar year it starts in), never an instant, so no time zone can move a month.
 */
final class ReferenceMatching {

    /** The most months a year total reads. */
    static final int MONTHS = 12;

    private ReferenceMatching() {
    }

    /**
     * What to look for.
     *
     * @param outcome SEARCH to look, NONE when there is nothing that could match, YEAR_MISMATCH when the financial
     *        years cannot be lined up
     * @param matchPlant whether the plant of the fill-in that reads must be matched
     * @param periods the periods that count, exactly; empty for any period of the source
     * @param latestPeriod whether, with no period named, the latest period is the one wanted
     * @param total whether the months are combined into one answer (a year total)
     */
    record Plan(Outcome outcome, boolean matchPlant, List<String> periods, boolean latestPeriod, boolean total) {

        /** Copies the list. */
        Plan {
            periods = List.copyOf(periods);
        }

        static Plan none() {
            return new Plan(Outcome.NONE, false, List.of(), false, false);
        }

        static Plan mismatch() {
            return new Plan(Outcome.YEAR_MISMATCH, false, List.of(), false, false);
        }
    }

    /** The grain a stored period has: none, a month or a financial year; null for text that is neither. */
    static Grain grainOf(String period) {
        if (period == null || period.isEmpty()) {
            return Grain.NONE;
        }
        if (FinancialYears.parse(period).isPresent()) {
            return Grain.YEAR;
        }
        try {
            YearMonth.parse(period);
            return period.length() == 7 ? Grain.MONTH : null;
        } catch (DateTimeParseException notAMonth) {
            return null;
        }
    }

    /**
     * The plan for one reference.
     *
     * @param targetPeriod the period of the fill-in that reads, or null
     * @param targetStartMonth the first month of its financial year as it was when it started, or null
     * @param targetHasPlant whether the fill-in that reads has a plant
     * @param sourceGrain how the template that is read keeps its period
     * @param sourceHasPlant whether that template's fill-ins are for a plant
     * @param sourceStartMonth the first month of the financial year to read a year by (the organization's now; each
     *        fill-in found is checked against the month it was started with)
     * @param period which period of the source is meant
     * @param month the month of MONTH (1 to 12)
     * @param monthPosition the month of the period the reading cell stands in (1 to 12), for COLUMN
     */
    static Plan plan(String targetPeriod, Integer targetStartMonth, boolean targetHasPlant, Grain sourceGrain,
            boolean sourceHasPlant, int sourceStartMonth, String period, int month, int monthPosition) {
        Grain target = grainOf(targetPeriod);
        if (target == null || sourceHasPlant && !targetHasPlant) {
            return Plan.none();
        }
        boolean plant = sourceHasPlant;
        boolean chosen = !"DEFAULT".equals(period);
        if (chosen && !(target == Grain.YEAR && sourceGrain == Grain.MONTH)) {
            // A choice of month means something only when a yearly template reads a monthly one.
            return Plan.none();
        }
        return switch (target) {
            case NONE -> new Plan(Outcome.FOUND, plant, List.of(), sourceGrain != Grain.NONE, false);
            case MONTH -> switch (sourceGrain) {
                case MONTH -> new Plan(Outcome.FOUND, plant, List.of(targetPeriod), false, false);
                case YEAR -> new Plan(Outcome.FOUND, plant, List.of(yearOfMonth(targetPeriod, sourceStartMonth)),
                        false, false);
                case NONE -> new Plan(Outcome.FOUND, plant, List.of(), false, false);
            };
            case YEAR -> yearTarget(targetPeriod, targetStartMonth, sourceGrain, plant, period, month, monthPosition);
        };
    }

    private static Plan yearTarget(String targetPeriod, Integer targetStartMonth, Grain sourceGrain, boolean plant,
            String period, int month, int monthPosition) {
        switch (sourceGrain) {
            case YEAR:
                return new Plan(Outcome.FOUND, plant, List.of(targetPeriod), false, false);
            case NONE:
                return new Plan(Outcome.FOUND, plant, List.of(), false, false);
            default:
                break;
        }
        if (targetStartMonth == null || "DEFAULT".equals(period)) {
            return Plan.none();
        }
        int startYear = FinancialYears.parse(targetPeriod).orElse(0);
        return switch (period) {
            case "COLUMN" -> monthPosition < 1 || monthPosition > MONTHS ? Plan.none()
                    : new Plan(Outcome.FOUND, plant, List.of(calendarMonth(startYear, targetStartMonth,
                            monthPosition)), false, false);
            case "MONTH" -> month < 1 || month > MONTHS ? Plan.none()
                    : new Plan(Outcome.FOUND, plant, List.of(calendarMonth(startYear, targetStartMonth, month)),
                            false, false);
            case "YEAR" -> new Plan(Outcome.FOUND, plant, monthsOfYear(startYear, targetStartMonth), false, true);
            default -> Plan.none();
        };
    }

    /**
     * The calendar month that is the k-th month of a financial year: month 1 is the first month of the year, so a year
     * that starts in April has April as month 1 and the March of the next calendar year as month 12.
     */
    static String calendarMonth(int startYear, int startMonth, int k) {
        int offset = startMonth - 1 + k - 1;
        return YearMonth.of(startYear + offset / MONTHS, offset % MONTHS + 1).toString();
    }

    /** The twelve months of a financial year, in order. */
    static List<String> monthsOfYear(int startYear, int startMonth) {
        List<String> months = new ArrayList<>();
        for (int k = 1; k <= MONTHS; k++) {
            months.add(calendarMonth(startYear, startMonth, k));
        }
        return months;
    }

    /** The financial year that holds a month, by the month the year starts in. */
    static String yearOfMonth(String month, int startMonth) {
        return FinancialYears.key(FinancialYears.yearOf(YearMonth.parse(month), startMonth));
    }

    /**
     * Whether a source fill-in found for the plan was started with a financial year that lines up with the reading one.
     *
     * @param targetPeriod the period of the fill-in that reads
     * @param targetStartMonth the start month it was started with
     * @param foundPeriod the period of the source fill-in
     * @param foundStartMonth the start month the source fill-in was started with, or null when it has none
     */
    static boolean yearsLineUp(String targetPeriod, Integer targetStartMonth, String foundPeriod,
            Integer foundStartMonth) {
        Grain target = grainOf(targetPeriod);
        Grain found = grainOf(foundPeriod);
        if (found != Grain.YEAR) {
            return true;
        }
        if (target == Grain.YEAR) {
            return targetStartMonth != null && targetStartMonth.equals(foundStartMonth);
        }
        if (target == Grain.MONTH && foundStartMonth != null) {
            return yearOfMonth(targetPeriod, foundStartMonth).equals(foundPeriod);
        }
        return foundStartMonth != null;
    }
}
