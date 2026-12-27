package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sheets.internal.SheetGridValidator.Problem;
import app.platform.sheets.internal.SheetGridValidator.Result;
import app.platform.sheets.internal.formula.FormulaLimits;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The hostile corpus of the grid (FA3, ADR-0173 section 4): every construct of
 * {@code sheets/hostile-grids.txt}, one per line with its reason, must be refused by the validator with the code the
 * line names, and nothing in the answer may repeat what was typed. The pattern of {@code UnsafeCorpusTest}.
 *
 * <p>The test can fail: loosen a rule (let a header cell be typed into, allow a font size on an input cell) and the
 * line that depended on it is accepted and its case turns red. A second test fails when a code the validator can answer
 * with has no line, so a new rule cannot be added without a hostile case for it.
 */
class SheetHostileCorpusTest {

    private static final String CORPUS = "/sheets/hostile-grids.txt";
    private static final SheetProperties.Limits LIMITS = SheetProperties.Limits.standard();
    private static final SheetSchemas SCHEMAS = new SheetSchemas();
    /** The validator of the platform. */
    private static final SheetGridValidator VALIDATOR = new SheetGridValidator(LIMITS, SCHEMAS);
    /** A template that may hold one sheet only, for the limit on the number of sheets (the product's is eight). */
    private static final SheetGridValidator ONE_SHEET = new SheetGridValidator(limits(5_000, 8, 1_000, 4, 600, 1),
            SCHEMAS);
    /** A template of two sheets, for the rules about several sheets. */
    private static final SheetGridValidator TWO_SHEETS = new SheetGridValidator(limits(5_000, 8, 1_000, 4, 600, 2),
            SCHEMAS);
    /** Settings that narrow the widths and heights the schema allows. */
    private static final SheetGridValidator NARROWED = new SheetGridValidator(limits(5_000, 40, 1_000, 16, 400, 1),
            SCHEMAS);

    /** Settings that narrow the bounds of the formulas (SH2). */
    private static final SheetGridValidator NARROW_FORMULAS = new SheetGridValidator(LIMITS, SCHEMAS,
            new FormulaLimits(100, 32, 8, 1000, 1000, 2000, 2, 3));

    private static SheetProperties.Limits limits(int fixedText, int minWidth, int maxWidth, int minHeight,
            int maxHeight, int sheets) {
        return new SheetProperties.Limits(LIMITS.maxBytes(), LIMITS.maxRows(), LIMITS.maxColumns(),
                LIMITS.maxHeaderRows(), LIMITS.maxCellChars(), LIMITS.maxLabelChars(), LIMITS.maxPicklistValues(),
                LIMITS.maxMerges(), LIMITS.maxDepth(), LIMITS.maxVersionsPerOwner(), fixedText, minWidth, maxWidth,
                minHeight, maxHeight, sheets, LIMITS.maxFilesPerCell(), LIMITS.maxLinkChars());
    }

