package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * One sheet (tab) of the document an uploaded workbook made, with what was found in its worksheet (SH7, ADR-0264).
 * The title is the name of the worksheet: text of the organization, shown to the person and never logged.
 *
 * @param key the permanent key the sheet was given: {@code main} for the first, then {@code t2}, {@code t3} and so on
 * @param title the name of the worksheet, or absent when it cannot be used as the title of a sheet
 * @param worksheet the number of the worksheet among the visible ones, counted from zero
 * @param dimension 2 when the sheet names its rows, 1 when the person who fills it in adds them
 * @param columns the columns of the sheet
 * @param rows the named rows of the sheet (0 when the filler adds the rows)
 * @param mergedAreas the merged areas that came in
 * @param firstRowLabels whether the first row names the columns in this sheet
 * @param firstRowIsTitle whether the first row of its table is a title
 * @param embeddedFilePlaces the cells where an embedded file stood that did not become an attachment cell, at most a
 *         hundred
 * @param unplacedBoxPlaces the cells where a check box stood that could not be made part of a cell, at most a hundred
 * @param chartsLeftOut the charts of this worksheet that were not brought in (SE-5); a count, never a name or a text
 */
public record SheetImportTabView(@NotNull String key, String title, @NotNull Integer worksheet,
        @NotNull Integer dimension, @NotNull Integer columns, @NotNull Integer rows, @NotNull Integer mergedAreas,
        @NotNull Boolean firstRowLabels, @NotNull Boolean firstRowIsTitle,
        @NotNull List<SheetImportPlaceView> embeddedFilePlaces, @NotNull List<SheetImportPlaceView> unplacedBoxPlaces,
        @NotNull Integer chartsLeftOut) {

    /** Copies the lists, so that they cannot be changed from outside. */
    public SheetImportTabView {
        embeddedFilePlaces = embeddedFilePlaces == null ? List.of() : List.copyOf(embeddedFilePlaces);
        unplacedBoxPlaces = unplacedBoxPlaces == null ? List.of() : List.copyOf(unplacedBoxPlaces);
    }
}
