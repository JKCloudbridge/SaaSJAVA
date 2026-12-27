package app.platform.sheets.internal;

import app.platform.sheets.internal.SheetDocument.Tab;
import app.platform.sheets.internal.SheetGrid.Cell;
import app.platform.sheets.internal.SheetGridValidator.Problem;
import app.platform.sheets.internal.formula.FormulaLimits;
import app.platform.sheets.internal.formula.FormulaParser;
import app.platform.sheets.internal.formula.FormulaRefused;
import app.platform.sheets.internal.formula.FormulaWords;
import app.platform.sheets.internal.formula.Node;
import app.platform.sheets.internal.formula.Node.Binary;
import app.platform.sheets.internal.formula.Node.Call;
import app.platform.sheets.internal.formula.Node.Group;
import app.platform.sheets.internal.formula.Node.Negate;
import app.platform.sheets.internal.formula.Node.Percent;
import app.platform.sheets.internal.formula.Node.Range;
import app.platform.sheets.internal.formula.Node.Ref;
import app.platform.sheets.internal.formula.Node.Text;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The stage of the validator that checks the formulas of a sheet (SH2, ADR-0252), in this order: how many there are;
 * where each may be (a calculated column only in a sheet where the filler adds all the rows, a formula cell only on a
 * fixed cell); the gate on each formula (length and nesting first, then the allowlist of parts and functions, see
 * {@link FormulaParser}); that every reference names a column and a row that exist, and that the whole body of a
 * column is named only where the filler adds all the rows; then that no formula depends on itself, directly or through
 * other formulas, and that no chain of formulas is longer than the bound.
 *
 * <p>A problem has the code {@code formula_} followed by the stable reason and fixed words
 * ({@link FormulaWords}); the place is made of schema names, positions and identifiers, and nothing a person typed is
 * repeated. Each formula gives at most one problem. Nothing is calculated here.
 */
final class FormulaChecks {

    private static final String BODY = "";

    private final FormulaLimits limits;

    FormulaChecks(FormulaLimits limits) {
        this.limits = limits;
    }

    /**
     * One sheet as the checks see it: its formulas and the identifiers of its columns and rows. A formula may read
     * another sheet of the template (SH7, ADR-0264), so every check is made over all of them.
     */
    private record Ctx(Tab tab, String place, Map<String, Integer> columns, Map<String, Integer> rows,
            List<String> order) {
    }

    /** One formula of the template: where it is, and what it parsed to. */
    private record One(Ctx sheet, String node, String place, String ownRow, Node tree) {

        /** The formula in the graph of the whole template: the key of its sheet and its own name. */
        String id() {
            return sheet.tab().key() + "|" + node;
        }
    }

    /**
     * One formula that is not accepted.
     *
     * @param node the formula: {@code c:} and the cell key, or {@code k:} and the column identifier; null for a
     *        problem of the sheet as a whole
     * @param place where, in the words of the validator
     * @param reason the stable reason
     * @param sheet the position of the sheet in the list that was checked, from 0
     */
    record Offence(String node, String place, String reason, int sheet) {

        /** A formula of the first sheet. */
        Offence(String node, String place, String reason) {
            this(node, place, reason, 0);
        }
    }

    /** The problems of the formulas of a sheet that reads no other sheet, empty when they are all right. */
    List<Problem> check(Tab tab, String sheetPlace) {
        return checkAll(List.of(tab), List.of(sheetPlace));
    }

    /**
     * The problems of the formulas of every sheet of a template, empty when they are all right: a formula may read
     * another sheet by its key, the sheet must exist, and no cycle may run through the sheets.
     *
     * @param tabs the sheets in order
     * @param places the place of each sheet in the words of the validator
     */
    List<Problem> checkAll(List<Tab> tabs, List<String> places) {
        List<Problem> out = new ArrayList<>();
        for (Offence offence : findAll(tabs, places)) {
            out.add(problem(offence.reason(), offence.place()));
        }
        return out;
    }

