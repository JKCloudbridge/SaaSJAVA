package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sheets.internal.SheetDocument.InputClass;
import app.platform.sheets.internal.formula.FormulaLimits;
import app.platform.sheets.internal.formula.FormulaPrinter;
import app.platform.sheets.internal.formula.FormulaRefused;
import app.platform.sheets.internal.formula.FormulaTranslator;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Several sheets (tabs) in one template (SH7, ADR-0264), with no database: a fill-in holds one entry for each tab that
 * takes a fill-in, in the order of the Revision, each judged against its own tab; the rules of who fills which cell
 * and which values are required work per tab; and a formula may read a cell of another tab by its key, is calculated
 * with the others in one pass, and is refused when the tab is not there or the formulas depend on each other in a
 * circle.
 */
class SeveralSheetsTest {

    private static final FillValidator VALIDATOR = FillFormatThreeTest.VALIDATOR;
    private static final FillCalculations CALCULATIONS = new FillCalculations(
            new FormulaProperties(4000, 32, 1000, 100_000, 100_000, 2000, 10, 500));

    /**
     * A template of two tabs that name the same rows (r1 to r3) and the same columns (c1, c2): identifiers are unique
     * inside one tab, so two tabs may share them. The second tab is called "second", with the title "Supplier data".
     */
    private static Map<String, Object> twoTabs() {
        Map<String, Object> document = FormulaDocs.named();
        Map<String, Object> second = GridDocs.map();
        second.putAll(TwoDocs.sheet(FormulaDocs.named()));
        second.put("key", "second");
        second.put("title", "Supplier data");
        TwoDocs.sheets(document).add(second);
        TwoDocs.sheet(document).put("title", "Summary");
        return document;
    }

    private static SheetGridValidator.Result accept(Map<String, Object> document) {
        return FormulaDocs.VALIDATOR.check(TwoDocs.bytes(document));
    }

    private static FillStructures structures(Map<String, Object> document) {
        SheetGridValidator.Result result = accept(document);
        assertThat(result.problems()).isEmpty();
        return new FillStructures(result.checked().document());
    }

    private static String fill(String... tabs) {
        return "{\"formatVersion\":3,\"sheets\":[" + String.join(",", tabs) + "]}";
    }

    private static String tab(String key, String... rows) {
        return "{\"key\":\"" + key + "\",\"rows\":[" + String.join(",", rows) + "]}";
    }

    private static String row(String id, String cells) {
        return "{\"id\":\"" + id + "\",\"cells\":{" + cells + "}}";
    }

    private static FillValidator.Result check(FillStructures structures, String body) {
        return VALIDATOR.check(body.getBytes(StandardCharsets.UTF_8), structures);
    }

    private static List<String> codes(FillValidator.Result result) {
        return result.problems().stream().map(FillValidator.Problem::code).toList();
    }

    // ---- the stored template ----

    @Test
    void twoTabsMayShareRowAndColumnIdentifiersAndAreKeptInOrder() {
        SheetGridValidator.Result result = accept(twoTabs());

        assertThat(result.problems()).isEmpty();
        assertThat(result.checked().document().sheets()).extracting(SheetDocument.Tab::key)
                .containsExactly("main", "second");
    }

    // ---- a fill-in over the tabs ----

    @Test
    void aFillInHoldsOneEntryForEachFillableTabInOrderAndEachIsJudgedAgainstItsOwnTab() {
        FillStructures structures = structures(twoTabs());

        FillValidator.Result result = check(structures,
                fill(tab("main", row("r1", "\"c1\":\"2\"")), tab("second", row("r1", "\"c2\":\"9.5\""))));

        assertThat(result.problems()).isEmpty();
        assertThat(result.checked().cells().tabs()).extracting(FillDoc::sheetKey).containsExactly("main", "second");
        assertThat(result.checked().cells().tab("second").rows()).hasSize(1);
        assertThat(FillValidator.write(VALIDATOR.read(result.checked().canonical())))
                .isEqualTo(result.checked().canonical());
    }

    @Test
    void theSheetsAreWrittenInTheOrderOfTheRevisionWhateverOrderTheyArrivedIn() {
        FillStructures structures = structures(twoTabs());

        FillValidator.Result result = check(structures, fill(tab("second", row("r1", "\"c1\":\"1\"")),
                tab("main", row("r1", "\"c1\":\"2\""))));

        assertThat(codes(result)).containsExactly("sheet_order");
    }

