package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sheets.internal.SheetGridValidator.Problem;
import app.platform.sheets.internal.SheetGridValidator.Result;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The labels of a template (L1, ADR-0306): what makes a document with labels acceptable, the one form it is written
 * in, and the promise that a document with none is exactly what it was before labels existed. The refusals are also in
 * the hostile corpus ({@code hostile-grids.txt}); here are the ones that need a closer look at the answer.
 */
class SheetLabelsTest {

    private static final SheetProperties.Limits LIMITS = SheetProperties.Limits.standard();
    private static final SheetGridValidator VALIDATOR = new SheetGridValidator(LIMITS, new SheetSchemas());

    private static Result check(Map<String, Object> document) {
        return VALIDATOR.check(GridDocs.bytes(document));
    }

    private static Problem first(Map<String, Object> document) {
        Result result = check(document);
        assertThat(result.accepted()).as("the document must be refused").isFalse();
        return result.problems().get(0);
    }

    // ---- accepted ----

    @Test
    void aDocumentWithEveryKindOfLabelASetAndAContinuationIsAccepted() {
        Result result = check(LabelDocs.valid());

        assertThat(result.problems()).isEmpty();
        assertThat(result.checked().canonical()).contains("\"labels\":[").contains("\"labelSets\":[");
    }

    @Test
    void aDocumentWithNoLabelIsWrittenExactlyAsItWasBeforeLabelsExisted() {
        Map<String, Object> plain = LabelDocs.base();
        Map<String, Object> withEmptyParts = LabelDocs.base();
        withEmptyParts.put("labels", LabelDocs.list());
        withEmptyParts.put("labelSets", LabelDocs.list());

        Result first = check(plain);
        Result second = check(withEmptyParts);

        assertThat(first.problems()).isEmpty();
        assertThat(first.checked().canonical()).doesNotContain("labels").doesNotContain("labelSets");
        // an empty list says what its absence says, so it is one document and has one hash
        assertThat(second.checked().canonical()).isEqualTo(first.checked().canonical());
        assertThat(second.checked().hash()).isEqualTo(first.checked().hash());
    }

    // ---- use in header (R4) ----

    /** The valid document with the header tick on the cell label of the column of numbers (r1:c2). */
    private static Map<String, Object> ticked() {
        Map<String, Object> document = LabelDocs.valid();
        LabelDocs.labels(document).get(0).put("header", "score");
        return document;
    }

    @Test
    void aCellLabelOnANumberCellMayBeUsedInTheHeaderAndTheTickIsKeptInTheOneForm() {
        Result result = check(ticked());

        assertThat(result.problems()).isEmpty();
        assertThat(result.checked().canonical()).contains("\"header\":\"score\"");
        SheetLabels.Label label = result.checked().document().labels().labels().stream()
                .filter(one -> one.id().equals("lbl00001")).findFirst().orElseThrow();
        assertThat(label.header()).isEqualTo("score");
    }

    @Test
    void aDocumentThatTicksNothingIsExactlyWhatItWasBeforeTheTickExisted() {
        Result plain = check(LabelDocs.valid());

        // "headerRows" is a part of every sheet; the tick is the property "header" of a label
        assertThat(plain.checked().canonical()).doesNotContain("\"header\":");
        assertThat(check(ticked()).checked().hash()).isNotEqualTo(plain.checked().hash());
    }

    @Test
    void aFormulaCellMayBeTheScoreEvenInAColumnThatIsNotNumbers() {
        Map<String, Object> document = ticked();
        LabelDocs.columnsOf(document, 0).get(1).put("type", "text");
        @SuppressWarnings("unchecked") // the documents are built by LabelDocs
        Map<String, Object> cells = (Map<String, Object>) LabelDocs.sheet(document, 0).get("cells");
        cells.put("r1:c2", GridDocs.map("formula", "@{c3,r2}*100"));

        assertThat(check(document).problems()).isEmpty();
    }

    @Test
    void theRefusalNamesTheLabelByIdentifierAndNothingTheAuthorTyped() {
        Map<String, Object> document = ticked();
        LabelDocs.columnsOf(document, 0).get(1).put("type", "text");

        Problem problem = first(document);

        assertThat(problem.code()).isEqualTo("label_header_number");
        assertThat(problem.place()).isEqualTo("grid.labels[0].header");
        assertThat(problem.message()).contains("lbl00001").doesNotContain("plant_score")
                .doesNotContain("Display of");
    }