    /** The formulas of a sheet that are not accepted, each with its reason; empty when they are all right. */
    List<Offence> find(Tab tab, String sheetPlace) {
        return findAll(List.of(tab), List.of(sheetPlace));
    }

    /** The formulas of every sheet that are not accepted, each with its reason; empty when they are all right. */
    List<Offence> findAll(List<Tab> tabs, List<String> places) {
        List<Offence> out = new ArrayList<>();
        if (tabs.stream().allMatch(tab -> tab.formulas().isEmpty() && tab.columnFormulas().isEmpty())) {
            return out;
        }
        Map<String, Ctx> all = new LinkedHashMap<>();
        for (int t = 0; t < tabs.size(); t++) {
            all.put(tabs.get(t).key(), context(tabs.get(t), places.get(t)));
        }
        List<One> ones = new ArrayList<>();
        for (int t = 0; t < tabs.size(); t++) {
            Ctx sheet = all.get(tabs.get(t).key());
            Tab tab = sheet.tab();
            SheetGrid body = tab.body();
            if (tab.formulas().size() + tab.columnFormulas().size() > limits.maxFormulas()) {
                out.add(new Offence(null, sheet.place() + ".cells", "too_many_formulas", t));
                continue;
            }
            for (Map.Entry<String, String> entry : new TreeMap<>(tab.formulas()).entrySet()) {
                String place = sheet.place() + ".cells." + entry.getKey() + ".formula";
                Cell cell = body.cells().get(entry.getKey());
                if (cell == null || cell.value() != null || cell.kind() == SheetGrid.Kind.INPUT
                        || tab.inputs().containsKey(entry.getKey())) {
                    out.add(new Offence("c:" + entry.getKey(), place, "not_a_fixed_cell", t));
                    continue;
                }
                String ownRow = entry.getKey().substring(0, entry.getKey().indexOf(':'));
                one(entry.getValue(), "c:" + entry.getKey(), place, ownRow, sheet, all, t, out, ones);
            }
            for (int c = 0; c < body.columns().size(); c++) {
                String id = body.columns().get(c).id();
                String formula = tab.columnFormulas().get(id);
                if (formula == null) {
                    continue;
                }
                String place = sheet.place() + ".columns[" + c + "].formula";
                if (body.dimension() != 1) {
                    out.add(new Offence("k:" + id, place, "column_not_allowed", t));
                    continue;
                }
                one(formula, "k:" + id, place, BODY, sheet, all, t, out, ones);
            }
        }
        if (!out.isEmpty()) {
            return out;
        }
        cycles(ones, all, tabs, out);
        return out;
    }

    private static Ctx context(Tab tab, String place) {
        SheetGrid body = tab.body();
        Map<String, Integer> columns = new HashMap<>();
        for (int c = 0; c < body.columns().size(); c++) {
            columns.put(body.columns().get(c).id(), c);
        }
        Map<String, Integer> rows = new HashMap<>();
        List<String> order = new ArrayList<>();
        int position = 0;
        for (SheetGrid.Line line : body.headerRows()) {
            rows.put(line.id(), position++);
            order.add(line.id());
        }
        for (SheetGrid.Line line : body.rows()) {
            rows.put(line.id(), position++);
            order.add(line.id());
        }
        return new Ctx(tab, place, columns, rows, order);
    }

    private void one(String stored, String node, String place, String ownRow, Ctx sheet, Map<String, Ctx> all, int t,
            List<Offence> out, List<One> ones) {
        try {
            Node tree = FormulaParser.parse(stored, limits);
            references(tree, ownRow.equals(BODY), sheet, all);
            ones.add(new One(sheet, node, place, ownRow, tree));
        } catch (FormulaRefused refused) {
            out.add(new Offence(node, place, refused.reason(), t));
        }
    }

