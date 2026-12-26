package app.platform.sheets.internal;

import app.platform.sheets.internal.SheetDocument.Tab;
import app.platform.sheets.internal.SheetGrid.Cell;
import app.platform.sheets.internal.SheetGrid.Line;
import app.platform.sheets.internal.SheetGridValidator.Problem;
import app.platform.sheets.internal.SheetLabels.AxisType;
import app.platform.sheets.internal.SheetLabels.Kind;
import app.platform.sheets.internal.SheetLabels.Label;
import app.platform.sheets.internal.SheetLabels.LabelSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Everything that must be true of the labels of a document that the schema cannot say (L1, ADR-0306). It runs as the
 * last stage of {@link SheetDocumentValidator}, after the sheets themselves are known to be sound, so a label is judged
 * against the sheet as it will be stored.
 *
 * <p>The sub-stages run in a fixed order and the first one with a problem answers alone (the same style as the rest of
 * the validator): the bounds, then who the labels are (identifiers and names), then where each one points, then whether
 * two of them point at one cell, then the sets. A problem is a stable code, fixed words and a place made of positions
 * and names the schema defines; the words never repeat a name, a display text or a typed key. The one thing a message
 * may name is a label by its identifier, which the schema has already limited to lower case letters and digits, so an
 * author whose place was removed in a new draft is told which label it was.
 *
 * <p>One label for each cell. A cell that two labels both claim (as a cell, a point of a series or the target of one)
 * is refused, so that the value store has one meaning for a cell and a Labels panel can show one label beside it.
 */
final class LabelChecks {

    private static final String PLACE = "grid.labels";
    private static final String SETS = "grid.labelSets";

    private final LabelProperties.Limits limits;
    private final int maxDisplayChars;

    LabelChecks(LabelProperties.Limits limits, int maxDisplayChars) {
        this.limits = limits;
        this.maxDisplayChars = maxDisplayChars;
    }

    /** The problems of the first sub-stage that found any; empty when the labels are sound. */
    List<Problem> check(SheetDocument document) {
        SheetLabels labels = document.labels();
        if (labels.isEmpty()) {
            return List.of();
        }
        List<Problem> problems = bounds(labels);
        if (problems.isEmpty()) {
            problems = identities(labels);
        }
        if (problems.isEmpty()) {
            problems = places(document, labels);
        }
        if (problems.isEmpty()) {
            problems = overlaps(labels);
        }
        if (problems.isEmpty()) {
            problems = headers(document, labels);
        }
        if (problems.isEmpty()) {
            problems = sets(labels);
        }
        return problems;
    }

    // ---- "use in header" (R4) ----

    /**
     * The labels that fill a field of the header. Today the only field is the score, so the rules are those of the
     * score:
     * a cell label (one value), the only one that does, on a cell that can hold a number (a formula, or a column of
     * numbers), and not together with the older marker, so that a template says its score in one way only.
     */
    private List<Problem> headers(SheetDocument document, SheetLabels labels) {
        List<Problem> out = new ArrayList<>();
        boolean marker = document.sheets().stream().anyMatch(tab -> tab.score() != null);
        Map<String, Tab> tabs = new HashMap<>();
        document.sheets().forEach(tab -> tabs.put(tab.key(), tab));
        boolean seen = false;
        for (int i = 0; i < labels.labels().size(); i++) {
            Label label = labels.labels().get(i);
            if (label.header() == null) {
                continue;
            }
            String place = PLACE + "[" + i + "].header";
            String id = label.id();
            if (label.kind() != Kind.CELL) {
                out.add(new Problem("label_header_kind", place, "The label " + id + " is not a single cell, and only "
                        + "a label of one cell can be used in the header."));
            } else if (seen) {
                out.add(new Problem("label_header_twice", place, "The label " + id + " is the second label used in "
                        + "the header as the score; a template has one."));
            } else if (marker) {
                out.add(new Problem("label_header_marker", place, "The template already marks a cell as its score "
                        + "with the score box of the formula bar, so the label " + id + " cannot be the score too."));
            } else if (!holdsNumber(tabs.get(label.sheet()), label)) {
                out.add(new Problem("label_header_number", place, "The cell of the label " + id + " must hold a "
                        + "number to be the score: a formula, or a column of numbers."));
            }
            seen = true;
        }
        return out;
    }

    private static boolean holdsNumber(Tab tab, Label label) {
        if (tab == null) {
            return false;
        }
        if (tab.formulas().containsKey(label.row() + ":" + label.column())) {
            return true;
        }
        return tab.body().columns().stream().anyMatch(column -> column.id().equals(label.column())
                && column.type() == SheetGrid.ColumnType.NUMBER);
    }

