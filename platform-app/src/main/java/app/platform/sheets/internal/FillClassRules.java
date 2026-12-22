package app.platform.sheets.internal;

import app.platform.sheets.internal.SheetDocument.InputClass;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Who may change which cell of a fill-in in format 3 (SH5, ADR-0251): a cell of the class {@code filler} is the
 * filler's and a cell of the class {@code reviewer} is the reviewer's. The cells document is saved whole, so the
 * rule is
 * applied to what changed: every cell whose value differs between the stored document and the new one must be of the
 * writer's own class. A pure function of the sheet and the two documents, with no database, so it is tested alone.
 *
 * <p>The counted correction of a person who may override the lock (ADR-0192) is a third kind of writer and is not
 * judged here: that person may correct any input cell, as before.
 */
final class FillClassRules {

    /** The words shown for a cell that belongs to the other person. They never repeat a value. */
    static final String OTHER_PARTS = "This cell is filled in by someone else.";

    private FillClassRules() {
    }

    /**
     * The places of the cells that changed in any sheet although they are not of the writer's class, at most twenty,
     * sheet by sheet in the order of the Revision. Empty when the change is the writer's own.
     *
     * @param structures the pinned sheet
     * @param before the stored cells
     * @param after the checked new cells
     * @param writer the class the person writes as
     * @return the places, as {@code cells.rows[<index>].cells.<column>} (with the sheet's key after {@code cells} when
     *         the fill-in has several sheets); a removed cell is placed by its row's id
     */
    static List<String> violations(FillStructures structures, FillCells before, FillCells after, InputClass writer) {
        List<String> out = new ArrayList<>();
        for (FillStructure structure : structures.fillable()) {
            FillDoc was = before.tab(structure.sheetKey());
            FillDoc now = after.tab(structure.sheetKey());
            out.addAll(violations(structure, structures.prefix(structure.sheetKey()),
                    was == null ? new FillDoc(structure.sheetKey(), List.of()) : was,
                    now == null ? new FillDoc(structure.sheetKey(), List.of()) : now, writer));
        }
        return out.size() > 20 ? out.subList(0, 20) : out;
    }

    /** The same for the cells of one sheet. */
    static List<String> violations(FillStructure structure, String prefix, FillDoc before, FillDoc after,
            InputClass writer) {
        Map<String, Map<String, Object>> old = cellsByRow(before);
        List<String> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < after.rows().size(); i++) {
            FillDoc.Row row = after.rows().get(i);
            Map<String, Object> was = old.getOrDefault(row.id(), Map.of());
            seen.add(row.id());
            for (Map.Entry<String, Object> cell : row.cells().entrySet()) {
                if (!Objects.equals(was.get(cell.getKey()), cell.getValue())
                        && notOwn(structure, row.id(), cell.getKey(), writer)) {
                    out.add(prefix + ".rows[" + i + "].cells." + cell.getKey());
                }
            }
            for (String column : was.keySet()) {
                if (!row.cells().containsKey(column) && notOwn(structure, row.id(), column, writer)) {
                    out.add(prefix + ".rows[" + i + "].cells." + column);
                }
            }
        }
        for (Map.Entry<String, Map<String, Object>> row : old.entrySet()) {
            if (seen.contains(row.getKey())) {
                continue;
            }
            for (String column : row.getValue().keySet()) {
                if (notOwn(structure, row.getKey(), column, writer)) {
                    out.add(prefix + ".rows." + row.getKey() + ".cells." + column);
                }
            }
        }
        return out.size() > 20 ? out.subList(0, 20) : out;
    }

    /** Whether the sheet has a cell of the reviewer's class, so that there is something for a reviewer to fill. */
    static boolean hasReviewerCells(FillStructure structure) {
        return structure.tab().inputs().values().stream()
                .anyMatch(input -> input.cls() == InputClass.REVIEWER);
    }

    /**
     * Whether the sheet has a cell of the filler's class that a person types into, so that there is something for the
     * person who fills the form in to do on it (SH7). A cell states its class itself, and a cell that states none is
     * the filler's.
     */
    static boolean hasFillerCells(FillStructure structure) {
        for (SheetGrid.Column column : structure.columns()) {
            if (structure.fillerAddsAllRows()) {
                if (structure.isInput("", column.id())
                        && structure.effective("", column.id()).cls() != InputClass.REVIEWER) {
                    return true;
                }
                continue;
            }
            for (String rowId : structure.namedRows()) {
                if (structure.isInput(rowId, column.id())
                        && structure.effective(rowId, column.id()).cls() != InputClass.REVIEWER) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean notOwn(FillStructure structure, String rowId, String column, InputClass writer) {
        if (structure.column(column) == null) {
            return false;
        }
        return structure.effective(rowId, column).cls() != writer;
    }

    private static Map<String, Map<String, Object>> cellsByRow(FillDoc doc) {
        Map<String, Map<String, Object>> byRow = new LinkedHashMap<>();
        for (FillDoc.Row row : doc.rows()) {
            byRow.put(row.id(), row.cells());
        }
        return byRow;
    }
}