    @Test
    void aFillInThatLeavesOutATabRepeatsOneOrNamesAnUnknownOneIsRefused() {
        FillStructures structures = structures(twoTabs());

        assertThat(codes(check(structures, fill(tab("main"))))).containsExactly("sheet_missing");
        assertThat(codes(check(structures, fill(tab("main"), tab("main"))))).containsExactly("sheet_duplicate");
        assertThat(codes(check(structures, fill(tab("main"), tab("nope"))))).containsExactly("sheet_unknown");
        assertThat(codes(check(structures, fill()))).containsExactly("sheet_count");
    }

    @Test
    void anInformationTabHoldsNoCellsOfAFillInAndIsNeverAskedFor() {
        Map<String, Object> document = twoTabs();
        TwoDocs.sheets(document).get(0).put("fillable", false);
        FillStructures structures = structures(document);

        assertThat(structures.fillableKeys()).containsExactly("second");
        assertThat(check(structures, fill(tab("second", row("r1", "\"c1\":\"1\"")))).problems()).isEmpty();
        assertThat(codes(check(structures, fill(tab("main"), tab("second"))))).containsExactly("sheet_not_fillable");
        assertThat(FillValidator.empty(structures.fillableKeys()))
                .isEqualTo("{\"formatVersion\":3,\"sheets\":[{\"key\":\"second\",\"rows\":[]}]}");
    }

    @Test
    void aProblemIsToldAtTheTabWhenThereAreSeveralAndAtCellsWhenThereIsOne() {
        FillStructures several = structures(twoTabs());
        Map<String, Object> single = twoTabs();
        TwoDocs.sheets(single).get(0).put("fillable", false);
        FillStructures one = structures(single);

        FillValidator.Result inTwo = check(several, fill(tab("main"), tab("second", row("r1", "\"c1\":\"abc\""))));
        FillValidator.Result inOne = check(one, fill(tab("second", row("r1", "\"c1\":\"abc\""))));

        assertThat(inTwo.problems().get(0).place()).isEqualTo("cells.sheets.second.rows[0].cells.c1");
        assertThat(inOne.problems().get(0).place()).isEqualTo("cells.rows[0].cells.c1");
    }

    @Test
    void aRowIdentifierMayBeUsedInTwoTabsButOnceInOne() {
        FillStructures structures = structures(twoTabs());

        assertThat(check(structures, fill(tab("main", row("r1", "\"c1\":\"1\"")),
                tab("second", row("r1", "\"c1\":\"2\"")))).problems()).isEmpty();
        assertThat(codes(check(structures, fill(tab("main", row("r1", "\"c1\":\"1\""), row("r1", "\"c1\":\"2\"")),
                tab("second"))))).containsExactly("duplicate_row");
    }

    @Test
    void theRowsOfEachTabAreLimitedOnTheirOwnAndTheBytesForTheWholeFillIn() {
        FillValidator small = new FillValidator(new FillProperties(1_000_000, 1, 6), SheetProperties.Limits.standard());
        Map<String, Object> document = FormulaDocs.repeating();
        Map<String, Object> second = GridDocs.map();
        second.putAll(TwoDocs.sheet(FormulaDocs.repeating()));
        second.put("key", "second");
        TwoDocs.sheets(document).add(second);
        FillStructures structures = structures(document);

        FillValidator.Result ok = small.check(fill(tab("main", row("a", "\"c1\":\"1\"")),
                tab("second", row("b", "\"c1\":\"1\""))).getBytes(StandardCharsets.UTF_8), structures);
        FillValidator.Result tooMany = small.check(fill(tab("main", row("a", "\"c1\":\"1\""), row("b", "")),
                tab("second")).getBytes(StandardCharsets.UTF_8), structures);

        assertThat(ok.problems()).isEmpty();
        assertThat(codes(tooMany)).containsExactly("too_many_rows");
        assertThat(tooMany.problems().get(0).place()).isEqualTo("cells.sheets.main.rows");
    }

    // ---- required values, classes ----

