package app.platform.inspection.internal;

import app.platform.inspection.internal.ReportDefinitionViews.ReportNarrowed;
import app.platform.inspection.internal.ReportDefinitionViews.ReportNarrowing;
import app.platform.inspection.internal.ReportQuery.ReportFilters;
import app.platform.inspection.internal.ReportStages.Refusal;
import app.platformapi.QueryFilterNode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * How the filters of a dashboard combine with what a report already counts (R3, ADR-0316). The one rule: <strong>a
 * dashboard filter adds a condition and never replaces one</strong>. A report made for plants A and B, narrowed by a
 * dashboard to plant C, counts nothing, not "every plant" (in the engine an empty list of plants means every plant, so
 * a careless intersection would turn "nothing in common" into "everything"; here it is {@code noData}).
 *
 * <p>Pure: no database, no setting, no clock. It judges the shape of what the dashboard sends (a refusal is a stable
 * code and fixed words that repeat nothing typed) and combines; whether the person may read the field behind a filter
 * is the stages' work afterwards, so no second rule is written here.
 */
final class DashboardFilters {

    static final String PLANT = "PLANT";
    static final String PERIOD = "PERIOD";

    /** The most plants one dashboard filter names. */
    static final int MAX_PLANTS = 100;

    private static final Pattern PLANT_CODE = Pattern.compile("[A-Za-z0-9_-]{1,40}");
    private static final Pattern MONTH = Pattern.compile("[0-9]{4}-(0[1-9]|1[0-2])");

    private DashboardFilters() {
    }

    /** What a template report is run with, and what the filters did to it. */
    record ForTemplate(ReportFilters filters, ReportNarrowed narrowed) {
    }

    /** What an object report is asked with, and what the filters did to it. */
    record ForObject(QueryFilterNode filter, ReportNarrowed narrowed) {
    }

    /** Whether the run asks for any filter at all. */
    static boolean asked(ReportNarrowing narrowing) {
        return narrowing != null && (!narrowing.plants().isEmpty() || narrowing.fromMonth() != null
                || narrowing.toMonth() != null);
    }

    /** The problems of what a dashboard sent; empty when it can be combined. Places start with {@code narrowing}. */
    static List<Refusal> check(ReportNarrowing narrowing, int maxMonthSpan) {
        List<Refusal> problems = new ArrayList<>();
        if (narrowing == null) {
            return problems;
        }
        if (narrowing.plants().size() > MAX_PLANTS) {
            problems.add(new Refusal("narrow_plants", "narrowing.plants",
                    "A filter names at most " + MAX_PLANTS + " plants."));
        }
        for (int index = 0; index < Math.min(narrowing.plants().size(), MAX_PLANTS); index++) {
            String plant = narrowing.plants().get(index);
            if (plant == null || !PLANT_CODE.matcher(plant).matches()) {
                problems.add(new Refusal("narrow_plant", "narrowing.plants[" + index + "]",
                        "A plant is written as it is in the list of locations."));
            }
        }
        boolean from = narrowing.fromMonth() != null;
        boolean to = narrowing.toMonth() != null;
        if (from != to) {
            problems.add(new Refusal("narrow_period_both", "narrowing.fromMonth",
                    "Choose the first and the last month."));
        }
        boolean fromFine = !from || month(narrowing.fromMonth()) != null;
        boolean toFine = !to || month(narrowing.toMonth()) != null;
        if (!fromFine) {
            problems.add(new Refusal("narrow_month", "narrowing.fromMonth", "A month is written yyyy-MM."));
        }
        if (!toFine) {
            problems.add(new Refusal("narrow_month", "narrowing.toMonth", "A month is written yyyy-MM."));
        }
        if (from && to && fromFine && toFine) {
            YearMonth first = month(narrowing.fromMonth());
            YearMonth last = month(narrowing.toMonth());
            if (first.isAfter(last)) {
                problems.add(new Refusal("narrow_range", "narrowing.fromMonth",
                        "The first month is after the last."));
            } else if (months(first, last) > maxMonthSpan) {
                problems.add(new Refusal("narrow_span", "narrowing.toMonth",
                        "A period covers at most " + maxMonthSpan + " months."));
            }
        }
        return problems;
    }

