package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One version of a sheet with its grid (Functional track FA3, ADR-0186). The grid is the organization's own text and
 * never prints.
 *
 * @param version the facts about the version
 * @param grid the grid (the schema {@code SheetGrid} of this document)
 * @param print how the first sheet is set up for paper, the description its file and its print view are both made
 *        from (SH3); absent in an answer of an earlier release
 * @param prints how each sheet of the document is set up for paper, by the key of the sheet, in the order of the sheets
 *        (SH7); absent in an answer of an earlier release
 * @param tabs what the server says about each tab, in order, for the tab strip (SH7); absent in an answer of an earlier
 *        release
 */
public record SheetVersionView(@NotNull SheetVersionSummaryView version, @NotNull Map<String, Object> grid,
        SheetPrintView print, Map<String, SheetPrintView> prints, List<SheetTabView> tabs) {

    /** Copies the grid, the page descriptions and the tabs, so that they cannot be changed from outside. */
    public SheetVersionView {
        grid = grid == null ? null : Collections.unmodifiableMap(new LinkedHashMap<>(grid));
        prints = prints == null ? null : Collections.unmodifiableMap(new LinkedHashMap<>(prints));
        tabs = tabs == null ? null : List.copyOf(tabs);
    }

    @Override
    public String toString() {
        return "SheetVersionView[redacted]";
    }
}
