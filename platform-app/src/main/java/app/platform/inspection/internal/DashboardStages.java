package app.platform.inspection.internal;

import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardBody;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardFilter;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardTile;
import app.platform.inspection.internal.ReportDefinitionViews.ReportNarrowing;
import app.platform.inspection.internal.ReportStages.Refusal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * What a saved dashboard must be (R3, ADR-0316): a closed shape, judged before anything is stored or drawn. A name, a
 * scope, a format; at most so many tiles, each with a permanent key, a kind, its own parts and no others, a place
 * inside the twelve columns that no other tile covers; filters from the list the server names, each once, with
 * starting values of the shape a run accepts. Nothing in it is ever run and nothing is put into markup: a text is
 * drawn as text.
 *
 * <p>Every refusal is a stable code with fixed words and a place under {@code definition}, and no word that was typed
 * is repeated, so a typed name, title or text can reach no answer, log or audit record. Pure: no database, no clock.
 * Whether a tile's report exists and may be opened by the saver is judged by the service, not here.
 */
final class DashboardStages {

    /** The columns of the grid. */
    static final int COLUMNS = 12;
    /** The most rows one tile covers. */
    static final int MAX_TILE_ROWS = 8;
    /** The first row a tile may not start at. */
    static final int MAX_ROW = 200;
    /** The one format a dashboard is written in. */
    static final int FORMAT = 1;

    static final String REPORT = "REPORT";
    static final String TEXT = "TEXT";
    static final String HEADING = "HEADING";
    static final String NOTE = "NOTE";

    /** Every code this class (and the filters it uses) can refuse with; the hostile corpus has a line for each. */
    static final List<String> CODES = List.of("dash_name", "dash_scope", "dash_missing", "dash_format",
            "dash_tiles_many", "dash_tile_missing", "dash_tile_key", "dash_tile_key_repeat", "dash_tile_kind",
            "dash_tile_report", "dash_tile_extra", "dash_tile_text", "dash_tile_style", "dash_tile_title",
            "dash_tile_position", "dash_tile_size", "dash_tile_edge", "dash_tile_overlap", "dash_filter_dimension",
            "dash_filter_repeat", "dash_filter_extra", "dash_filter_width", "narrow_plants", "narrow_plant",
            "narrow_period_both",
            "narrow_month", "narrow_range", "narrow_span");

    private static final int MOST_NAME = 80;
    private static final int MOST_HEADING = 120;
    private static final int MOST_NOTE = 400;
    private static final Pattern KEY = Pattern.compile("[a-z][a-z0-9]{0,9}");
    private static final Set<String> DIMENSIONS = Set.of(DashboardFilters.PLANT, DashboardFilters.PERIOD,
            DashboardFilters.FORM, DashboardFilters.WINDOW, DashboardFilters.LOCATION, DashboardFilters.DEPARTMENT,
            DashboardFilters.KIND, DashboardFilters.STANDARD, DashboardFilters.STATUS);

    private DashboardStages() {
    }

    /**
     * The problems of a dashboard; empty when it passes. Every place starts with {@code name}, {@code scope} or
     * {@code definition}.
     */
    static List<Refusal> check(String name, String scope, ReportDashboardBody body, DashboardProperties limits) {
        List<Refusal> problems = new ArrayList<>();
        if (name == null || !plain(name.strip(), MOST_NAME)) {
            problems.add(new Refusal("dash_name", "name", "Give the dashboard a name of 1 to " + MOST_NAME
                    + " characters."));
        }
        if (!"PERSONAL".equals(scope) && !"SHARED".equals(scope)) {
            problems.add(new Refusal("dash_scope", "scope", "Choose PERSONAL or SHARED."));
        }
        if (body == null) {
            problems.add(new Refusal("dash_missing", "definition", "Send the choices of the dashboard."));
            return problems;
        }
        if (body.formatVersion() == null || body.formatVersion() != FORMAT) {
            problems.add(new Refusal("dash_format", "definition.formatVersion",
                    "The format of a dashboard is " + FORMAT + "."));
        }
        tiles(problems, body.tiles(), limits);
        filters(problems, body.filters(), limits);
        return problems;
    }

