package app.platform.sheets.internal;

import app.platform.sheets.internal.SheetDocument.Freeze;
import app.platform.sheets.internal.SheetDocument.Input;
import app.platform.sheets.internal.SheetDocument.InputClass;
import app.platform.sheets.internal.SheetDocument.Print;
import app.platform.sheets.internal.SheetDocument.Tab;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/**
 * Turns a document of format version 2 that already fits its schema into the typed model (SH1A). Like
 * {@link SheetGridReader} it trusts the shape and checks nothing else: every rule is {@link SheetDocumentValidator}'s,
 * which runs on the result. The body of a sheet is read by {@link SheetGridReader#readBody}; the look, the links, the
 * formulas, the conditions and the stated input cells are read here.
 */
final class SheetDocumentReader {

    private SheetDocumentReader() {
    }

    /** The model of the document. */
    static SheetDocument read(JsonNode root) {
        List<Tab> sheets = new ArrayList<>();
        for (JsonNode sheet : root.path("sheets")) {
            sheets.add(tab(sheet));
        }
        return new SheetDocument(sheets, labels(root));
    }

    /** The labels and the sets of a document (L1, ADR-0306); none gives {@link SheetLabels#NONE}. */
    private static SheetLabels labels(JsonNode root) {
        List<SheetLabels.Label> labels = new ArrayList<>();
        for (JsonNode node : root.path("labels")) {
            labels.add(label(node));
        }
        List<SheetLabels.LabelSet> sets = new ArrayList<>();
        for (JsonNode node : root.path("labelSets")) {
            List<String> members = new ArrayList<>();
            for (JsonNode member : node.path("members")) {
                members.add(member.asString());
            }
            sets.add(new SheetLabels.LabelSet(node.path("id").asString(), node.path("name").asString(),
                    node.path("display").asString(), members));
        }
        return labels.isEmpty() && sets.isEmpty() ? SheetLabels.NONE : new SheetLabels(labels, sets);
    }

    private static SheetLabels.Label label(JsonNode node) {
        List<String> points = null;
        if (node.has("points")) {
            points = new ArrayList<>();
            for (JsonNode point : node.path("points")) {
                points.add(point.asString());
            }
        }
        SheetLabels.Axis axis = null;
        JsonNode axisNode = node.path("axis");
        if (axisNode.isObject()) {
            List<Integer> months = null;
            if (axisNode.has("months")) {
                months = new ArrayList<>();
                for (JsonNode month : axisNode.path("months")) {
                    months.add(month.asInt());
                }
            }
            axis = new SheetLabels.Axis(SheetLabels.AxisType.of(axisNode.path("type").asString()).orElseThrow(),
                    months, axisNode.has("names") ? axisNode.path("names").asString() : null);
        }
        JsonNode target = node.path("target");
        String targetLine = !target.isObject() ? null
                : target.has("row") ? target.path("row").asString() : target.path("column").asString();
        return new SheetLabels.Label(node.path("id").asString(), node.path("name").asString(),
                node.path("display").asString(), SheetLabels.Kind.of(node.path("kind").asString()).orElseThrow(),
                node.path("sheet").asString(), node.has("row") ? node.path("row").asString() : null,
                node.has("column") ? node.path("column").asString() : null, points, axis, targetLine,
                node.has("continues") ? node.path("continues").asString() : null,
                node.has("header") ? node.path("header").asString() : null);
    }

    private static Tab tab(JsonNode node) {
        Map<String, SheetLook> looks = new LinkedHashMap<>();
        Map<String, String> links = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> entry : node.path("cells").properties()) {
            SheetLook look = SheetLook.read(entry.getValue().path("look"));
            if (look != null) {
                looks.put(entry.getKey(), look);
            }
            if (entry.getValue().has("link")) {
                links.put(entry.getKey(), entry.getValue().path("link").asString());
            }
        }
        Map<String, String> formulas = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> entry : node.path("cells").properties()) {
            if (entry.getValue().has("formula")) {
                formulas.put(entry.getKey(), entry.getValue().path("formula").asString());
            }
        }
        Map<String, String> columnFormulas = new LinkedHashMap<>();
        for (JsonNode column : node.path("columns")) {
            if (column.has("formula")) {
                columnFormulas.put(column.path("id").asString(), column.path("formula").asString());
            }
        }
        Map<String, Input> inputs = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> entry : node.path("inputs").properties()) {
            inputs.put(entry.getKey(), input(entry.getValue()));
        }
        List<SheetDocument.Condition> conditions = new ArrayList<>();
        for (JsonNode condition : node.path("conditions")) {
            conditions.add(new SheetDocument.Condition(condition.path("from").asString(),
                    condition.path("to").asString(), condition.path("operator").asString(),
                    condition.path("value").asString(),
                    condition.has("value2") ? condition.path("value2").asString() : null,
                    condition.has("fill") ? condition.path("fill").asString() : null,
                    condition.has("colour") ? condition.path("colour").asString() : null));
        }
        JsonNode freeze = node.path("freeze");
        JsonNode print = node.path("print");
        return new Tab(node.path("key").asString(), node.has("title") ? node.path("title").asString() : null,
                node.path("fillable").asBoolean(true),
                freeze.isObject() ? new Freeze(freeze.path("rows").asInt(), freeze.path("columns").asInt()) : null,
                print.isObject() ? new Print(print.path("paper").asString(), print.path("orientation").asString(),
                        print.path("fitToWidth").asBoolean(), print.path("repeatHeaderRows").asBoolean()) : null,
                inputs, fixedFormulaCells(SheetGridReader.readBody(node), formulas), looks, links, conditions,
                formulas, columnFormulas, node.has("score") ? node.path("score").asString() : null);
    }

    /**
     * A cell that holds a formula is a fixed cell (SH2): it is not typed into. A cell that states nothing else gets
     * that kind here, so that the one form of a formula cell does not depend on whether the kind was written; a cell
     * that states it is an input, or holds a text of its own, is left as it came and the validator refuses it.
     */
    private static SheetGrid fixedFormulaCells(SheetGrid body, Map<String, String> formulas) {
        if (formulas.isEmpty()) {
            return body;
        }
        Map<String, SheetGrid.Cell> cells = new LinkedHashMap<>(body.cells());
        for (String key : formulas.keySet()) {
            SheetGrid.Cell cell = cells.get(key);
            if (cell != null && cell.kind() == null && cell.value() == null) {
                cells.put(key, new SheetGrid.Cell(null, cell.style(), SheetGrid.Kind.FIXED));
            }
        }
        return new SheetGrid(body.dimension(), body.rowsMode(), body.columns(), body.headerRows(), body.rows(), cells,
                body.merges());
    }

    private static Input input(JsonNode node) {
        List<String> picklist = null;
        JsonNode list = node.path("picklist");
        if (list.isObject()) {
            picklist = new ArrayList<>();
            for (JsonNode value : list.path("values")) {
                picklist.add(value.asString());
            }
        }
        return new Input(node.has("type") ? node.path("type").asString() : null,
                node.path("required").asBoolean(false),
                node.has("class") ? InputClass.of(node.path("class").asString()).orElseThrow() : InputClass.FILLER,
                picklist, node.has("maxFiles") ? node.path("maxFiles").asInt() : null,
                node.has("prompt") ? node.path("prompt").asString() : null);
    }
}
