package app.platformapi;

import jakarta.validation.constraints.NotNull;

/**
 * What the server says about one tab (sheet) of a version, for the tab strip under the grid (SH7, ADR-0264). The title
 * is the organization's own text and is never logged.
 *
 * @param key the permanent key of the tab
 * @param title the title of the tab, or absent: the tab is then shown by its key
 * @param fillable false for an information tab: no cell of it is filled in
 * @param reviewer whether the reviewer types in a cell of this tab
 */
public record SheetTabView(@NotNull String key, String title, @NotNull Boolean fillable, @NotNull Boolean reviewer) {
}
