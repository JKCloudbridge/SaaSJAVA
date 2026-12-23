package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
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
 * The leak test of the object datasets (R1D, ADR-0012, ADR-0312): questions of every kind, refused questions and pages
 * that follow a cursor are asked while the application and the security framework log at debug level. A score, a plant,
 * a month, a filter value, a field name that was typed or a cursor is never logged, never written to the audit trail,
 * never put in an event or a notice and never echoed by a refusal.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {
    "platform.outbox.enabled=true",
    "platform.workflow.enabled=false",
    "logging.file.name=" + ObjectReportsLogsAreCleanIT.LOG_FILE,
    "logging.level.app.platform=DEBUG",
    "logging.level.org.springframework.security=DEBUG",
    "logging.level.org.springframework.web=DEBUG"})
class ObjectReportsLogsAreCleanIT extends ReportsSupport {

    static final String LOG_FILE = "target/it-logs/object-reports-clean.log";
    private static final String DISTINCT_SCORE = "87.37";

    @BeforeAll
    static void startWithAnEmptyLogFile() throws IOException {
        Files.deleteIfExists(Path.of(LOG_FILE));
    }

    private static String typed(String what) {
        return what + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    @Test
    void noValueFieldFilterOrCursorIsLoggedAuditedPublishedOrEchoed() throws IOException {
        Plants plants = scored();
        var world = plants.world();
        TestBrowser approver = world.approver().browser();
        String[] month = month(plants, plants.head1(), "PLANT1", CURRENT, DISTINCT_SCORE, "100");
        assertThat(approve(plants.reviewerA().browser(), month[1]).status()).isEqualTo(200);
        assertThat(approve(approver, month[1]).status()).isEqualTo(200);
        String path = "/api/v1/reports/objects/InspectionFill/query?application=" + CORE;
        String junkField = typed("nofield");
        String junkValue = typed("novalue");
        String junkCursor = typed("cursor");
        String junkGrain = typed("grain");

        List<Response> answers = new ArrayList<>();
        answers.add(approver.postJson(path, "{\"keys\":[{\"field\":\"plant\"},{\"field\":\"period\"}],"
                + "\"totals\":[{\"aggregate\":\"COUNT\"},{\"field\":\"score\",\"aggregate\":\"SUM\"}],\"limit\":1}"));
        answers.add(approver.postJson(path, "{\"keys\":[{\"field\":\"createdAt\",\"grain\":\"MONTH\"}],"
                + "\"totals\":[{\"field\":\"score\",\"aggregate\":\"AVERAGE\"}]}"));
        answers.add(approver.postJson(path, "{\"filter\":{\"op\":\"EQ\",\"field\":\"plant\",\"values\":[\""
                + junkValue + "\"]},\"keys\":[{\"field\":\"status\"}],\"totals\":[{\"aggregate\":\"COUNT\"}]}"));
        answers.add(approver.get("/api/v1/reports/objects/InspectionFill/dataset?application=" + CORE));
        String approvals = "/api/v1/reports/approvals/InspectionFill/query?application=" + CORE;
        answers.add(approver.postJson(approvals, "{\"keys\":[\"STATUS\",\"STARTED_MONTH\"],\"totals\":[\"COUNT\","
                + "\"AVERAGE_DECISION_DAYS\"]}"));
        answers.add(approver.get("/api/v1/reports/datasets?application=" + CORE));
        List<Response> refusals = new ArrayList<>();
        refusals.add(approver.postJson(approvals, "{\"keys\":[\"" + junkField + "\"],\"totals\":[\"COUNT\"],"
                + "\"statuses\":[\"" + junkValue + "\"]}"));
        refusals.add(approver.postJson(path, "{\"keys\":[{\"field\":\"" + junkField
                + "\"}],\"totals\":[{\"aggregate\":\"COUNT\"}]}"));
        refusals.add(approver.postJson(path, "{\"keys\":[{\"field\":\"status\"}],\"totals\":[{\"aggregate\":\""
                + junkGrain + "\"}]}"));
        refusals.add(approver.postJson(path, "{\"keys\":[{\"field\":\"status\"}],\"totals\":[{\"aggregate\":"
                + "\"COUNT\"}],\"cursor\":\"" + junkCursor + "\"}"));
        refusals.add(approver.postJson(path, "{\"keys\":[{\"field\":\"score\"}],\"totals\":[{\"field\":\"" + junkField
                + "\",\"aggregate\":\"SUM\"}]}"));

        String log = Files.readString(Path.of(LOG_FILE));
        var organization = world.setting().organization().id().value();
        String trail = String.join(" ", owner("select string_agg(attributes::text, ' ') from audit_record where "
                + "context_tenant_id = ?", organization));
        String events = String.join(" ", owner("select payload::text from outbox_event where tenant_id = ?",
                organization));
        String notices = String.join(" ", owner("select facts::text from notification where tenant_id = ?",
                organization));

        answers.forEach(answer -> assertThat(answer.status()).as(answer.body()).isEqualTo(200));
        assertThat(answers.get(0).body()).as("the answer carries the number to the person who may see it")
                .contains(DISTINCT_SCORE);
        assertThat(log).as("the log has content to check").contains("platform.http");
        for (Response refused : refusals) {
            assertThat(refused.status()).as(refused.body()).isEqualTo(400);
            String withoutIds = refused.body().replaceAll("\"(requestId|traceId)\":\"[^\"]*\"", "");
            for (String text : List.of(junkField, junkValue, junkCursor, junkGrain)) {
                assertThat(withoutIds).as("a refusal does not echo: " + text).doesNotContain(text);
            }
        }
        for (String text : List.of(DISTINCT_SCORE, junkField, junkValue, junkCursor, junkGrain)) {
            assertThat(log).as("not logged: " + text).doesNotContain(text);
            assertThat(trail).as("not in the audit trail: " + text).doesNotContain(text);
            assertThat(events).as("not in an event: " + text).doesNotContain(text);
            assertThat(notices).as("not in a notice: " + text).doesNotContain(text);
        }
    }
}
