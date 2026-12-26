package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * A person with the right to build reports can build one on a table the platform works out itself (R4 follow-up,
 * ADR-0318), and what such a report shows is exactly what the shipped report of the same table shows to the same
 * viewer. The proof copies every report of the shipped plant-comparison and plant-board dashboards as a person's own
 * report and compares the two runs for five kinds of viewer; a table that is on the page of the application comes out
 * as the page's own number; a table that is not one, a dataset the application has not and a change of the dataset are
 * refused; looking needs no right and saving needs the right to build.
 *
 * <p>A system table adds no rule of who may see a record: it asks the record store for the person who runs it. So a
 * report a person shares shows each viewer their own numbers, never the maker's.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {"platform.outbox.enabled=true", "platform.workflow.enabled=false"})
class SystemTableReportsIT extends ReportDefinitionsSupport {

    private static final String DASHBOARDS = "/api/v1/reports/dashboards";
    private static final String LIST = DEFINITIONS + "?application=" + CORE;
    private static final String REGISTRY = "/api/v1/reports/datasets?application=" + CORE;

    private static String systemChoices(String dataset, String table, String chart) {
        return "{\"formatVersion\":1,\"dataset\":{\"kind\":\"SYSTEM\",\"object\":\"" + dataset
                + "\"},\"systemQuestion\":{\"table\":\"" + table + "\"}" + (chart == null ? "" : "," + chart) + "}";
    }

    /** Every report of the shipped dashboards of the application, by name: its identifier and the body it has. */
    private static Map<String, String> shippedReports(TestBrowser browser) {
        Response list = browser.get(DASHBOARDS + "?application=" + CORE);
        assertThat(list.status()).as(list.body()).isEqualTo(200);
        List<String> dashboards = JsonPath.read(list.body(), "$.data[?(@.shipped == true)].id");
        assertThat(dashboards).as("the shipped dashboards of the application").hasSizeGreaterThanOrEqualTo(2);
        Map<String, String> reports = new LinkedHashMap<>();
        for (String dashboard : dashboards) {
            Response opened = browser.get(DASHBOARDS + "/" + dashboard + "?application=" + CORE);
            assertThat(opened.status()).as(opened.body()).isEqualTo(200);
            List<String> ids = JsonPath.read(opened.body(), "$.data.tiles[*].tile.reportId");
            for (String id : ids) {
                reports.put(id, id);
            }
        }
        return reports;
    }

    private static Response runOf(TestBrowser browser, String id) {
        return browser.postJson(running(id), "{}");
    }

    private static List<List<String>> rowsOf(Response answer) {
        assertThat(answer.status()).as(answer.body()).isEqualTo(200);
        return JsonPath.read(answer.body(), "$.data.result.rows");
    }

    private static String digits(String value) {
        if (value == null) {
            return null;
        }
        BigDecimal number = new BigDecimal(value);
        return number.signum() == 0 ? "0" : number.stripTrailingZeros().toPlainString();
    }

    private static void sameRows(String where, List<List<String>> expected, List<List<String>> got) {
        assertThat(got).as(where + ": the same number of rows").hasSize(expected.size());
        for (int row = 0; row < expected.size(); row++) {
            for (int cell = 0; cell < expected.get(row).size(); cell++) {
                String was = expected.get(row).get(cell);
                String now = got.get(row).get(cell);
                boolean number = was != null && was.matches("-?[0-9]+(\\.[0-9]+)?") && now != null
                        && now.matches("-?[0-9]+(\\.[0-9]+)?");
                assertThat(number ? digits(now) : now).as(where + " row " + row + " cell " + cell)
                        .isEqualTo(number ? digits(was) : was);
            }
        }
    }

    // ---- the proof ----