    // ---- the bounds ----

    private List<Problem> bounds(SheetLabels labels) {
        List<Problem> out = new ArrayList<>();
        if (labels.labels().size() > limits.maxLabels()) {
            out.add(new Problem("too_many_labels", PLACE, "There are more labels than the allowed "
                    + limits.maxLabels() + "."));
        }
        if (labels.sets().size() > limits.maxSets()) {
            out.add(new Problem("too_many_label_sets", SETS, "There are more sets of labels than the allowed "
                    + limits.maxSets() + "."));
        }
        for (int i = 0; i < labels.sets().size(); i++) {
            if (labels.sets().get(i).members().size() > limits.maxMembersPerSet()) {
                out.add(new Problem("too_many_set_members", SETS + "[" + i + "].members", "A set has more labels than "
                        + "the allowed " + limits.maxMembersPerSet() + "."));
            }
        }
        return out;
    }

    // ---- who they are ----

    private List<Problem> identities(SheetLabels labels) {
        List<Problem> out = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (int i = 0; i < labels.labels().size(); i++) {
            Label label = labels.labels().get(i);
            String place = PLACE + "[" + i + "]";
            if (!ids.add(label.id())) {
                out.add(new Problem("duplicate_label_id", place + ".id", "A label identifier is used twice."));
            }
            if (!names.add(label.name())) {
                out.add(new Problem("duplicate_label_name", place + ".name", "Two labels have the same name."));
            }
            display(label.display(), place + ".display", out);
        }
        Set<String> setIds = new HashSet<>();
        Set<String> setNames = new HashSet<>();
        for (int i = 0; i < labels.sets().size(); i++) {
            LabelSet set = labels.sets().get(i);
            String place = SETS + "[" + i + "]";
            if (!setIds.add(set.id())) {
                out.add(new Problem("duplicate_label_set_id", place + ".id", "A set identifier is used twice."));
            }
            if (!setNames.add(set.name())) {
                out.add(new Problem("duplicate_label_set_name", place + ".name", "Two sets have the same name."));
            }
            display(set.display(), place + ".display", out);
        }
        return out;
    }

    private void display(String text, String place, List<Problem> out) {
        if (CellValues.unsafe(text)) {
            out.add(new Problem("unsafe_text", place, CellValues.TEXT_UNSAFE));
        } else if (text.isBlank()) {
            out.add(new Problem("label_display_blank", place, "A label or a set needs a text to show."));
        } else if (text.length() > maxDisplayChars) {
            out.add(new Problem("label_display_too_long", place, "The text of a label or a set is longer than the "
                    + "allowed " + maxDisplayChars + " characters."));
        }
    }

    // ---- where they point ----

    private List<Problem> places(SheetDocument document, SheetLabels labels) {
        Map<String, Tab> tabs = new HashMap<>();
        document.sheets().forEach(tab -> tabs.put(tab.key(), tab));
        Set<String> ids = new HashSet<>();
        labels.labels().forEach(label -> ids.add(label.id()));
        Map<String, Integer> continued = new HashMap<>();
        List<Problem> out = new ArrayList<>();
        for (int i = 0; i < labels.labels().size(); i++) {
            Label label = labels.labels().get(i);
            String place = PLACE + "[" + i + "]";
            String id = label.id();
            Tab tab = tabs.get(label.sheet());
            if (tab == null) {
                out.add(new Problem("label_unknown_sheet", place + ".sheet", "The label " + id
                        + " points into a sheet that does not exist."));
            } else if (!tab.fillable()) {
                out.add(new Problem("label_info_sheet", place + ".sheet", "The label " + id
                        + " points into a sheet that is not filled in."));
            } else if (!shape(label)) {
                out.add(new Problem("label_shape", place, "The parts of the label " + id + " do not fit its kind."));
            } else {
                point(tab, label, place, out);
            }
            continues(label, place, ids, continued, i, out);
        }
        return out;
    }

    /** Whether the parts a label states are those its kind takes: no part that does not belong, none missing. */
    private static boolean shape(Label label) {
        return switch (label.kind()) {
            case CELL -> label.row() != null && label.column() != null && label.points() == null
                    && label.axis() == null && label.targetLine() == null;
            case SERIES -> label.row() != null ^ label.column() != null && label.points() != null
                    && !label.points().isEmpty() && label.axis() != null;
            case LIST -> label.column() != null && label.row() == null && label.points() == null
                    && label.axis() == null && label.targetLine() == null;
        };
    }

