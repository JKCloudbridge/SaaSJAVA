package app.platform.inspection.internal;

import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionView;
import java.time.Instant;
import java.util.List;

/**
 * What a saved dashboard looks like going in and coming out (R3, ADR-0316). The body is the closed shape of a
 * dashboard: a grid of tiles, each naming a saved report by identifier or holding a text, and the filters the dashboard
 * offers with their starting values. It is data, never code and never markup: every text is drawn as text.
 *
 * <p>Every name starts with {@code ReportDashboard}: the contract generator names a schema by its simple class name.
 * The name, the titles, the texts and the starting values are the organization's text: every record prints a marker,
 * so nothing of it reaches a log even when a framework prints a request whole.
 */
public final class ReportDashboardViews {

    private ReportDashboardViews() {
    }

    /**
     * One tile of the grid. The grid has 12 columns; a tile covers {@code w} columns from {@code x} and {@code h} rows
     * from {@code y}, and rows grow as far as the lowest tile needs.
     *
     * @param key the tile's permanent key inside the dashboard, such as {@code t1}
     * @param kind {@code REPORT} (a saved report, run for whoever looks) or {@code TEXT}
     * @param reportId the saved report of a {@code REPORT} tile; none for text
     * @param text the words of a {@code TEXT} tile, drawn as text; none for a report
     * @param style {@code HEADING} or {@code NOTE}, for a {@code TEXT} tile
     * @param title the title shown over a report tile instead of the report's own, or none
     * @param x the first column, from 0
     * @param y the first row, from 0
     * @param w how many columns, 1 to 12
     * @param h how many rows, 1 to 8
     */
    public record ReportDashboardTile(String key, String kind, String reportId, String text, String style,
            String title, Integer x, Integer y, Integer w, Integer h) {

        /** Prints the key and the kind only: the texts are the organization's. */
        @Override
        public String toString() {
            return "ReportDashboardTile[" + key + " " + kind + "]";
        }
    }

    /**
     * A filter the dashboard offers and the values it starts with. The people who look change it for themselves; what
     * they choose is not saved.
     *
     * @param dimension {@code PLANT}, {@code PERIOD} or {@code FORM}, from the list the server names
     * @param plants the plants it starts with ({@code PLANT})
     * @param fromMonth the first month it starts with, {@code yyyy-MM} ({@code PERIOD})
     * @param toMonth the last month it starts with, {@code yyyy-MM} ({@code PERIOD})
     * @param width how many of the twelve columns of the page the filter takes (1 to 12), or null for the usual width
     */
    public record ReportDashboardFilter(String dimension, List<String> plants, String fromMonth, String toMonth,
            Integer width) {

        /** Copies the list; a missing list is empty. */
        public ReportDashboardFilter {
            plants = plants == null ? List.of() : java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(plants));
        }

        /** A filter of the usual width, as every filter was before the width could be chosen. */
        public ReportDashboardFilter(String dimension, List<String> plants, String fromMonth, String toMonth) {
            this(dimension, plants, fromMonth, toMonth, null);
        }

