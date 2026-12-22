package app.platform.sheets.internal;

import app.platform.sheets.internal.SheetDocument.Tab;
import app.platform.sheets.internal.SheetGrid.Cell;
import app.platform.sheets.internal.SheetGrid.Column;
import app.platform.sheets.internal.SheetGrid.Line;
import app.platform.sheets.internal.formula.FormulaLimits;
import app.platform.sheets.internal.formula.FormulaParser;
import app.platform.sheets.internal.formula.FormulaPrinter;
import app.platform.sheets.internal.formula.FormulaRefused;
import app.platform.sheets.internal.formula.FormulaTranslator;
import app.platform.sheets.internal.formula.FormulaTranslator.Layout;
import app.platform.sheets.internal.formula.Node;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Turns the formulas of an uploaded worksheet into formulas of the sheet where it can, and says plainly what it could
 * not (SH2, ADR-0252). <strong>The file is never refused for a formula</strong>: a formula that the translator cannot
 * place, the gate does not accept, or the checks of the sheet refuse (a cycle, a chain that is too long) stays what it
 * always was, the last value the file holds, and is counted under the reason that fits.
 *
 * <ul>
 *   <li>In a sheet that names its rows, a formula in a body cell becomes the formula of that cell.</li>
 *   <li>In a sheet where the filler adds all the rows, a formula in the <em>first</em> body row that points only at
 *       cells of its own row (or at the whole body of a column) becomes the formula of its column, the calculated
 *       column, drawn at every row the filler adds. The other body rows are not kept, as before.</li>
 * </ul>
 *
 * <p>A shared formula has already been given to each of its cells by the reader; an array formula was not given a text
 * and stays its last value. What a formula says is never logged: only counts leave this class.
 */
final class FormulaImport {

    /**
     * The formulas that were accepted.
     *
     * @param cells the stored form of each formula cell, by cell key
     * @param columns the stored form of each calculated column, by column identifier
     * @param positions the positions in the file, as the builder keys them, of the cells that became formulas
     */
    record Result(Map<String, String> cells, Map<String, String> columns, Set<Long> positions) {

        static Result none() {
            return new Result(Map.of(), Map.of(), Set.of());
        }

        @Override
        public String toString() {
            return "Result[redacted]";
        }
    }

    private FormulaImport() {
    }

    /**
     * One worksheet that is brought in, with what the conversion needs to know of its layout (SH7).
     *
     * @param raw the worksheet
     * @param named whether the sheet names its rows (dimension 2)
     * @param bodyStart the first body row of the file, zero based
     * @param maxRow the last row of the table, zero based
     * @param columns the columns of the grid
     * @param bodyRowIds the identifiers of the named rows, in order (empty when the filler adds the rows)
     * @param covered the positions under a merged area
     * @param key the key the sheet will have in the document
     * @param name the name of the worksheet as the file spells it, which a formula of another worksheet writes; null
     *        when no other worksheet is brought in
     */
    record Unit(RawSheet raw, boolean named, int bodyStart, int maxRow, List<Column> columns, List<String> bodyRowIds,
            Set<Long> covered, String key, String name) {
    }

    /**
     * Converts what can be converted and counts the rest, for a workbook of one worksheet.
     *
     * @param raw the worksheet
     * @param named whether the sheet names its rows (dimension 2)
     * @param bodyStart the first body row of the file, zero based
     * @param maxRow the last row of the table, zero based
     * @param columns the columns of the grid
     * @param bodyRowIds the identifiers of the named rows, in order (empty when the filler adds the rows)
     * @param covered the positions under a merged area
     * @param limits the bounds of the formulas
     * @return the accepted formulas
     */
    static Result convert(RawSheet raw, boolean named, int bodyStart, int maxRow, List<Column> columns,
            List<String> bodyRowIds, Set<Long> covered, FormulaLimits limits) {
        return convertAll(List.of(new Unit(raw, named, bodyStart, maxRow, columns, bodyRowIds, covered, "main", null)),
                limits).get(0);
    }

