package app.platform.inspection.internal;

import app.platform.sheets.FillValueReports.Aggregate;
import app.platform.sheets.FillValueReports.Dimension;
import app.platform.sheets.FillValueReports.Order;
import app.platform.sheets.FillValueReports.Part;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The stages a report question passes before any statement is made (R1, ADR-0308), in the order of the record query
 * engine (ADR-0100) and with the same discipline: <strong>shape</strong>, <strong>fields</strong>,
 * <strong>operators and values</strong>; record security and the statement follow in the engine, which needs the
 * database. The first stage that finds problems answers alone, with all its problems, each a stable code, fixed words
 * and a place made of positions and identifiers. A word that is not one of the engine's own is never repeated back, so
 * a typed text can reach no answer, log or audit record.
 *
 * <p>A field the person may not read is a field that does not exist (ADR-0100 decision 3): the stage that names fields
 * judges the name and the person's right together, so the refusal for a dimension of a header field they may not read
 * is the one for a dimension that is not there.
 *
 * <p>Pure: it reads no database, no setting and no clock.
 */
final class ReportStages {

    /** The stages, in order; a test holds the engine to the list. */
    static final List<String> STAGES = List.of("shape", "fields", "operators and values", "record security", "plan",
            "statement", "execution");

    private static final Pattern LABEL = Pattern.compile("[a-z][a-z0-9]{7,19}");
    private static final Pattern FINANCIAL_YEAR = Pattern.compile("FY([0-9]{4})");
    private static final Pattern NUMBER = Pattern.compile("-?[0-9]{1,28}(\\.[0-9]{1,10})?");
    private static final Pattern TOTAL = Pattern.compile("m([0-9]{1,2})");
    private static final Set<String> STATUSES = Set.of("DRAFT", "SUBMITTED", "RETURNED", "APPROVED");

    private ReportStages() {
    }

    /**
     * One problem.
     *
     * @param code the stable code
     * @param place where: positions and names of the engine's own words
     * @param words the fixed sentence for the person
     */
    record Refusal(String code, String place, String words) {
    }

    /**
     * What the engine knows of one label of the template: every label that was in a Revision in use, with the chain of
     * labels that continue each other taken as one.
     *
     * @param root the identifier of the first label of the chain, which names the group
     * @param members every identifier of the chain, the values are kept under any of them
     * @param name the name of the newest label of the chain
     * @param display the text of the newest label of the chain
     * @param kind {@code CELL}, {@code SERIES} or {@code LIST}
     * @param current whether the Revision in use still has a label of the chain
     * @param ownTotal how the label's reporting details say to total it, or null when they say nothing
     */
    record Family(String root, List<String> members, String name, String display, String kind, boolean current,
            Aggregate ownTotal) {

        /** Prints the identifier only: the other parts are the organization's text. */
        @Override
        public String toString() {
            return "Family[" + root + "]";
        }
    }

    /**
     * The facts the stages judge against.
     *
     * @param families every label family of the template by the identifier of its first label
     * @param readableHeaderFields the fields of the fill-in's header the person may read
     */
    record Facts(Map<String, Family> families, Set<String> readableHeaderFields) {

        Family familyOf(String id) {
            for (Family family : families.values()) {
                if (family.members().contains(id)) {
                    return family;
                }
            }
            return null;
        }
    }

    /** A total after its label and its way of totalling are settled; the scale is 1 or 100 (R1C). */
    record Total(String label, Part part, Aggregate aggregate, int scale) {
    }

    /**
     * A question that passed every stage, in the engine's own terms.
     *
     * @param rows whether it asks for rows
     * @param dimensions the dimensions
     * @param totals the totals
     * @param order the order of the groups
     * @param pageSize the page
     * @param families the label families the question reads
     * @param contexts the plants, or empty for every one
     * @param from the first month, or null
     * @param before the first month that is not read, or null
     * @param years the financial years, or empty
     * @param revisions the Revisions, or empty
     * @param points the points, or empty
     * @param least the smallest number, or null
     * @param most the largest number, or null
     * @param statuses the statuses the person chose, or empty
     * @param signature a short fingerprint of everything above, so a cursor is good only for the same question
     * @param cursor the place the previous page ended, or null
     * @param everyLabel whether the question reads every label of the template
     */
    record Checked(boolean rows, List<Dimension> dimensions, List<Total> totals, List<Order> order, int pageSize,
            List<Family> families, List<String> contexts, LocalDate from, LocalDate before, List<Integer> years,
            List<Integer> revisions, List<String> points, BigDecimal least, BigDecimal most, List<String> statuses,
            String signature, ReportCursor cursor, boolean everyLabel) {
    }

