package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.platform.sheets.internal.SheetDocument.Tab;
import app.platform.sheets.internal.SheetImportBuilder.Shape;
import app.platform.sheets.internal.SpreadsheetImporter.Imported;
import app.platform.sheets.internal.formula.FormulaLimits;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * A workbook of several worksheets becomes one template of several tabs (SH7, ADR-0264): every visible worksheet by
 * default, in order, with the keys {@code main}, {@code t2} and so on; hidden and empty worksheets skipped and counted;
 * a formula that reads another worksheet that came in becomes a formula across the tabs; a formula or a list that reads
 * a hidden one is counted; more worksheets than a template holds is refused with the number. No database.
 */
class SeveralWorksheetsUploadTest {

    private static String row(int number, String... cells) {
        return "<row r=\"" + number + "\">" + String.join("", cells) + "</row>";
    }

    private static SpreadsheetImporter importer() {
        return SpreadsheetImporterTest.importer(ImportProperties.standard());
    }

    private static Imported all(byte[] file) {
        return importer().readAll(file, Map.of(), Set.of(), true);
    }

    private static Map<String, Integer> notes(Imported imported) {
        Map<String, Integer> out = new HashMap<>();
        imported.report().notes().forEach(note -> out.put(note.note().code(), note.count()));
        return out;
    }

    /** One visible worksheet of items, one of quantities, one hidden. */
    private static XlsxFile threeSheets() {
        return new XlsxFile()
                .row(1, XlsxFile.text("A1", "Item"), XlsxFile.text("B1", "Total"))
                .row(2, XlsxFile.text("A2", "x"), XlsxFile.formula("B2", "Data!B2*2", "10"))
                .extraSheet("Data", null, XlsxFile.sheetXml(row(1, XlsxFile.text("A1", "Item"),
                        XlsxFile.text("B1", "Qty")) + row(2, XlsxFile.text("A2", "y"),
                                XlsxFile.number("B2", "5", XlsxFile.PLAIN))))
                .extraSheet("Notes", "hidden", XlsxFile.sheetXml(row(1, XlsxFile.text("A1", "secret"))));
    }

    @Test
    void everyVisibleWorksheetBecomesATabAndAHiddenOneIsSkippedAndCounted() {
        Imported imported = all(threeSheets().bytes());

        List<Tab> tabs = imported.checked().document().sheets();
        assertThat(tabs).extracting(Tab::key).containsExactly("main", "t2");
        assertThat(tabs).extracting(Tab::title).containsExactly("One", "Data");
        assertThat(notes(imported)).containsEntry("hidden_sheets", 1).doesNotContainKey("other_sheets");
        assertThat(imported.report().tabs()).extracting(SheetImportBuilder.TabReport::key)
                .containsExactly("main", "t2");
        assertThat(imported.report().worksheet()).as("no one worksheet was chosen").isEqualTo(-1);
        assertThat(imported.report().worksheets()).as("the visible worksheets are listed").hasSize(2);
    }

    @Test
    void aFormulaThatReadsAnotherWorksheetThatCameInBecomesAFormulaAcrossTheTabs() {
        Imported imported = all(threeSheets().bytes());

        List<Tab> tabs = imported.checked().document().sheets();
        assertThat(tabs.get(0).formulas()).hasSize(1);
        String stored = tabs.get(0).formulas().values().iterator().next();
        assertThat(stored).as("the second tab is named by its key, not by its name").contains(",t2}")
                .doesNotContain("Data");
        assertThat(notes(imported)).containsEntry("formulas_kept", 1);
        Map<String, SheetCalculator.Outcome> answers = SheetCalculator.calculateAll(tabs, Map.of(),
                FormulaLimits.DEFAULTS);
        SheetCalculator.Answer answer = answers.get("main").cells().values().iterator().next();
        assertThat(answer.value()).isEqualTo("10");
    }

    @Test
    void aFormulaThatReadsAHiddenWorksheetKeepsItsLastValueAndIsCounted() {
        byte[] file = new XlsxFile()
                .row(1, XlsxFile.text("A1", "Item"), XlsxFile.text("B1", "Total"))
                .row(2, XlsxFile.text("A2", "x"), XlsxFile.formula("B2", "Notes!A1+1", "3"),
                        XlsxFile.formula("C2", "'Notes'!A1", "1"))
                .extraSheet("Notes", "hidden", XlsxFile.sheetXml(row(1, XlsxFile.number("A1", "2",
                        XlsxFile.PLAIN))))
                .bytes();

        Imported imported = all(file);

        assertThat(imported.checked().document().sheets()).hasSize(1);
        assertThat(imported.checked().document().sheets().get(0).formulas()).isEmpty();
        assertThat(notes(imported)).containsEntry("hidden_reads", 2).containsEntry("hidden_sheets", 1)
                .containsEntry("formulas_reference", 2);
    }