    /** What the conversion holds for one worksheet until every worksheet is done. */
    private static final class State {
        final Unit unit;
        final List<String> columnIds = new ArrayList<>();
        final int formulaRow;
        final Layout layout;
        final Map<String, String> cells = new LinkedHashMap<>();
        final Map<String, String> columnFormulas = new LinkedHashMap<>();
        final Map<String, Long> positions = new LinkedHashMap<>();
        final int[] left = new int[3];

        State(Unit unit) {
            this.unit = unit;
            unit.columns().forEach(column -> columnIds.add(column.id()));
            // Where the filler adds the rows, the row of the formulas is the first row at or below the labels that
            // holds one: a form may have a band of sub-headings between its labels and its first row of data.
            int row = unit.bodyStart();
            if (!unit.named()) {
                Integer first = unit.raw().formulas.ceilingKey(unit.bodyStart());
                row = first == null ? unit.bodyStart() : first;
            }
            this.formulaRow = row;
            List<String> fileRows = new ArrayList<>();
            for (int i = 0; i < (unit.named() ? unit.bodyStart() : row); i++) {
                fileRows.add("");
            }
            if (unit.named()) {
                fileRows.addAll(unit.bodyRowIds());
            }
            this.layout = new Layout(columnIds, fileRows, !unit.named(), Math.max(1, unit.maxRow() - row + 1));
        }
    }

    /**
     * Converts the formulas of every worksheet of a workbook (SH7, ADR-0264): a formula may read a cell of another
     * worksheet that is brought in, which is written by the key of that sheet, so each worksheet is told the layout of
     * the others before any formula is read. The checks of the sheet then run over all of them together (a cycle that
     * runs through two worksheets is found), and what they refuse is given back as its last value. A worksheet that is
     * not brought in is no sheet, so a formula that reads it stays its last value.
     *
     * @param units the worksheets in the order of the tabs
     * @param limits the bounds of the formulas
     * @return the accepted formulas of each worksheet, in the same order
     */
    static List<Result> convertAll(List<Unit> units, FormulaLimits limits) {
        List<Result> none = new ArrayList<>();
        boolean any = false;
        for (Unit unit : units) {
            unit.raw().notes.remove(ImportNote.FORMULAS);
            any |= !unit.raw().formulas.isEmpty();
            none.add(Result.none());
        }
        if (!any) {
            return none;
        }
        List<State> states = new ArrayList<>();
        for (Unit unit : units) {
            states.add(new State(unit));
        }
        for (State state : states) {
            List<FormulaTranslator.Other> others = new ArrayList<>();
            for (State other : states) {
                if (other != state && other.unit.name() != null) {
                    others.add(new FormulaTranslator.Other(other.unit.key(), other.unit.name(), other.layout));
                }
            }
            translate(state, others, limits);
        }
        demote(states, limits);
        List<Result> out = new ArrayList<>();
        for (State state : states) {
            ImportNote.Counts notes = state.unit.raw().notes;
            notes.add(ImportNote.FORMULAS_KEPT, state.positions.size());
            notes.add(ImportNote.FORMULAS_FUNCTION, state.left[0]);
            notes.add(ImportNote.FORMULAS_REFERENCE, state.left[1]);
            notes.add(ImportNote.FORMULAS, state.left[2]);
            out.add(new Result(state.cells, state.columnFormulas, new HashSet<>(state.positions.values())));
        }
        return out;
    }

    private static void translate(State state, List<FormulaTranslator.Other> others, FormulaLimits limits) {
        Unit unit = state.unit;
        for (Map.Entry<Integer, TreeMap<Integer, RawSheet.Formula>> row : unit.raw().formulas.entrySet()) {
            for (Map.Entry<Integer, RawSheet.Formula> found : row.getValue().entrySet()) {
                int r = row.getKey();
                int c = found.getKey();
                if (c >= state.columnIds.size() || !unit.named() && r > state.formulaRow) {
                    continue;
                }
                long where = ((long) r << 32) | c;
                boolean usable = unit.named() ? r >= unit.bodyStart() && r <= unit.maxRow()
                        && !unit.covered().contains(where) : r == state.formulaRow;
                if (!usable || found.getValue().text() == null || state.positions.size() >= limits.maxFormulas()) {
                    state.left[2]++;
                    continue;
                }
                try {
                    String stored = FormulaTranslator.toIds(withoutPrefixes(found.getValue().text()), r + 1,
                            state.layout, others);
                    Node tree = FormulaParser.parse(stored, limits);
                    String canonical = FormulaPrinter.print(tree);
                    String node = unit.named() ? "c:" + unit.bodyRowIds().get(r - unit.bodyStart()) + ":"
                            + state.columnIds.get(c) : "k:" + state.columnIds.get(c);
                    if (unit.named()) {
                        state.cells.put(node.substring(2), canonical);
                    } else {
                        state.columnFormulas.put(node.substring(2), canonical);
                    }
                    state.positions.put(node, where);
                } catch (FormulaRefused refused) {
                    count(refused.reason(), state.left);
                }
            }
        }
    }