    /**
     * The result of the stages: the problems of the first stage that found any, or the checked question.
     *
     * @param problems the problems, empty when the question passed
     * @param checked the question, or null when there are problems
     */
    record Outcome(List<Refusal> problems, Checked checked) {
    }

    /** Runs the stages. */
    static Outcome check(ReportQuery query, Facts facts, ReportProperties limits) {
        List<Refusal> problems = shape(query, limits);
        if (problems.isEmpty()) {
            problems = fields(query, facts);
        }
        if (!problems.isEmpty()) {
            return new Outcome(problems, null);
        }
        return values(query, facts, limits);
    }

    // ---- shape ----

    private static List<Refusal> shape(ReportQuery query, ReportProperties limits) {
        List<Refusal> problems = new ArrayList<>();
        boolean rows = "ROWS".equals(query.kind());
        if (query.kind() != null && !rows && !"TOTALS".equals(query.kind())) {
            problems.add(new Refusal("unknown_kind", "kind", "Ask for TOTALS or ROWS."));
        }
        if (rows && (!query.dimensions().isEmpty() || !query.measures().isEmpty() || !query.sort().isEmpty())) {
            problems.add(new Refusal("rows_take_no_totals", "kind",
                    "Rows take no dimensions, totals or order; they come in the order of their month."));
        }
        if (!rows && query.measures().isEmpty()) {
            problems.add(new Refusal("no_measure", "measures", "Ask for at least one total."));
        }
        if (query.dimensions().size() > limits.maxDimensions()) {
            problems.add(new Refusal("too_many_dimensions", "dimensions",
                    "At most " + limits.maxDimensions() + " dimensions."));
        }
        if (query.measures().size() > limits.maxMeasures()) {
            problems.add(new Refusal("too_many_measures", "measures", "At most " + limits.maxMeasures() + " totals."));
        }
        if (query.sort().size() > 2) {
            problems.add(new Refusal("too_many_sorts", "sort", "Order by at most two keys."));
        }
        if (new java.util.HashSet<>(query.dimensions()).size() != query.dimensions().size()) {
            problems.add(new Refusal("repeated_dimension", "dimensions", "A dimension is named once."));
        }
        if (query.pageSize() != null && (query.pageSize() < 1 || query.pageSize() > limits.maxPageSize())) {
            problems.add(new Refusal("bad_page_size", "pageSize",
                    "The page is from 1 to " + limits.maxPageSize() + "."));
        }
        ReportQuery.ReportFilters filters = query.filters();
        for (List<?> list : List.of(filters.plants(), filters.financialYears(), filters.labels(),
                filters.revisions(), filters.points(), filters.statuses())) {
            if (list.size() > limits.maxFilterValues()) {
                problems.add(new Refusal("too_many_values", "filters",
                        "A condition has at most " + limits.maxFilterValues() + " values."));
                break;
            }
        }
        return problems;
    }

    // ---- fields: the names, and the person's right to them, together ----

