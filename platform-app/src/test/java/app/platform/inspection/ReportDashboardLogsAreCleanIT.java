package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * The leak test of the saved dashboards (R3, ADR-0012, ADR-0316): dashboards are made, changed, opened, run with
 * filters and removed, and refused, while the application and the security framework log at debug level. A dashboard's
 * name, the title of a tile, the words of a heading or a note, the plants a filter starts with and the plants a run
 * names are never logged, never written to the audit trail, never put in an event or a notice and never echoed by a
 * refusal.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {
    "platform.outbox.enabled=true",
    "platform.workflow.enabled=false",
    "logging.file.name=" + ReportDashboardLogsAreCleanIT.LOG_FILE,
    "logging.level.app.platform=DEBUG",
    "logging.level.org.springframework.security=DEBUG",
    "logging.level.org.springframework.web=DEBUG"})
class ReportDashboardLogsAreCleanIT extends ReportDashboardsSupport {

    static final String LOG_FILE = "target/it-logs/report-dashboards-clean.log";

    @BeforeAll
    static void startWithAnEmptyLogFile() throws IOException {
        Files.deleteIfExists(Path.of(LOG_FILE));
    }

    private static String typed(String what) {
        return what + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    @Test
    void noNameTitleTextOrPlantOfADashboardIsLoggedAuditedPublishedOrEchoed() throws IOException {
        Labelled world = labelled();
        Plants plants = world.plants();
        var setting = plants.world().setting();
        Person sharer = maker(setting, "reports.build", "reports.share", "dashboards.build", "dashboards.share");
        TestBrowser browser = sharer.browser();
        TestBrowser reader = holding(setting, "Observer").browser();
        String report = save(browser, plants.template(), typed("reportname"), "SHARED",
                choices("AVERAGE", null, null));
        String name = typed("boardname");
        String renamed = typed("renamed");
        String title = typed("tiletitle");
        String heading = typed("heading");
        String note = typed("note");
        String startPlant = typed("startplant");
        String runPlant = typed("runplant");
        String refusedName = typed("refusedname");
        String refusedText = typed("refusedtext");
        String badPlant = typed("bad plant");

        String made = saveDashboard(browser, name, "SHARED", body(List.of(
                textTile("t1", 0, 0, 12, 1, heading, "HEADING"),
                reportTile("t2", report, 0, 1, 6, 3, title),
                textTile("t3", 6, 1, 6, 3, note, "NOTE")), plantFilter(startPlant), periodFilter(PREVIOUS, CURRENT)));
        long version = dashboardVersion(browser, made);

        List<Response> answers = new ArrayList<>();
        answers.add(browser.request("PUT", dashboard(made), dashboardRequest(renamed, "SHARED", body(List.of(
                textTile("t1", 0, 0, 12, 1, heading, "HEADING"),
                reportTile("t2", report, 0, 1, 6, 3, title))), version)));
        answers.add(browser.get(dashboards()));
        answers.add(browser.get(dashboard(made)));
        answers.add(reader.get(dashboard(made)));
        answers.add(reader.get(filtersPath()));
        answers.add(reader.postJson(running(report), narrowedRun(List.of(runPlant), PREVIOUS, CURRENT)));
        answers.add(browser.request("DELETE", dashboard(made) + "&version=" + (version + 1), null));
        List<Response> refusals = new ArrayList<>();
        refusals.add(browser.postJson(dashboards(), dashboardRequest(refusedName, "EVERYONE", body(List.of(
                textTile("t1", 0, 0, 12, 1, heading, "HEADING"))), null)));
        refusals.add(browser.postJson(dashboards(), dashboardRequest(typed("other"), "PERSONAL", body(List.of(
                textTile("t1", 0, 0, 12, 1, refusedText + "x".repeat(500), "HEADING"))), null)));
        refusals.add(reader.postJson(running(report), narrowedRun(List.of(badPlant), null, null)));

        String log = Files.readString(Path.of(LOG_FILE));
        var organization = setting.organization().id().value();
        String trail = String.join(" ", owner("select string_agg(attributes::text, ' ') from audit_record where "
                + "context_tenant_id = ?", organization));
        String actions = String.join(" ", owner("select string_agg(event_type, ' ') from audit_record where "
                + "context_tenant_id = ?", organization));
        String events = String.join(" ", owner("select payload::text from outbox_event where tenant_id = ?",
                organization));
        String notices = String.join(" ", owner("select facts::text from notification where tenant_id = ?",
                organization));

        answers.forEach(answer -> assertThat(answer.status()).as(answer.body()).isIn(200, 204));
        assertThat(JsonPath.<List<String>>read(answers.get(3).body(), "$.data.tiles[*].tile.key"))
                .as("the dashboard was really opened by the reader").contains("t1", "t2");
        assertThat(log).as("the log has content to check").contains("platform.http");
        assertThat(actions).as("the acts are audited").contains("inspection.report.dashboard.created")
                .contains("inspection.report.dashboard.changed").contains("inspection.report.dashboard.deleted");
        for (Response refused : refusals) {
            assertThat(refused.status()).as(refused.body()).isEqualTo(400);
            String withoutIds = refused.body().replaceAll("\"(requestId|traceId)\":\"[^\"]*\"", "");
            for (String text : List.of(refusedName, refusedText, badPlant, heading)) {
                assertThat(withoutIds).as("a refusal does not echo: " + text).doesNotContain(text);
            }
        }
        for (String text : List.of(name, renamed, title, heading, note, startPlant, runPlant, refusedName,
                refusedText, badPlant)) {
            assertThat(log).as("not logged: " + text).doesNotContain(text);
            assertThat(trail).as("not in the audit trail: " + text).doesNotContain(text);
            assertThat(events).as("not in an event: " + text).doesNotContain(text);
            assertThat(notices).as("not in a notice: " + text).doesNotContain(text);
        }
    }
}
