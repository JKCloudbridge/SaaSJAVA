package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestHttp.BytesResponse;
import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * The leak test of the upload of a spreadsheet file (UI3B, ADR-0012, ADR-0195): files are previewed, uploaded and
 * refused with the application and the security framework logging at debug level. The cells of a file, its column
 * names and a text that is refused are the organization's own text, and the name of a file or of its sheet is not the
 * platform's business either. None of it is ever logged, written to the audit trail, put in a metric or echoed by a
 * refusal. The audit trail does show that a draft was made from a file, by its format, sizes and counts.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {
    "logging.file.name=" + SheetImportLogsAreCleanIT.LOG_FILE,
    "logging.level.app.platform=DEBUG",
    "logging.level.org.springframework.security=DEBUG",
    "logging.level.org.springframework.web=DEBUG"})
class SheetImportLogsAreCleanIT extends SheetSupport {

    static final String LOG_FILE = "target/it-logs/sheet-import-clean.log";

    @BeforeAll
    static void startWithAnEmptyLogFile() throws IOException {
        Files.deleteIfExists(Path.of(LOG_FILE));
    }

    private static String typed(String what) {
        return what + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    @Test
    void nothingAFileHoldsIsLoggedOrWrittenToTheTrailOrEchoedByARefusal() throws IOException {
        Setting setting = setting();
        String owner = template(setting.admin());
        String label = typed("column-label");
        String cell = typed("cell-text");
        String sheetName = typed("sheet-name");
        String refusedText = typed("refused-text");
        String refusedMarkup = typed("refused-markup");

        byte[] good = new XlsxFile()
                .row(1, XlsxFile.text("A1", label, XlsxFile.BOLD))
                .row(2, XlsxFile.text("A2", cell)).bytes();
        BytesResponse preview = setting.admin().bytes("POST", versions(owner) + "/import?format=xlsx&preview=true",
                good, "Content-Type", "application/octet-stream");
        BytesResponse refusedMarkupAnswer = setting.admin().bytes("POST", versions(owner) + "/import?format=csv",
                ("h\n<b>" + refusedMarkup + "</b>\n").getBytes(StandardCharsets.UTF_8),
                "Content-Type", "application/octet-stream");
        BytesResponse refusedLong = setting.admin().bytes("POST", versions(owner) + "/import?format=csv",
                ("h\n" + refusedText + "x".repeat(5_100) + "\n").getBytes(StandardCharsets.UTF_8),
                "Content-Type", "application/octet-stream");
        BytesResponse notAWorkbook = setting.admin().bytes("POST", versions(owner) + "/import?format=xlsx",
                (sheetName + refusedText).getBytes(StandardCharsets.UTF_8), "Content-Type",
                "application/octet-stream");
        BytesResponse made = setting.admin().bytes("POST", versions(owner) + "/import?format=xlsx", good,
                "Content-Type", "application/octet-stream");
        var listed = setting.admin().get(versions(owner));
        var opened = read(setting.admin(), owner, 1);
        String trail = setting.admin().get("/api/v1/audit-events?limit=200").body();

        String log = Files.readString(Path.of(LOG_FILE));
        assertThat(made.status()).as(made.text()).isEqualTo(201);
        assertThat(preview.status()).as(preview.text()).isEqualTo(200);
        assertThat(log).as("the log has content to check").contains("platform.http");
        List<String> secrets = List.of(label, cell, sheetName, refusedText, refusedMarkup);
        for (String text : secrets) {
            assertThat(log).as("typed text is not logged: " + text).doesNotContain(text);
            assertThat(trail).as("typed text is not in the audit trail: " + text).doesNotContain(text);
        }
        for (BytesResponse refused : List.of(refusedMarkupAnswer, refusedLong, notAWorkbook)) {
            assertThat(refused.status()).as(refused.text()).isEqualTo(400);
            for (String text : secrets) {
                assertThat(refused.text()).as("a refusal does not echo what was typed").doesNotContain(text);
            }
        }
        for (String answer : List.of(preview.text(), made.text(), listed.body())) {
            for (String text : secrets) {
                assertThat(answer).as("only the call that reads a grid carries its text").doesNotContain(text);
            }
        }
        assertThat(opened.body()).as("the call that reads a grid does carry it").contains(label).contains(cell);
        assertThat(trail).as("the trail shows a draft was made from a file, by counts and sizes")
                .contains("sheets.version.imported");
    }

    /** FA14: a file with a title and cells that have a border and no text, the text beside them, and a refusal. */
    @Test
    void theTextBesideBorderedBlankCellsAndATitleIsNeverLoggedOrEchoed() throws IOException {
        Setting setting = setting();
        String owner = template(setting.admin());
        String title = typed("title-text");
        String neighbour = typed("neighbour-text");
        String wide = typed("wide-text");

        byte[] good = new XlsxFile()
                .row(1, XlsxFile.text("A1", title, XlsxFile.TITLE_BOX), XlsxFile.boxed("B1"))
                .row(2, XlsxFile.boxedText("A2", neighbour), XlsxFile.boxed("B2"))
                .row(3, XlsxFile.boxed("A3"), XlsxFile.boxed("B3")).merge("A1:B1").bytes();
        byte[] tooWide = new XlsxFile()
                .row(1, XlsxFile.text("A1", wide), XlsxFile.boxed(SheetImportBuilder.letters(100) + "1")).bytes();
        BytesResponse preview = setting.admin().bytes("POST", versions(owner) + "/import?format=xlsx&preview=true",
                good, "Content-Type", "application/octet-stream");
        BytesResponse refused = setting.admin().bytes("POST", versions(owner) + "/import?format=xlsx", tooWide,
                "Content-Type", "application/octet-stream");
        BytesResponse made = setting.admin().bytes("POST", versions(owner) + "/import?format=xlsx", good,
                "Content-Type", "application/octet-stream");
        var listed = setting.admin().get(versions(owner));
        String trail = setting.admin().get("/api/v1/audit-events?limit=200").body();

        String log = Files.readString(Path.of(LOG_FILE));
        assertThat(preview.status()).as(preview.text()).isEqualTo(200);
        assertThat(made.status()).as(made.text()).isEqualTo(201);
        assertThat(refused.status()).as(refused.text()).isEqualTo(400);
        assertThat(preview.text()).as("counts of what came in, never the text").contains("bordered_blanks")
                .contains("title_row");
        for (String text : List.of(title, neighbour, wide)) {
            assertThat(log).as("typed text is not logged: " + text).doesNotContain(text);
            assertThat(trail).as("typed text is not in the audit trail: " + text).doesNotContain(text);
            for (String answer : List.of(preview.text(), made.text(), refused.text(), listed.body())) {
                assertThat(answer).as("only the call that reads a grid carries its text").doesNotContain(text);
            }
        }
    }

    /**
     * SH1B: the name of a worksheet, the family of a font and the address of a link are the organization's own text.
     */
    @Test
    void theNameOfAWorksheetAFontFamilyAndALinkAreNeverLoggedOrWrittenToTheTrail() throws IOException {
        Setting setting = setting();
        String owner = template(setting.admin());
        String worksheet = typed("worksheet-name");
        String family = typed("FontFamily");
        String address = typed("link-address");
        String cell = typed("cell-text");

        byte[] file = new XlsxFile().styles(RichWorkbook.STYLES.replace("Zorbian Script", family))
                .row(1, XlsxFile.text("A1", "first"))
                .extraSheet(worksheet, null, XlsxFile.sheetXml("<row r=\"1\">"
                        + XlsxFile.text("A1", cell, RichWorkbook.UNKNOWN_FONT) + "</row>"
                        + "<hyperlinks><hyperlink ref=\"A1\" r:id=\"rId1\"/></hyperlinks>"))
                .part("xl/worksheets/_rels/sheet2.xml.rels",
                        ("<Relationships xmlns=\"http://schemas.openxmlformats.org/"
                        + "package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas."
                        + "openxmlformats.org/officeDocument/2006/relationships/hyperlink\" "
                                + "Target=\"https://example.test/"
                        + address + "\" TargetMode=\"External\"/></Relationships>").getBytes(StandardCharsets.UTF_8))
                .bytes();
        BytesResponse preview = setting.admin().bytes("POST", versions(owner) + "/import?format=xlsx&preview=true",
                file, "Content-Type", "application/octet-stream");
        BytesResponse refused = setting.admin().bytes("POST", versions(owner) + "/import?format=xlsx&worksheet=9",
                file, "Content-Type", "application/octet-stream");
        BytesResponse made = setting.admin().bytes("POST", versions(owner) + "/import?format=xlsx&worksheet=1", file,
                "Content-Type", "application/octet-stream");
        var listed = setting.admin().get(versions(owner));
        String trail = setting.admin().get("/api/v1/audit-events?limit=200").body();

        String log = Files.readString(Path.of(LOG_FILE));
        assertThat(preview.status()).as(preview.text()).isEqualTo(200);
        assertThat(refused.status()).as(refused.text()).isEqualTo(400);
        assertThat(made.status()).as(made.text()).isEqualTo(201);
        assertThat(preview.text()).as("the name of a worksheet is shown to the person who chooses").contains(worksheet);
        for (String text : List.of(worksheet, family, address, cell)) {
            assertThat(log).as("typed text is not logged: " + text).doesNotContain(text);
            assertThat(trail).as("typed text is not in the audit trail: " + text).doesNotContain(text);
            assertThat(refused.text()).as("a refusal does not echo it").doesNotContain(text);
            if (!text.equals(worksheet)) {
                assertThat(made.text()).as("the answer that saves carries no text but the tab names")
                        .doesNotContain(text);
            }
            assertThat(listed.body()).as("the list of versions carries no name").doesNotContain(text);
        }
    }

    /**
     * SH7: a workbook read as a whole. The names of its worksheets, of a hidden worksheet that a formula or a list
     * reads, and the text of every cell are the organization's own text: only the report to the person who uploads
     * carries the names of the sheets that came in, and a hidden worksheet's name and text never come out at all.
     */
    @Test
    void theTextInsideAChartPartIsNeverLoggedWrittenToTheTrailOrEchoedAndOnlyTheCountsAreSaid()
            throws IOException {
        Setting setting = setting();
        String owner = template(setting.admin());
        byte[] file = ChartHeavyWorkbookTest.workbook();

        BytesResponse preview = setting.admin().bytes("POST", versions(owner) + "/import?format=xlsx&preview=true",
                file, "Content-Type", "application/octet-stream");
        BytesResponse made = setting.admin().bytes("POST", versions(owner) + "/import?format=xlsx", file,
                "Content-Type", "application/octet-stream");
        var listed = setting.admin().get(versions(owner));
        var opened = setting.admin().get(versions(owner) + "/1");
        String trail = setting.admin().get("/api/v1/audit-events?limit=200").body();

        String log = Files.readString(Path.of(LOG_FILE));
        assertThat(preview.status()).as(preview.text()).isEqualTo(200);
        assertThat(made.status()).as(made.text()).isEqualTo(201);
        assertThat(JsonPath.<List<Integer>>read(made.text(), "$.data.report.tabs[*].chartsLeftOut"))
                .containsExactly(120, 0, 90);
        String canary = ChartHeavyWorkbookTest.CANARY;
        for (String where : List.of(log, trail, preview.text(), made.text(), listed.body(), opened.body())) {
            assertThat(where).doesNotContain(canary);
        }
    }

    @Test
    void everyWorksheetReadAsAWholeLogsNoNameAndAHiddenOneIsNeverNamed() throws IOException {
        Setting setting = setting();
        String owner = template(setting.admin());
        String second = typed("second-sheet");
        String hidden = typed("hidden-sheet");
        String secret = typed("hidden-cell");
        String cell = typed("second-cell");

        byte[] file = new XlsxFile()
                .row(1, XlsxFile.text("A1", "Item"), XlsxFile.text("B1", "Total"))
                .row(2, XlsxFile.text("A2", "x"), XlsxFile.formula("B2", "'" + hidden + "'!A1+1", "2"),
                        XlsxFile.formula("C2", "'" + second + "'!B2*2", "4"))
                .afterMerges("<dataValidations count=\"1\"><dataValidation type=\"list\" sqref=\"A2\">"
                        + "<formula1>'" + hidden + "'!$A$1:$A$3</formula1></dataValidation></dataValidations>")
                .extraSheet(second, null, XlsxFile.sheetXml("<row r=\"1\">" + XlsxFile.text("A1", cell)
                        + XlsxFile.text("B1", "Qty") + "</row><row r=\"2\">" + XlsxFile.text("A2", "y")
                        + XlsxFile.number("B2", "5", XlsxFile.PLAIN) + "</row>"))
                .extraSheet(hidden, "hidden", XlsxFile.sheetXml("<row r=\"1\">" + XlsxFile.text("A1", secret)
                        + "</row>"))
                .bytes();

        BytesResponse preview = setting.admin().bytes("POST", versions(owner) + "/import?format=xlsx&preview=true",
                file, "Content-Type", "application/octet-stream");
        BytesResponse made = setting.admin().bytes("POST", versions(owner) + "/import?format=xlsx", file,
                "Content-Type", "application/octet-stream");
        var listed = setting.admin().get(versions(owner));
        var opened = setting.admin().get(versions(owner) + "/1");
        String trail = setting.admin().get("/api/v1/audit-events?limit=200").body();

        String log = Files.readString(Path.of(LOG_FILE));
        assertThat(preview.status()).as(preview.text()).isEqualTo(200);
        assertThat(made.status()).as(made.text()).isEqualTo(201);
        assertThat(JsonPath.<List<String>>read(made.text(), "$.data.report.tabs[*].key"))
                .containsExactly("main", "t2");
        assertThat(JsonPath.<List<String>>read(made.text(), "$.data.report.notes[*].code"))
                .contains("hidden_sheets", "hidden_reads");
        assertThat(preview.text()).as("the sheets that came in are named to the person who uploads").contains(second);
        for (String text : List.of(second, hidden, secret, cell)) {
            assertThat(log).as("typed text is not logged: " + text).doesNotContain(text);
            assertThat(trail).as("typed text is not in the audit trail: " + text).doesNotContain(text);
            assertThat(listed.body()).as("the list of versions carries no name").doesNotContain(text);
        }
        for (String text : List.of(hidden, secret)) {
            assertThat(made.text()).as("a hidden worksheet is never named in the answer: " + text)
                    .doesNotContain(text);
            assertThat(opened.body()).as("nor stored in the sheet: " + text).doesNotContain(text);
        }
    }
}