    private static Problem problem(String reason, String place) {
        return new Problem("formula_" + reason, place, FormulaWords.of(reason));
    }

    // ---- the parts of one formula ----

    private void references(Node node, boolean inBody, Ctx sheet, Map<String, Ctx> all) {
        switch (node) {
            case Ref r -> reference(r, sheet, all);
            case Range r -> {
                reference(r.from(), sheet, all);
                reference(r.to(), sheet, all);
                boolean open = r.from().growing() || r.to().growing();
                boolean ownEnd = r.from().row() == null && !r.from().growing()
                        || r.to().row() == null && !r.to().growing();
                boolean explicitEnd = r.from().row() != null || r.to().row() != null;
                if (inBody && (open && ownEnd || ownEnd && explicitEnd)) {
                    throw new FormulaRefused("bad_range");
                }
            }
            case Text t -> {
                if (CellValues.unsafe(t.value())) {
                    throw new FormulaRefused("unsafe_text");
                }
            }
            case Negate n -> references(n.operand(), inBody, sheet, all);
            case Percent p -> references(p.operand(), inBody, sheet, all);
            case Group g -> references(g.inner(), inBody, sheet, all);
            case Binary b -> {
                references(b.left(), inBody, sheet, all);
                references(b.right(), inBody, sheet, all);
            }
            case Call c -> {
                for (Node argument : c.arguments()) {
                    references(argument, inBody, sheet, all);
                }
            }
            default -> {
            }
        }
    }

    /** A reference names a column and a row that exist, on its own sheet or on the sheet it names. */
    private static void reference(Ref r, Ctx own, Map<String, Ctx> all) {
        if (r.external()) {
            // A cell of another template is judged by the module that knows the templates (X1, ADR-0322), never here.
            return;
        }
        Ctx there = own;
        if (r.sheet() != null) {
            there = all.get(r.sheet());
            if (there == null) {
                throw new FormulaRefused("unknown_sheet");
            }
            if (r.row() == null && !r.growing()) {
                throw new FormulaRefused("sheet_needs_row");
            }
        }
        if (!there.columns().containsKey(r.column())) {
            throw new FormulaRefused("unknown_column");
        }
        if (r.growing()) {
            if (there.tab().body().dimension() != 1) {
                throw new FormulaRefused("growing_not_allowed");
            }
        } else if (r.row() != null && !there.rows().containsKey(r.row())) {
            throw new FormulaRefused("unknown_row");
        }
    }

    // ---- who depends on whom ----

    private void cycles(List<One> ones, Map<String, Ctx> all, List<Tab> tabs, List<Offence> out) {
        Map<String, Set<String>> edges = new LinkedHashMap<>();
        Map<String, One> byNode = new LinkedHashMap<>();
        for (One one : ones) {
            byNode.put(one.id(), one);
        }
        for (One one : ones) {
            Set<String> to = new LinkedHashSet<>();
            dependencies(one.tree(), one, all, to);
            edges.put(one.id(), to);
        }
        Map<String, Integer> state = new HashMap<>();
        Map<String, Integer> depth = new HashMap<>();
        Set<String> reported = new HashSet<>();
        for (String start : edges.keySet()) {
            if (!state.containsKey(start)) {
                walk(start, edges, state, depth, byNode, tabs, out, reported);
            }
        }
    }

    /** Depth-first search; the chain is as deep as the longest path to a formula that depends on nothing. */
    private int walk(String node, Map<String, Set<String>> edges, Map<String, Integer> state,
            Map<String, Integer> depth, Map<String, One> byNode, List<Tab> tabs, List<Offence> out,
            Set<String> reported) {
        state.put(node, 1);
        int deepest = 1;
        for (String next : edges.getOrDefault(node, Set.of())) {
            Integer seen = state.get(next);
            if (seen != null && seen == 1) {
                if (reported.add(node)) {
                    out.add(offence(byNode.get(node), "circular", tabs));
                }
                continue;
            }
            int below = seen == null ? walk(next, edges, state, depth, byNode, tabs, out, reported)
                    : depth.get(next);
            deepest = Math.max(deepest, below + 1);
        }
        state.put(node, 2);
        depth.put(node, deepest);
        if (deepest > limits.maxChainDepth() && reported.add(node)) {
            out.add(offence(byNode.get(node), "chain_too_deep", tabs));
        }
        return deepest;
    }