    /** Every code the validator answers with; each must have at least one line in the corpus. */
    private static final Set<String> CODES = new TreeSet<>(Set.of("too_large", "too_deep", "not_json", "shape",
            "too_many_columns", "too_many_rows", "too_many_header_rows", "too_many_merges", "too_many_values",
            "label_too_long", "text_too_long", "unsafe_text", "duplicate_id", "picklist_missing", "picklist_duplicate",
            "picklist_blank", "picklist_unexpected", "rows_mode", "default_type", "cell_unknown", "header_input",
            "fixed_value", "value_type", "style_on_input", "merge_unknown", "merge_zones", "merge_order",
            "merge_single", "merge_overlap", "merge_covered",
            // Format version 2 (SH1A, ADR-0251), and format version 1 retired (RV1, ADR-0304):
            "format_retired", "too_many_sheets", "duplicate_sheet_key", "title_invalid", "width_range",
            // Several sheets in one template (SH7, ADR-0264):
            "duplicate_sheet_title", "score_twice", "score_info_sheet",
            "height_range", "look_conflict", "link_invalid", "link_target", "freeze_range", "inputs_need_named_rows",
            "inputs_on_info_sheet", "input_unknown_cell", "input_not_an_input_cell", "input_picklist",
            "input_max_files", "input_preset", "input_prompt",
            // Conditional colours (SH1B, ADR-0255):
            "condition_unknown_cell", "condition_range", "condition_operand", "condition_paint",
            // Formulas (SH2, ADR-0252): every reason of FormulaWords that the validator can answer with.
            "formula_function_not_allowed", "formula_character_not_allowed", "formula_name_not_allowed",
            "formula_unclosed_text", "formula_bad_reference_token", "formula_unknown_column", "formula_unknown_row",
            "formula_wrong_argument_count", "formula_count_needs_cells", "formula_text_format_not_allowed",
            "formula_bad_range", "formula_unexpected_token", "formula_unexpected_end", "formula_missing_bracket",
            "formula_empty_argument", "formula_number_range", "formula_unsafe_text", "formula_empty_formula",
            "formula_too_deep", "formula_growing_not_allowed", "formula_circular", "formula_not_a_fixed_cell",
            "formula_column_not_allowed", "formula_too_long", "formula_too_complex", "formula_too_many_formulas",
            "formula_chain_too_deep", "formula_unknown_sheet",
            // A cell of another template (X1, ADR-0322):
            "formula_external_range", "formula_reference_option",
            // Labels (L1, ADR-0306):
            "too_many_labels", "too_many_label_sets", "too_many_set_members", "duplicate_label_id",
            "duplicate_label_name", "duplicate_label_set_id", "duplicate_label_set_name", "label_display_blank",
            "label_display_too_long", "label_unknown_sheet", "label_info_sheet", "label_shape", "label_no_rows",
            "label_unknown_row", "label_header_row", "label_unknown_column", "label_list_fixed", "label_cell_fixed",
            "label_cell_attachment", "label_points", "label_target", "label_axis", "label_months",
            "label_continues_present", "label_continues_twice", "label_overlap", "label_set_unknown_member",
            "label_set_duplicate_member",
            // Use in header (R4):
            "label_header_kind", "label_header_twice", "label_header_marker", "label_header_number"));

    /** The validator a line is judged by: the platform's, except where the line is about a setting. */
    private static SheetGridValidator validatorFor(Construct construct) {
        return switch (construct.expected()) {
            case "too_many_sheets" -> ONE_SHEET;
            case "duplicate_sheet_key" -> TWO_SHEETS;
            case "width_range", "height_range" -> NARROWED;
            case "formula_too_long", "formula_too_complex", "formula_too_many_formulas", "formula_chain_too_deep" ->
                NARROW_FORMULAS;
            default -> VALIDATOR;
        };
    }

    /** One line of the corpus. */
    record Construct(int line, String expected, String kind, String payload, String reason) {

        @Override
        public String toString() {
            return "line " + line + ": " + reason;
        }
    }

    static List<Construct> constructs() throws IOException {
        List<Construct> constructs = new ArrayList<>();
        try (InputStream in = SheetHostileCorpusTest.class.getResourceAsStream(CORPUS)) {
            assertThat(in).as("the corpus file " + CORPUS).isNotNull();
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            int number = 0;
            while ((line = reader.readLine()) != null) {
                number++;
                if (line.isBlank() || line.startsWith("@@")) {
                    continue;
                }
                String[] parts = line.split("\t", -1);
                assertThat(parts).as("line " + number + " must be: code, kind, payload, reason, separated by TABs")
                        .hasSize(4);
                assertThat(parts[3]).as("the reason on line " + number).isNotBlank();
                assertThat(parts[1]).as("the kind on line " + number).isIn("merge", "raw", "gen", "labels");
                constructs.add(new Construct(number, parts[0], parts[1], parts[2], parts[3]));
            }
        }
        return constructs;
    }