    @Test
    void theOrderALabelWasMadeInIsNotPartOfTheTextOrTheHash() {
        Map<String, Object> document = LabelDocs.valid();
        Map<String, Object> shuffled = LabelDocs.valid();
        Collections.reverse(LabelDocs.labels(shuffled));
        // a set lists its members in the order they were chosen; that order means nothing either
        Collections.reverse(((List<?>) LabelDocs.sets(shuffled).get(0).get("members")));

        Result one = check(document);
        Result other = check(shuffled);

        assertThat(other.problems()).isEmpty();
        assertThat(other.checked().canonical()).isEqualTo(one.checked().canonical());
        assertThat(other.checked().hash()).isEqualTo(one.checked().hash());
    }

    @Test
    void thePointsOfAPeriodSeriesAreWrittenInTheOrderOfTheirMonths() {
        Map<String, Object> document = LabelDocs.valid();
        Map<String, Object> reordered = LabelDocs.valid();
        Map<String, Object> series = LabelDocs.labels(reordered).get(1);
        series.put("points", LabelDocs.list("c4", "c2", "c3"));
        series.put("axis", GridDocs.map("type", "period", "months", LabelDocs.list(3, 1, 2)));

        Result one = check(document);
        Result other = check(reordered);

        assertThat(other.problems()).isEmpty();
        assertThat(other.checked().canonical()).isEqualTo(one.checked().canonical());
    }

    @Test
    void theCanonicalTextIsAFixedPointAndKeepsEveryIdentifier() {
        Result first = check(LabelDocs.valid());

        Result again = VALIDATOR.check(first.checked().canonical().getBytes(StandardCharsets.UTF_8));

        assertThat(again.problems()).isEmpty();
        assertThat(again.checked().canonical()).isEqualTo(first.checked().canonical());
        // every identifier of a label and of a set survives the round trip: a new Revision is a copy of this text
        for (String id : List.of("lbl00001", "lbl00002", "lbl00003", "lbl00004", "lbl00005", "set00001", "lbl0old01")) {
            assertThat(again.checked().canonical()).contains("\"" + id + "\"");
        }
        assertThat(again.checked().document().labels().labels()).hasSize(5);
        assertThat(again.checked().document().labels().sets()).hasSize(1);
    }

    @Test
    void renamingALabelChangesTheTextButNeverItsIdentifier() {
        Map<String, Object> renamed = LabelDocs.valid();
        LabelDocs.labels(renamed).get(0).put("name", "plant_rating");
        LabelDocs.labels(renamed).get(0).put("display", "Plant rating");

        Result before = check(LabelDocs.valid());
        Result after = check(renamed);

        assertThat(after.problems()).isEmpty();
        assertThat(after.checked().hash()).isNotEqualTo(before.checked().hash());
        assertThat(after.checked().canonical()).contains("\"id\":\"lbl00001\"");
    }

    // ---- refused ----

    @Test
    void aLabelWhoseRowWasRemovedInADraftIsRefusedAndNamedByItsIdentifier() {
        Map<String, Object> document = LabelDocs.valid();
        // the author deletes row r1 of the sheet: the cell label at r1:c2 and the series along r1 lose their row
        LabelDocs.sheet(document, 0).put("rows", LabelDocs.list(GridDocs.map("id", "r2", "label", "Two"),
                GridDocs.map("id", "r3", "label", "Three")));

        Problem problem = first(document);

        assertThat(problem.code()).isEqualTo("label_unknown_row");
        assertThat(problem.place()).isEqualTo("grid.labels[0].row");
        assertThat(problem.message()).contains("lbl00001").doesNotContain("plant_score").doesNotContain("Display");
    }

    @Test
    void aLabelWhoseColumnWasRemovedIsRefused() {
        Map<String, Object> document = LabelDocs.valid();
        LabelDocs.columnsOf(document, 1).remove(0);

        Problem problem = first(document);

        assertThat(problem.code()).isEqualTo("label_unknown_column");
        assertThat(problem.message()).contains("lbl00004");
    }

    @Test
    void aLabelOnASheetThatWasRemovedIsRefused() {
        Map<String, Object> document = LabelDocs.valid();
        @SuppressWarnings("unchecked") // built by LabelDocs
        List<Object> sheets = (List<Object>) document.get("sheets");
        sheets.remove(1);

        assertThat(first(document).code()).isEqualTo("label_unknown_sheet");
    }

