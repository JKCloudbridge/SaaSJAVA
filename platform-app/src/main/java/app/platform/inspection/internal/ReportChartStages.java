package app.platform.inspection.internal;

import app.platform.inspection.internal.ReportChartKinds.Kind;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionChart;
import app.platform.inspection.internal.ReportStages.Refusal;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What the chart part of a saved report must be (R2, ADR-0314): a kind of the registry, columns that the question
 * really has and of the right sort, the right number of them for the kind, titles within bounds and a colour that is
 * one of the six tokens. The chart is data that a screen draws as text and as shapes; nothing here is run, and no word
 * of the chart is ever repeated in a refusal: every refusal is a stable code and fixed words, so a typed title can
 * reach no answer, log or audit record. Pure: no database, no setting, no clock.
 */
final class ReportChartStages {

    /** One column of the answer a question gives, as the chart names it. */
    record Column(String name, boolean dimension) {
    }

    private static final String PLACE = "definition.chart";
    private static final String HEAT_MAP = "HEAT_MAP";
    private static final String NUMBER_TILE = "NUMBER_TILE";
    /** A band is a plain number: digits, an optional minus and up to four decimals; never a typed word. */
    private static final Pattern BAND = Pattern.compile("-?\\d{1,12}(\\.\\d{1,4})?");

    private ReportChartStages() {
    }

    /** The problems of the chart; empty for no chart or one that passes. Every place starts with the chart. */
    static List<Refusal> check(ReportDefinitionChart chart, List<Column> columns) {
        List<Refusal> problems = new ArrayList<>();
        if (chart == null) {
            return problems;
        }
        Kind kind = ReportChartKinds.find(chart.kind()).orElse(null);
        if (kind == null) {
            problems.add(refusal("chart_kind", "kind", "Choose a kind of chart from the list."));
            return problems;
        }
        text(problems, "title", chart.title());
        text(problems, "subtitle", chart.subtitle());
        text(problems, "xTitle", chart.xTitle());
        text(problems, "yTitle", chart.yTitle());
        if (chart.decimals() != null && (chart.decimals() < 0 || chart.decimals() > ReportChartKinds.MAX_DECIMALS)) {
            problems.add(refusal("chart_decimals", "decimals", "Labels show 0 to " + ReportChartKinds.MAX_DECIMALS
                    + " decimals."));
        }
        long dimensions = columns.stream().filter(Column::dimension).count();
        long measures = columns.size() - dimensions;
        if (dimensions < kind.minDimensions() || dimensions > kind.maxDimensions()) {
            problems.add(refusal("chart_dimensions", "kind", "This kind of chart groups by "
                    + range(kind.minDimensions(), kind.maxDimensions()) + " things."));
        }
        if (measures < kind.minMeasures() || measures > kind.maxMeasures()) {
            problems.add(refusal("chart_measures", "kind", "This kind of chart draws "
                    + range(kind.minMeasures(), kind.maxMeasures()) + " totals."));
        }
        Set<String> dimensionNames = new HashSet<>();
        Set<String> totalNames = new HashSet<>();
        for (Column column : columns) {
            (column.dimension() ? dimensionNames : totalNames).add(column.name());
        }
        roles(problems, kind, chart);
        if (NUMBER_TILE.equals(kind.key()) && dimensions == 1 && chart.axis() == null) {
            problems.add(refusal("chart_role_missing", "axis",
                    "A number tile that groups by something names it as its axis."));
        }
        if (HEAT_MAP.equals(kind.key()) && chart.split() == null) {
            problems.add(refusal("chart_role_missing", "split", "This kind of chart needs that."));
        }
        bands(problems, chart.bands());
        if (HEAT_MAP.equals(kind.key()) && dimensions == 3 && chart.mark() == null) {
            problems.add(refusal("chart_role_missing", "mark", "This kind of chart needs that."));
        }
        named(problems, "axis", chart.axis(), dimensionNames);
        named(problems, "split", chart.split(), dimensionNames);
        named(problems, "mark", chart.mark(), dimensionNames);
        if (chart.mark() != null && (chart.mark().equals(chart.axis()) || chart.mark().equals(chart.split()))) {
            problems.add(refusal("chart_mark", "mark",
                    "The mark is a third thing to group by, not the axis or the series."));
        }
        if (chart.axis() != null && chart.axis().equals(chart.split())) {
            problems.add(refusal("chart_axis_split", "split", "The axis and the series cannot be the same thing."));
        }
        List<String> drawn = new ArrayList<>();
        list(problems, "bars", chart.bars(), totalNames, drawn);
        list(problems, "lines", chart.lines(), totalNames, drawn);
        named(problems, "target", chart.target(), totalNames);
        named(problems, "value", chart.value(), totalNames);
        named(problems, "compare", chart.compare(), totalNames);
        named(problems, "whole", chart.whole(), totalNames);
        named(problems, "extra", chart.extra(), totalNames);
        for (String more : new String[] {chart.compare(), chart.whole(), chart.extra()}) {
            if (more != null) {
                drawn.add(more);
            }
        }
        if (chart.target() != null) {
            drawn.add(chart.target());
        }
        if (chart.value() != null) {
            drawn.add(chart.value());
        }
        if (new HashSet<>(drawn).size() != drawn.size()) {
            problems.add(refusal("chart_repeat", "bars", "A total is drawn once."));
        }
        if (chart.split() != null && !HEAT_MAP.equals(kind.key())) {
            boolean actual = "ACTUAL_VS_TARGET".equals(kind.key());
            int count = chart.bars().size() + chart.lines().size();
            if (actual ? chart.bars().size() != 1 : count != 1) {
                problems.add(refusal("chart_split_measures", "split",
                        "When the series are made by a thing to group by, one total is drawn."));
            }
        } else if ("ACTUAL_VS_TARGET".equals(kind.key()) && chart.bars().size() != 1) {
            problems.add(refusal("chart_bars_count", "bars", "Actual against target has one total as bars."));
        }
        colours(problems, chart.colours(), totalNames);
        titles(problems, chart.titles(), columns);
        return problems;
    }

