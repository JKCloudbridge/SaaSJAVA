package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.platform.sheets.internal.SheetImportBuilder.TabReport;
import app.platform.sheets.internal.SpreadsheetImporter.Format;
import app.platform.sheets.internal.SpreadsheetImporter.Imported;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * A workbook that carries hundreds of chart parts is accepted, and the charts that cannot come in are counted for each
 * tab (SE-5, a fix of SH1B and SH7). The parts the reader opens and the parts it never opens are counted apart; the
 * size guard still stops a bomb. No database. Nothing of a chart is read: the chart parts here hold a canary text that
 * no result may repeat.
 */
class ChartHeavyWorkbookTest {

    static final String CANARY = "CHART-CANARY-TEXT";
    private static final String DRAWING_TYPE = "drawing";

    private static String row(int number, String... cells) {
        return "<row r=\"" + number + "\">" + String.join("", cells) + "</row>";
    }

    private static SpreadsheetImporter importer(ImportProperties settings) {
        return SpreadsheetImporterTest.importer(settings);
    }

    private static byte[] chartPart() {
        return ("<c:chartSpace xmlns:c=\"x\"><c:title>" + CANARY + "</c:title></c:chartSpace>")
                .getBytes(StandardCharsets.UTF_8);
    }

    /** A drawing part, its relationships and the chart parts it points at. */
    private static void drawing(XlsxFile file, int drawing, int firstChart, int charts) {
        StringBuilder rels = new StringBuilder("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/"
                + "relationships\">");
        for (int i = 0; i < charts; i++) {
            int number = firstChart + i;
            rels.append("<Relationship Id=\"c").append(i).append("\" Type=\"chart\" Target=\"../charts/chart")
                    .append(number).append(".xml\"/>");
            file.part("xl/charts/chart" + number + ".xml", chartPart());
            file.part("xl/charts/style" + number + ".xml", new byte[] {1});
            file.part("xl/charts/colors" + number + ".xml", new byte[] {1});
        }
        rels.append("</Relationships>");
        file.part("xl/drawings/drawing" + drawing + ".xml", "<wsDr xmlns=\"x\"/>".getBytes(StandardCharsets.UTF_8));
        file.part("xl/drawings/_rels/drawing" + drawing + ".xml.rels",
                rels.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static String sheetRels(int drawing) {
        return "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId9\" Type=\"" + DRAWING_TYPE + "\" Target=\"../drawings/drawing" + drawing
                + ".xml\"/></Relationships>";
    }

    private static String sheetWithDrawing(String rows) {
        return "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" "
                + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheetData>" + rows
                + "</sheetData><drawing r:id=\"rId9\"/></worksheet>";
    }

    /**
     * Four visible worksheets and a hidden one; tab 1 holds 120 charts, tab 2 none, tab 3 holds 90 and the hidden
     * one holds 90 too. 300 chart parts in all, each with a style and a colours part (900 parts that are never read).
     */
    static byte[] workbook() {
        XlsxFile file = new XlsxFile()
                .row(1, XlsxFile.text("A1", "Item"), XlsxFile.text("B1", "Qty"))
                .row(2, XlsxFile.text("A2", "x"), XlsxFile.number("B2", "5", XlsxFile.PLAIN))
                .afterMerges("<drawing r:id=\"rId9\"/>");
        drawing(file, 1, 1, 120);
        file.part("xl/worksheets/_rels/sheet1.xml.rels", sheetRels(1).getBytes(StandardCharsets.UTF_8));
        file.extraSheet("Plain", null, XlsxFile.sheetXml(row(1, XlsxFile.text("A1", "a"), XlsxFile.text("B1", "b"))
                + row(2, XlsxFile.text("A2", "c"), XlsxFile.text("B2", "d"))));
        file.extraSheet("Charted", null, sheetWithDrawing(row(1, XlsxFile.text("A1", "a"), XlsxFile.text("B1", "b"))
                + row(2, XlsxFile.text("A2", "c"), XlsxFile.text("B2", "d"))));
        drawing(file, 3, 121, 90);
        file.part("xl/worksheets/_rels/sheet3.xml.rels", sheetRels(3).getBytes(StandardCharsets.UTF_8));
        file.extraSheet("Hidden", "hidden", sheetWithDrawing(row(1, XlsxFile.text("A1", "h"))));
        drawing(file, 4, 211, 90);
        file.part("xl/worksheets/_rels/sheet4.xml.rels", sheetRels(4).getBytes(StandardCharsets.UTF_8));
        return file.bytes();
    }

    @Test
    void aWorkbookWithThreeHundredChartPartsIsAcceptedAndItsCellsComeIn() {
        Imported imported = importer(ImportProperties.standard()).readAll(workbook(), Map.of(), Set.of(), true);

        assertThat(imported.checked().document().sheets()).hasSize(3);
        assertThat(imported.checked().document().sheets().get(0).body().columns()).hasSize(2);
        Map<String, Integer> notes = new HashMap<>();
        imported.report().notes().forEach(note -> notes.put(note.note().code(), note.count()));
        assertThat(notes).containsEntry("charts", 300).containsEntry("hidden_sheets", 1);
    }

    @Test
    void theChartsLeftOutAreCountedForEachTabThatIsBroughtInAndNotForAHiddenOne() {
        Imported imported = importer(ImportProperties.standard()).readAll(workbook(), Map.of(), Set.of(), true);

        assertThat(imported.report().tabs()).extracting(TabReport::chartsLeftOut).containsExactly(120, 0, 90);
    }

    @Test
    void aRelationshipToAChartPartThatIsNotThereIsNotACountedChart() {
        XlsxFile file = new XlsxFile().row(1, XlsxFile.text("A1", "h"), XlsxFile.text("B1", "i"))
                .row(2, XlsxFile.text("A2", "x"), XlsxFile.text("B2", "y")).afterMerges("<drawing r:id=\"rId9\"/>");
        file.part("xl/worksheets/_rels/sheet1.xml.rels", sheetRels(1).getBytes(StandardCharsets.UTF_8));
        file.part("xl/drawings/drawing1.xml", "<wsDr xmlns=\"x\"/>".getBytes(StandardCharsets.UTF_8));
        file.part("xl/drawings/_rels/drawing1.xml.rels", ("<Relationships xmlns=\"http://schemas.openxmlformats.org/"
                + "package/2006/relationships\"><Relationship Id=\"a\" Type=\"chart\" Target=\"../charts/chart1.xml\"/>"
                + "<Relationship Id=\"b\" Type=\"chart\" Target=\"../charts/chart1.xml\"/>"
                + "<Relationship Id=\"c\" Type=\"chart\" Target=\"../charts/nothing.xml\"/></Relationships>")
                .getBytes(StandardCharsets.UTF_8));
        file.part("xl/charts/chart1.xml", chartPart());

        Imported imported = importer(ImportProperties.standard()).read(file.bytes(), Format.XLSX,
                SpreadsheetImporterTest.NAMED_ROWS);

        assertThat(imported.report().tabs()).extracting(TabReport::chartsLeftOut).containsExactly(1);
    }

    @Test
    void aWorkbookWithMorePartsThanTheSkippedLimitIsRefusedWithItsOwnCode() {
        ImportProperties few = new ImportProperties(5_000_000, 20_000_000, 100_000_000, 100, 200_000, 4, 100);
        XlsxFile file = new XlsxFile().row(1, XlsxFile.text("A1", "h"));
        for (int i = 0; i < 101; i++) {
            file.part("xl/charts/chart" + i + ".xml", new byte[] {1});
        }

        assertThatThrownBy(() -> importer(few).read(file.bytes(), Format.XLSX, SpreadsheetImporterTest.NAMED_ROWS))
                .isInstanceOfSatisfying(ImportRefusal.class, refusal -> {
                    assertThat(refusal.code()).isEqualTo("skipped_entries");
                    assertThat(refusal.words()).contains("100").doesNotContain("chart1");
                });
    }

    @Test
    void aWorkbookWithMoreOpenedPartsThanTheLimitIsStillRefusedAsBefore() {
        XlsxFile file = new XlsxFile().row(1, XlsxFile.text("A1", "h"));
        for (int i = 0; i < 101; i++) {
            file.part("xl/drawings/d" + i + ".xml", new byte[] {1});
        }

        assertThatThrownBy(() -> importer(ImportProperties.standard()).read(file.bytes(), Format.XLSX,
                SpreadsheetImporterTest.NAMED_ROWS)).isInstanceOfSatisfying(ImportRefusal.class,
                        refusal -> assertThat(refusal.code()).isEqualTo("entries"));
    }

    @Test
    void manySkippedPartsThatInflateTooFarAreStillStoppedBySizeAndNeverUnpackedInFull() {
        ImportProperties small = new ImportProperties(5_000_000, 1_000_000, 3_000_000, 100, 200_000, 4, 2_000);
        XlsxFile file = new XlsxFile().row(1, XlsxFile.text("A1", "h"));
        for (int i = 0; i < 500; i++) {
            file.part("xl/charts/chart" + i + ".xml", new byte[20_000]);
        }

        assertThatThrownBy(() -> importer(small).read(file.bytes(), Format.XLSX, SpreadsheetImporterTest.NAMED_ROWS))
                .isInstanceOfSatisfying(ImportRefusal.class,
                        refusal -> assertThat(refusal.code()).isEqualTo("inflated"));
    }

    @Test
    void nothingOfAChartIsEverRepeatedInTheReportOrAMessage() {
        Imported imported = importer(ImportProperties.standard()).readAll(workbook(), Map.of(), Set.of(), true);

        assertThat(imported.report().toString()).doesNotContain(CANARY);
        imported.report().notes().forEach(note -> assertThat(note.note().words(note.count())).doesNotContain(CANARY));
        assertThat(imported.checked().document().sheets().toString()).doesNotContain(CANARY);
    }
}