    @Test
    void aListThatReadsAHiddenWorksheetIsCounted() {
        byte[] file = new XlsxFile()
                .row(1, XlsxFile.text("A1", "Item"), XlsxFile.text("B1", "Kind"))
                .row(2, XlsxFile.text("A2", "x"), XlsxFile.blank("B2"))
                .afterMerges("<dataValidations count=\"2\"><dataValidation type=\"list\" sqref=\"B2\">"
                        + "<formula1>Lists!$A$1:$A$3</formula1></dataValidation>"
                        + "<dataValidation type=\"list\" sqref=\"C2\"><formula1>\"a,b\"</formula1>"
                        + "</dataValidation></dataValidations>")
                .extraSheet("Lists", "hidden", XlsxFile.sheetXml(row(1, XlsxFile.text("A1", "a"))))
                .bytes();

        Imported imported = all(file);

        assertThat(notes(imported)).as("the list of typed values reads no worksheet").containsEntry("hidden_reads", 1);
    }

    @Test
    void aNameInsideTextOrAnotherWorksheetIsNotAReadOfAHiddenOne() {
        assertThat(WorkbookReader.readsAny("\"Notes!A1\"&B2", Set.of("notes"))).as("inside a text constant").isFalse();
        assertThat(WorkbookReader.readsAny("MyNotes!A1", Set.of("notes"))).as("another name").isFalse();
        assertThat(WorkbookReader.readsAny("'Q1 notes'!A1", Set.of("q1 notes"))).isTrue();
        assertThat(WorkbookReader.readsAny("'It''s'!A1+1", Set.of("it's"))).as("a doubled quote").isTrue();
        assertThat(WorkbookReader.readsAny("SUM(NOTES!A1:A3)", Set.of("notes"))).as("any capitals").isTrue();
        assertThat(WorkbookReader.readsAny("A1+B1", Set.of("notes"))).isFalse();
    }

    @Test
    void aVisibleWorksheetThatHoldsNothingIsSkippedAndCounted() {
        byte[] file = new XlsxFile()
                .row(1, XlsxFile.text("A1", "Item"), XlsxFile.text("B1", "Qty"))
                .row(2, XlsxFile.text("A2", "x"), XlsxFile.number("B2", "1", XlsxFile.PLAIN))
                .secondSheet()
                .extraSheet("Data", null, XlsxFile.sheetXml(row(1, XlsxFile.text("A1", "Item"))
                        + row(2, XlsxFile.text("A2", "z"))))
                .bytes();

        Imported imported = all(file);

        assertThat(imported.checked().document().sheets()).extracting(Tab::key).containsExactly("main", "t2");
        assertThat(imported.checked().document().sheets()).extracting(Tab::title).containsExactly("One", "Data");
        assertThat(notes(imported)).containsEntry("empty_sheets", 1);
    }

    @Test
    void moreVisibleWorksheetsThanATemplateHoldsIsRefusedWithTheNumber() {
        XlsxFile file = new XlsxFile().row(1, XlsxFile.text("A1", "Item")).row(2, XlsxFile.text("A2", "x"));
        for (int i = 1; i <= 8; i++) {
            file.extraSheet("Tab" + i, null, XlsxFile.sheetXml(row(1, XlsxFile.text("A1", "h"))
                    + row(2, XlsxFile.text("A2", "v"))));
        }
        byte[] bytes = file.bytes();

        assertThatThrownBy(() -> all(bytes)).isInstanceOfSatisfying(ImportRefusal.class, refusal -> {
            assertThat(refusal.code()).isEqualTo("too_many_worksheets");
            assertThat(refusal.words()).contains("9").contains("8");
        });
    }