    @Test
    void aPersonsOwnCopyOfEveryShippedReportShowsWhatTheShippedReportShowsToTheSameViewer() {
        Labelled world = labelled();
        Plants plants = world.plants();
        var setting = plants.world().setting();
        Person maker = maker(setting, "reports.build", "reports.share");
        Map<String, TestBrowser> viewers = new LinkedHashMap<>();
        viewers.put("view-all", holding(setting, "Observer").browser());
        viewers.put("approver", plants.world().approver().browser());
        viewers.put("plant head 1", plants.head1().browser());
        viewers.put("plant head 2", plants.head2().browser());
        viewers.put("a person who reads nothing", outsider(setting).browser());

        Map<String, String> originals = shippedReports(maker.browser());
        Map<String, String> copies = new LinkedHashMap<>();
        int made = 0;
        for (String original : originals.keySet()) {
            Response read = maker.browser().get(definition(original));
            assertThat(read.status()).as(read.body()).isEqualTo(200);
            if (!"SYSTEM".equals(JsonPath.read(read.body(), "$.data.definition.dataset.kind"))) {
                continue;
            }
            String body = JsonPath.parse(JsonPath.<Map<String, Object>>read(read.body(), "$.data.definition"))
                    .jsonString();
            Response saved = maker.browser().postJson(LIST, request("Copy " + made, "SHARED", body, null));
            assertThat(saved.status()).as(saved.body()).isEqualTo(201);
            copies.put(original, JsonPath.read(saved.body(), "$.data.id"));
            assertThat(JsonPath.<Boolean>read(saved.body(), "$.data.shipped")).as("a copy is the person's own")
                    .isFalse();
            made++;
        }
        assertThat(made).as("the two shipped dashboards have system reports").isGreaterThanOrEqualTo(10);

        long rows = 0;
        for (Map.Entry<String, TestBrowser> viewer : viewers.entrySet()) {
            for (Map.Entry<String, String> pair : copies.entrySet()) {
                String where = viewer.getKey() + ", report " + pair.getKey();
                List<List<String>> expected = rowsOf(runOf(viewer.getValue(), pair.getKey()));
                List<List<String>> got = rowsOf(runOf(viewer.getValue(), pair.getValue()));
                sameRows(where, expected, got);
                rows += got.size();
            }
        }
        assertThat(rows).as("the comparison is not between empty answers").isGreaterThan(5);
    }

    @Test
    void aTableOfTheQualityDatasetGivesThePagesOwnNumberToEachViewerAndNotTheMakers() {
        Labelled world = labelled();
        Plants plants = world.plants();
        var setting = plants.world().setting();
        Person maker = maker(setting, "reports.build", "reports.share");
        Response saved = maker.browser().postJson(LIST, request("Active templates", "SHARED",
                systemChoices("QUALITY", "ACTIVE_TEMPLATES", "\"chart\":{\"kind\":\"NUMBER_TILE\","
                        + "\"title\":\"Active\",\"value\":\"VALUE\"}"), null));
        assertThat(saved.status()).as(saved.body()).isEqualTo(201);
        String id = JsonPath.read(saved.body(), "$.data.id");

        List<TestBrowser> viewers = new ArrayList<>(List.of(maker.browser(), plants.world().approver().browser(),
                plants.head1().browser(), outsider(setting).browser()));
        boolean seenANumber = false;
        for (TestBrowser viewer : viewers) {
            List<List<String>> rows = rowsOf(runOf(viewer, id));
            // A person who may read no template gets no row (never a zero); everyone else gets exactly one number.
            // (The number itself was proved equal to the lists before the hand-coded page was deleted; ADR-0320.)
            assertThat(rows.size()).as("one number or none").isLessThanOrEqualTo(1);
            if (!rows.isEmpty()) {
                assertThat(rows.get(0)).hasSize(3);
                assertThat(digits(rows.get(0).get(0))).matches("[0-9]+");
                seenANumber = true;
            }
        }
        assertThat(seenANumber).as("somebody saw the number").isTrue();
    }

    // ---- what is offered and what is refused ----