    static Stream<Arguments> corpus() throws IOException {
        return constructs().stream().map(construct -> Arguments.of(construct, construct.reason()));
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("corpus")
    void everyHostileConstructIsRefusedWithItsCodeAndRepeatsNothing(Construct construct, String reason) {
        Result result = validatorFor(construct).check(documentOf(construct));

        assertThat(result.accepted()).as("accepted: " + reason).isFalse();
        assertThat(result.problems().get(0).code()).as(construct + " answered with " + result.problems())
                .isEqualTo(construct.expected());
        for (Problem problem : result.problems()) {
            String answer = problem.place() + " " + problem.message();
            assertThat(answer).as("the answer must not repeat the text: " + answer)
                    .doesNotContain("HOSTILEMARK").doesNotContain("<").doesNotContain("script")
                    .doesNotContain("onerror").doesNotContain("alert");
            assertThat(problem.place()).as("a place is made of names, positions and identifiers")
                    .matches("grid(\\.[A-Za-z0-9_:…-]+|\\[[0-9]+\\])*");
        }
    }

    @Test
    void everyCodeTheValidatorAnswersWithHasALineInTheCorpus() throws IOException {
        Set<String> covered = new TreeSet<>();
        constructs().forEach(construct -> covered.add(construct.expected()));

        assertThat(covered).as("codes without a hostile construct").containsAll(CODES);
        assertThat(CODES).as("codes in the corpus that the validator does not know").containsAll(covered);
    }

    @Test
    void theCorpusIsBigEnoughToMeanSomething() throws IOException {
        assertThat(constructs()).hasSizeGreaterThanOrEqualTo(100);
    }

    // ---- making the documents ----

    private static byte[] documentOf(Construct construct) {
        return switch (construct.kind()) {
            case "raw" -> construct.payload().getBytes(StandardCharsets.UTF_8);
            case "merge" -> patched(construct.payload());
            case "labels" -> labelled(construct.payload());
            default -> generated(construct.payload());
        };
    }

    /** The smallest valid document with the merge patch (RFC 7386) applied to its first sheet. */
    private static byte[] patched(String patch) {
        JsonNode base = GridDocs.JSON.valueToTree(TwoDocs.minimal());
        merge((ObjectNode) base.path("sheets").get(0), GridDocs.JSON.readTree(patch));
        return GridDocs.JSON.writeValueAsBytes(base);
    }

    /**
     * The document of {@link LabelDocs#base()}, which has three sheets and no label, with the merge patch applied to
     * the whole document: the corpus lines about labels set {@code labels} and {@code labelSets} (L1, ADR-0306).
     */
    private static byte[] labelled(String patch) {
        JsonNode base = GridDocs.JSON.valueToTree(LabelDocs.base());
        merge((ObjectNode) base, GridDocs.JSON.readTree(patch));
        return GridDocs.JSON.writeValueAsBytes(base);
    }

    private static void merge(ObjectNode target, JsonNode patch) {
        for (var entry : patch.properties()) {
            String name = entry.getKey();
            JsonNode value = entry.getValue();
            if (value.isNull()) {
                target.remove(name);
            } else if (value.isObject() && target.path(name).isObject()) {
                merge((ObjectNode) target.get(name), value);
            } else {
                target.set(name, value);
            }
        }
    }

    private static byte[] generated(String name) {
        int most = LIMITS.maxBytes();
        return switch (name) {
            case "oversize" -> ("{\"HOSTILEMARK\":\"" + "x".repeat(most) + "\"}").getBytes(StandardCharsets.UTF_8);
            case "oversize-cell" -> withCell("x".repeat(10_000_000));
            case "deep-10000" -> ("[".repeat(10_000) + "]".repeat(10_000)).getBytes(StandardCharsets.UTF_8);
            case "deep-over-by-one" -> ("[".repeat(LIMITS.maxDepth() + 1) + "]".repeat(LIMITS.maxDepth() + 1))
                    .getBytes(StandardCharsets.UTF_8);
            case "columns-101" -> TwoDocs.bytesOf(GridDocs.template(0, LIMITS.maxColumns() + 1, 1, 0, 1));
            case "rows-501" -> TwoDocs.bytesOf(GridDocs.template(LIMITS.maxRows() + 1, 3, 2, 0, 1));
            case "headers-11" -> headers(LIMITS.maxHeaderRows() + 1);
            case "merges-2001" -> merges(LIMITS.maxMerges() + 1);
            case "values-101" -> values(LIMITS.maxPicklistValues() + 1);
            case "value-101chars" -> valueOf("HOSTILEMARK" + "x".repeat(101 - "HOSTILEMARK".length()));
            case "cell-5001" -> withCell("HOSTILEMARK" + "x".repeat(5001 - "HOSTILEMARK".length()));
            case "default-5001" -> defaultOf("HOSTILEMARK" + "x".repeat(5001 - "HOSTILEMARK".length()));
            case "label-201" -> labelOf("HOSTILEMARK" + "x".repeat(201 - "HOSTILEMARK".length()));
            case "fixed-5001" -> twoWithCell("h1:c1", GridDocs.map("value", "HOSTILEMARK"
                    + "x".repeat(5001 - "HOSTILEMARK".length())));
            case "input-1001" -> twoWithCell("r1:c1", GridDocs.map("value", "HOSTILEMARK"
                    + "x".repeat(1001 - "HOSTILEMARK".length()), "kind", "input"));
            case "labels-301" -> labelsOver(LabelProperties.Limits.DEFAULTS.maxLabels() + 1);
            case "sets-21" -> setsOver(LabelProperties.Limits.DEFAULTS.maxSets() + 1);
            case "members-301" -> membersOver(LabelProperties.Limits.DEFAULTS.maxMembersPerSet() + 1);
            case "display-201" -> labelWithDisplay("HOSTILEMARK" + "x".repeat(201 - "HOSTILEMARK".length()));
            case "two-sheets" -> twoSheets("second");
            case "same-key" -> twoSheets("main");
            case "same-title" -> twoSheetsWith(first -> first.put("title", "Data"),
                    second -> second.put("title", "DATA"));
            case "two-scores" -> twoSheetsWith(first -> first.put("score", "r1:c1"),
                    second -> second.put("score", "r1:c1"));
            case "header-and-marker" -> headerAndMarker();
            default -> throw new IllegalArgumentException("The corpus names a generator the test does not have");
        };
    }

    /**
     * A template that marks its score the old way (a formula cell with the marker) and also ticks a label for the
     * header
     * (R4): the template would say its score twice.
     */
    private static byte[] headerAndMarker() {
        java.util.Map<String, Object> document = LabelDocs.base();
        java.util.Map<String, Object> main = LabelDocs.sheet(document, 0);
        @SuppressWarnings("unchecked") // the documents are built by LabelDocs
        java.util.Map<String, Object> cells = (java.util.Map<String, Object>) main.get("cells");
        cells.put("r1:c3", GridDocs.map("formula", "@{c2,r2}*100"));
        main.put("score", "r1:c3");
        java.util.Map<String, Object> label = LabelDocs.cell("lbl00001", "one", "main", "r1", "c2");
        label.put("header", "score");
        document.put("labels", LabelDocs.list(label));
        return GridDocs.JSON.writeValueAsBytes(document);
    }

    private static byte[] twoWithCell(String key, java.util.Map<String, Object> cell) {
        var doc = TwoDocs.minimal();
        TwoDocs.cells(doc).put(key, cell);
        return TwoDocs.bytes(doc);
    }

    /** A document of two sheets: the smallest one twice, the second under the key given. */
    private static byte[] twoSheets(String secondKey) {
        var doc = TwoDocs.minimal();
        java.util.Map<String, Object> second = GridDocs.map();
        second.putAll(TwoDocs.sheet(TwoDocs.minimal()));
        second.put("key", secondKey);
        TwoDocs.sheets(doc).add(second);
        return TwoDocs.bytes(doc);
    }

    /** Two sheets (the smallest one twice, the second under the key "second"), each changed by its own function. */
    private static byte[] twoSheetsWith(java.util.function.Consumer<java.util.Map<String, Object>> first,
            java.util.function.Consumer<java.util.Map<String, Object>> second) {
        var doc = TwoDocs.minimal();
        java.util.Map<String, Object> other = GridDocs.map();
        other.putAll(TwoDocs.sheet(TwoDocs.minimal()));
        other.put("key", "second");
        TwoDocs.sheets(doc).add(other);
        first.accept(TwoDocs.sheets(doc).get(0));
        second.accept(TwoDocs.sheets(doc).get(1));
        return TwoDocs.bytes(doc);
    }

    private static byte[] withCell(String text) {
        var doc = GridDocs.minimal();
        GridDocs.cells(doc).put("r1:c1", GridDocs.map("value", text));
        return TwoDocs.bytesOf(doc);
    }

    private static byte[] defaultOf(String text) {
        var doc = GridDocs.minimal();
        GridDocs.list(doc, "columns").get(0).put("default", text);
        return TwoDocs.bytesOf(doc);
    }

    private static byte[] labelOf(String text) {
        var doc = GridDocs.minimal();
        GridDocs.list(doc, "columns").get(0).put("label", text);
        return TwoDocs.bytesOf(doc);
    }

    private static byte[] valueOf(String text) {
        var doc = GridDocs.minimal();
        GridDocs.list(doc, "columns").set(0, GridDocs.map("id", "c1", "label", "A", "type", "picklist", "picklist",
                GridDocs.map("values", List.of(text))));
        return TwoDocs.bytesOf(doc);
    }

    private static byte[] headers(int count) {
        var doc = GridDocs.minimal();
        GridDocs.list(doc, "headerRows").clear();
        for (int i = 0; i < count; i++) {
            GridDocs.list(doc, "headerRows").add(GridDocs.map("id", "h" + i));
        }
        return TwoDocs.bytesOf(doc);
    }

    private static byte[] values(int count) {
        var doc = GridDocs.minimal();
        List<String> values = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            values.add("Value " + i);
        }
        GridDocs.list(doc, "columns").set(0, GridDocs.map("id", "c1", "label", "A", "type", "picklist", "picklist",
                GridDocs.map("values", values)));
        return TwoDocs.bytesOf(doc);
    }