    private static void roles(List<Refusal> problems, Kind kind, ReportDefinitionChart chart) {
        // A number tile has an axis only when it groups by something: then the dimension is named (checked in check).
        role(problems, kind, ReportChartKinds.AXIS, "axis", chart.axis() != null, !NUMBER_TILE.equals(kind.key()));
        role(problems, kind, ReportChartKinds.SPLIT, "split", chart.split() != null, false);
        role(problems, kind, ReportChartKinds.BARS, "bars", !chart.bars().isEmpty(), true);
        role(problems, kind, ReportChartKinds.LINES, "lines", !chart.lines().isEmpty(), true);
        role(problems, kind, ReportChartKinds.TARGET, "target", chart.target() != null, true);
        role(problems, kind, ReportChartKinds.VALUE, "value", chart.value() != null, true);
        role(problems, kind, ReportChartKinds.COMPARE, "compare", chart.compare() != null, false);
        role(problems, kind, ReportChartKinds.WHOLE, "whole", chart.whole() != null, false);
        role(problems, kind, ReportChartKinds.EXTRA, "extra", chart.extra() != null, false);
        role(problems, kind, ReportChartKinds.BANDS, "bands", !chart.bands().isEmpty(), false);
        role(problems, kind, ReportChartKinds.MARK, "mark", chart.mark() != null, false);
    }

    /** One to {@link ReportChartKinds#MAX_BANDS} plain numbers, each higher than the one before. */
    private static void bands(List<Refusal> problems, List<String> bands) {
        if (bands.isEmpty()) {
            return;
        }
        boolean fine = bands.size() <= ReportChartKinds.MAX_BANDS;
        BigDecimal before = null;
        for (int index = 0; fine && index < bands.size(); index++) {
            String band = bands.get(index);
            if (band == null || !BAND.matcher(band).matches()) {
                fine = false;
            } else {
                BigDecimal now = new BigDecimal(band);
                fine = before == null || now.compareTo(before) > 0;
                before = now;
            }
        }
        if (!fine) {
            problems.add(refusal("chart_bands", "bands", "Bands are 1 to " + ReportChartKinds.MAX_BANDS
                    + " plain numbers, each higher than the one before."));
        }
    }