    /**
     * Runs the checks of the sheet on what was accepted, over every worksheet together, and gives back, as last
     * values, every formula they refuse (a cycle, a chain that is too long, a text that holds markup), until the rest
     * is clean.
     */
    private static void demote(List<State> states, FormulaLimits limits) {
        FormulaChecks checks = new FormulaChecks(limits);
        int total = 0;
        for (State state : states) {
            total += state.positions.size();
        }
        for (int pass = 0; pass <= total + 1; pass++) {
            if (states.stream().allMatch(state -> state.cells.isEmpty() && state.columnFormulas.isEmpty())) {
                return;
            }
            List<Tab> tabs = new ArrayList<>();
            List<String> places = new ArrayList<>();
            for (State state : states) {
                tabs.add(tab(state));
                places.add("grid");
            }
            List<FormulaChecks.Offence> offences = checks.findAll(tabs, places);
            if (offences.isEmpty()) {
                return;
            }
            for (FormulaChecks.Offence offence : offences) {
                State state = states.get(Math.max(0, Math.min(states.size() - 1, offence.sheet())));
                if (offence.node() == null) {
                    state.cells.clear();
                    state.columnFormulas.clear();
                    state.left[2] += state.positions.size();
                    state.positions.clear();
                    continue;
                }
                String key = offence.node().substring(2);
                boolean removed = offence.node().startsWith("c:") ? state.cells.remove(key) != null
                        : state.columnFormulas.remove(key) != null;
                if (removed) {
                    state.positions.remove(offence.node());
                    count(offence.reason(), state.left);
                }
            }
        }
    }

    private static Tab tab(State state) {
        Unit unit = state.unit;
        Map<String, Cell> grid = new LinkedHashMap<>();
        state.cells.keySet().forEach(key -> grid.put(key, new Cell(null, null, SheetGrid.Kind.FIXED)));
        List<Line> rows = new ArrayList<>();
        if (unit.named()) {
            unit.bodyRowIds().forEach(id -> rows.add(new Line(id, null, null)));
        }
        SheetGrid body = new SheetGrid(unit.named() ? 2 : 1, unit.named() ? SheetGrid.RowsMode.FIXED
                : SheetGrid.RowsMode.REPEATABLE, unit.columns(), List.of(), rows, grid, List.of());
        return new Tab(unit.key(), null, true, null, null, Map.of(), body, Map.of(), Map.of())
                .withFormulas(state.cells, state.columnFormulas);
    }

    /** Which of the three counts a reason belongs to: a function, a place, or anything else. */
    private static void count(String reason, int[] left) {
        switch (reason) {
            case "function_not_allowed" -> left[0]++;
            case "row_outside_sheet", "column_outside_sheet", "character_not_allowed", "name_not_allowed",
                    "unknown_column", "unknown_row", "bad_reference_token", "bad_range", "unknown_sheet",
                    "sheet_needs_row" -> left[1]++;
            default -> left[2]++;
        }
    }

    /** The prefixes a newer function carries in a file ({@code _xlfn.}, {@code _xlws.}), outside text constants. */
    static String withoutPrefixes(String text) {
        StringBuilder out = new StringBuilder();
        boolean quoted = false;
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c == '"') {
                quoted = !quoted;
            }
            if (!quoted && (text.regionMatches(true, i, "_xlfn.", 0, 6) || text.regionMatches(true, i, "_xlws.", 0,
                    6))) {
                i += 6;
                continue;
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }
}