    /**
     * Combines the filters with the conditions of a template report. A filter whose dimension the report does not offer
     * to this person is not applied and is named in {@code notApplied}.
     */
    static ForTemplate forTemplate(ReportFilters base, ReportNarrowing narrowing, boolean plantOffered,
            boolean periodOffered) {
        List<String> applied = new ArrayList<>();
        List<String> notApplied = new ArrayList<>();
        List<String> plants = base.plants();
        String from = base.fromMonth();
        String to = base.toMonth();
        boolean none = false;
        if (!narrowing.plants().isEmpty()) {
            if (plantOffered) {
                applied.add(PLANT);
                List<String> asked = narrowing.plants().stream().distinct().toList();
                plants = base.plants().isEmpty() ? asked : base.plants().stream().filter(asked::contains).distinct()
                        .toList();
                none = plants.isEmpty();
            } else {
                notApplied.add(PLANT);
            }
        }
        if (narrowing.fromMonth() != null) {
            if (periodOffered) {
                applied.add(PERIOD);
                from = from == null || narrowing.fromMonth().compareTo(from) > 0 ? narrowing.fromMonth() : from;
                to = to == null || narrowing.toMonth().compareTo(to) < 0 ? narrowing.toMonth() : to;
                none = none || from.compareTo(to) > 0;
            } else {
                notApplied.add(PERIOD);
            }
        }
        // When nothing is in common the question is kept as it was: it is not run, and an empty list of plants would
        // mean "every plant" to the engine.
        ReportFilters filters = none ? base : new ReportFilters(plants, from, to, base.financialYears(),
                base.labels(), base.revisions(), base.points(), base.statuses(), base.valueFrom(), base.valueTo());
        return new ForTemplate(filters, new ReportNarrowed(applied, notApplied, none));
    }

    /**
     * Combines the filters with the filter of an object report: an AND of the report's own filter and the plant and the
     * months of the dashboard, on the two fields a monthly fill-in has. Both are applied only where the object has the
     * field for this person.
     */
    static ForObject forObject(QueryFilterNode base, ReportNarrowing narrowing, boolean plantField,
            boolean periodField) {
        List<String> applied = new ArrayList<>();
        List<String> notApplied = new ArrayList<>();
        List<QueryFilterNode> items = new ArrayList<>();
        if (base != null) {
            items.add(base);
        }
        if (!narrowing.plants().isEmpty()) {
            if (plantField) {
                applied.add(PLANT);
                items.add(new QueryFilterNode("IN", null, Fills.PLANT, List.copyOf(
                        narrowing.plants().stream().distinct().toList())));
            } else {
                notApplied.add(PLANT);
            }
        }
        if (narrowing.fromMonth() != null) {
            if (periodField) {
                applied.add(PERIOD);
                List<Object> months = new ArrayList<>();
                YearMonth last = month(narrowing.toMonth());
                for (YearMonth at = month(narrowing.fromMonth()); !at.isAfter(last); at = at.plusMonths(1)) {
                    months.add(at.toString());
                }
                items.add(new QueryFilterNode("IN", null, Fills.PERIOD, months));
            } else {
                notApplied.add(PERIOD);
            }
        }
        QueryFilterNode filter = items.isEmpty() ? null : items.size() == 1 ? items.get(0)
                : new QueryFilterNode("AND", items, null, null);
        return new ForObject(filter, new ReportNarrowed(applied, notApplied, false));
    }

    /** What every filter was asked of a report that none can narrow (the approval requests). */
    static ReportNarrowed notNarrowable(ReportNarrowing narrowing) {
        List<String> notApplied = new ArrayList<>();
        if (!narrowing.plants().isEmpty()) {
            notApplied.add(PLANT);
        }
        if (narrowing.fromMonth() != null) {
            notApplied.add(PERIOD);
        }
        return new ReportNarrowed(List.of(), notApplied, false);
    }

    private static YearMonth month(String text) {
        return text != null && MONTH.matcher(text).matches() ? YearMonth.parse(text) : null;
    }

    private static long months(YearMonth first, YearMonth last) {
        return java.time.temporal.ChronoUnit.MONTHS.between(first, last) + 1;
    }
}
