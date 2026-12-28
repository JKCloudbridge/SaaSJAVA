package app.platform.inspection.internal;

import app.platform.inspection.internal.ReportDefinitionViews.ReportChartFamilyView;
import app.platform.inspection.internal.ReportDefinitionViews.ReportChartKindView;
import app.platform.inspection.internal.ReportDefinitionViews.ReportChartKindsView;
import java.util.List;
import java.util.Optional;

/**
 * The closed registry of chart kinds (R2, ADR-0314): which kinds a saved report may be drawn as and what each needs.
 * The browser holds the drawing of each kind, keyed by the key here, and nothing else about them; a test of the browser
 * fails until both sides list the same keys. A new kind is code on both sides, never data. Pure: no database, no
 * setting.
 */
final class ReportChartKinds {

    /** The parts of a chart description a kind may use. */
    static final String AXIS = "AXIS";
    static final String SPLIT = "SPLIT";
    static final String BARS = "BARS";
    static final String LINES = "LINES";
    static final String TARGET = "TARGET";
    static final String VALUE = "VALUE";
    /** The earlier figure, the "of" figure and a second figure a number tile may carry (R4, ADR-0318). */
    static final String COMPARE = "COMPARE";
    static final String WHOLE = "WHOLE";
    static final String EXTRA = "EXTRA";
    /** The numbers at which the colour of a heat map changes (owner, 2026-12-26). */
    static final String BANDS = "BANDS";
    /** A third thing to group by whose value a heat map writes in the cell beside the number (such as "Plan owed"). */
    static final String MARK = "MARK";

    /** The most characters of a title or an axis text. */
    static final int MAX_TEXT_CHARS = 120;
    /** The series colours there are (the tokens {@code --series-1} to {@code --series-6}). */
    static final int SERIES_COLOURS = 6;
    /** The most decimals of a label at a mark. */
    static final int MAX_DECIMALS = 4;
    /** The most numbers at which a heat map changes colour. */
    static final int MAX_BANDS = 3;
    /** The most columns a chart names in one list. */
    static final int MAX_MEASURES = 16;

    /**
     * One kind.
     *
     * @param key the key a description names
     * @param label what people read
     * @param minDimensions the fewest dimension columns the question needs
     * @param maxDimensions the most
     * @param minMeasures the fewest total columns the question needs (calculated measures included)
     * @param maxMeasures the most
     * @param roles the parts of the description the kind uses
     * @param family the section of the chart list the kind is shown under, a key of {@link #FAMILIES}
     */
    record Kind(String key, String label, int minDimensions, int maxDimensions, int minMeasures, int maxMeasures,
            List<String> roles, String family) {
    }

    /** One section of the chart list: its key and the words people read. */
    record Family(String key, String label) {
    }

    /**
     * The sections of the chart list in the order a screen shows them (owner, 2026-12-28). A section that no kind
     * names is still listed, so the screen says "no charts yet" under it; a new kind is placed by naming its family.
     */
    static final List<Family> FAMILIES = List.of(new Family("BAR", "Bar"), new Family("MAPS", "Maps"),
            new Family("LINE", "Line"), new Family("COMBO", "Combo"), new Family("PIE", "Pie charts"),
            new Family("OTHER", "Other"));

    /** The kinds of the first release (owner, 2026-12-20), in the order a gallery shows them. */
    static final List<Kind> ALL = List.of(
            new Kind("ACTUAL_VS_TARGET", "Actual against target", 1, 2, 2, 2, List.of(AXIS, SPLIT, BARS, TARGET),
                    "COMBO"),
            new Kind("BAR", "Bar", 1, 2, 1, MAX_MEASURES, List.of(AXIS, SPLIT, BARS), "BAR"),
            new Kind("LINE", "Line", 1, 2, 1, MAX_MEASURES, List.of(AXIS, SPLIT, LINES), "LINE"),
            // The same description as a bar; the person who looks switches between bars and lines (owner, 2026-12-26).
            new Kind("BAR_OR_LINE", "Bar or line", 1, 2, 1, MAX_MEASURES, List.of(AXIS, SPLIT, BARS),
                    "OTHER"),
            new Kind("STACKED_BAR", "Stacked bar", 1, 2, 1, MAX_MEASURES, List.of(AXIS, SPLIT, BARS),
                    "BAR"),
            // Rows are the series (the split), columns the axis, one total gives the colour (owner, 2026-12-26).
            new Kind("HEAT_MAP", "Heat map", 2, 3, 1, 16, List.of(AXIS, SPLIT, VALUE, BANDS, MARK),
                    "MAPS"),
            // With one thing to group by (the months) the tile shows the latest value and a small line of the
            // earlier ones.
            new Kind("NUMBER_TILE", "Number tile", 0, 1, 1, 4, List.of(VALUE, COMPARE, WHOLE, EXTRA, AXIS),
                    "OTHER"),
            new Kind("TABLE", "Table", 0, 3, 0, MAX_MEASURES, List.of(), "OTHER"));

    private ReportChartKinds() {
    }

    static Optional<Kind> find(String key) {
        return ALL.stream().filter(kind -> kind.key().equals(key)).findFirst();
    }

    /** The registry as the API tells it. */
    static ReportChartKindsView view() {
        return new ReportChartKindsView(ALL.stream().map(kind -> new ReportChartKindView(kind.key(), kind.label(),
                kind.minDimensions(), kind.maxDimensions(), kind.minMeasures(), kind.maxMeasures(),
                kind.roles(), kind.family())).toList(), MAX_TEXT_CHARS, SERIES_COLOURS, MAX_DECIMALS,
                FAMILIES.stream().map(family -> new ReportChartFamilyView(family.key(), family.label())).toList());
    }
}