    private static void tiles(List<Refusal> problems, List<ReportDashboardTile> tiles, DashboardProperties limits) {
        if (tiles.size() > limits.maxTiles()) {
            problems.add(new Refusal("dash_tiles_many", "definition.tiles", "A dashboard holds at most "
                    + limits.maxTiles() + " tiles."));
            return;
        }
        Set<String> keys = new HashSet<>();
        List<Integer> placed = new ArrayList<>();
        for (int index = 0; index < tiles.size(); index++) {
            ReportDashboardTile tile = tiles.get(index);
            String place = "definition.tiles[" + index + "]";
            if (tile == null) {
                problems.add(new Refusal("dash_tile_missing", place, "A tile is not empty."));
                continue;
            }
            if (tile.key() == null || !KEY.matcher(tile.key()).matches()) {
                problems.add(new Refusal("dash_tile_key", place + ".key",
                        "A tile's key is a lower-case letter and up to nine letters or digits."));
            } else if (!keys.add(tile.key())) {
                problems.add(new Refusal("dash_tile_key_repeat", place + ".key", "Each tile has its own key."));
            }
            kind(problems, tile, place);
            if (geometry(problems, tile, place)) {
                placed.add(index);
            }
        }
        overlaps(problems, tiles, placed);
    }

    private static void kind(List<Refusal> problems, ReportDashboardTile tile, String place) {
        if (REPORT.equals(tile.kind())) {
            boolean id = false;
            if (tile.reportId() != null) {
                try {
                    UUID.fromString(tile.reportId());
                    id = tile.reportId().length() == 36;
                } catch (IllegalArgumentException e) {
                    id = false;
                }
            }
            if (!id) {
                problems.add(new Refusal("dash_tile_report", place + ".reportId", "Choose a saved report."));
            }
            if (tile.text() != null || tile.style() != null) {
                problems.add(new Refusal("dash_tile_extra", place, "A report tile has no text of its own."));
            }
            if (tile.title() != null && (!plain(tile.title(), MOST_NAME) || !tile.title().equals(
                    tile.title().strip()))) {
                problems.add(new Refusal("dash_tile_title", place + ".title", "A title is 1 to " + MOST_NAME
                        + " characters with no space at either end."));
            }
        } else if (TEXT.equals(tile.kind())) {
            boolean heading = HEADING.equals(tile.style());
            if (!heading && !NOTE.equals(tile.style())) {
                problems.add(new Refusal("dash_tile_style", place + ".style", "Choose HEADING or NOTE."));
            }
            int most = heading ? MOST_HEADING : MOST_NOTE;
            if (tile.text() == null || !plain(tile.text(), most) || !tile.text().equals(tile.text().strip())) {
                problems.add(new Refusal("dash_tile_text", place + ".text", "A text is 1 to " + most
                        + " characters with no space at either end."));
            }
            if (tile.reportId() != null || tile.title() != null) {
                problems.add(new Refusal("dash_tile_extra", place, "A text tile names no report and has no title."));
            }
        } else {
            problems.add(new Refusal("dash_tile_kind", place + ".kind", "Choose REPORT or TEXT."));
        }
    }

    /** Judges where a tile is; true when it has a place that can be compared with the others. */
    private static boolean geometry(List<Refusal> problems, ReportDashboardTile tile, String place) {
        boolean fine = true;
        if (tile.x() == null || tile.y() == null || tile.x() < 0 || tile.x() >= COLUMNS || tile.y() < 0
                || tile.y() >= MAX_ROW) {
            problems.add(new Refusal("dash_tile_position", place, "A tile starts in column 1 to " + COLUMNS
                    + " and in a row that exists."));
            fine = false;
        }
        if (tile.w() == null || tile.h() == null || tile.w() < 1 || tile.w() > COLUMNS || tile.h() < 1
                || tile.h() > MAX_TILE_ROWS) {
            problems.add(new Refusal("dash_tile_size", place, "A tile is 1 to " + COLUMNS + " columns wide and 1 to "
                    + MAX_TILE_ROWS + " rows high."));
            fine = false;
        }
        if (fine && tile.x() + tile.w() > COLUMNS) {
            problems.add(new Refusal("dash_tile_edge", place, "A tile stays inside the " + COLUMNS + " columns."));
            fine = false;
        }
        return fine;
    }