    private static List<Refusal> fields(ReportQuery query, Facts facts) {
        List<Refusal> problems = new ArrayList<>();
        for (int index = 0; index < query.dimensions().size(); index++) {
            String name = query.dimensions().get(index);
            Dimension dimension = dimension(name);
            if (dimension == null || !readable(dimension, facts)) {
                problems.add(new Refusal("unknown_dimension", "dimensions[" + index + "]",
                        "This dimension is not offered."));
            }
        }
        for (int index = 0; index < query.measures().size(); index++) {
            ReportQuery.ReportMeasure measure = query.measures().get(index);
            if (measure.label() != null && facts.familyOf(measure.label()) == null) {
                problems.add(new Refusal("unknown_label", "measures[" + index + "].label",
                        "This template has no such label."));
            }
            if (measure.part() != null && !"VALUE".equals(measure.part()) && !"TARGET".equals(measure.part())) {
                problems.add(new Refusal("unknown_part", "measures[" + index + "].part",
                        "Ask for VALUE or TARGET."));
            }
            if (measure.aggregate() != null && aggregate(measure.aggregate()) == null) {
                problems.add(new Refusal("unknown_aggregate", "measures[" + index + "].aggregate",
                        "This way of totalling is not offered."));
            }
            if (measure.scale() != null && measure.scale() != 1 && measure.scale() != 100) {
                problems.add(new Refusal("unknown_scale", "measures[" + index + "].scale",
                        "The scale is 1 or 100."));
            }
        }
        List<String> offered = new ArrayList<>(query.dimensions());
        for (int index = 0; index < query.measures().size(); index++) {
            offered.add("m" + index);
        }
        for (int index = 0; index < query.sort().size(); index++) {
            if (!offered.contains(query.sort().get(index).key())) {
                problems.add(new Refusal("unknown_sort_key", "sort[" + index + "]",
                        "Order by a dimension or a total of this question."));
            }
        }
        ReportQuery.ReportFilters filters = query.filters();
        for (int index = 0; index < filters.labels().size(); index++) {
            if (facts.familyOf(filters.labels().get(index)) == null) {
                problems.add(new Refusal("unknown_label", "filters.labels[" + index + "]",
                        "This template has no such label."));
            }
        }
        if ((!filters.plants().isEmpty() && !facts.readableHeaderFields().contains(Fills.PLANT))
                || ((filters.fromMonth() != null || filters.toMonth() != null || !filters.financialYears().isEmpty())
                        && !facts.readableHeaderFields().contains(Fills.PERIOD))
                || (!filters.statuses().isEmpty() && !facts.readableHeaderFields().contains(Fills.STATUS))) {
            problems.add(new Refusal("unknown_filter", "filters", "This condition is not offered."));
        }
        return problems;
    }

    private static boolean readable(Dimension dimension, Facts facts) {
        return switch (dimension) {
            case CONTEXT -> facts.readableHeaderFields().contains(Fills.PLANT);
            case MONTH, FINANCIAL_YEAR -> facts.readableHeaderFields().contains(Fills.PERIOD);
            case LABEL, POINT -> true;
        };
    }

    static Dimension dimension(String name) {
        if (name == null) {
            return null;
        }
        return switch (name) {
            case "PLANT" -> Dimension.CONTEXT;
            case "MONTH" -> Dimension.MONTH;
            case "FINANCIAL_YEAR" -> Dimension.FINANCIAL_YEAR;
            case "LABEL" -> Dimension.LABEL;
            case "POINT" -> Dimension.POINT;
            default -> null;
        };
    }

    /** The name the API uses for a dimension. */
    static String name(Dimension dimension) {
        return dimension == Dimension.CONTEXT ? "PLANT" : dimension.name();
    }