    @Test
    void theCellsOfAllTheWorksheetsTogetherAreBoundedAsOneWorkbook() {
        XlsxFile file = new XlsxFile();
        StringBuilder second = new StringBuilder();
        for (int i = 1; i <= 60; i++) {
            file.row(i, XlsxFile.text("A" + i, "x"));
            second.append(row(i, XlsxFile.text("A" + i, "y")));
        }
        file.extraSheet("Data", null, XlsxFile.sheetXml(second.toString()));
        byte[] bytes = file.bytes();
        // Each worksheet alone is 60 rows and 60 cells, 120 elements; a limit of 150 holds one and not both.
        SpreadsheetImporter small = SpreadsheetImporterTest.importer(new ImportProperties(5_000_000, 20_000_000,
                100_000_000, 100, 150, 4));

        assertThat(small.read(bytes, SpreadsheetImporter.Format.XLSX, SpreadsheetImporterTest.NAMED_ROWS))
                .as("one worksheet fits").isNotNull();
        assertThatThrownBy(() -> small.readAll(bytes, Map.of(), Set.of(), true))
                .isInstanceOfSatisfying(ImportRefusal.class, refusal -> {
                    assertThat(refusal.code()).isEqualTo("cells");
                    assertThat(refusal.words()).contains("Choose one worksheet");
                });
    }

    @Test
    void aSheetTheTemplateAlreadyHasKeepsItsShapeAndANewOneTakesTheChoice() {
        byte[] file = threeSheets().bytes();

        Imported kept = importer().readAll(file, Map.of("main", Shape.ADDED), Set.of(), true);
        Imported chosen = importer().readAll(file, Map.of(), Set.of(1), true);

        assertThat(kept.checked().document().sheets().get(0).body().dimension()).as("kept").isEqualTo(1);
        assertThat(kept.checked().document().sheets().get(1).body().dimension()).as("new, default").isEqualTo(2);
        assertThat(chosen.checked().document().sheets().get(0).body().dimension()).isEqualTo(2);
        assertThat(chosen.checked().document().sheets().get(1).body().dimension()).as("chosen").isEqualTo(1);
        assertThat(chosen.report().tabs()).extracting(SheetImportBuilder.TabReport::dimension).containsExactly(2, 1);
    }

    @Test
    void aTitleThatAnotherTabsKeyWouldSpellIsLeftOffSoNoTwoTabsShareAName() {
        byte[] file = new XlsxFile()
                .row(1, XlsxFile.text("A1", "Item")).row(2, XlsxFile.text("A2", "x"))
                .extraSheet("main", null, XlsxFile.sheetXml(row(1, XlsxFile.text("A1", "h"))
                        + row(2, XlsxFile.text("A2", "v"))))
                .bytes();

        Imported imported = all(file);

        assertThat(imported.checked().document().sheets()).extracting(Tab::key).containsExactly("main", "t2");
        assertThat(imported.checked().document().sheets()).extracting(Tab::title).containsExactly("One", null);
    }

    @Test
    void aCycleThatRunsThroughTwoWorksheetsIsBrokenByGivingOneFormulaBackAsItsLastValue() {
        byte[] file = new XlsxFile()
                .row(1, XlsxFile.text("A1", "Item"), XlsxFile.text("B1", "Total"))
                .row(2, XlsxFile.text("A2", "x"), XlsxFile.formula("B2", "Data!B2+1", "2"))
                .extraSheet("Data", null, XlsxFile.sheetXml(row(1, XlsxFile.text("A1", "Item"),
                        XlsxFile.text("B1", "Qty")) + row(2, XlsxFile.text("A2", "y"),
                                "<c r=\"B2\"><f>One!B2+1</f><v>1</v></c>")))
                .bytes();

        Imported imported = all(file);

        List<Tab> tabs = imported.checked().document().sheets();
        assertThat(tabs.get(0).formulas().size() + tabs.get(1).formulas().size())
                .as("one of the two stays a formula, the other is its last value: no cycle is left").isEqualTo(1);
        assertThat(notes(imported)).containsEntry("formulas_kept", 1).containsEntry("formulas", 1);
        assertThat(SheetCalculator.calculateAll(tabs, Map.of(), FormulaLimits.DEFAULTS)).hasSize(2);
    }

    @Test
    void oneWorksheetChosenKeepsTheOldWayAndNamesNothingElse() {
        Imported one = importer().read(threeSheets().bytes(), SpreadsheetImporter.Format.XLSX,
                new SheetImportBuilder.Options(true, 2, SheetGrid.RowsMode.FIXED, 1));

        assertThat(one.checked().document().sheets()).extracting(Tab::key).containsExactly("main");
        assertThat(one.report().tabs()).hasSize(1);
        assertThat(one.report().tabs().get(0).worksheet()).isEqualTo(1);
        assertThat(notes(one)).containsEntry("other_sheets", 1).containsEntry("hidden_sheets", 1);
    }
}