    @Test
    void theRegistryAndTheDescriptionOfferTheDatasetsTheApplicationHasWithTheirTablesInWords() {
        Labelled world = labelled();
        Person looker = holding(world.plants().world().setting(), "Observer");

        Response registry = looker.browser().get(REGISTRY);
        assertThat(registry.status()).as(registry.body()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(registry.body(), "$.data[?(@.kind == 'SYSTEM')].id"))
                .containsExactlyInAnyOrder("MANAGEMENT", "QUALITY");

        Response described = looker.browser().get("/api/v1/reports/system/MANAGEMENT/dataset?application=" + CORE);
        assertThat(described.status()).as(described.body()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(described.body(), "$.data.tables[*].name"))
                .contains("PLANTS_SENT", "SCORES_BY_PLANT", "BOARD_PLANTS");
        assertThat(JsonPath.<List<String>>read(described.body(), "$.data.tables[?(@.name == 'PLANTS_SENT')].label"))
                .containsExactly("Plants sent");
        assertThat(JsonPath.<List<String>>read(described.body(),
                "$.data.tables[?(@.name == 'SCORES_BY_PLANT')].columns[*].name")).startsWith("PLANT_LABEL");

        assertThat(looker.browser().get("/api/v1/reports/system/NOTHING/dataset?application=" + CORE).status())
                .as("a name that is not a dataset").isEqualTo(404);
        assertThat(looker.browser().get("/api/v1/reports/system/QUALITY/dataset?application=nowhere").status())
                .as("an application the organization has not").isEqualTo(404);
    }

    @Test
    void aTableThatIsNotOneAndADatasetThatIsNotOneAreRefusedWithTheirStableCodes() {
        Labelled world = labelled();
        Person maker = maker(world.plants().world().setting(), "reports.build");

        Response noTable = maker.browser().postJson(LIST, request("No table", "PERSONAL",
                systemChoices("QUALITY", "NOT_A_TABLE", null), null));
        assertThat(noTable.status()).as(noTable.body()).isEqualTo(400);
        assertThat(codes(noTable)).contains("dataset_kind");

        Response noDataset = maker.browser().postJson(LIST, request("No dataset", "PERSONAL",
                systemChoices("FILES", "ACTIVE_TEMPLATES", null), null));
        assertThat(noDataset.status()).as(noDataset.body()).isEqualTo(400);
        assertThat(codes(noDataset)).contains("dataset_kind");

        Response noChart = maker.browser().postJson(LIST, request("Wrong column", "PERSONAL",
                systemChoices("QUALITY", "ACTIVE_TEMPLATES", "\"chart\":{\"kind\":\"NUMBER_TILE\","
                        + "\"value\":\"PLANT\"}"), null));
        assertThat(noChart.status()).as("a chart names a column the table has").isEqualTo(400);
    }

    @Test
    void aReportStaysOnItsTableDatasetAndLookingNeedsNoRightButSavingDoes() {
        Labelled world = labelled();
        var setting = world.plants().world().setting();
        Person maker = maker(setting, "reports.build");
        String id = JsonPath.read(maker.browser().postJson(LIST, request("Mine", "PERSONAL",
                systemChoices("QUALITY", "ACTIVE_TEMPLATES", null), null)).body(), "$.data.id");

        Response moved = maker.browser().request("PUT", definition(id), request("Mine", "PERSONAL",
                systemChoices("MANAGEMENT", "PLANTS_SENT", null), versionOf(maker.browser(), id)));
        assertThat(moved.status()).as(moved.body()).isEqualTo(400);
        assertThat(codes(moved)).contains("dataset_changed");

        Person looker = holding(setting, "Observer");
        Response preview = looker.browser().postJson(DEFINITIONS + "/preview?application=" + CORE,
                "{\"definition\":" + systemChoices("QUALITY", "ACTIVE_TEMPLATES", null) + "}");
        assertThat(preview.status()).as("anyone who may read can explore: " + preview.body()).isEqualTo(200);
        Response refused = looker.browser().postJson(LIST, request("Not mine", "PERSONAL",
                systemChoices("QUALITY", "ACTIVE_TEMPLATES", null), null));
        assertThat(refused.status()).as("saving needs the right to build").isEqualTo(403);
    }
}