    private static void overlaps(List<Refusal> problems, List<ReportDashboardTile> tiles, List<Integer> placed) {
        for (int later = 1; later < placed.size(); later++) {
            ReportDashboardTile one = tiles.get(placed.get(later));
            for (int earlier = 0; earlier < later; earlier++) {
                ReportDashboardTile other = tiles.get(placed.get(earlier));
                if (one.x() < other.x() + other.w() && other.x() < one.x() + one.w()
                        && one.y() < other.y() + other.h() && other.y() < one.y() + one.h()) {
                    problems.add(new Refusal("dash_tile_overlap", "definition.tiles[" + placed.get(later) + "]",
                            "A tile does not cover another."));
                    break;
                }
            }
        }
    }

    private static void filters(List<Refusal> problems, List<ReportDashboardFilter> filters,
            DashboardProperties limits) {
        Set<String> seen = new HashSet<>();
        for (int index = 0; index < filters.size(); index++) {
            ReportDashboardFilter filter = filters.get(index);
            String place = "definition.filters[" + index + "]";
            if (filter == null || filter.dimension() == null || !DIMENSIONS.contains(filter.dimension())) {
                problems.add(new Refusal("dash_filter_dimension", place + ".dimension",
                        "Choose a filter from the list the server gives."));
                continue;
            }
            if (!seen.add(filter.dimension())) {
                problems.add(new Refusal("dash_filter_repeat", place + ".dimension", "Each filter is offered once."));
            }
            if (filter.width() != null && (filter.width() < 1 || filter.width() > COLUMNS)) {
                problems.add(new Refusal("dash_filter_width", place + ".width", "A filter is 1 to " + COLUMNS
                        + " columns wide."));
            }
            boolean plant = DashboardFilters.PLANT.equals(filter.dimension());
            // A document filter and a single pick start with nothing chosen (the server fills a default when it is
            // asked).
            boolean form = DashboardFilters.FORM.equals(filter.dimension())
                    || DashboardFilters.PICKS.contains(filter.dimension());
            boolean months = filter.fromMonth() != null || filter.toMonth() != null;
            if (form ? months || !filter.plants().isEmpty() : plant ? months : !filter.plants().isEmpty()) {
                String words = form ? "A document filter and a single pick start with nothing chosen."
                        : plant ? "A plant filter starts with plants only."
                        : "A period filter starts with months only.";
                problems.add(new Refusal("dash_filter_extra", place, words));
                continue;
            }
            for (Refusal problem : DashboardFilters.check(new ReportNarrowing(filter.plants(), filter.fromMonth(),
                    filter.toMonth()), limits.maxMonthSpan())) {
                problems.add(new Refusal(problem.code(), place + problem.place().substring("narrowing".length()),
                        problem.words()));
            }
        }
    }

    /** A text of 1 to {@code most} characters with no control and no invisible formatting character. */
    private static boolean plain(String text, int most) {
        return text != null && !text.isEmpty() && text.length() <= most && text.chars().noneMatch(
                c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT);
    }

    /** The reports a dashboard names, in tile order, each once. */
    static List<UUID> reportsOf(ReportDashboardBody body) {
        List<UUID> ids = new ArrayList<>();
        for (ReportDashboardTile tile : body.tiles()) {
            if (tile != null && REPORT.equals(tile.kind()) && tile.reportId() != null) {
                UUID id = UUID.fromString(tile.reportId());
                if (!ids.contains(id)) {
                    ids.add(id);
                }
            }
        }
        return ids;
    }
}