    private static void point(Tab tab, Label label, String place, List<Problem> out) {
        SheetGrid body = tab.body();
        Set<String> rows = ids(body.rows());
        Set<String> headers = ids(body.headerRows());
        Set<String> columns = new HashSet<>();
        body.columns().forEach(column -> columns.add(column.id()));
        String id = label.id();
        if (label.kind() == Kind.LIST) {
            if (!columns.contains(label.column())) {
                out.add(new Problem("label_unknown_column", place + ".column", "The column of the label " + id
                        + " is no longer in the sheet."));
            } else if (body.rowsMode() == SheetGrid.RowsMode.FIXED) {
                out.add(new Problem("label_list_fixed", place + ".column", "The label " + id + " is a list, but "
                        + "the filler does not add rows to its sheet."));
            }
            return;
        }
        if (body.dimension() != 2) {
            out.add(new Problem("label_no_rows", place + ".sheet", "The label " + id + " points at a cell or a "
                    + "series, which needs a sheet that names its rows."));
            return;
        }
        if (label.kind() == Kind.CELL) {
            cell(tab, label, place, rows, headers, columns, out);
            return;
        }
        series(label, place, rows, headers, columns, out);
    }

    private static void cell(Tab tab, Label label, String place, Set<String> rows, Set<String> headers,
            Set<String> columns, List<Problem> out) {
        String id = label.id();
        int before = out.size();
        if (headers.contains(label.row())) {
            out.add(new Problem("label_header_row", place + ".row", "The label " + id + " points at a header row; "
                    + "a label points at a row of the body."));
        } else if (!rows.contains(label.row())) {
            out.add(new Problem("label_unknown_row", place + ".row", "The row of the label " + id
                    + " is no longer in the sheet."));
        }
        if (!columns.contains(label.column())) {
            out.add(new Problem("label_unknown_column", place + ".column", "The column of the label " + id
                    + " is no longer in the sheet."));
        }
        if (out.size() > before) {
            return;
        }
        String key = label.row() + ":" + label.column();
        Cell stored = tab.body().cells().get(key);
        if (stored != null && SheetGridValidator.isFixed(stored, false) && !tab.formulas().containsKey(key)) {
            out.add(new Problem("label_cell_fixed", place + ".row", "The cell of the label " + id
                    + " holds a fixed text; a label points at a cell that is filled in or calculated."));
        }
        SheetDocument.Input input = tab.inputs().get(key);
        if (input != null && SheetDocument.ATTACHMENT.equals(input.type())) {
            out.add(new Problem("label_cell_attachment", place + ".row", "The cell of the label " + id
                    + " takes files, which a label cannot read."));
        }
    }

    private static void series(Label label, String place, Set<String> rows, Set<String> headers, Set<String> columns,
            List<Problem> out) {
        String id = label.id();
        boolean alongRow = label.alongRow();
        // The line, the points and the target are rows or columns: which, depends on the way the series runs.
        Set<String> lines = alongRow ? rows : columns;
        Set<String> across = alongRow ? columns : rows;
        String lineName = alongRow ? ".row" : ".column";
        String line = alongRow ? label.row() : label.column();
        if (alongRow && headers.contains(line)) {
            out.add(new Problem("label_header_row", place + lineName, "The label " + id + " points at a header "
                    + "row; a label points at a row of the body."));
            return;
        }
        if (!lines.contains(line)) {
            out.add(new Problem(alongRow ? "label_unknown_row" : "label_unknown_column", place + lineName,
                    "The " + (alongRow ? "row" : "column") + " of the label " + id + " is no longer in the sheet."));
            return;
        }
        Set<String> seen = new HashSet<>();
        for (String point : label.points()) {
            if (!across.contains(point) || !seen.add(point)) {
                out.add(new Problem("label_points", place + ".points", "The points of the label " + id + " must "
                        + "each be a different " + (alongRow ? "column" : "row") + " of the sheet."));
                return;
            }
        }
        if (label.targetLine() != null && (!lines.contains(label.targetLine()) || label.targetLine().equals(line))) {
            out.add(new Problem("label_target", place + ".target", "The target of the label " + id + " must be "
                    + "another " + (alongRow ? "row" : "column") + " of the same sheet."));
            return;
        }
        axis(label, place, alongRow ? concat(rows, headers) : columns, out);
    }

    private static Set<String> concat(Set<String> first, Set<String> second) {
        Set<String> all = new HashSet<>(first);
        all.addAll(second);
        return all;
    }

