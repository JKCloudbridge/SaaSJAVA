package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sheets.internal.SheetDocument.Tab;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Format version 2 and fill format 3 have not moved (RV1, ADR-0304). The file {@code sheets/golden-format-two.txt} was
 * written by the code as it was <em>before</em> sheet format version 1 was retired. Each line holds a document exactly
 * as it was sent, the SHA-256 of its canonical text and the length of that text. The test reads the documents from the
 * file, not from the helpers that made them, so a change of a test helper cannot move a line: only a change of the code
 * that checks, normalises and writes a sheet or a fill-in can. A stored version and a stored fill-in carry this hash in
 * their row and an archived fill-in is checked against it, so a hash that moves is a broken promise.
 *
 * <p>Never regenerate the file to make this test pass. SH7 (tabs) keeps it as it is: a document of one tab must keep
 * its bytes when a template may hold several. To add a document to the set, add it to {@link #sheets()} or
 * {@link #fills()} and run once with {@code -Dsheets.golden.write=true} <em>on the code before your change</em>, then
 * check that the lines already in the file did not change.
 */
class SheetFormatTwoGoldenTest {

    private static final String GOLDEN = "/sheets/golden-format-two.txt";
    private static final String FILE_A = "11111111-1111-4111-8111-111111111111";
    private static final String FILE_B = "22222222-2222-4222-8222-222222222222";

    /** One line of the file. */
    private record Line(String kind, String name, String sheet, String hash, String document) {
    }

    // ---- the set (used only to write the file) ----

    /** The sheets, by name, in a fixed order: every part of format version 2 at least once. */
    static Map<String, Map<String, Object>> sheets() {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        for (int i = 0; i < 40; i++) {
            int dimension = 1 + (i % 2);
            int rows = dimension == 1 ? 0 : 1 + (i * 7) % 25;
            int columns = 2 + (i * 5) % 12;
            double fixed = (i % 11) * 0.05;
            out.put("generated-" + i, TwoDocs.wrap(GridDocs.template(rows, columns, dimension, fixed, i + 1L)));
        }
        out.put("minimal", TwoDocs.minimal());
        out.put("minimal-one-dimension", TwoDocs.wrap(GridDocs.minimalOneDimension()));
        out.put("rich", TwoDocs.rich());
        out.put("styled", styled());
        out.put("every-look", everyLook());
        out.put("formulas", formulas());
        out.put("column-formula", FormulaDocs.withColumn(FormulaDocs.repeating(), "c2", "@{c1}*2"));
        out.put("conditions", conditions());
        out.put("score", score());
        out.put("information-tab", informationTab());
        out.put("fill-sheet", fillSheet());
        out.put("fill-repeating", fillRepeating());
        out.put("fill-fixed-and-repeating", fillFixedAndRepeating());
        return out;
    }

    /** The fill-ins, by name, each with the name of the sheet it is for. */
    static Map<String, Map.Entry<String, String>> fills() {
        Map<String, Map.Entry<String, String>> out = new LinkedHashMap<>();
        out.put("empty", Map.entry("fill-sheet", three("")));
        out.put("every-kind", Map.entry("fill-sheet", three(
                row("r1", "\"c1\":[\"" + FILE_A + "\",\"" + FILE_B + "\"],\"c2\":\"notes\",\"c3\":\"2026-12-01\","
                        + "\"c4\":\"Pass\",\"c5\":true")
                        + "," + row("r2", "\"c1\":\"7\",\"c5\":false")
                        + "," + row("r3", "\"c2\":{\"answer\":false,\"reason\":\"Not yet\"}")
                        + "," + row("r4", "\"c4\":\"free text\""))));
        out.put("rows-and-keys-out-of-order", Map.entry("fill-sheet", three(
                row("r3", "\"c3\":\"2026-01-31\",\"c2\":{\"reason\":\"Late\",\"answer\":true}")
                        + "," + row("r1", "\"c5\":true,\"c2\":\"x\""))));
        out.put("answer-only", Map.entry("fill-sheet", three(row("r3", "\"c2\":{\"answer\":true}"))));
        out.put("empty-reason-dropped", Map.entry("fill-sheet",
                three(row("r3", "\"c2\":{\"answer\":true,\"reason\":\"\"}"))));
        out.put("typed-number-in-text", Map.entry("fill-sheet", three(row("r4", "\"c4\":\"12.50\""))));
        out.put("added-rows", Map.entry("fill-repeating", three(
                row("a2", "\"c1\":\"3\"") + "," + row("a1", "\"c1\":\"1.5\""))));
        out.put("named-and-added-rows", Map.entry("fill-fixed-and-repeating", three(
                row("x9", "\"c1\":\"4\"") + "," + row("r1", "\"c1\":\"2\"") + "," + row("x1", "\"c1\":\"0\""))));
        return out;
    }

    /** Every style part a cell can carry, a preset input value and an input cell stated as such. */
    private static Map<String, Object> styled() {
        Map<String, Object> doc = GridDocs.minimal();
        List<Map<String, Object>> rows = GridDocs.list(doc, "rows");
        rows.clear();
        for (int i = 1; i <= 4; i++) {
            rows.add(GridDocs.map("id", "r" + i, "label", "Row " + i, "height", 20 + i));
        }
        Map<String, Object> cells = GridDocs.cells(doc);
        cells.put("h1:c1", GridDocs.map("value", "Title", "style", GridDocs.map("bold", true, "italic", true,
                "underline", true, "alignment", "CENTER", "colour", "ACCENT", "fontSize", "TITLE")));
        cells.put("h1:c2", GridDocs.map("style", GridDocs.map("colour", "DANGER", "fontSize", "SMALL")));
        cells.put("r1:c1", GridDocs.map("value", "Fixed", "kind", "fixed", "style", GridDocs.map("alignment", "RIGHT",
                "colour", "SUCCESS", "fontSize", "LARGE")));
        cells.put("r2:c1", GridDocs.map("kind", "fixed"));
        cells.put("r3:c2", GridDocs.map("value", "12", "kind", "input"));
        cells.put("r4:c1", GridDocs.map("value", "Plain", "style", GridDocs.map("bold", false, "fontSize", "NORMAL",
                "alignment", "LEFT", "colour", "DEFAULT")));
        return TwoDocs.wrap(doc);
    }

    /** Every font key, border style, number format and vertical alignment, and colours in upper and lower case. */
    private static Map<String, Object> everyLook() {
        Map<String, Object> body = GridDocs.template(16, 4, 2, 0.0, 99L);
        Map<String, Object> cells = GridDocs.cells(body);
        int n = 0;
        for (String font : SheetLook.FONTS) {
            String row = String.format("r%03d", n % 16);
            String border = SheetLook.BORDER_STYLES.get(n % SheetLook.BORDER_STYLES.size());
            cells.put(row + ":c001", GridDocs.map("value", "Look " + n, "look", GridDocs.map("font", font,
                    "size", 8 + n, "colour", n % 2 == 0 ? "#A0B0C0" : "#0a0b0c", "fill", "#FFFFFF",
                    "wrap", n % 3 == 0, "verticalAlignment", SheetLook.VERTICAL.get(n % 3),
                    "numberFormat", SheetLook.NUMBER_FORMATS.get(n % SheetLook.NUMBER_FORMATS.size()),
                    "borders", GridDocs.map("top", border, "right", border, "bottom", "THIN", "left", "DOUBLE"))));
            n++;
        }
        cells.put("r000:c002", GridDocs.map("look", GridDocs.map("numberFormat", "GENERAL", "wrap", false,
                "verticalAlignment", "BOTTOM")));
        return TwoDocs.wrap(body);
    }

    private static Map<String, Object> formulas() {
        Map<String, Object> document = FormulaDocs.named();
        FormulaDocs.withCell(document, "r3:c1", "SUM(@{c1,r1}:@{c1,r2})");
        FormulaDocs.withCell(document, "r3:c2", "IF(@{c2,r1}>10,ROUND(@{c2,r1}*1.5,2),\"low\")");
        FormulaDocs.withCell(document, "h1:c1", "\"Totals\"");
        return document;
    }

    private static Map<String, Object> conditions() {
        Map<String, Object> document = FormulaDocs.named();
        Map<String, Object> sheet = TwoDocs.sheet(document);
        sheet.put("freeze", GridDocs.map("rows", 2, "columns", 1));
        sheet.put("print", GridDocs.map("paper", "A3", "orientation", "LANDSCAPE", "fitToWidth", true,
                "repeatHeaderRows", false));
        sheet.put("conditions", new ArrayList<>(List.of(
                GridDocs.map("from", "r1:c1", "to", "r3:c2", "operator", "BETWEEN", "value", "1", "value2", "5",
                        "fill", "#FFCCCC", "colour", "#990000"),
                GridDocs.map("from", "r1:c2", "to", "r1:c2", "operator", "GT", "value", "100", "fill", "#ccffcc"),
                GridDocs.map("from", "r2:c1", "to", "r2:c1", "operator", "NOT_BETWEEN", "value", "-1.5",
                        "value2", "2", "colour", "#123456"))));
        return document;
    }

    private static Map<String, Object> score() {
        Map<String, Object> document = FormulaDocs.withCell(FormulaDocs.named(), "r3:c1", "@{c1,r1}/@{c1,r2}*100");
        TwoDocs.sheet(document).put("score", "r3:c1");
        return document;
    }

    private static Map<String, Object> informationTab() {
        Map<String, Object> document = TwoDocs.minimal();
        Map<String, Object> sheet = TwoDocs.sheet(document);
        sheet.put("fillable", false);
        sheet.put("title", "Read me");
        return document;
    }

    /**
     * The sheet the fill-ins are for: named rows r1 to r4 and five columns of five types; an attachment cell, a cell of
     * the reviewer, a Yes/No cell with a reason, a cell that states text in a picklist column, and a formula.
     */
    private static Map<String, Object> fillSheet() {
        Map<String, Object> document = TwoDocs.wrap(GridDocs.map("formatVersion", 1, "dimension", 2,
                "rowsMode", "FIXED",
                "columns", new ArrayList<>(List.of(GridDocs.column("c1", "Count", "number"),
                        GridDocs.column("c2", "Notes", "text"), GridDocs.column("c3", "Day", "date"),
                        GridDocs.column("c4", "Result", "picklist"), GridDocs.column("c5", "Done", "boolean"))),
                "headerRows", new ArrayList<>(List.of(GridDocs.map("id", "h1"))),
                "rows", new ArrayList<>(List.of(GridDocs.map("id", "r1"), GridDocs.map("id", "r2"),
                        GridDocs.map("id", "r3"), GridDocs.map("id", "r4"))),
                "cells", GridDocs.map(), "merges", new ArrayList<>()));
        TwoDocs.sheet(document).put("inputs", GridDocs.map(
                "r1:c1", GridDocs.map("type", "attachment", "required", true, "maxFiles", 3),
                "r2:c1", GridDocs.map("class", "reviewer", "required", true),
                "r3:c2", GridDocs.map("type", "boolean_reason", "prompt", "Was it done?"),
                "r4:c4", GridDocs.map("type", "text")));
        FormulaDocs.withCell(document, "r4:c1", "@{c1,r2}*2");
        return document;
    }

    private static Map<String, Object> fillRepeating() {
        return FormulaDocs.withColumn(FormulaDocs.repeating(), "c2", "@{c1}*2");
    }

    private static Map<String, Object> fillFixedAndRepeating() {
        Map<String, Object> document = FormulaDocs.named();
        TwoDocs.sheet(document).put("rowsMode", "FIXED_AND_REPEATABLE");
        return document;
    }

    private static String three(String rows) {
        return "{\"formatVersion\":3,\"sheets\":[{\"key\":\"main\",\"rows\":[" + rows + "]}]}";
    }

    private static String row(String id, String cells) {
        return "{\"id\":\"" + id + "\",\"cells\":{" + cells + "}}";
    }

    // ---- the code under test ----

    private static SheetGridValidator.Checked sheet(String document) {
        SheetGridValidator.Result result = FormulaDocs.VALIDATOR.check(document.getBytes(StandardCharsets.UTF_8));
        assertThat(result.problems()).as("a sheet of the golden file is accepted").isEmpty();
        return result.checked();
    }

    private static FillValidator.Checked fill(String document, SheetGridValidator.Checked sheet) {
        Tab tab = sheet.document().sheets().get(0);
        FillValidator.Result result = FillFormatThreeTest.VALIDATOR.check(document.getBytes(StandardCharsets.UTF_8),
                new FillStructures(new SheetDocument(java.util.List.of(tab))));
        assertThat(result.problems()).as("a fill-in of the golden file is accepted").isEmpty();
        return result.checked();
    }

    private static String value(byte[] hash, int bytes) {
        return SheetGridWriter.hex(hash) + "\t" + bytes;
    }

    // ---- the test ----

    @Test
    void everySheetAndFillInHasTheCanonicalTextAndHashItHadBeforeVersionOneWasRetired() throws IOException {
        if (Boolean.getBoolean("sheets.golden.write")) {
            write();
            return;
        }
        List<Line> lines = golden();
        assertThat(lines).as("the documents of the golden file").hasSizeGreaterThan(60);
        Map<String, SheetGridValidator.Checked> sheets = new LinkedHashMap<>();
        for (Line line : lines) {
            if ("sheet".equals(line.kind())) {
                SheetGridValidator.Checked checked = sheet(line.document());
                assertThat(value(checked.hash(), checked.bytes())).as("hash and length of the sheet " + line.name())
                        .isEqualTo(line.hash());
                SheetGridValidator.Checked again = sheet(checked.canonical());
                assertThat(again.canonical()).as("the canonical text of " + line.name() + " is a fixed point")
                        .isEqualTo(checked.canonical());
                sheets.put(line.name(), checked);
            } else {
                SheetGridValidator.Checked pinned = sheets.get(line.sheet());
                assertThat(pinned).as("the sheet of the fill-in " + line.name()).isNotNull();
                FillValidator.Checked checked = fill(line.document(), pinned);
                assertThat(value(checked.hash(), checked.bytes())).as("hash and length of the fill-in " + line.name())
                        .isEqualTo(line.hash());
                assertThat(fill(checked.canonical(), pinned).canonical())
                        .as("the canonical text of the fill-in " + line.name() + " is a fixed point")
                        .isEqualTo(checked.canonical());
            }
        }
    }

    private static void write() throws IOException {
        List<String> out = new ArrayList<>();
        out.add("@@ Sheets in format version 2 and fill-ins in format 3, written by the code before format");
        out.add("@@ version 1 was retired (RV1, 2026-12-21). Fields, separated by a TAB: kind, name, the sheet of a");
        out.add("@@ fill-in (a dash for a sheet), SHA-256 of the canonical text, its length in bytes, the document");
        out.add("@@ as it was sent.");
        out.add("@@ Never regenerate to pass. SH7 keeps this file as it is.");
        Map<String, SheetGridValidator.Checked> checkedSheets = new LinkedHashMap<>();
        sheets().forEach((name, document) -> {
            String text = GridDocs.json(document);
            SheetGridValidator.Checked checked = sheet(text);
            checkedSheets.put(name, checked);
            out.add("sheet\t" + name + "\t-\t" + value(checked.hash(), checked.bytes()) + "\t" + text);
        });
        fills().forEach((name, entry) -> {
            FillValidator.Checked checked = fill(entry.getValue(), checkedSheets.get(entry.getKey()));
            out.add("fill\t" + name + "\t" + entry.getKey() + "\t" + value(checked.hash(), checked.bytes()) + "\t"
                    + entry.getValue());
        });
        Files.writeString(Path.of("src/test/resources" + GOLDEN), String.join("\n", out) + "\n",
                StandardCharsets.UTF_8);
    }

    private static List<Line> golden() throws IOException {
        List<Line> lines = new ArrayList<>();
        try (InputStream in = SheetFormatTwoGoldenTest.class.getResourceAsStream(GOLDEN)) {
            assertThat(in).as("the golden file " + GOLDEN).isNotNull();
            for (String text : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\r?\n")) {
                if (text.isBlank() || text.startsWith("@@")) {
                    continue;
                }
                String[] parts = text.split("\t", 6);
                assertThat(parts).as("a line of the golden file has six fields").hasSize(6);
                lines.add(new Line(parts[0], parts[1], parts[2], parts[3] + "\t" + parts[4], parts[5]));
            }
        }
        return lines;
    }
}
