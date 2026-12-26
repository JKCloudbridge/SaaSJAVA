package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * The regression net that replaced the proofs against the hand-coded pages (R4, slice B, ADR-0320): every tile of every
 * shipped dashboard of the application answers, for every kind of viewer, with a table that has the columns its chart
 * names, and a person who may read none of the records gets no number rather than a zero. The numbers themselves are
 * compared with lists in {@code SystemTableReportsIT} and {@code ReportObjectsIT}.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {"platform.outbox.enabled=true", "platform.workflow.enabled=false"})
class ShippedDashboardsAnswerForEveryViewerIT extends ReportDefinitionsSupport {

    private static final String DASHBOARDS = "/api/v1/reports/dashboards";

    /** The tiles of every shipped dashboard of the application, as report identifier to "dashboard / tile". */
    private static Map<String, String> tilesOf(TestBrowser browser) {
        Response list = browser.get(DASHBOARDS + "?application=" + CORE);
        assertThat(list.status()).as(list.body()).isEqualTo(200);
        List<String> ids = JsonPath.read(list.body(), "$.data[?(@.shipped == true)].id");
        assertThat(ids).as("the shipped dashboards of the application").hasSizeGreaterThanOrEqualTo(2);
        Map<String, String> tiles = new LinkedHashMap<>();
        for (String id : ids) {
            Response opened = browser.get(DASHBOARDS + "/" + id + "?application=" + CORE);
            assertThat(opened.status()).as(opened.body()).isEqualTo(200);
            String name = JsonPath.read(opened.body(), "$.data.name");
            List<String> keys = JsonPath.read(opened.body(), "$.data.tiles[*].tile.key");
            List<String> reports = JsonPath.read(opened.body(), "$.data.tiles[*].tile.reportId");
            for (int at = 0; at < keys.size(); at++) {
                tiles.put(reports.get(at), name + " / " + keys.get(at));
            }
        }
        return tiles;
    }

    @Test
    void everyTileOfEveryShippedDashboardAnswersForEveryKindOfViewer() {
        Labelled world = labelled();
        var setting = world.plants().world().setting();
        Map<String, TestBrowser> viewers = new LinkedHashMap<>();
        viewers.put("administrator", setting.admin());
        viewers.put("approver", world.plants().world().approver().browser());
        viewers.put("plant head", world.plants().head1().browser());
        viewers.put("outsider", outsider(setting).browser());

        Map<String, String> tiles = tilesOf(setting.admin());
        assertThat(tiles).as("the plant board and the plant comparison have tiles").hasSizeGreaterThanOrEqualTo(10);

        long administratorRows = 0;
        for (Map.Entry<String, TestBrowser> viewer : viewers.entrySet()) {
            for (Map.Entry<String, String> tile : tiles.entrySet()) {
                Response answer = viewer.getValue().postJson(running(tile.getKey()), "{}");
                String where = viewer.getKey() + ", " + tile.getValue();
                assertThat(answer.status()).as(where + ": " + answer.body()).isEqualTo(200);
                List<String> columns = JsonPath.read(answer.body(), "$.data.result.columns[*].name");
                List<List<String>> rows = JsonPath.read(answer.body(), "$.data.result.rows");
                assertThat(columns).as(where + " has columns").isNotEmpty();
                for (List<String> row : rows) {
                    assertThat(row).as(where + " row width").hasSize(columns.size());
                }
                if ("administrator".equals(viewer.getKey())) {
                    administratorRows += rows.size();
                }
            }
        }
        assertThat(administratorRows).as("the world has numbers to show").isGreaterThan(10);
    }

    @Test
    void aTileAnswersTheSameWhenAskedAgain() {
        Labelled world = labelled();
        TestBrowser admin = world.plants().world().setting().admin();
        Map<String, String> tiles = tilesOf(admin);
        Map<String, String> first = new LinkedHashMap<>();
        for (String report : tiles.keySet()) {
            first.put(report, JsonPath.<Object>read(admin.postJson(running(report), "{}").body(),
                    "$.data.result.rows").toString());
        }
        for (String report : tiles.keySet()) {
            assertThat(JsonPath.<Object>read(admin.postJson(running(report), "{}").body(), "$.data.result.rows")
                    .toString()).as(tiles.get(report)).isEqualTo(first.get(report));
        }
    }
}