    /** The axis of a series: the months of a period, or the line that names the points of a dimension. */
    private static void axis(Label label, String place, Set<String> nameLines, List<Problem> out) {
        String id = label.id();
        SheetLabels.Axis axis = label.axis();
        if (axis.type() == AxisType.PERIOD) {
            if (axis.names() != null || axis.months() == null) {
                out.add(new Problem("label_axis", place + ".axis", "The axis of the label " + id + " is a period, "
                        + "which takes the months of its points and nothing else."));
                return;
            }
            Set<Integer> months = new HashSet<>(axis.months());
            if (axis.months().size() != label.points().size() || months.size() != axis.months().size()) {
                out.add(new Problem("label_months", place + ".axis.months", "The months of the label " + id
                        + " must be one for each point and all different."));
            }
        } else if (axis.months() != null || axis.names() == null || !nameLines.contains(axis.names())) {
            out.add(new Problem("label_axis", place + ".axis", "The axis of the label " + id + " is a dimension, "
                    + "which takes the " + (label.alongRow() ? "row" : "column") + " that names its points and "
                    + "nothing else."));
        }
    }

    private static void continues(Label label, String place, Set<String> ids, Map<String, Integer> continued, int at,
            List<Problem> out) {
        if (label.continues() == null) {
            return;
        }
        String id = label.id();
        if (label.continues().equals(id) || ids.contains(label.continues())) {
            // A label that continues one that is still here would be two lines for one measure.
            out.add(new Problem("label_continues_present", place + ".continues", "The label " + id + " continues a "
                    + "label that is still in the template; a label continues one that was deleted."));
        } else if (continued.putIfAbsent(label.continues(), at) != null) {
            out.add(new Problem("label_continues_twice", place + ".continues", "The label " + id + " continues a "
                    + "label that another label already continues."));
        }
    }

    private static Set<String> ids(List<Line> lines) {
        Set<String> ids = new HashSet<>();
        lines.forEach(line -> ids.add(line.id()));
        return ids;
    }

    // ---- two labels at one cell ----

    private List<Problem> overlaps(SheetLabels labels) {
        List<Problem> out = new ArrayList<>();
        Map<String, Integer> owner = new HashMap<>();
        Map<String, Integer> listColumns = new HashMap<>();
        for (int i = 0; i < labels.labels().size(); i++) {
            Label label = labels.labels().get(i);
            if (label.kind() == Kind.LIST) {
                listColumns.put(label.sheet() + "|" + label.column(), i);
            }
        }
        for (int i = 0; i < labels.labels().size(); i++) {
            Label label = labels.labels().get(i);
            boolean clash = false;
            for (String key : cells(label)) {
                Integer other = owner.putIfAbsent(key, i);
                String column = key.substring(key.lastIndexOf(':') + 1);
                Integer inList = listColumns.get(label.sheet() + "|" + column);
                if (other != null && other != i || inList != null && inList != i) {
                    clash = true;
                }
            }
            if (clash) {
                out.add(new Problem("label_overlap", PLACE + "[" + i + "]", "The label " + label.id()
                        + " points at a cell that another label points at."));
            }
        }
        return out;
    }

    /** The cells a cell label or a series owns, each as sheet, row and column (a list owns a column, kept apart). */
    private static List<String> cells(Label label) {
        List<String> keys = new ArrayList<>();
        String prefix = label.sheet() + "|";
        switch (label.kind()) {
            case CELL -> keys.add(prefix + label.row() + ":" + label.column());
            case SERIES -> {
                for (String point : label.points()) {
                    keys.add(prefix + (label.alongRow() ? label.row() + ":" + point : point + ":" + label.column()));
                    if (label.targetLine() != null) {
                        keys.add(prefix + (label.alongRow() ? label.targetLine() + ":" + point
                                : point + ":" + label.targetLine()));
                    }
                }
            }
            default -> {
                // a list label owns a column of rows that the filler adds; it is compared by column, not by cell
            }
        }
        return keys;
    }

    // ---- the sets ----

    private List<Problem> sets(SheetLabels labels) {
        Set<String> ids = new HashSet<>();
        labels.labels().forEach(label -> ids.add(label.id()));
        List<Problem> out = new ArrayList<>();
        for (int i = 0; i < labels.sets().size(); i++) {
            LabelSet set = labels.sets().get(i);
            Set<String> seen = new HashSet<>();
            for (String member : set.members()) {
                if (!ids.contains(member)) {
                    out.add(new Problem("label_set_unknown_member", SETS + "[" + i + "].members",
                            "The set " + set.id() + " names a label that is not in the template."));
                    break;
                }
                if (!seen.add(member)) {
                    out.add(new Problem("label_set_duplicate_member", SETS + "[" + i + "].members",
                            "The set " + set.id() + " names a label twice."));
                    break;
                }
            }
        }
        return out;
    }
}