    @Test
    void whatIsRequiredIsAskedForPerTabAndTheTabIsInThePlace() {
        Map<String, Object> document = twoTabs();
        TwoDocs.sheets(document).get(1).put("inputs", GridDocs.map("r1:c1", GridDocs.map("required", true)));
        FillStructures structures = structures(document);
        FillCells nothing = check(structures, fill(tab("main"), tab("second"))).checked().cells();
        FillCells filled = check(structures, fill(tab("main"), tab("second", row("r1", "\"c1\":\"4\""))))
                .checked().cells();

        assertThat(VALIDATOR.completeness(structures, nothing)).extracting(FillValidator.Problem::place)
                .containsExactly("cells.sheets.second.rows.r1.cells.c1");
        assertThat(VALIDATOR.completeness(structures, filled)).isEmpty();
    }

    @Test
    void aSheetWhoseFillerAddsTheRowsNeedsOneRowInEachSuchTab() {
        Map<String, Object> document = FormulaDocs.repeating();
        Map<String, Object> second = GridDocs.map();
        second.putAll(TwoDocs.sheet(FormulaDocs.repeating()));
        second.put("key", "second");
        TwoDocs.sheets(document).add(second);
        FillStructures structures = structures(document);
        FillCells onlyFirst = check(structures, fill(tab("main", row("a", "\"c1\":\"1\"")), tab("second")))
                .checked().cells();

        assertThat(VALIDATOR.completeness(structures, onlyFirst)).extracting(FillValidator.Problem::code,
                FillValidator.Problem::place).containsExactly(
                        org.assertj.core.groups.Tuple.tuple("no_rows", "cells.sheets.second.rows"));
    }

    @Test
    void aReviewersCellOnTheSecondTabIsTheReviewersAndTheFillersChangeToItIsRefusedWithItsTab() {
        Map<String, Object> document = twoTabs();
        TwoDocs.sheets(document).get(1).put("inputs", GridDocs.map("r2:c1", GridDocs.map("class", "reviewer")));
        FillStructures structures = structures(document);
        FillCells empty = check(structures, fill(tab("main"), tab("second"))).checked().cells();
        FillCells reviewed = check(structures, fill(tab("main"), tab("second", row("r2", "\"c1\":\"7\""))))
                .checked().cells();

        assertThat(structures.hasReviewerCells()).isTrue();
        assertThat(FillClassRules.violations(structures, empty, reviewed, InputClass.FILLER))
                .containsExactly("cells.sheets.second.rows[0].cells.c1");
        assertThat(FillClassRules.violations(structures, empty, reviewed, InputClass.REVIEWER)).isEmpty();
    }

    @Test
    void theScoreIsTheOneMarkedCellOfTheTemplateOnWhicheverFillableTabHoldsIt() {
        Map<String, Object> document = twoTabs();
        TwoDocs.cells0(TwoDocs.sheets(document).get(1)).put("r3:c1", GridDocs.map("formula", "SUM(@{c2,r1}:@{c2,r2})"));
        TwoDocs.sheets(document).get(1).put("score", "r3:c1");
        FillStructures structures = structures(document);

        assertThat(structures.scoreTab().sheetKey()).isEqualTo("second");
    }

    // ---- a formula that reads another tab ----

    private static Map<String, Object> reading(String formula) {
        Map<String, Object> document = twoTabs();
        TwoDocs.cells0(TwoDocs.sheet(document)).put("r3:c1", GridDocs.map("formula", formula));
        return document;
    }

    @Test
    void aFormulaMayReadACellOfAnotherTabByItsKeyAndIsStoredWithTheKey() {
        SheetGridValidator.Result result = accept(reading("@{c1,r1,,second}+@{c1,r2}"));

        assertThat(result.problems()).isEmpty();
        assertThat(result.checked().canonical()).contains("@{c1,r1,,second}+@{c1,r2}");
    }

    @Test
    void theAnswerOfAFormulaThatReadsAnotherTabIsCalculatedWithTheTabsTogether() {
        FillStructures structures = structures(reading("@{c1,r1,,second}+@{c1,r2}"));
        FillCells cells = check(structures, fill(tab("main", row("r2", "\"c1\":\"5\"")),
                tab("second", row("r1", "\"c1\":\"10\"")))).checked().cells();

        Map<String, SheetCalculator.Outcome> answers = CALCULATIONS.calculate(structures, cells);

        assertThat(answers.get("main").cells().get("r3:c1").value()).isEqualTo("15");
    }

