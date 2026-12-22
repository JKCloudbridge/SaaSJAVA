package app.platformapi;

import jakarta.validation.constraints.NotNull;

/**
 * What the server says about one tab of a fill-in, for the tab strip (SH7, ADR-0264): the screen shows it and decides
 * nothing. The counts follow the cells as they are stored now, so they change after every save. The title is the
 * organization's own text and is never logged.
 *
 * @param key the permanent key of the tab
 * @param title the title of the tab, or absent: the tab is then shown by its key
 * @param fillable false for an information tab: nothing in it is filled in, and Submit never asks about it
 * @param requiredEmpty how many required cells of this tab still hold no value, the ones Submit would ask for (a
 *        sheet where the filler adds the rows and has no row yet counts as one); 0 for an information tab
 * @param reviewer whether the reviewer types in a cell of this tab
 * @param editable whether the caller may type in this tab as the fill-in stands now: false when the whole fill-in
 *        is read only, for an information tab, and for a tab that holds no cell of the class the caller writes.
 *        Presentation only: every save is decided again by the server
 * @param note why the tab is read only when the reason is the tab's own (an information tab, or a tab meant for the
 *        other person); absent otherwise
 */
public record SheetFillTabView(@NotNull String key, String title, @NotNull Boolean fillable,
        @NotNull Integer requiredEmpty, @NotNull Boolean reviewer, @NotNull Boolean editable, String note) {
}
