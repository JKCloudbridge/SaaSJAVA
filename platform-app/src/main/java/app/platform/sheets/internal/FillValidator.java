package app.platform.sheets.internal;

import app.platform.sheets.internal.SheetGrid.Column;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Checks the cells of a fill-in completely, in a fixed order, and says every place that is wrong in fixed words (FF1,
 * ADR-0192). It is the pipeline of the grid validator again ({@link SheetGridValidator}): <strong>the first stage with
 * a problem answers alone</strong>, so a document that is too large is never parsed and one that is not JSON is never
 * measured for its shape.
 *
 * <ol>
 *   <li>Size, as the bytes that arrived, before anything is parsed; then nesting, read from the raw bytes.</li>
 *   <li>JSON, with a repeated key refused.</li>
 *   <li>The retired fill formats 1 and 2, refused with their own code (RV1, ADR-0304); then the shape of fill format 3:
 *       the format number, a list of sheets each named by its key, a list of rows in each, each with an identifier and
 *       its cells, a value that is text, yes or no, a list of files, a Yes/No answer with a reason, or nothing.</li>
 *   <li>The sheets (SH7, ADR-0264): the fill-in holds one entry for each tab of the Revision it is pinned to that
 *       takes a fill-in, once, in the order of the Revision, and none for any other.</li>
 *   <li>Limits that are settings: the rows of each sheet, the length of a text.</li>
 *   <li>Text: no markup and no control characters.</li>
 *   <li>Rows, in each sheet: an identifier used once; a row of the sheet or a row the filler added, and the filler may
 *       add rows only where the sheet allows it.</li>
 *   <li>Cells: the column exists in the version the fill-in is pinned to, the cell is an input cell, and the value fits
 *       the type of the column.</li>
 * </ol>
 *
 * <p>An accepted document is returned in its <em>canonical</em> form: nothing is stored for a cell with no value and
 * the rows of the sheet that hold no value are left out (the document is sparse), the sheets are in the order of the
 * Revision, the rows of a sheet come first in the sheet's order and then the rows the filler added in the order given,
 * and every object's keys are in order, so the same fill-in always has the same text and the same hash.
 *
 * <p>Whether the fill-in is <em>complete</em> (every required value there) is a separate question, asked when it is
 * sent for review ({@link #completeness}); a draft may be saved half done. A problem names a place made of positions
 * and identifiers only, and its words never repeat a typed text or a key: the cells are the organization's text
 * (ADR-0012).
 */
final class FillValidator {

    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,40}");
    private static final int MOST_PROBLEMS = 20;
    /** The most sheets a template holds (SH7): a fill-in names at most as many. */
    private static final int MOST_SHEETS = 8;
    private static final String ROOT = "cells";
    private static final JsonMapper WRITER = JsonMapper.builder().build();

    /**
     * The canonical text of a fill-in that holds nothing: what a new fill-in starts as, one empty entry for each tab of
     * its Revision that takes a fill-in.
     */
    static String empty(List<String> sheetKeys) {
        return write(new FillCells(sheetKeys.stream().map(key -> new FillDoc(key, List.<FillDoc.Row>of())).toList()));
    }

    /**
     * One problem: a stable code (for tests and metrics), the place and the words shown to the person.
     *
     * @param code a lower case code
     * @param place where, for example {@code cells.rows[2].cells.colA}
     * @param message what is wrong
     */
    record Problem(String code, String place, String message) {
    }

    /**
     * An accepted document.
     *
     * @param cells the normalised model: the cells of each sheet that is filled in
     * @param canonical the canonical JSON text
     * @param hash the SHA-256 of the canonical text as UTF-8
     * @param bytes the length of the canonical text as UTF-8
     */
    record Checked(FillCells cells, String canonical, byte[] hash, int bytes) {

        @Override
        public String toString() {
            return "Checked[redacted]";
        }
    }

    /**
     * The outcome: an accepted document, or the problems of the first stage that found any.
     *
     * @param checked the accepted document, or null
     * @param problems the problems, empty when accepted
     */
    record Result(Checked checked, List<Problem> problems) {

        boolean accepted() {
            return checked != null;
        }
    }

    /** A row as it arrived, before the sheet is asked about it. */
    private record RawRow(String id, Map<String, Object> cells) {
    }

    /** The cells of one sheet as they arrived: its key (null when it was not a valid key) and its rows. */
    private record RawTab(String key, List<RawRow> rows) {
    }

    private final FillProperties properties;
    private final int maxCellChars;
    private final JsonMapper json = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();

    FillValidator(FillProperties properties, SheetProperties.Limits limits) {
        this.properties = properties;
        this.maxCellChars = limits.maxCellChars();
    }

    /** Checks the bytes of a cells document as they arrived, against the sheet version the fill-in is pinned to. */
    Result check(byte[] raw, FillStructures structures) {
        if (raw.length > properties.maxBytes()) {
            return rejected(new Problem("too_large", ROOT, "The fill-in is larger than the allowed size of "
                    + properties.maxBytes() + " bytes."));
        }
        // Format 3 puts the rows inside the sheet and a list of files inside a cell: two more levels than the setting,
        // which counted the levels of the first format of a fill-in.
        int deepest = properties.maxDepth() + 2;
        if (SheetGridValidator.nestingOf(raw) > deepest) {
            return rejected(new Problem("too_deep", ROOT, "The fill-in is nested deeper than the allowed "
                    + deepest + " levels."));
        }
        JsonNode document;
        try {
            document = json.readTree(raw);
        } catch (RuntimeException e) {
            // The parser's own message quotes the text it choked on: say nothing of it.
            return rejected(new Problem("not_json", ROOT, "The fill-in is not valid JSON, or it repeats a key."));
        }
        if (document == null || document.isMissingNode() || document.isNull()) {
            return rejected(new Problem("not_json", ROOT, "The fill-in is not valid JSON, or it repeats a key."));
        }
        if (isRetired(document)) {
            return rejected(new Problem("fill_format_retired", ROOT + ".formatVersion", SheetFormats.FILL_RETIRED));
        }
        List<Problem> shape = new ArrayList<>();
        List<RawTab> tabs = shape(document, shape);
        if (!shape.isEmpty()) {
            return capped(shape);
        }
        List<Problem> sheet = sheetProblems(tabs, structures);
        if (!sheet.isEmpty()) {
            return capped(sheet);
        }
        List<Supplier<List<Problem>>> stages = List.of(() -> limitProblems(tabs, structures),
                () -> textProblems(tabs, structures), () -> rowProblems(tabs, structures),
                () -> cellProblems(tabs, structures));
        for (Supplier<List<Problem>> next : stages) {
            List<Problem> stage = next.get();
            if (!stage.isEmpty()) {
                return capped(stage);
            }
        }
        FillCells normal = normalize(tabs, structures);
        String canonical = write(normal);
        byte[] bytes = canonical.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > properties.maxBytes()) {
            return rejected(new Problem("too_large", ROOT, "The fill-in is larger than the allowed size of "
                    + properties.maxBytes() + " bytes."));
        }
        return new Result(new Checked(normal, canonical, SheetGridWriter.sha256(bytes), bytes.length), List.of());
    }

    /**
     * Reads a document this class wrote earlier. It trusts the shape: what is stored passed {@link #check} when it was
     * saved, so a mistake here is an internal one and fails loudly.
     */
    FillCells read(String stored) {
        JsonNode root = WRITER.readTree(stored);
        List<FillDoc> tabs = new ArrayList<>();
        for (JsonNode body : root.path("sheets")) {
            List<FillDoc.Row> rows = new ArrayList<>();
            for (JsonNode row : body.path("rows")) {
                Map<String, Object> cells = new LinkedHashMap<>();
                for (Map.Entry<String, JsonNode> cell : row.path("cells").properties()) {
                    JsonNode value = cell.getValue();
                    if (value.isArray()) {
                        List<String> files = new ArrayList<>();
                        value.forEach(file -> files.add(file.asString()));
                        cells.put(cell.getKey(), files);
                    } else if (value.isObject()) {
                        cells.put(cell.getKey(), new FillDoc.Choice(
                                value.has("answer") ? value.path("answer").asBoolean() : null,
                                value.has("reason") ? value.path("reason").asString() : null));
                    } else {
                        cells.put(cell.getKey(), value.isBoolean() ? (Object) value.asBoolean() : value.asString());
                    }
                }
                rows.add(new FillDoc.Row(row.path("id").asString(), cells));
            }
            tabs.add(new FillDoc(body.path("key").asString(), rows));
        }
        return new FillCells(tabs);
    }

    /** The canonical text of a document: fill format 3, every object's keys in order. */
    static String write(FillCells cells) {
        Map<String, Object> root = new TreeMap<>();
        root.put("formatVersion", FillDoc.FORMAT_THREE);
        List<Object> sheets = new ArrayList<>();
        for (FillDoc doc : cells.tabs()) {
            List<Object> rows = new ArrayList<>();
            for (FillDoc.Row row : doc.rows()) {
                Map<String, Object> one = new TreeMap<>();
                one.put("id", row.id());
                Map<String, Object> values = new TreeMap<>();
                row.cells().forEach((column, value) -> values.put(column, written(value)));
                one.put("cells", values);
                rows.add(one);
            }
            Map<String, Object> sheet = new TreeMap<>();
            sheet.put("key", doc.sheetKey());
            sheet.put("rows", rows);
            sheets.add(sheet);
        }
        root.put("sheets", sheets);
        return WRITER.writeValueAsString(root);
    }

    /**
     * A value as it is written: a choice as an object of the parts it has, keys in order (SH5.1); everything else as it
     * is.
     */
    private static Object written(Object value) {
        if (value instanceof FillDoc.Choice choice) {
            Map<String, Object> out = new TreeMap<>();
            if (choice.answer() != null) {
                out.put("answer", choice.answer());
            }
            if (choice.reason() != null) {
                out.put("reason", choice.reason());
            }
            return out;
        }
        return value;
    }

    /**
     * What is still to fill in before the fill-in can be sent for review: in each sheet that is filled in, a sheet
     * whose filler adds the rows needs at least one, and every required column needs a value in every row, the rows of
     * the sheet that hold nothing included. A cell the sheet fixes is never asked for. A sheet that is not filled in
     * is never asked about. At most twenty problems, the sheets in the order of the Revision.
     */
    List<Problem> completeness(FillStructures structures, FillCells cells) {
        List<Problem> out = new ArrayList<>();
        for (FillStructure structure : structures.fillable()) {
            FillDoc doc = cells.tab(structure.sheetKey());
            if (doc == null) {
                doc = new FillDoc(structure.sheetKey(), List.of());
            }
            String prefix = structures.prefix(structure.sheetKey());
            if (structure.fillerAddsAllRows() && doc.rows().isEmpty()) {
                out.add(new Problem("no_rows", prefix + ".rows",
                        "A sheet whose filler adds the rows needs at least one row."));
            } else {
                out.addAll(completenessThree(structure, doc, prefix));
            }
            if (out.size() >= MOST_PROBLEMS) {
                break;
            }
        }
        return out.size() > MOST_PROBLEMS ? out.subList(0, MOST_PROBLEMS) : out;
    }

    /**
     * A value is required where the cell says so, else where its column does (SH5). A cell of a calculated column and a
     * fixed cell are never asked for. An attachment cell is complete with at least one file named; that the file still
     * exists is the lifecycle's question, asked with the files of the header.
     */
    private List<Problem> completenessThree(FillStructure structure, FillDoc doc, String prefix) {
        List<Problem> all = missingValues(structure, doc, prefix);
        return all.size() > MOST_PROBLEMS ? all.subList(0, MOST_PROBLEMS) : all;
    }

    /**
     * How many required values each tab that takes a fill-in still lacks (SH7), by the key of the tab, in the order of
     * the Revision: the same question {@link #completeness} asks, counted in full. A sheet where the filler adds the
     * rows and that has no row yet lacks one thing, a row. Only a number leaves: no place and no key of a cell.
     */
    Map<String, Integer> requiredEmptyCounts(FillStructures structures, FillCells cells) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (FillStructure structure : structures.fillable()) {
            FillDoc doc = cells.tab(structure.sheetKey());
            if (doc == null) {
                doc = new FillDoc(structure.sheetKey(), List.of());
            }
            out.put(structure.sheetKey(), structure.fillerAddsAllRows() && doc.rows().isEmpty() ? 1
                    : missingValues(structure, doc, "cells").size());
        }
        return out;
    }

    private List<Problem> missingValues(FillStructure structure, FillDoc doc, String prefix) {
        List<Problem> out = new ArrayList<>();
        Map<String, FillDoc.Row> byId = new LinkedHashMap<>();
        doc.rows().forEach(row -> byId.put(row.id(), row));
        for (String rowId : structure.namedRows()) {
            FillDoc.Row row = byId.get(rowId);
            for (Column column : structure.columns()) {
                if (structure.isInput(rowId, column.id()) && asked(structure.effective(rowId, column.id()))
                        && (row == null || !answered(row.cells().get(column.id())))) {
                    out.add(missing(prefix + ".rows." + rowId + ".cells." + column.id()));
                }
            }
        }
        for (int i = 0; i < doc.rows().size(); i++) {
            FillDoc.Row row = doc.rows().get(i);
            if (structure.isNamedRow(row.id())) {
                continue;
            }
            for (Column column : structure.columns()) {
                if (structure.isInput(row.id(), column.id()) && asked(structure.effective(row.id(), column.id()))
                        && !answered(row.cells().get(column.id()))) {
                    out.add(missing(prefix + ".rows[" + i + "].cells." + column.id()));
                }
            }
        }
        return out;
    }

    /** Every file identifier the cells of a fill-in name, in the order of the sheets and of the cells. */
    static List<String> attachmentIds(FillCells cells) {
        List<String> ids = new ArrayList<>();
        for (FillDoc doc : cells.tabs()) {
            for (FillDoc.Row row : doc.rows()) {
                for (Object value : row.cells().values()) {
                    if (value instanceof List<?> files) {
                        files.forEach(file -> ids.add((String) file));
                    }
                }
            }
        }
        return ids;
    }

    /**
     * The attachment cells that name a file that is not on the header any more or never was (SH5, ADR-0254): a cell
     * names only a file of its own fill-in. The words never repeat an identifier.
     */
    static List<Problem> unknownFiles(FillCells cells, FillStructures structures, java.util.Set<String> existing) {
        List<Problem> out = new ArrayList<>();
        for (FillDoc doc : cells.tabs()) {
            String prefix = structures.prefix(doc.sheetKey());
            for (int i = 0; i < doc.rows().size(); i++) {
                for (Map.Entry<String, Object> cell : doc.rows().get(i).cells().entrySet()) {
                    if (cell.getValue() instanceof List<?> files && !existing.containsAll(files)) {
                        out.add(new Problem("file_unknown", cellPlace(prefix, i, cell.getKey()),
                                "A file named here is not on this fill-in."));
                    }
                }
            }
        }
        return out.size() > MOST_PROBLEMS ? out.subList(0, MOST_PROBLEMS) : out;
    }

    /**
     * Whether a cell holds what a required cell needs: any value, except that a Yes/No cell with a reason needs its
     * answer (SH5.1, ADR-0263): the reason is never compulsory and is not an answer.
     */
    private static boolean answered(Object value) {
        return value != null && (!(value instanceof FillDoc.Choice choice) || choice.answer() != null);
    }

    /** The filler is asked for the cells of the filler's class; the reviewer's cells are the reviewer's to fill. */
    private static boolean asked(FillStructure.Effective cell) {
        return cell.required() && cell.cls() == SheetDocument.InputClass.FILLER;
    }

    private static Problem missing(String place) {
        return new Problem("required", place, "A value that is required is missing.");
    }

    // ---- shape ----

    /** Reads the sheets of a document, saying every place whose shape is wrong. */
    private List<RawTab> shape(JsonNode root, List<Problem> out) {
        List<RawTab> rows = new ArrayList<>();
        if (!root.isObject()) {
            out.add(new Problem("shape", ROOT, "This has the wrong kind of value."));
            return rows;
        }
        JsonNode format = root.path("formatVersion");
        for (Map.Entry<String, JsonNode> entry : root.properties()) {
            if (!"formatVersion".equals(entry.getKey()) && !"sheets".equals(entry.getKey())) {
                out.add(new Problem("shape", ROOT + ".…", "This is not allowed here."));
            }
        }
        if (!format.isInt() || format.asInt() != FillDoc.FORMAT_THREE) {
            out.add(new Problem("format", ROOT + ".formatVersion", "The format of the fill-in is not supported."));
            return rows;
        }
        return shapeOfSheets(root.path("sheets"), out);
    }

    /** Whether a parsed document states one of the retired fill formats 1 and 2 (RV1, ADR-0304). */
    private static boolean isRetired(JsonNode document) {
        JsonNode format = document.path("formatVersion");
        return document.isObject() && format.isInt() && (format.asInt() == 1 || format.asInt() == 2);
    }

    /**
     * The entries of {@code sheets}, one for each sheet that is filled in, each named by the key of the sheet with its
     * rows inside. A problem of shape is told at {@code cells.rows[..]} when there is one entry, as it always was, and
     * at {@code cells.sheets[<position>]} when there are several.
     */
    private List<RawTab> shapeOfSheets(JsonNode list, List<Problem> out) {
        List<RawTab> tabs = new ArrayList<>();
        String place = ROOT + ".sheets";
        if (!list.isArray()) {
            out.add(new Problem("shape", place, "This is needed here and is missing."));
            return tabs;
        }
        if (list.isEmpty() || list.size() > MOST_SHEETS) {
            out.add(new Problem("sheet_count", place, "A fill-in holds the cells of at least one and at most "
                    + MOST_SHEETS + " sheets."));
            return tabs;
        }
        for (int s = 0; s < list.size(); s++) {
            String at = place + "[" + s + "]";
            String base = list.size() == 1 ? ROOT : at;
            JsonNode sheet = list.get(s);
            if (!sheet.isObject()) {
                out.add(new Problem("shape", at, "This has the wrong kind of value."));
                continue;
            }
            for (Map.Entry<String, JsonNode> entry : sheet.properties()) {
                if (!"key".equals(entry.getKey()) && !"rows".equals(entry.getKey())) {
                    out.add(new Problem("shape", at + ".…", "This is not allowed here."));
                }
            }
            JsonNode key = sheet.path("key");
            String sheetKey = null;
            if (!key.isString() || !ID.matcher(key.asString()).matches()) {
                out.add(new Problem("shape", at + ".key", "An identifier has an invalid shape."));
            } else {
                sheetKey = key.asString();
            }
            JsonNode body = sheet.path("rows");
            if (!body.isArray()) {
                out.add(new Problem("shape", at + ".rows", "This is needed here and is missing."));
                continue;
            }
            List<RawRow> rows = new ArrayList<>();
            for (int i = 0; i < body.size(); i++) {
                shapeOfRow(body.get(i), i, rows, out, base);
            }
            tabs.add(new RawTab(sheetKey, rows));
        }
        return tabs;
    }

    /**
     * The sheets of the fill-in against the Revision it is pinned to: each key names a sheet of it that takes a
     * fill-in, none twice, and the fill-in holds every such sheet in the order of the Revision.
     */
    private static List<Problem> sheetProblems(List<RawTab> tabs, FillStructures structures) {
        List<Problem> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        List<String> given = new ArrayList<>();
        for (int i = 0; i < tabs.size(); i++) {
            String key = tabs.get(i).key();
            String place = ROOT + ".sheets[" + i + "]";
            if (!structures.hasTab(key)) {
                out.add(new Problem("sheet_unknown", place + ".key", "The sheet does not exist."));
            } else if (structures.of(key) == null) {
                out.add(new Problem("sheet_not_fillable", place, "This sheet cannot be filled in."));
            } else if (!seen.add(key)) {
                out.add(new Problem("sheet_duplicate", place + ".key", "A sheet is given twice."));
            } else {
                given.add(key);
            }
        }
        if (out.isEmpty() && !given.equals(structures.fillableKeys())) {
            boolean missing = !given.containsAll(structures.fillableKeys());
            out.add(missing
                    ? new Problem("sheet_missing", ROOT + ".sheets", "A fill-in holds the cells of every sheet that "
                            + "is filled in.")
                    : new Problem("sheet_order", ROOT + ".sheets", "The sheets of a fill-in are in the order of the "
                            + "revision."));
        }
        return out;
    }

    private void shapeOfRow(JsonNode row, int index, List<RawRow> rows, List<Problem> out, String base) {
        String place = base + ".rows[" + index + "]";
        if (!row.isObject()) {
            out.add(new Problem("shape", place, "This has the wrong kind of value."));
            return;
        }
        for (Map.Entry<String, JsonNode> entry : row.properties()) {
            if (!"id".equals(entry.getKey()) && !"cells".equals(entry.getKey())) {
                out.add(new Problem("shape", place + ".…", "This is not allowed here."));
            }
        }
        JsonNode id = row.path("id");
        if (!id.isString() || !ID.matcher(id.asString()).matches()) {
            out.add(new Problem("shape", place + ".id", "An identifier has an invalid shape."));
        }
        JsonNode cells = row.path("cells");
        if (!cells.isObject()) {
            out.add(new Problem("shape", place + ".cells", "This is needed here and is missing."));
            return;
        }
        Map<String, Object> values = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> cell : cells.properties()) {
            if (!ID.matcher(cell.getKey()).matches()) {
                out.add(new Problem("shape", place + ".cells.…", "An identifier has an invalid shape."));
                continue;
            }
            JsonNode value = cell.getValue();
            if (value.isString()) {
                values.put(cell.getKey(), value.asString());
            } else if (value.isBoolean()) {
                values.put(cell.getKey(), value.asBoolean());
            } else if (value.isNull()) {
                values.put(cell.getKey(), null);
            } else if (value.isArray()) {
                List<Object> files = new ArrayList<>();
                boolean plain = true;
                for (JsonNode file : value) {
                    plain &= file.isString();
                    files.add(file.isString() ? file.asString() : "");
                }
                if (plain) {
                    values.put(cell.getKey(), files);
                } else {
                    out.add(new Problem("shape", place + ".cells." + cell.getKey(),
                            "This has the wrong kind of value."));
                }
            } else if (value.isObject()) {
                FillDoc.Choice choice = choiceOf(value);
                if (choice != null) {
                    values.put(cell.getKey(), choice);
                } else {
                    out.add(new Problem("shape", place + ".cells." + cell.getKey(),
                            "This has the wrong kind of value."));
                }
            } else {
                out.add(new Problem("shape", place + ".cells." + cell.getKey(), "This has the wrong kind of value."));
            }
        }
        if (id.isString()) {
            rows.add(new RawRow(id.asString(), values));
        }
    }

    /**
     * The value of a Yes/No cell with a reason as it arrived (SH5.1, ADR-0263): an object with at most an
     * {@code answer} that is yes or no and a {@code reason} that is text; anything else in it is the wrong shape. An
     * empty reason is no reason, so one meaning has one form.
     */
    private static FillDoc.Choice choiceOf(JsonNode value) {
        Boolean answer = null;
        String reason = null;
        for (Map.Entry<String, JsonNode> part : value.properties()) {
            JsonNode given = part.getValue();
            if ("answer".equals(part.getKey()) && given.isBoolean()) {
                answer = given.asBoolean();
            } else if ("reason".equals(part.getKey()) && given.isString()) {
                reason = given.asString().isEmpty() ? null : given.asString();
            } else if (!given.isNull() || !Set.of("answer", "reason").contains(part.getKey())) {
                return null;
            }
        }
        return new FillDoc.Choice(answer, reason);
    }

    // ---- limits and text ----

    /** The rows of each sheet are limited on their own (the bytes are limited for the whole fill-in). */
    private List<Problem> limitProblems(List<RawTab> tabs, FillStructures structures) {
        List<Problem> out = new ArrayList<>();
        for (RawTab tab : tabs) {
            String prefix = structures.prefix(tab.key());
            List<RawRow> rows = tab.rows();
            if (rows.size() > properties.maxRows()) {
                out.add(new Problem("too_many_rows", prefix + ".rows", "There are more rows than the allowed "
                        + properties.maxRows() + "."));
            }
            for (int i = 0; i < rows.size(); i++) {
                for (Map.Entry<String, Object> cell : rows.get(i).cells().entrySet()) {
                    String text = textOf(cell.getValue());
                    if (text != null && text.length() > maxCellChars) {
                        out.add(new Problem("text_too_long", cellPlace(prefix, i, cell.getKey()),
                                "A text is longer than the allowed " + maxCellChars + " characters."));
                    }
                }
            }
        }
        return out;
    }

    private List<Problem> textProblems(List<RawTab> tabs, FillStructures structures) {
        List<Problem> out = new ArrayList<>();
        for (RawTab tab : tabs) {
            String prefix = structures.prefix(tab.key());
            for (int i = 0; i < tab.rows().size(); i++) {
                for (Map.Entry<String, Object> cell : tab.rows().get(i).cells().entrySet()) {
                    String text = textOf(cell.getValue());
                    if (text != null && CellValues.unsafe(text)) {
                        out.add(new Problem("unsafe_text", cellPlace(prefix, i, cell.getKey()),
                                CellValues.TEXT_UNSAFE));
                    }
                }
            }
        }
        return out;
    }

    /** The text a value holds: the text itself, or the reason of a Yes/No cell with a reason; else null. */
    private static String textOf(Object value) {
        if (value instanceof FillDoc.Choice choice) {
            return choice.reason();
        }
        return value instanceof String text ? text : null;
    }

    // ---- rows and cells ----

    /** A row identifier is unique inside its own sheet: two sheets may both have a row r1. */
    private List<Problem> rowProblems(List<RawTab> tabs, FillStructures structures) {
        List<Problem> out = new ArrayList<>();
        for (RawTab tab : tabs) {
            FillStructure structure = structures.of(tab.key());
            String prefix = structures.prefix(tab.key());
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < tab.rows().size(); i++) {
                String id = tab.rows().get(i).id();
                String place = prefix + ".rows[" + i + "]";
                if (!seen.add(id)) {
                    out.add(new Problem("duplicate_row", place + ".id", "An identifier is used twice."));
                } else if (!structure.isNamedRow(id)) {
                    if (structure.isReserved(id)) {
                        out.add(new Problem("row_id_reserved", place + ".id",
                                "An identifier belongs to a column or a header row of the sheet."));
                    } else if (!structure.addsRows()) {
                        out.add(new Problem("rows_fixed", place,
                                "The rows of this sheet are fixed: a row cannot be added."));
                    }
                }
            }
        }
        return out;
    }

    private List<Problem> cellProblems(List<RawTab> tabs, FillStructures structures) {
        List<Problem> out = new ArrayList<>();
        for (RawTab tab : tabs) {
            FillStructure structure = structures.of(tab.key());
            String prefix = structures.prefix(tab.key());
            for (int i = 0; i < tab.rows().size(); i++) {
                RawRow row = tab.rows().get(i);
                for (Map.Entry<String, Object> cell : row.cells().entrySet()) {
                    String place = cellPlace(prefix, i, cell.getKey());
                    Column column = structure.column(cell.getKey());
                    if (column == null) {
                        // A key that is not a column of the sheet is whatever the sender typed, even when it looks
                        // like an identifier, and is never repeated.
                        out.add(new Problem("cell_unknown", prefix + ".rows[" + i + "].cells.…",
                                "A cell points at a column that does not exist."));
                    } else if (isEmpty(cell.getValue())) {
                        continue; // nothing is stored for an empty cell
                    } else if (!structure.isInput(row.id(), column.id())) {
                        out.add(new Problem("cell_not_input", place, "This cell cannot be typed into."));
                    } else {
                        String bad = CellValues.problem(structure.effective(row.id(), column.id()), cell.getValue());
                        if (bad != null) {
                            out.add(new Problem("value_type", place, bad));
                        }
                    }
                }
            }
        }
        return out;
    }

    private static boolean isEmpty(Object value) {
        return value == null || value instanceof String text && text.isEmpty()
                || value instanceof List<?> list && list.isEmpty()
                || value instanceof FillDoc.Choice choice && choice.isEmpty();
    }

    // ---- canonical form ----

    private static FillCells normalize(List<RawTab> tabs, FillStructures structures) {
        List<FillDoc> docs = new ArrayList<>();
        // The sheets are in the order of the Revision, whatever the order they arrived in (the check has said they
        // are all there).
        for (FillStructure structure : structures.fillable()) {
            for (RawTab tab : tabs) {
                if (structure.sheetKey().equals(tab.key())) {
                    docs.add(normalize(tab.rows(), structure, tab.key()));
                }
            }
        }
        return new FillCells(docs);
    }

    private static FillDoc normalize(List<RawRow> rows, FillStructure structure, String sheetKey) {
        Map<String, FillDoc.Row> named = new LinkedHashMap<>();
        List<FillDoc.Row> added = new ArrayList<>();
        for (RawRow row : rows) {
            Map<String, Object> cells = new LinkedHashMap<>();
            row.cells().forEach((column, value) -> {
                if (!isEmpty(value)) {
                    cells.put(column, value);
                }
            });
            FillDoc.Row one = new FillDoc.Row(row.id(), cells);
            if (structure.isNamedRow(row.id())) {
                named.put(row.id(), one);
            } else {
                added.add(one);
            }
        }
        List<FillDoc.Row> ordered = new ArrayList<>();
        for (String id : structure.namedRows()) {
            FillDoc.Row row = named.get(id);
            if (row != null && !row.cells().isEmpty()) {
                ordered.add(row);
            }
        }
        ordered.addAll(added);
        return new FillDoc(sheetKey, ordered);
    }

    private static Result rejected(Problem problem) {
        return new Result(null, List.of(problem));
    }

    private static Result capped(List<Problem> problems) {
        return new Result(null, problems.size() > MOST_PROBLEMS ? problems.subList(0, MOST_PROBLEMS) : problems);
    }

    private static String cellPlace(String prefix, int row, String column) {
        return prefix + ".rows[" + row + "].cells." + column;
    }
}