    @Test
    void aFormulaOfOneTabAnswersFromACellOfAnotherThatHoldsAFormulaToo() {
        Map<String, Object> document = reading("@{c1,r3,,second}*2");
        TwoDocs.cells0(TwoDocs.sheets(document).get(1)).put("r3:c1", GridDocs.map("formula", "@{c1,r1}+@{c1,r2}"));
        FillStructures structures = structures(document);
        FillCells cells = check(structures, fill(tab("main"),
                tab("second", row("r1", "\"c1\":\"3\""), row("r2", "\"c1\":\"4\"")))).checked().cells();

        Map<String, SheetCalculator.Outcome> answers = CALCULATIONS.calculate(structures, cells);

        assertThat(answers.get("second").cells().get("r3:c1").value()).isEqualTo("7");
        assertThat(answers.get("main").cells().get("r3:c1").value()).isEqualTo("14");
    }

    @Test
    void aRangeOnAnotherTabAndTheWholeBodyOfItsColumnAreRead() {
        Map<String, Object> document = reading("SUM(@{c1,r1,,second}:@{c1,r2,,second})");
        FillStructures structures = structures(document);
        FillCells cells = check(structures, fill(tab("main"),
                tab("second", row("r1", "\"c1\":\"3\""), row("r2", "\"c1\":\"4\"")))).checked().cells();

        assertThat(CALCULATIONS.calculate(structures, cells).get("main").cells().get("r3:c1").value())
                .isEqualTo("7");

        Map<String, Object> growing = FormulaDocs.repeating();
        Map<String, Object> list = GridDocs.map();
        list.putAll(TwoDocs.sheet(FormulaDocs.repeating()));
        list.put("key", "list");
        TwoDocs.sheets(growing).add(list);
        TwoDocs.cells0(TwoDocs.sheet(growing)).put("h1:c2", GridDocs.map("formula", "SUM(@{c1,*,,list})"));
        FillStructures lists = structures(growing);
        FillCells rows = check(lists, fill(tab("main", row("a", "\"c1\":\"1\"")),
                tab("list", row("x", "\"c1\":\"2\""), row("y", "\"c1\":\"3\"")))).checked().cells();

        assertThat(CALCULATIONS.calculate(lists, rows).get("main").cells().get("h1:c2").value()).isEqualTo("5");
    }

    @Test
    void aTabThatIsNotThereOrAFormulaThatNamesNoRowIsRefused() {
        assertThat(accept(reading("@{c1,r1,,gone}")).problems().get(0).code()).isEqualTo("formula_unknown_sheet");
        assertThat(accept(reading("@{c1,,,second}")).problems().get(0).code())
                .isEqualTo("formula_bad_reference_token");
        assertThat(accept(reading("@{c1,r9,,second}")).problems().get(0).code()).isEqualTo("formula_unknown_row");
        assertThat(accept(reading("@{c9,r1,,second}")).problems().get(0).code())
                .isEqualTo("formula_unknown_column");
        assertThat(accept(reading("@{c1,*,,second}")).problems().get(0).code())
                .isEqualTo("formula_growing_not_allowed");
    }

    @Test
    void formulasThatDependOnEachOtherAcrossTabsAreRefusedAsACircle() {
        Map<String, Object> document = reading("@{c1,r3,,second}");
        TwoDocs.cells0(TwoDocs.sheets(document).get(1)).put("r3:c1", GridDocs.map("formula", "@{c1,r3,,main}"));

        SheetGridValidator.Result result = accept(document);

        assertThat(result.problems()).extracting(SheetGridValidator.Problem::code).contains("formula_circular");
    }

    @Test
    void aTabWithTheSameNameAsAnotherOnlyDiffersInCapitalsIsRefused() {
        Map<String, Object> document = twoTabs();
        TwoDocs.sheets(document).get(1).put("title", "SUMMARY");

        assertThat(accept(document).problems().get(0).code()).isEqualTo("duplicate_sheet_title");
    }