        /** Prints the dimension only: the values are the organization's data. */
        @Override
        public String toString() {
            return "ReportDashboardFilter[" + dimension + "]";
        }
    }

    /**
     * The choices a dashboard keeps.
     *
     * @param formatVersion {@code 1}
     * @param tiles the tiles, at most the bound of {@code platform.reports.dashboards.max-tiles}
     * @param filters the filters offered, each dimension once
     */
    public record ReportDashboardBody(Integer formatVersion, List<ReportDashboardTile> tiles,
            List<ReportDashboardFilter> filters) {

        /** Copies the lists; a missing list is empty. */
        public ReportDashboardBody {
            tiles = tiles == null ? List.of() : java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(tiles));
            filters = filters == null ? List.of() : java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(filters));
        }

        /** Prints a marker: the choices are the organization's. */
        @Override
        public String toString() {
            return "ReportDashboardBody[redacted]";
        }
    }

    /**
     * What a person sends to make or change a dashboard.
     *
     * @param name the name, 1 to 80 characters, unique among what the person sees in the application
     * @param scope {@code PERSONAL} or {@code SHARED}
     * @param definition the choices
     * @param version the version read, required to change one and ignored to make one
     */
    public record ReportDashboardRequest(String name, String scope, ReportDashboardBody definition, Long version) {

        /** Prints a marker: a name is text a person typed. */
        @Override
        public String toString() {
            return "ReportDashboardRequest[redacted]";
        }
    }

    /**
     * What is the Home page of an application (R4 follow-up, ADR-0318).
     *
     * @param dashboardId the dashboard to draw as the Home, or none: the page the application always had
     * @param chosen whether an administrator chose it (false: it is the dashboard its own file flags as Home, or none)
     * @param canChoose whether the caller may choose the Home (the ability to manage application settings)
     * @param version the version of the choice, for a change or for going back to the default; none when nothing was
     *        chosen
     */
    public record ReportDashboardHomeView(String dashboardId, boolean chosen, boolean canChoose, Long version) {
    }

    /**
     * The choice of a Home page.
     *
     * @param dashboardId the shipped or shared dashboard to choose, or none to go back to the default
     * @param version the version read, when a choice exists
     */
    public record ReportDashboardHomeRequest(String dashboardId, Long version) {
    }

    /**
     * A dashboard in a list.
     *
     * @param id the identifier
     * @param name the name
     * @param scope {@code PERSONAL} or {@code SHARED}
     * @param mine whether the person made it
     * @param editable whether the person may change or remove it (the server decides again when they try)
     * @param tiles how many tiles it holds
     * @param version the version
     * @param updatedAt when it last changed
     * @param shipped whether a solution ships it (R4): read only for everyone; a copy is an ordinary dashboard
     * @param home whether it is the Home page of its application (a shipped dashboard may be)
     */
    public record ReportDashboardListView(String id, String name, String scope, boolean mine, boolean editable,
            int tiles, long version, Instant updatedAt, boolean shipped, boolean home) {

        /** A dashboard a person made. */
        public ReportDashboardListView(String id, String name, String scope, boolean mine, boolean editable,
                int tiles, long version, Instant updatedAt) {
            this(id, name, scope, mine, editable, tiles, version, updatedAt, false, false);
        }

        /** Prints the identifier only. */
        @Override
        public String toString() {
            return "ReportDashboardListView[" + id + " v" + version + "]";
        }
    }

    /**
     * One tile as the person who opens the dashboard sees it.
     *
     * @param tile the tile as stored
     * @param state {@code READY} (a text, or a report the person can open), or {@code UNAVAILABLE} (a report that was
     *        removed or that the person cannot open; given only to people who may change the dashboard, so they can
     *        mend it, and never told apart: the same words for both)
     * @param report a {@code READY} report tile's report: its name, its chart, its status for this person (a report
     *        that no longer passes is {@code BROKEN} with its reasons), the version that a run is keyed on
     */
    public record ReportDashboardTileView(ReportDashboardTile tile, String state, ReportDefinitionView report) {

        /** Prints the tile only. */
        @Override
        public String toString() {
            return "ReportDashboardTileView[" + tile + " " + state + "]";
        }
    }

    /**
     * A dashboard opened by a person: the tiles that person may see. A tile whose report they cannot open is left out
     * (D7), unless they may change the dashboard: then it is there as {@code UNAVAILABLE}, so saving never drops it.
     *
     * @param id the identifier
     * @param name the name
     * @param scope {@code PERSONAL} or {@code SHARED}
     * @param mine whether the person made it
     * @param editable whether the person may change or remove it
     * @param formatVersion {@code 1}
     * @param tiles the tiles, in the order they were saved
     * @param filters the filters the dashboard offers and their starting values
     * @param version the version a change must carry
     * @param updatedAt when it last changed
     * @param shipped whether a solution ships it (R4): it cannot be changed or removed by anyone
     */
    public record ReportDashboardOpenView(String id, String name, String scope, boolean mine, boolean editable,
            int formatVersion, List<ReportDashboardTileView> tiles, List<ReportDashboardFilter> filters, long version,
            Instant updatedAt, boolean shipped) {

        /** Copies the lists. */
        public ReportDashboardOpenView {
            tiles = List.copyOf(tiles);
            filters = List.copyOf(filters);
        }

        /** A dashboard a person made. */
        public ReportDashboardOpenView(String id, String name, String scope, boolean mine, boolean editable,
                int formatVersion, List<ReportDashboardTileView> tiles, List<ReportDashboardFilter> filters,
                long version, Instant updatedAt) {
            this(id, name, scope, mine, editable, formatVersion, tiles, filters, version, updatedAt, false);
        }

        /** Prints the identifier only: the name and the choices are the organization's. */
        @Override
        public String toString() {
            return "ReportDashboardOpenView[" + id + " v" + version + "]";
        }
    }

    /**
     * One value a choice filter offers.
     *
     * @param code what is sent back
     * @param label what people read
     */
    public record ReportDashboardOption(String code, String label) {
    }

    /**
     * One filter a dashboard may offer.
     *
     * @param key {@code PLANT} or {@code PERIOD}
     * @param label what people read
     * @param kind {@code CHOICE} (pick values from {@code options}) or {@code MONTH_RANGE} (a first and a last month)
     * @param options the values of a choice filter, the ones the person has something to look at for; none for a range
     */
    public record ReportDashboardFilterView(String key, String label, String kind,
            List<ReportDashboardOption> options) {

        /** Copies the list. */
        public ReportDashboardFilterView {
            options = List.copyOf(options);
        }
    }

    /**
     * The filters a dashboard may offer, from the server: a screen holds no list of them.
     *
     * @param filters the filters, each with the values this person can choose
     * @param maxMonthSpan the most months a period covers
     * @param maxTiles the most tiles of a dashboard
     * @param columns the columns of the grid
     * @param maxTileRows the most rows of one tile
     */
    public record ReportDashboardFiltersView(List<ReportDashboardFilterView> filters, int maxMonthSpan, int maxTiles,
            int columns, int maxTileRows) {

        /** Copies the list. */
        public ReportDashboardFiltersView {
            filters = List.copyOf(filters);
        }
    }
}