    /** More merges than allowed, none overlapping: pairs of neighbours, 50 pairs a row on 100 columns. */
    private static byte[] merges(int count) {
        var doc = GridDocs.template(count / 50 + 2, 100, 2, 0, 1);
        GridDocs.list(doc, "merges").clear();
        GridDocs.cells(doc).clear();
        for (int i = 0; i < count; i++) {
            int row = i / 50;
            int column = (i % 50) * 2;
            GridDocs.list(doc, "merges").add(GridDocs.map("from", String.format("r%03d:c%03d", row, column), "to",
                    String.format("r%03d:c%03d", row, column + 1)));
        }
        return TwoDocs.bytesOf(doc);
    }

    // ---- labels (L1, ADR-0306) ----

    private static java.util.Map<String, Object> labelled() {
        return LabelDocs.base();
    }

    private static String labelId(String prefix, int i) {
        return prefix + String.format("%05d", i);
    }

    /** One label over the limit of labels: cells that do not matter, because the bounds are judged first. */
    private static byte[] labelsOver(int count) {
        var doc = labelled();
        List<java.util.Map<String, Object>> labels = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            labels.add(LabelDocs.cell(labelId("lbl", i), "label_" + i, "main", "r1", "c2"));
        }
        doc.put("labels", labels);
        return GridDocs.bytes(doc);
    }

    private static byte[] setsOver(int count) {
        var doc = labelled();
        doc.put("labels", LabelDocs.list(LabelDocs.cell("lbl00001", "one", "main", "r1", "c2")));
        List<java.util.Map<String, Object>> sets = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            sets.add(GridDocs.map("id", labelId("set", i), "name", "set_" + i, "display", "Set", "members",
                    new ArrayList<>()));
        }
        doc.put("labelSets", sets);
        return GridDocs.bytes(doc);
    }

    private static byte[] membersOver(int count) {
        var doc = labelled();
        doc.put("labels", LabelDocs.list(LabelDocs.cell("lbl00001", "one", "main", "r1", "c2")));
        List<String> members = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            members.add("lbl00001");
        }
        doc.put("labelSets", LabelDocs.list(GridDocs.map("id", "set00001", "name", "big", "display", "Big",
                "members", members)));
        return GridDocs.bytes(doc);
    }

    private static byte[] labelWithDisplay(String display) {
        var doc = labelled();
        var label = LabelDocs.cell("lbl00001", "one", "main", "r1", "c2");
        label.put("display", display);
        doc.put("labels", LabelDocs.list(label));
        return GridDocs.bytes(doc);
    }
}
