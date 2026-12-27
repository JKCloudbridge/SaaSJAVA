package app.platform.sheets.internal;

import app.platformapi.SheetCalculatedAnswerView;
import app.platformapi.SheetCalculatedCellView;
import app.platformapi.SheetCalculatedColumnView;
import app.platformapi.SheetCalculationView;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The answers of the formulas of a fill-in (SH5, ADR-0252 decision 6): the pinned sheet and the values of the input
 * cells go into {@link SheetCalculator}, which is pure. Nothing calculated is ever stored in the cells document; every
 * read and every save asks again, so a lowered limit or a corrected formula is seen at the next question and the
 * server's answer is the one that counts (the browser calculates only a preview while a person types).
 *
 * <p>Nothing here is logged: a value and an answer are text of the organization.
 */
@Component
class FillCalculations {

    private final FormulaProperties formulas;
    private final FillReadStore reads;

    @Autowired
    FillCalculations(FormulaProperties formulas, FillReadStore reads) {
        this.formulas = formulas;
        this.reads = reads;
    }

    /** Calculations of a fill-in that reads nothing from other templates, with no store of kept values (tests). */
    FillCalculations(FormulaProperties formulas) {
        this(formulas, null);
    }

    /**
     * The answers of every sheet of the template for these cells, by sheet key, or null when no sheet has a formula
     * (SH7, ADR-0264): the sheets are calculated together, because a formula may read a cell of another sheet. A sheet
     * that is not filled in is calculated from what it fixes.
     */
    Map<String, SheetCalculator.Outcome> calculate(FillStructures structures, FillCells cells) {
        return calculate(structures, cells, Map.of());
    }

    /**
     * The same for a fill-in that may read cells of other templates (X1, ADR-0322): the values it kept are loaded here,
     * once, and handed to the calculator, which reads no database. A fill-in that reads nothing costs no query.
     */
    Map<String, SheetCalculator.Outcome> calculate(String fillObject, UUID fillId, FillStructures structures,
            FillCells cells) {
        Map<String, Map<String, Object>> kept = Map.of();
        if (structures.hasFormulas() && ExternalReads.any(structures.document())) {
            kept = FillReadValues.byKey(reads.find(fillObject, fillId));
        }
        return calculate(structures, cells, kept);
    }

    private Map<String, SheetCalculator.Outcome> calculate(FillStructures structures, FillCells cells,
            Map<String, Map<String, Object>> kept) {
        if (!structures.hasFormulas()) {
            return null;
        }
        Map<String, SheetCalculator.Inputs> values = new HashMap<>();
        for (FillStructure structure : structures.fillable()) {
            FillDoc doc = cells.tab(structure.sheetKey());
            values.put(structure.sheetKey(),
                    inputs(structure, doc == null ? new FillDoc(structure.sheetKey(), List.of()) : doc)
                            .withExternals(kept.getOrDefault(structure.sheetKey(), Map.of())));
        }
        for (SheetDocument.Tab tab : structures.tabs()) {
            if (!values.containsKey(tab.key()) && kept.containsKey(tab.key())) {
                values.put(tab.key(), SheetCalculator.Inputs.none().withExternals(kept.get(tab.key())));
            }
        }
        return SheetCalculator.calculateAll(structures.tabs(), values, formulas.limits());
    }

    /**
     * The value of one cell of a fill-in, as a formula of another template reads it: the cells it holds and the values
     * it kept itself, calculated together.
     */
    Object valueAt(String fillObject, UUID fillId, FillStructures structures, FillCells cells, String sheetKey,
            String row, String column) {
        Map<String, Map<String, Object>> kept = ExternalReads.any(structures.document())
                ? FillReadValues.byKey(reads.find(fillObject, fillId)) : Map.of();
        Map<String, SheetCalculator.Inputs> values = new HashMap<>();
        for (FillStructure structure : structures.fillable()) {
            FillDoc doc = cells.tab(structure.sheetKey());
            values.put(structure.sheetKey(),
                    inputs(structure, doc == null ? new FillDoc(structure.sheetKey(), List.of()) : doc)
                            .withExternals(kept.getOrDefault(structure.sheetKey(), Map.of())));
        }
        return SheetCalculator.valueAt(structures.tabs(), values, formulas.limits(), sheetKey, row, column);
    }