    @Test
    void twoLabelsOnOneCellAreRefusedWhetherByACellASeriesOrATarget() {
        Map<String, Object> cellAndCell = LabelDocs.valid();
        LabelDocs.labels(cellAndCell).add(LabelDocs.cell("lbl00006", "again", "main", "r1", "c2"));
        assertThat(first(cellAndCell).code()).isEqualTo("label_overlap");

        Map<String, Object> cellInASeries = LabelDocs.valid();
        LabelDocs.labels(cellInASeries).add(LabelDocs.cell("lbl00006", "inside", "main", "r2", "c3"));
        assertThat(first(cellInASeries).code()).isEqualTo("label_overlap");

        Map<String, Object> cellOnATarget = LabelDocs.valid();
        LabelDocs.labels(cellOnATarget).add(LabelDocs.cell("lbl00006", "on_target", "main", "r3", "c4"));
        assertThat(first(cellOnATarget).code()).isEqualTo("label_overlap");
    }

    @Test
    void aListColumnAndACellInTheSameColumnAreRefused() {
        Map<String, Object> document = LabelDocs.valid();
        // the sheet where the filler adds the rows also names one row, so a cell can be labelled in the listed column
        Map<String, Object> sheet = LabelDocs.sheet(document, 1);
        sheet.put("dimension", 2);
        sheet.put("rowsMode", "FIXED_AND_REPEATABLE");
        sheet.put("rows", LabelDocs.list(GridDocs.map("id", "r1")));
        LabelDocs.labels(document).add(LabelDocs.cell("lbl00006", "inside_list", "t2", "r1", "l1"));

        Problem problem = first(document);

        assertThat(problem.code()).isEqualTo("label_overlap");
        assertThat(problem.message()).contains("lbl00006");
    }

    @Test
    void theAnswerNamesTheLabelByIdentifierAndNeverRepeatsATypedText() {
        Map<String, Object> document = LabelDocs.valid();
        LabelDocs.labels(document).get(2).put("display", "HOSTILEMARK <script>alert(1)</script>");

        Problem problem = first(document);

        assertThat(problem.code()).isEqualTo("unsafe_text");
        assertThat(problem.place() + " " + problem.message()).doesNotContain("HOSTILEMARK").doesNotContain("script");
    }

    @Test
    void theBoundsAreSettingsAndAreNamedWhenReached() {
        SheetGridValidator narrow = new SheetGridValidator(LIMITS, new SheetSchemas(),
                app.platform.sheets.internal.formula.FormulaLimits.DEFAULTS, new LabelProperties.Limits(4, 1, 1));

        Result result = narrow.check(GridDocs.bytes(LabelDocs.valid()));

        assertThat(result.accepted()).isFalse();
        assertThat(result.problems()).extracting(Problem::code).contains("too_many_labels", "too_many_set_members");
        assertThat(result.problems().get(0).message()).contains("4");
    }

    @Test
    void aSetMayBeEmptyButMayNotNameAMissingLabel() {
        Map<String, Object> empty = LabelDocs.valid();
        LabelDocs.sets(empty).get(0).put("members", LabelDocs.list());
        assertThat(check(empty).problems()).isEmpty();

        Map<String, Object> missing = LabelDocs.valid();
        LabelDocs.sets(missing).get(0).put("members", LabelDocs.list("lbl00001", "lbl0gone01"));
        assertThat(first(missing).code()).isEqualTo("label_set_unknown_member");
    }

    @Test
    void aLabelThatContinuesOneThatIsStillThereIsRefused() {
        Map<String, Object> document = LabelDocs.valid();
        LabelDocs.labels(document).get(4).put("continues", "lbl00001");

        assertThat(first(document).code()).isEqualTo("label_continues_present");
    }

    @Test
    void anInformationSheetTakesNoLabelAndAFixedFormTakesNoList() {
        Map<String, Object> info = LabelDocs.valid();
        LabelDocs.labels(info).add(LabelDocs.cell("lbl00006", "on_info", "info", "r1", "i1"));
        assertThat(first(info).code()).isEqualTo("label_info_sheet");

        Map<String, Object> fixedList = LabelDocs.valid();
        LabelDocs.labels(fixedList).add(LabelDocs.listColumn("lbl00006", "fixed_list", "main", "c1"));
        assertThat(first(fixedList).code()).isEqualTo("label_list_fixed");
    }
}
