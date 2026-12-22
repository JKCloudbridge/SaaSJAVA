package app.platform.sheets.internal;

import app.platform.sheets.internal.SheetDocument.Tab;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/**
 * What a fill-in may be made of across the whole pinned Revision (SH7, ADR-0264): the {@link FillStructure} of every
 * tab that takes a fill-in, in the order of the Revision, and the document they all belong to (a formula may read a
 * cell of another tab, so a calculation needs every tab, the tabs that are not filled in included). A pure function
 * of the stored sheet.
 *
 * <p>A fill-in holds one entry for each fillable tab and for no other. The place a problem is told at starts with
 * {@code cells} when there is one such tab (as it always did) and with the tab's key when there are several, so the
 * place of a one-tab fill-in never changes.
 */
final class FillStructures {

    private final SheetDocument document;
    private final List<FillStructure> fillable = new ArrayList<>();
    private final Map<String, FillStructure> byKey = new LinkedHashMap<>();
    private final Set<String> keys = new HashSet<>();

    /** The structures of the sheet a stored version holds. */
    static FillStructures of(JsonNode stored) {
        return new FillStructures(SheetDocumentReader.read(stored));
    }

    FillStructures(SheetDocument document) {
        this.document = document;
        for (Tab tab : document.sheets()) {
            keys.add(tab.key());
            if (tab.fillable()) {
                FillStructure structure = new FillStructure(tab.body(), tab);
                fillable.add(structure);
                byKey.put(tab.key(), structure);
            }
        }
    }

    /** The whole sheet, every tab. */
    SheetDocument document() {
        return document;
    }

    /** Every tab, in order. */
    List<Tab> tabs() {
        return document.sheets();
    }

    /** The tabs that take a fill-in, in the order of the Revision. */
    List<FillStructure> fillable() {
        return fillable;
    }

    /** The keys of the tabs that take a fill-in, in order. */
    List<String> fillableKeys() {
        return List.copyOf(byKey.keySet());
    }

    /** Whether any tab takes a fill-in (a sheet of information tabs only does not). */
    boolean takesFillIns() {
        return !fillable.isEmpty();
    }

    /** The structure of the fillable tab with this key, or null when there is none. */
    FillStructure of(String sheetKey) {
        return byKey.get(sheetKey);
    }

    /** Whether the sheet has a tab with this key, fillable or not. */
    boolean hasTab(String sheetKey) {
        return keys.contains(sheetKey);
    }

    /** The start of the place of a problem in the cells of this tab. */
    String prefix(String sheetKey) {
        return fillable.size() == 1 ? "cells" : "cells.sheets." + sheetKey;
    }

    /** Whether any tab has a cell of the reviewer's class, so that there is something for a reviewer to fill. */
    boolean hasReviewerCells() {
        return fillable.stream().anyMatch(FillClassRules::hasReviewerCells);
    }

    /** The tab that marks the score cell, or null when none does (a template has at most one). */
    FillStructure scoreTab() {
        for (FillStructure structure : fillable) {
            if (structure.tab().score() != null) {
                return structure;
            }
        }
        return null;
    }

    /** Whether any tab of the sheet holds a formula; a sheet with none is never calculated. */
    boolean hasFormulas() {
        return document.sheets().stream().anyMatch(tab -> !tab.formulas().isEmpty()
                || !tab.columnFormulas().isEmpty());
    }

    /** Prints a marker, never the content. */
    @Override
    public String toString() {
        return "FillStructures[redacted]";
    }
}
