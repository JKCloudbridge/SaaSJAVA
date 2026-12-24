package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import com.jayway.jsonpath.JsonPath;
import java.util.List;

/**
 * What the tests of the saved dashboards build on (R3, ADR-0316): the labelled Management Core organization of the
 * report tests, people who hold the abilities to build and to share reports and dashboards, and the few ways to write a
 * dashboard and to read an answer.
 */
abstract class ReportDashboardsSupport extends ReportDefinitionsSupport {

    protected static final String DASHBOARDS = "/api/v1/reports/dashboards";
    protected static final String FILL = "InspectionFill";
    protected static final String OBJECT_QUESTION = "{\"filter\":{\"op\":\"IS_EMPTY\",\"field\":\"parentFill\"},"
            + "\"keys\":[{\"field\":\"period\"},{\"field\":\"status\"}],\"totals\":[{\"aggregate\":\"COUNT\"}]}";
    protected static final String APPROVAL_QUESTION = "{\"keys\":[\"STATUS\"],\"totals\":[\"COUNT\"]}";

    protected static String dashboards() {
        return DASHBOARDS + "?application=" + CORE;
    }

    protected static String dashboard(String id) {
        return DASHBOARDS + "/" + id + "?application=" + CORE;
    }

    protected static String filtersPath() {
        return DASHBOARDS + "/filters?application=" + CORE;
    }

    protected static String textTile(String key, int x, int y, int w, int h, String text, String style) {
        return "{\"key\":\"" + key + "\",\"kind\":\"TEXT\",\"text\":\"" + text + "\",\"style\":\"" + style
                + "\",\"x\":" + x + ",\"y\":" + y + ",\"w\":" + w + ",\"h\":" + h + "}";
    }

    protected static String reportTile(String key, String report, int x, int y, int w, int h, String title) {
        return "{\"key\":\"" + key + "\",\"kind\":\"REPORT\",\"reportId\":\"" + report + "\""
                + (title == null ? "" : ",\"title\":\"" + title + "\"") + ",\"x\":" + x + ",\"y\":" + y + ",\"w\":" + w
                + ",\"h\":" + h + "}";
    }

    protected static String body(List<String> tiles, String... filters) {
        return "{\"formatVersion\":1,\"tiles\":[" + String.join(",", tiles) + "],\"filters\":["
                + String.join(",", filters) + "]}";
    }

    protected static String plantFilter(String... plants) {
        if (plants.length == 0) {
            return "{\"dimension\":\"PLANT\",\"plants\":[]}";
        }
        return "{\"dimension\":\"PLANT\",\"plants\":[\"" + String.join("\",\"", plants) + "\"]}";
    }

    protected static String periodFilter(String from, String to) {
        return "{\"dimension\":\"PERIOD\",\"fromMonth\":\"" + from + "\",\"toMonth\":\"" + to + "\"}";
    }

    protected static String dashboardRequest(String name, String scope, String body, Long version) {
        return "{\"name\":\"" + name + "\",\"scope\":\"" + scope + "\",\"definition\":" + body
                + (version == null ? "" : ",\"version\":" + version) + "}";
    }

    /** Saves a dashboard and answers its identifier. */
    protected static String saveDashboard(TestBrowser browser, String name, String scope, String body) {
        Response made = browser.postJson(dashboards(), dashboardRequest(name, scope, body, null));
        assertThat(made.status()).as(made.body()).isEqualTo(201);
        return JsonPath.read(made.body(), "$.data.id");
    }

    protected static long dashboardVersion(TestBrowser browser, String id) {
        Response read = browser.get(dashboard(id));
        assertThat(read.status()).as(read.body()).isEqualTo(200);
        return ((Number) JsonPath.read(read.body(), "$.data.version")).longValue();
    }

    /** Saves a report on the records or the approval requests of the fill-ins and answers its identifier. */
    protected static String saveObjectReport(TestBrowser browser, String name, String scope, String kind) {
        String question = "OBJECT".equals(kind) ? "\"objectQuestion\":" + OBJECT_QUESTION
                : "\"approvalQuestion\":" + APPROVAL_QUESTION;
        String choices = "{\"formatVersion\":1,\"dataset\":{\"kind\":\"" + kind + "\",\"object\":\"" + FILL + "\"},"
                + question + "}";
        Response made = browser.postJson(dashboardReportsPath(), request(name, scope, choices, null));
        assertThat(made.status()).as(made.body()).isEqualTo(201);
        return JsonPath.read(made.body(), "$.data.id");
    }

    protected static String dashboardReportsPath() {
        return DEFINITIONS + "?application=" + CORE;
    }

    /** The run of a report with the filters of a dashboard added. */
    protected static String narrowedRun(List<String> plants, String from, String to) {
        List<String> parts = new java.util.ArrayList<>();
        if (!plants.isEmpty()) {
            parts.add("\"plants\":[\"" + String.join("\",\"", plants) + "\"]");
        }
        if (from != null) {
            parts.add("\"fromMonth\":\"" + from + "\"");
            parts.add("\"toMonth\":\"" + to + "\"");
        }
        return "{\"narrowing\":{" + String.join(",", parts) + "}}";
    }

    /** The question of the object report, written out with the plant and the month a dashboard adds. */
    protected static String objectQuestionWith(String plant, String month) {
        return "{\"filter\":{\"op\":\"AND\",\"items\":[{\"op\":\"IS_EMPTY\",\"field\":\"parentFill\"},"
                + "{\"op\":\"IN\",\"field\":\"plant\",\"values\":[\"" + plant + "\"]},"
                + "{\"op\":\"IN\",\"field\":\"period\",\"values\":[\"" + month + "\"]}]},"
                + "\"keys\":[{\"field\":\"period\"},{\"field\":\"status\"}],\"totals\":[{\"aggregate\":\"COUNT\"}]}";
    }

    /** The question of the template report (the average score by plant), written out with a plant and a month. */
    protected static String scoreQuestionWith(String plant, String month) {
        return "{\"dimensions\":[\"PLANT\"],\"measures\":[{\"label\":\"" + SCORE_LABEL
                + "\",\"aggregate\":\"AVERAGE\"}],\"filters\":{\"plants\":[\"" + plant + "\"],\"fromMonth\":\""
                + month + "\",\"toMonth\":\"" + month + "\",\"valueFrom\":\"0\",\"valueTo\":\"100\"}}";
    }

    protected static List<String> tileKeys(Response answer) {
        assertThat(answer.status()).as(answer.body()).isEqualTo(200);
        return JsonPath.read(answer.body(), "$.data.tiles[*].tile.key");
    }

    protected static List<String> tileStates(Response answer) {
        return JsonPath.read(answer.body(), "$.data.tiles[*].state");
    }
}