    private static Offence offence(One one, String reason, List<Tab> tabs) {
        return new Offence(one.node(), one.place(), reason, tabs.indexOf(one.sheet().tab()));
    }

    private void dependencies(Node node, One one, Map<String, Ctx> all, Set<String> to) {
        switch (node) {
            case Ref r -> {
                if (r.external()) {
                    return;
                }
                Ctx there = r.sheet() == null ? one.sheet() : all.get(r.sheet());
                if (r.growing()) {
                    column(r.column(), there.tab(), to);
                } else if (r.sheet() == null && one.ownRow().equals(BODY) && r.row() == null) {
                    column(r.column(), there.tab(), to);
                } else {
                    cell(r.row() == null ? one.ownRow() : r.row(), r.column(), there.tab(), to);
                }
            }
            case Range r -> range(r, one, r.from().sheet() == null ? one.sheet() : all.get(r.from().sheet()), to);
            case Negate n -> dependencies(n.operand(), one, all, to);
            case Percent p -> dependencies(p.operand(), one, all, to);
            case Group g -> dependencies(g.inner(), one, all, to);
            case Binary b -> {
                dependencies(b.left(), one, all, to);
                dependencies(b.right(), one, all, to);
            }
            case Call c -> {
                for (Node argument : c.arguments()) {
                    dependencies(argument, one, all, to);
                }
            }
            default -> {
            }
        }
    }

    private static void column(String id, Tab tab, Set<String> to) {
        if (tab.columnFormulas().containsKey(id)) {
            to.add(tab.key() + "|k:" + id);
        }
    }

    private static void cell(String row, String column, Tab tab, Set<String> to) {
        String key = row + ":" + column;
        if (tab.formulas().containsKey(key)) {
            to.add(tab.key() + "|c:" + key);
        }
    }

    /** The formulas a range reaches, on the sheet it is on ({@code there}), another one when it names it. */
    private void range(Range r, One one, Ctx there, Set<String> to) {
        Tab tab = there.tab();
        SheetGrid body = tab.body();
        boolean own = r.from().sheet() == null;
        int c0 = Math.min(there.columns().get(r.from().column()), there.columns().get(r.to().column()));
        int c1 = Math.max(there.columns().get(r.from().column()), there.columns().get(r.to().column()));
        boolean fromOpen = r.from().growing();
        boolean toOpen = r.to().growing();
        boolean ownRange = own && one.ownRow().equals(BODY) && r.from().row() == null && r.to().row() == null;
        if (fromOpen || toOpen || ownRange) {
            for (int c = c0; c <= c1; c++) {
                column(body.columns().get(c).id(), tab, to);
            }
        }
        if (ownRange || fromOpen && toOpen) {
            return;
        }
        // An open end runs from the row that has an identifier to the last one; the body rows are the column's.
        int first = fromOpen ? rowPosition(r.to(), one, there) : rowPosition(r.from(), one, there);
        int last = fromOpen || toOpen ? there.order().size() - 1 : rowPosition(r.to(), one, there);
        for (int row = Math.min(first, last); row <= Math.max(first, last); row++) {
            for (int c = c0; c <= c1; c++) {
                cell(there.order().get(row), body.columns().get(c).id(), tab, to);
            }
        }
    }

    private static int rowPosition(Ref end, One one, Ctx there) {
        String id = end.row() == null ? one.ownRow() : end.row();
        Integer position = there.rows().get(id);
        return position == null ? 0 : position;
    }
}
