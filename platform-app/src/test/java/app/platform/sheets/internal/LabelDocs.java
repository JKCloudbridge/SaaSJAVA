package app.platform.sheets.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Documents with labels for the tests of the sheets module (L1, ADR-0306), as plain maps so that a test breaks one
 * thing at a time. {@link #base()} is a valid template of three sheets with no label: a fixed form that names its
 * rows (the sheet {@code main}: four columns, one header row, three rows), a sheet where the filler adds the rows
 * ({@code t2}) and an information sheet ({@code info}). {@link #valid()} is the same with one label of every kind, a
 * set and a label that continues one of an earlier Revision.
 *
 * <p>The cells are placed so that the labels of {@link #valid()} do not touch each other: a cell label at
 * {@code r1:c2},
 * a series along {@code r2} (target {@code r3}) and a series along {@code r1} over the other columns. A fixed text sits
 * at {@code r2:c1} and an attachment cell at {@code r3:c1}, for the tests of the cells a label may not point at.
 */
final class LabelDocs {

    private LabelDocs() {
    }

    /** A valid document with no label. */
    static Map<String, Object> base() {
        Map<String, Object> main = GridDocs.map("key", "main", "dimension", 2, "rowsMode", "FIXED",
                "columns", list(GridDocs.column("c1", "KPI", "text"), GridDocs.column("c2", "April", "number"),
                        GridDocs.column("c3", "May", "number"), GridDocs.column("c4", "June", "number")),
                "headerRows", list(GridDocs.map("id", "h1")),
                "rows", list(GridDocs.map("id", "r1", "label", "One"), GridDocs.map("id", "r2", "label", "Two"),
                        GridDocs.map("id", "r3", "label", "Three")),
                "cells", GridDocs.map("h1:c2", GridDocs.map("value", "Apr"), "h1:c3", GridDocs.map("value", "May"),
                        "h1:c4", GridDocs.map("value", "Jun"),
                        "r2:c1", GridDocs.map("value", "Fixed text", "kind", "fixed")),
                "merges", new ArrayList<>(),
                "inputs", GridDocs.map("r3:c1", GridDocs.map("type", "attachment")));
        Map<String, Object> rows = GridDocs.map("key", "t2", "dimension", 1, "rowsMode", "REPEATABLE",
                "columns", list(GridDocs.column("l1", "Amount", "number"), GridDocs.column("l2", "Note", "text")),
                "headerRows", list(GridDocs.map("id", "h1")), "rows", new ArrayList<>(), "cells", GridDocs.map(),
                "merges", new ArrayList<>());
        Map<String, Object> info = GridDocs.map("key", "info", "fillable", false, "dimension", 2, "rowsMode", "FIXED",
                "columns", list(GridDocs.column("i1", "Text", "text")), "headerRows", list(GridDocs.map("id", "h1")),
                "rows", list(GridDocs.map("id", "r1")),
                "cells", GridDocs.map("r1:i1", GridDocs.map("value", "Read me", "kind", "fixed")),
                "merges", new ArrayList<>());
        return GridDocs.map("formatVersion", 2, "sheets", list(main, rows, info));
    }

    /** {@link #base()} with one label of every kind, a set, and a label that continues an earlier one. */
    static Map<String, Object> valid() {
        Map<String, Object> document = base();
        document.put("labels", list(
                cell("lbl00001", "plant_score", "main", "r1", "c2"),
                series("lbl00002", "cost_pct", "main", "r2", null, List.of("c2", "c3", "c4"),
                        GridDocs.map("type", "period", "months", list(1, 2, 3)), "r3"),
                series("lbl00003", "by_month", "main", "r1", null, List.of("c3", "c4"),
                        GridDocs.map("type", "dimension", "names", "h1"), null),
                listColumn("lbl00004", "amounts", "t2", "l1"),
                withContinues(cell("lbl00005", "previous", "main", "r1", "c1"), "lbl0old01")));
        document.put("labelSets", list(GridDocs.map("id", "set00001", "name", "all_kpi", "display", "All KPIs",
                "members", list("lbl00002", "lbl00001"))));
        return document;
    }

    static Map<String, Object> cell(String id, String name, String sheet, String row, String column) {
        return GridDocs.map("id", id, "name", name, "display", "Display of " + name, "kind", "cell", "sheet", sheet,
                "row", row, "column", column);
    }

    /**
     * A series.
     *
     * @param row the line of a series along a row, or null
     * @param column the line of a series along a column, or null
     * @param target the line of the target series, or null
     */
    static Map<String, Object> series(String id, String name, String sheet, String row, String column,
            List<String> points, Map<String, Object> axis, String target) {
        Map<String, Object> label = GridDocs.map("id", id, "name", name, "display", "Display of " + name, "kind",
                "series", "sheet", sheet);
        if (row != null) {
            label.put("row", row);
        }
        if (column != null) {
            label.put("column", column);
        }
        label.put("points", new ArrayList<>(points));
        label.put("axis", axis);
        if (target != null) {
            label.put("target", row != null ? GridDocs.map("row", target) : GridDocs.map("column", target));
        }
        return label;
    }

    /** A list label on a column. */
    static Map<String, Object> listColumn(String id, String name, String sheet, String column) {
        return GridDocs.map("id", id, "name", name, "display", "Display of " + name, "kind", "list", "sheet", sheet,
                "column", column);
    }

    static Map<String, Object> withContinues(Map<String, Object> label, String continues) {
        label.put("continues", continues);
        return label;
    }

    @SafeVarargs
    @SuppressWarnings("varargs") // the array is only read, never stored or exposed
    static <T> List<T> list(T... items) {
        return new ArrayList<>(java.util.Arrays.asList(items));
    }

    @SuppressWarnings("unchecked") // the documents are built by this class
    static List<Map<String, Object>> labels(Map<String, Object> document) {
        return (List<Map<String, Object>>) document.get("labels");
    }

    @SuppressWarnings("unchecked") // as above
    static List<Map<String, Object>> sets(Map<String, Object> document) {
        return (List<Map<String, Object>>) document.get("labelSets");
    }

    /** The columns of one sheet, as the mutable list the document holds. */
    static List<Map<String, Object>> columnsOf(Map<String, Object> document, int sheet) {
        return GridDocs.list(sheet(document, sheet), "columns");
    }

    @SuppressWarnings("unchecked") // as above
    static Map<String, Object> sheet(Map<String, Object> document, int index) {
        return ((List<Map<String, Object>>) document.get("sheets")).get(index);
    }
}