    static Aggregate aggregate(String name) {
        if (name == null) {
            return null;
        }
        try {
            return Aggregate.valueOf(name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ---- operators and values ----

    private static Outcome values(ReportQuery query, Facts facts, ReportProperties limits) {
        List<Refusal> problems = new ArrayList<>();
        ReportQuery.ReportFilters filters = query.filters();
        LocalDate from = null;
        LocalDate before = null;
        YearMonth first = month(filters.fromMonth(), "filters.fromMonth", problems);
        YearMonth last = month(filters.toMonth(), "filters.toMonth", problems);
        if (first != null && last != null && first.isAfter(last)) {
            problems.add(new Refusal("month_range", "filters.fromMonth", "The first month is after the last."));
        }
        if (first != null) {
            from = first.atDay(1);
        }
        if (last != null) {
            before = last.plusMonths(1).atDay(1);
        }
        List<Integer> years = new ArrayList<>();
        for (int index = 0; index < filters.financialYears().size(); index++) {
            var matcher = FINANCIAL_YEAR.matcher(String.valueOf(filters.financialYears().get(index)));
            if (matcher.matches()) {
                years.add(Integer.valueOf(matcher.group(1)));
            } else {
                problems.add(new Refusal("bad_financial_year", "filters.financialYears[" + index + "]",
                        "A financial year is written FY2026, named by the year it starts in."));
            }
        }
        for (int index = 0; index < filters.revisions().size(); index++) {
            Integer revision = filters.revisions().get(index);
            if (revision == null || revision < 1 || revision > 100_000) {
                problems.add(new Refusal("bad_revision", "filters.revisions[" + index + "]",
                        "A Revision is a number from 1."));
            }
        }
        for (int index = 0; index < filters.points().size(); index++) {
            String point = filters.points().get(index);
            if (point == null || point.isEmpty() || point.length() > 1_000) {
                problems.add(new Refusal("bad_point", "filters.points[" + index + "]",
                        "A point is a text of up to 1,000 characters."));
            }
        }
        for (int index = 0; index < filters.plants().size(); index++) {
            String plant = filters.plants().get(index);
            if (plant == null || !plant.matches("[A-Za-z0-9_-]{1,40}")) {
                problems.add(new Refusal("bad_plant", "filters.plants[" + index + "]",
                        "A plant is written as it is in the list of locations."));
            }
        }
        for (int index = 0; index < filters.statuses().size(); index++) {
            if (!STATUSES.contains(filters.statuses().get(index))) {
                problems.add(new Refusal("bad_status", "filters.statuses[" + index + "]",
                        "A status is DRAFT, SUBMITTED, RETURNED or APPROVED."));
            }
        }
        BigDecimal least = number(filters.valueFrom(), "filters.valueFrom", problems);
        BigDecimal most = number(filters.valueTo(), "filters.valueTo", problems);
        if (least != null && most != null && least.compareTo(most) > 0) {
            problems.add(new Refusal("number_range", "filters.valueFrom", "The smallest number is above the largest."));
        }
        if (!problems.isEmpty()) {
            return new Outcome(problems, null);
        }

        boolean rows = "ROWS".equals(query.kind());
        List<Dimension> dimensions = query.dimensions().stream().map(ReportStages::dimension).toList();
        List<Family> scope = scope(query, facts, rows);
        if (scope.size() > limits.maxLabels()) {
            return refused("too_many_labels", "filters.labels",
                    "The question reads more than " + limits.maxLabels() + " labels; name the ones you want.");
        }
        List<Total> totals = new ArrayList<>();
        for (int index = 0; index < query.measures().size(); index++) {
            ReportQuery.ReportMeasure measure = query.measures().get(index);
            Aggregate aggregate = settle(measure, index, facts, scope, problems);
            Family family = measure.label() == null ? null : facts.familyOf(measure.label());
            int scale = measure.scale() == null ? 1 : measure.scale();
            if (scale != 1 && (aggregate == Aggregate.COUNT || aggregate == Aggregate.COUNT_DISTINCT)) {
                problems.add(new Refusal("scale_on_count", "measures[" + index + "].scale",
                        "A count takes no scale."));
            }
            totals.add(new Total(family == null ? null : family.root(),
                    "TARGET".equals(measure.part()) ? Part.TARGET : Part.VALUE, aggregate, scale));
        }
        List<Order> order = new ArrayList<>();
        for (int index = 0; index < query.sort().size(); index++) {
            ReportQuery.ReportSort sort = query.sort().get(index);
            var total = TOTAL.matcher(sort.key());
            if (total.matches()) {
                int position = Integer.parseInt(total.group(1));
                if (totals.get(position).aggregate() == null || !totals.get(position).aggregate().ordered()) {
                    problems.add(new Refusal("sort_not_ordered", "sort[" + index + "]",
                            "A group is ordered by a total that is a number."));
                } else {
                    order.add(new Order(null, position, sort.descending()));
                }
            } else {
                // The fields stage let only the dimensions and the totals of this question through.
                order.add(new Order(dimension(sort.key()), null, sort.descending()));
            }
        }
        if (new LinkedHashSet<>(order.stream().map(key -> key.dimension() != null ? key.dimension()
                : (Object) key.measure()).toList()).size() != order.size()) {
            problems.add(new Refusal("repeated_sort_key", "sort", "A key is named once."));
        }
        if (!problems.isEmpty()) {
            return new Outcome(problems, null);
        }
        int pageSize = query.pageSize() == null ? limits.pageSize() : query.pageSize();
        List<String> plants = filters.plants().stream().sorted().distinct().toList();
        List<Integer> sortedYears = years.stream().sorted().distinct().toList();
        List<Integer> revisions = filters.revisions().stream().sorted().distinct().toList();
        List<String> points = filters.points().stream().sorted().distinct().toList();
        List<String> statuses = filters.statuses().stream().sorted().distinct().toList();
        String signature = signature(rows, dimensions, totals, order, scope, plants, from, before, sortedYears,
                revisions, points, least, most, statuses);
        ReportCursor cursor = null;
        if (query.cursor() != null) {
            cursor = ReportCursor.decode(query.cursor()).orElse(null);
            if (cursor == null) {
                return refused("bad_cursor", "cursor", "This place to continue from is not one this server gave.");
            }
            if (!cursor.signature().equals(signature)) {
                return refused("cursor_other_question", "cursor", "This place belongs to another question.");
            }
        }
        return new Outcome(List.of(), new Checked(rows, dimensions, totals, order, pageSize, scope, plants, from,
                before, sortedYears, revisions, points, least, most, statuses, signature, cursor,
                scope.size() == facts.families().size()));
    }

    private static Outcome refused(String code, String place, String words) {
        return new Outcome(List.of(new Refusal(code, place, words)), null);
    }

    /** The label families the question reads. */
    private static List<Family> scope(ReportQuery query, Facts facts, boolean rows) {
        Map<String, Family> chosen = new LinkedHashMap<>();
        for (String id : query.filters().labels()) {
            Family family = facts.familyOf(id);
            chosen.put(family.root(), family);
        }
        boolean every = rows || query.measures().stream().anyMatch(measure -> measure.label() == null);
        if (every && chosen.isEmpty()) {
            facts.families().values().forEach(family -> chosen.put(family.root(), family));
        }
        for (ReportQuery.ReportMeasure measure : query.measures()) {
            if (measure.label() != null) {
                Family family = facts.familyOf(measure.label());
                chosen.put(family.root(), family);
            }
        }
        return List.copyOf(chosen.values());
    }

    /** How a total is made: the way asked, else the way of the label's details, else none and a refusal. */
    private static Aggregate settle(ReportQuery.ReportMeasure measure, int index, Facts facts, List<Family> scope,
            List<Refusal> problems) {
        Aggregate asked = aggregate(measure.aggregate());
        if (asked != null) {
            return asked;
        }
        Set<Aggregate> own = new LinkedHashSet<>();
        boolean missing = false;
        List<Family> read = measure.label() == null ? scope : List.of(facts.familyOf(measure.label()));
        for (Family family : read) {
            if (family.ownTotal() == null) {
                missing = true;
            } else {
                own.add(family.ownTotal());
            }
        }
        String place = "measures[" + index + "].aggregate";
        if (missing || own.isEmpty()) {
            problems.add(new Refusal("no_totalling", place, "Say how to total: the details of the label do not."));
            return null;
        }
        if (own.size() > 1) {
            problems.add(new Refusal("mixed_totalling", place,
                    "The labels are totalled in different ways; say how to total, or ask for one label."));
            return null;
        }
        return own.iterator().next();
    }

    private static YearMonth month(String text, String place, List<Refusal> problems) {
        if (text == null) {
            return null;
        }
        try {
            if (!text.matches("[0-9]{4}-[0-9]{2}")) {
                throw new DateTimeParseException("x", text, 0);
            }
            return YearMonth.parse(text);
        } catch (DateTimeParseException e) {
            problems.add(new Refusal("bad_month", place, "A month is written year-month, for example 2026-05."));
            return null;
        }
    }

    private static BigDecimal number(String text, String place, List<Refusal> problems) {
        if (text == null) {
            return null;
        }
        if (!NUMBER.matcher(text).matches()) {
            problems.add(new Refusal("bad_number", place, "A number is written with digits, for example 12.5."));
            return null;
        }
        return new BigDecimal(text);
    }

    private static String signature(boolean rows, List<Dimension> dimensions, List<Total> totals, List<Order> order,
            List<Family> scope, List<String> plants, LocalDate from, LocalDate before, List<Integer> years,
            List<Integer> revisions, List<String> points, BigDecimal least, BigDecimal most, List<String> statuses) {
        StringBuilder text = new StringBuilder();
        text.append(rows).append('|').append(dimensions).append('|').append(totals).append('|').append(order)
                .append('|').append(scope.stream().map(Family::root).sorted().toList()).append('|').append(plants)
                .append('|').append(from).append('|').append(before).append('|').append(years).append('|')
                .append(revisions).append('|').append(points).append('|').append(least).append('|').append(most)
                .append('|').append(statuses);
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always there", e);
        }
    }

    /** Whether an identifier has the shape of a label's. */
    static boolean isLabelId(String id) {
        return id != null && LABEL.matcher(id).matches();
    }
}