    private static void role(List<Refusal> problems, Kind kind, String role, String part, boolean present,
            boolean required) {
        boolean used = kind.roles().contains(role);
        if (present && !used) {
            problems.add(refusal("chart_role_unused", part, "This kind of chart does not use that."));
        } else if (!present && used && required) {
            problems.add(refusal("chart_role_missing", part, "This kind of chart needs that."));
        }
    }

    private static void named(List<Refusal> problems, String part, String name, Set<String> allowed) {
        if (name != null && !allowed.contains(name)) {
            problems.add(refusal("chart_column", part, "Choose a column the report has, of the right sort."));
        }
    }

    private static void list(List<Refusal> problems, String part, List<String> names, Set<String> allowed,
            List<String> drawn) {
        if (names.size() > ReportChartKinds.MAX_MEASURES) {
            problems.add(refusal("chart_column", part, "Too many totals are drawn."));
            return;
        }
        for (int index = 0; index < names.size(); index++) {
            String name = names.get(index);
            if (name == null || !allowed.contains(name)) {
                problems.add(refusal("chart_column", part + "[" + index + "]",
                        "Choose a column the report has, of the right sort."));
            } else {
                drawn.add(name);
            }
        }
    }

    private static void colours(List<Refusal> problems, Map<String, Integer> colours, Set<String> totals) {
        for (Map.Entry<String, Integer> colour : colours.entrySet()) {
            Integer token = colour.getValue();
            if (colour.getKey() == null || !totals.contains(colour.getKey()) || token == null || token < 1
                    || token > ReportChartKinds.SERIES_COLOURS) {
                problems.add(refusal("chart_colour", "colours", "A colour is a number from 1 to "
                        + ReportChartKinds.SERIES_COLOURS + " given to a total of the report."));
                return;
            }
        }
    }

    /** The words given to columns (B2): each names a column of the report and is a text of the same bounds as a title. */
    private static void titles(List<Refusal> problems, Map<String, String> titles, List<Column> columns) {
        if (titles.isEmpty()) {
            return;
        }
        Set<String> names = new HashSet<>();
        for (Column column : columns) {
            names.add(column.name());
        }
        for (Map.Entry<String, String> entry : titles.entrySet()) {
            String text = entry.getValue();
            boolean fine = entry.getKey() != null && names.contains(entry.getKey()) && text != null
                    && !text.isEmpty() && text.equals(text.strip()) && text.length() <= ReportChartKinds.MAX_TEXT_CHARS
                    && text.chars().noneMatch(c -> Character.isISOControl(c)
                            || Character.getType(c) == Character.FORMAT);
            if (!fine) {
                problems.add(refusal("chart_titles", "titles", "A column is renamed with 1 to "
                        + ReportChartKinds.MAX_TEXT_CHARS + " characters, no space at either end, and only a column "
                        + "of the report is renamed."));
                return;
            }
        }
    }

    private static void text(List<Refusal> problems, String part, String text) {
        if (text == null) {
            return;
        }
        boolean fine = !text.isEmpty() && text.equals(text.strip()) && text.length() <= ReportChartKinds.MAX_TEXT_CHARS
                && text.chars().noneMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT);
        if (!fine) {
            problems.add(refusal("chart_text", part, "A text is 1 to " + ReportChartKinds.MAX_TEXT_CHARS
                    + " characters with no space at either end."));
        }
    }

    private static String range(int least, int most) {
        return least == most ? Integer.toString(least) : least + " to " + most;
    }

    private static Refusal refusal(String code, String part, String words) {
        return new Refusal(code, PLACE + "." + part, words);
    }
}
