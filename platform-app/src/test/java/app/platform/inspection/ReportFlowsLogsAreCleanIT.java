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
 * The leak test of the report engine (R1, ADR-0012, ADR-0308): questions of every kind, questions that are refused and
 * pages that follow a cursor are asked while the application and the security framework log at debug level. A value
 * of a label, a plant, a month, a point, a filter value, a label identifier that was typed or a cursor is never
 * logged, never written to the audit trail, never put in an event or a notice and never echoed by a refusal. The score
 * used here is one no other number of the run can look like.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {
    "platform.outbox.enabled=true",
    "platform.workflow.enabled=false",
    "logging.file.name=" + ReportFlowsLogsAreCleanIT.LOG_FILE,
    "logging.level.app.platform=DEBUG",
    "logging.level.org.springframework.security=DEBUG",
    "logging.level.org.springframework.web=DEBUG"})
class ReportFlowsLogsAreCleanIT extends ReportsSupport {

    static final String LOG_FILE = "target/it-logs/reports-clean.log";
    private static final String DISTINCT_SCORE = "87.37";

    @BeforeAll
    static void startWithAnEmptyLogFile() throws IOException {
        Files.deleteIfExists(Path.of(LOG_FILE));
    }

    private static String typed(String what) {
        return what + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    @Test
    void noValueLabelPlantMonthPointFilterOrCursorIsLoggedAuditedPublishedOrEchoed() throws IOException {
        Plants plants = scored();
        var world = plants.world();
        NextRevision.inUse(world.setting(), plants.creator(), world.approver(), plants.template(), LABELLED);
        TestBrowser approver = world.approver().browser();
        String[] month = month(plants, plants.head1(), "PLANT1", CURRENT, DISTINCT_SCORE, "100");
        assertThat(approve(plants.reviewerA().browser(), month[1]).status()).isEqualTo(200);
        assertThat(approve(approver, month[1]).status()).isEqualTo(200);
        String path = reportPath(plants.template(), "query");
        String junkPlant = typed("nowhere");
        String junkMonth = typed("not-a-month");
        String junkPoint = typed("point");
        String junkLabel = typed("nolabel");
        String junkCursor = typed("cursor");
        String measure = "{\"label\":\"" + SCORE_LABEL + "\",\"aggregate\":\"SUM\"}";

        List<Response> answers = new ArrayList<>();
        answers.add(approver.postJson(path, scoreByPlant(CURRENT)));
        answers.add(approver.postJson(path, "{\"dimensions\":[\"PLANT\",\"MONTH\",\"LABEL\"],\"measures\":[" + measure
                + "],\"pageSize\":1}"));
        answers.add(approver.postJson(path, "{\"kind\":\"ROWS\",\"pageSize\":1}"));
        answers.add(approver.postJson(path, "{\"dimensions\":[\"FINANCIAL_YEAR\"],\"measures\":[" + measure
                + "],\"filters\":{\"plants\":[\"PLANT1\"],\"statuses\":[\"APPROVED\",\"SUBMITTED\"]}}"));
        answers.add(plants.head1().browser().postJson(path, scoreByPlant(CURRENT)));
        answers.add(approver.get(reportPath(plants.template(), "dataset")));
        // A plant nobody has is a question with no data, not a refusal; it must be as quiet as any other.
        answers.add(approver.postJson(path, "{\"measures\":[" + measure + "],\"filters\":{\"plants\":[\""
                + junkPlant + "\"]}}"));
        List<Response> refusals = new ArrayList<>();
        refusals.add(approver.postJson(path, "{\"measures\":[" + measure + "],\"filters\":{\"fromMonth\":\""
                + junkMonth + "\"}}"));
        refusals.add(approver.postJson(path, "{\"measures\":[" + measure + "],\"filters\":{\"points\":[\""
                + junkPoint + "\"],\"labels\":[\"" + junkLabel + "\"]}}"));
        refusals.add(approver.postJson(path, "{\"measures\":[{\"label\":\"" + junkLabel
                + "\",\"aggregate\":\"SUM\"}]}"));
        refusals.add(approver.postJson(path, "{\"measures\":[" + measure + "],\"cursor\":\"" + junkCursor + "\"}"));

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
            for (String text : List.of(junkPlant, junkMonth, junkPoint, junkLabel, junkCursor)) {
                assertThat(withoutIds).as("a refusal does not echo: " + text).doesNotContain(text);
            }
        }
        for (String text : List.of(DISTINCT_SCORE, junkPlant, junkMonth, junkPoint, junkLabel, junkCursor)) {
            assertThat(log).as("not logged: " + text).doesNotContain(text);
            assertThat(trail).as("not in the audit trail: " + text).doesNotContain(text);
            assertThat(events).as("not in an event: " + text).doesNotContain(text);
            assertThat(notices).as("not in a notice: " + text).doesNotContain(text);
        }
    }
}
