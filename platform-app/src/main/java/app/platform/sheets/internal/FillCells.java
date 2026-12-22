package app.platform.sheets.internal;

import java.util.List;

/**
 * The cells of a whole fill-in (SH7, ADR-0264): one {@link FillDoc} for each tab of the pinned Revision that takes a
 * fill-in, in the order of the Revision. A one-tab template has one entry, and its stored text is what it always was.
 * Immutable. Everything in it is text of the organization, so it prints as a redacted marker.
 *
 * @param tabs the cells of each fillable tab, in the order of the Revision
 */
record FillCells(List<FillDoc> tabs) {

    FillCells {
        tabs = List.copyOf(tabs);
    }

    /** The cells of the tab with this key, or null when the document holds none for it. */
    FillDoc tab(String sheetKey) {
        for (FillDoc one : tabs) {
            if (one.sheetKey().equals(sheetKey)) {
                return one;
            }
        }
        return null;
    }

    /** The rows of every tab together. */
    int rowCount() {
        return tabs.stream().mapToInt(one -> one.rows().size()).sum();
    }

    /** The cells that hold a value, in every tab. */
    long cellCount() {
        return tabs.stream().flatMap(one -> one.rows().stream()).mapToLong(row -> row.cells().size()).sum();
    }

    /** Prints a marker, never the content. */
    @Override
    public String toString() {
        return "FillCells[redacted]";
    }
}