    @Test
    void theStoredFormOfAReferenceToAnotherTabIsAFixedPointAndIsPrintedWithItsKey() {
        FormulaLimits limits = FormulaLimits.DEFAULTS;
        for (String stored : List.of("@{c1,r1,,second}", "@{c1,r1,c,second}", "@{c1,r1,r,second}",
                "@{c1,r1,cr,second}", "@{c1,*,,second}", "SUM(@{c1,r1,,second}:@{c2,r2,,second})")) {
            assertThat(FormulaPrinter.canonical(stored, limits)).as(stored).isEqualTo(stored);
        }
    }

    @Test
    void aRangeAcrossTwoTabsAndABadSheetPartAreRefused() {
        FormulaLimits limits = FormulaLimits.DEFAULTS;
        for (String stored : List.of("SUM(@{c1,r1,,a}:@{c1,r2,,b})", "SUM(@{c1,r1,,a}:@{c1,r2})",
                "@{c1,r1,,Upper}", "@{c1,r1,,}", "@{c1,r1,x,second}", "@{c1,*,c,second}", "@{c1,r1,,s,extra}")) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> FormulaPrinter.canonical(stored, limits))
                    .as(stored).isInstanceOf(FormulaRefused.class);
        }
    }

    // ---- what an author types ----

    private static FormulaTranslator.Layout layout(List<String> columns, List<String> rows) {
        return new FormulaTranslator.Layout(columns, rows, false, 0);
    }

    @Test
    void theNameOfAnotherTabTypedTheSpreadsheetWayBecomesItsKeyAndComesBackAsTheName() {
        FormulaTranslator.Layout own = layout(List.of("c1", "c2"), List.of("h1", "r1", "r2", "r3"));
        FormulaTranslator.Layout there = layout(List.of("k1", "k2"), List.of("h1", "q1", "q2"));
        List<FormulaTranslator.Other> others = List.of(new FormulaTranslator.Other("second", "Supplier data", there));

        String stored = FormulaTranslator.toIds("'Supplier data'!B2+A2", 4, own, others);

        assertThat(stored).isEqualTo("@{k2,q1,,second}+@{c1,r1}");
        assertThat(FormulaTranslator.toIds("SUM('supplier DATA'!A2:B3)", 4, own, others))
                .isEqualTo("SUM(@{k1,q1,,second}:@{k2,q2,,second})");
        assertThat(FormulaTranslator.toExcel(stored, 4, own, others)).isEqualTo("'Supplier data'!B2+A2");
        assertThat(FormulaTranslator.toExcel("SUM(@{k1,q1,,second}:@{k2,q2,,second})", 4, own, others))
                .isEqualTo("SUM('Supplier data'!A2:B3)");
    }

    @Test
    void aNameWithAnApostropheIsDoubledAndAPlainNameNeedsNoQuotes() {
        FormulaTranslator.Layout own = layout(List.of("c1"), List.of("h1", "r1"));
        FormulaTranslator.Layout there = layout(List.of("k1"), List.of("h1", "q1"));
        List<FormulaTranslator.Other> others = List.of(new FormulaTranslator.Other("a", "Bob's", there),
                new FormulaTranslator.Other("b", "Data", there));

        assertThat(FormulaTranslator.toIds("'Bob''s'!A2", 3, own, others)).isEqualTo("@{k1,q1,,a}");
        assertThat(FormulaTranslator.toIds("Data!A2", 3, own, others)).isEqualTo("@{k1,q1,,b}");
        assertThat(FormulaTranslator.toExcel("@{k1,q1,,a}", 3, own, others)).isEqualTo("'Bob''s'!A2");
    }

    @Test
    void aSheetNameThatNoTabHasAReferenceWithoutARowAndAnotherFileAreRefused() {
        FormulaTranslator.Layout own = layout(List.of("c1"), List.of("h1", "r1"));
        FormulaTranslator.Layout there = layout(List.of("k1"), List.of("h1", "q1", ""));
        List<FormulaTranslator.Other> others = List.of(new FormulaTranslator.Other("second", "Data", there));

        for (String typed : List.of("Missing!A2", "Data!A9", "Data!A3", "Data!Z2", "[Book]Data!A2")) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> FormulaTranslator.toIds(typed, 3, own, others))
                    .as(typed).isInstanceOf(FormulaRefused.class);
        }
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> FormulaTranslator.toIds("Data!A2", 3, own))
                .as("with no other tab given, the old refusal stands").isInstanceOf(FormulaRefused.class);
    }
}
