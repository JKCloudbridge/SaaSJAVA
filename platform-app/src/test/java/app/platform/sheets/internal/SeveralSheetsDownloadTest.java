package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sheets.internal.SpreadsheetImporter.Imported;
import app.platform.sheets.internal.WorkbookWriter.Page;
import app.platform.sheets.internal.WorkbookWriter.Written;
import app.platform.sheets.internal.formula.FormulaLimits;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * A template of several tabs is downloaded as one workbook with one worksheet per tab (SH7, ADR-0264): each worksheet
 * has its own freeze, its own page set-up and the footer, a formula that reads another tab is written the way a
 * spreadsheet program writes it with the answer beside it, and a file read back gives the same tabs. No database.
 */
class SeveralSheetsDownloadTest {

    private static final String FOOTER = "F/MR/16  Rev No.'01'";

    private final WorkbookWriter writer = new WorkbookWriter(ExportProperties.standard());

    private static String row(int number, String... cells) {
        return "<row r=\"" + number + "\">" + String.join("", cells) + "</row>";
    }

    /**
     * A workbook of two visible worksheets: the second is frozen below its first row of data (the row of labels above
     * it is always in view) and printed landscape.
     */
    private static byte[] workbook() {
        String data = XlsxFile.sheetXml(row(1, XlsxFile.text("A1", "Item"), XlsxFile.text("B1", "Qty"))
                + row(2, XlsxFile.text("A2", "y"), XlsxFile.number("B2", "5", XlsxFile.PLAIN)))
                .replace("<sheetData>", "<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"2\" "
                        + "topLeftCell=\"A3\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews>"
                        + "<sheetData>")
                .replace("</worksheet>", "<pageSetup orientation=\"landscape\"/></worksheet>");
        return new XlsxFile()
                .row(1, XlsxFile.text("A1", "Item"), XlsxFile.text("B1", "Total"))
                .row(2, XlsxFile.text("A2", "x"), XlsxFile.formula("B2", "Data!B2*2", "10"))
                .extraSheet("Data", null, data)
                .bytes();
    }

    private static JsonNode stored(Imported imported) {
        return GridDocs.JSON.readTree(SheetDocumentWriter.write(imported.checked().document())
                .getBytes(StandardCharsets.UTF_8));
    }

    private static RawSheet worksheet(byte[] file, int index) {
        return new WorkbookReader(ImportProperties.standard(), SheetProperties.Limits.standard()).read(file, index);
    }

    private Written written() {
        Imported imported = SpreadsheetImporterTest.importer(ImportProperties.standard())
                .readAll(workbook(), Map.of(), Set.of(), true);
        List<Page> pages = DefaultSheetExports.pagesOf(stored(imported), FOOTER, FormulaLimits.DEFAULTS);
        assertThat(pages).extracting(page -> page.tab().key()).containsExactly("main", "t2");
        return writer.write(pages, DefaultSheetExports.description(1));
    }

    @Test
    void everyTabIsOneWorksheetNamedByItsTitleAndAFormulaAcrossThemIsWrittenAsOne() {
        Written written = written();

        RawSheet first = worksheet(written.bytes(), 0);
        RawSheet second = worksheet(written.bytes(), 1);

        assertThat(first.worksheets).extracting(RawSheet.Worksheet::title).containsExactly("One", "Data");
        assertThat(written.formulas()).isEqualTo(1);
        // The body starts under the band of column labels, so the first row of data is the second row of the file.
        assertThat(first.formulas.get(1).get(1).text().replace("'", "")).as("a name, an exclamation mark, a cell")
                .isEqualTo("Data!B2*2");
        assertThat(first.typed.get(1).get(1)).as("the answer stands beside the formula").isEqualTo(10.0);
        assertThat(second.rows.get(1).get(0).text()).isEqualTo("y");
    }

    @Test
    void everyWorksheetHasTheFooterAndItsOwnFreezeAndPageSetUp() {
        Written written = written();

        RawSheet first = worksheet(written.bytes(), 0);
        RawSheet second = worksheet(written.bytes(), 1);

        for (RawSheet each : List.of(first, second)) {
            boolean footer = each.rows.values().stream()
                    .anyMatch(cells -> cells.values().stream().anyMatch(cell -> FOOTER.equals(cell.text())));
            assertThat(footer).as("the footer row").isTrue();
        }
        assertThat(first.freezeRows).as("the first tab is not frozen").isZero();
        assertThat(second.freezeRows).as("the second tab is frozen below its first row of data").isPositive();
        assertThat(first.print == null || !"LANDSCAPE".equals(first.print.orientation())).isTrue();
        assertThat(second.print).isNotNull();
        assertThat(second.print.orientation()).isEqualTo("LANDSCAPE");
    }

    @Test
    void theFileOfSeveralTabsReadsBackAsTheSameTabs() {
        Written written = written();

        Imported back = SpreadsheetImporterTest.importer(ImportProperties.standard()).readAll(written.bytes(), Map.of(),
                Set.of(), true);

        assertThat(back.checked().document().sheets()).extracting(SheetDocument.Tab::title)
                .containsExactly("One", "Data");
        assertThat(back.checked().document().sheets().get(0).formulas()).as("the formula came back").hasSize(1);
        assertThat(written.bytes()).isNotEmpty();
    }

    @Test
    void aTitleTheWorkbookCannotHoldGivesAValidNameAndTheFormulaStillReadsIt() {
        Imported imported = SpreadsheetImporterTest.importer(ImportProperties.standard())
                .readAll(workbook(), Map.of(), Set.of(), true);
        // A title a workbook rejects: a slash, and the same name as another sheet in other capitals.
        JsonNode stored = stored(imported);
        ((tools.jackson.databind.node.ObjectNode) stored.path("sheets").get(1)).put("title", "Da/ta");
        ((tools.jackson.databind.node.ObjectNode) stored.path("sheets").get(0)).put("title", "DATA");

        List<Page> pages = DefaultSheetExports.pagesOf(stored, "", FormulaLimits.DEFAULTS);
        Written written = writer.write(pages, null);

        RawSheet first = worksheet(written.bytes(), 0);
        assertThat(first.worksheets).extracting(RawSheet.Worksheet::title).doesNotHaveDuplicates();
        assertThat(first.worksheets).hasSize(2);
        assertThat(written.formulas()).as("the formula is written with a name that exists").isEqualTo(1);
    }
}