    /**
     * The values the calculator reads: a number as a number, a yes or no as a boolean (also the answer of a Yes/No cell
     * with a reason, whose reason is never read), anything else as text; an attachment cell holds files and is never an
     * operand. A sheet where the filler adds all the rows is given the rows
     * in order, any other sheet the cells by their key.
     */
    static SheetCalculator.Inputs inputs(FillStructure structure, FillDoc doc) {
        boolean byRow = structure.fillerAddsAllRows();
        Map<String, Object> cells = new HashMap<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (FillDoc.Row row : doc.rows()) {
            Map<String, Object> mine = new LinkedHashMap<>();
            for (Map.Entry<String, Object> cell : row.cells().entrySet()) {
                Object value = operand(structure, row.id(), cell.getKey(), cell.getValue());
                if (value != null) {
                    mine.put(cell.getKey(), value);
                    if (!byRow) {
                        cells.put(row.id() + ":" + cell.getKey(), value);
                    }
                }
            }
            if (byRow) {
                rows.add(mine);
            }
        }
        return new SheetCalculator.Inputs(cells, rows);
    }

    private static Object operand(FillStructure structure, String rowId, String column, Object value) {
        if (structure.column(column) == null || value instanceof List<?>) {
            return null;
        }
        if (value instanceof FillDoc.Choice choice) {
            // A formula reads the answer of a Yes/No cell with a reason, never the reason (SH5.1, ADR-0263).
            return choice.answer();
        }
        FillStructure.CellType type = structure.effective(rowId, column).type();
        if (type == FillStructure.CellType.NUMBER && value instanceof String text) {
            try {
                return new BigDecimal(text).doubleValue();
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (type == FillStructure.CellType.TEXT && value instanceof String text && isPlainNumber(text)) {
            // A number typed into a cell is a number, as in a spreadsheet (SH5.1, ADR-0263): an uploaded form makes
            // every column text, and SUM skips text, so "5" typed for a mark must count. A date or a word stays text.
            return new BigDecimal(text.strip()).doubleValue();
        }
        return value;
    }

    /** An optional sign, digits, an optional fraction: what a person types for a number; nothing else. */
    static boolean isPlainNumber(String text) {
        String t = text.strip();
        return t.length() <= 40 && t.matches("[+-]?(\\d+(\\.\\d*)?|\\.\\d+)");
    }

    /**
     * The answers of one sheet as the screen reads them; the sheets are calculated together, so a formula that reads
     * another sheet has its answer.
     *
     * @param sheetKey the sheet whose answers are wanted: a sheet of the template, filled in or not
     */
    SheetCalculationView view(String fillObject, UUID fillId, FillStructures structures, FillCells cells,
            String sheetKey) {
        Map<String, SheetCalculator.Outcome> all = calculate(fillObject, fillId, structures, cells);
        SheetCalculator.Outcome outcome = all == null ? null : all.get(sheetKey);
        FillStructure structure = structures.of(sheetKey);
        FillDoc doc = cells.tab(sheetKey);
        if (outcome == null) {
            return new SheetCalculationView(0, List.of(), List.of());
        }
        List<SheetCalculatedCellView> cellViews = new ArrayList<>();
        outcome.cells().forEach((cell, answer) -> cellViews.add(new SheetCalculatedCellView(cell, answer(answer))));
        List<SheetCalculatedColumnView> columns = new ArrayList<>();
        outcome.columns().forEach((column, answers) -> columns.add(new SheetCalculatedColumnView(column,
                answers.stream().map(FillCalculations::answer).toList())));
        return new SheetCalculationView(structure != null && doc != null && structure.fillerAddsAllRows()
                ? doc.rows().size() : 0, cellViews, columns);
    }

    private static SheetCalculatedAnswerView answer(SheetCalculator.Answer answer) {
        return new SheetCalculatedAnswerView(answer.kind().json(), answer.value());
    }
}
