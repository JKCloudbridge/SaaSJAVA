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
 * The leak test of the saved report definitions (R1C, ADR-0012, ADR-0309): definitions are made, changed, run and
 * removed, and refused, while the application and the security framework log at debug level. A definition's name, the
 * title of a measure, a plant or month of its conditions, a label identifier that was typed, a cursor and a number of
 * the answer are never logged, never written to the audit trail, never put in an event or a notice and never echoed by
 * a refusal. The score used here is one no other number of the run can look like.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {
    "platform.outbox.enabled=true",
    "platform.workflow.enabled=false",
    "logging.file.name=" + ReportDefinitionLogsAreCleanIT.LOG_FILE,
    "logging.level.app.platform=DEBUG",
    "logging.level.org.springframework.security=DEBUG",
    "logging.level.org.springframework.web=DEBUG"})
class ReportDefinitionLogsAreCleanIT extends ReportDefinitionsSupport {

    static final String LOG_FILE = "target/it-logs/report-definitions-clean.log";
    private static final String DISTINCT_SCORE = "87.37";

    @BeforeAll
    static void startWithAnEmptyLogFile() throws IOException {
        Files.deleteIfExists(Path.of(LOG_FILE));
    }

    private static String typed(String what) {
        return what + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    @Test
    void noNameTitleConditionLabelCursorOrNumberIsLoggedAuditedPublishedOrEchoed() throws IOException {
        Plants plants = scored();
        var world = plants.world();
        NextRevision.inUse(world.setting(), plants.creator(), world.approver(), plants.template(), LABELLED);
        TestBrowser approver = world.approver().browser();
        String[] month = month(plants, plants.head1(), "PLANT1", CURRENT, DISTINCT_SCORE, "100");
        assertThat(approve(plants.reviewerA().browser(), month[1]).status()).isEqualTo(200);
        assertThat(approve(approver, month[1]).status()).isEqualTo(200);
        Person sharer = maker(world.setting(), "reports.build", "reports.share");
        String template = plants.template();
        String name = typed("name");
        String renamed = typed("renamed");
        String title = typed("title");
        String junkPlant = typed("nowhere");
        String junkLabel = typed("nolabel");
        String junkCursor = typed("cursor");
        String junkName = typed("badscope");

        String choices = "{\"formatVersion\":1,\"dimensions\":[\"PLANT\"],\"measures\":[{\"label\":\"" + SCORE_LABEL
                + "\",\"aggregate\":\"AVERAGE\",\"scale\":100,\"title\":\"" + title + "\"}],\"conditions\":{"
                + "\"plants\":[\"" + junkPlant + "\"],\"fromMonth\":\"" + CURRENT + "\"}}";
        Response made = sharer.browser().postJson(definitionsOf(template), request(name, "SHARED", choices, null));
        assertThat(made.status()).as(made.body()).isEqualTo(201);
        String id = save(sharer.browser(), template, typed("second"), "PERSONAL", choices("AVERAGE", 100, null));
        long version = versionOf(sharer.browser(), id);

        List<Response> answers = new ArrayList<>();
        answers.add(sharer.browser().request("PUT", definition(id), request(renamed, "PERSONAL",
                choices("AVERAGE", 100, null), version)));
        answers.add(sharer.browser().get(definitionsOf(template)));
        answers.add(sharer.browser().get(definition(id)));
        answers.add(approver.postJson(running(JsonPathId.of(made)), inMonth(CURRENT)));
        answers.add(sharer.browser().postJson(running(id), inMonth(CURRENT)));
        answers.add(plants.head1().browser().postJson(running(JsonPathId.of(made)), "{\"conditions\":{\"plants\":[\""
                + "PLANT1\"]}}"));
        answers.add(sharer.browser().request("DELETE", definition(id) + "&version=" + (version + 1), null));
        List<Response> refusals = new ArrayList<>();
        refusals.add(sharer.browser().postJson(definitionsOf(template), request(junkName, "EVERYONE", choices, null)));
        refusals.add(sharer.browser().postJson(definitionsOf(template), request(typed("other"), "PERSONAL",
                choices("SUM", null, null).replace(SCORE_LABEL, junkLabel), null)));
        refusals.add(approver.postJson(running(JsonPathId.of(made)), "{\"cursor\":\"" + junkCursor + "\"}"));

        String log = Files.readString(Path.of(LOG_FILE));
        var organization = world.setting().organization().id().value();
        String trail = String.join(" ", owner("select string_agg(attributes::text, ' ') from audit_record where "
                + "context_tenant_id = ?", organization));
        String actions = String.join(" ", owner("select string_agg(event_type, ' ') from audit_record where "
                + "context_tenant_id = ?", organization));
        String events = String.join(" ", owner("select payload::text from outbox_event where tenant_id = ?",
                organization));
        String notices = String.join(" ", owner("select facts::text from notification where tenant_id = ?",
                organization));

        answers.forEach(answer -> assertThat(answer.status()).as(answer.body()).isIn(200, 204));
        assertThat(answers.get(4).body()).as("the scaled number goes to the person who may see it")
                .contains("8737");
        assertThat(log).as("the log has content to check").contains("platform.http");
        assertThat(actions).as("the acts are audited").contains("inspection.report.definition.created")
                .contains("inspection.report.definition.changed").contains("inspection.report.definition.deleted");
        for (Response refused : refusals) {
            assertThat(refused.status()).as(refused.body()).isEqualTo(400);
            String withoutIds = refused.body().replaceAll("\"(requestId|traceId)\":\"[^\"]*\"", "");
            for (String text : List.of(junkName, junkLabel, junkCursor)) {
                assertThat(withoutIds).as("a refusal does not echo: " + text).doesNotContain(text);
            }
        }
        // The scaled number, 8737, is four digits that an identifier in a log can hold by chance: only the score as
        // the label keeps it is looked for.
        for (String text : List.of(DISTINCT_SCORE, name, renamed, title, junkPlant, junkLabel, junkCursor,
                junkName)) {
            assertThat(log).as("not logged: " + text).doesNotContain(text);
            assertThat(trail).as("not in the audit trail: " + text).doesNotContain(text);
            assertThat(events).as("not in an event: " + text).doesNotContain(text);
            assertThat(notices).as("not in a notice: " + text).doesNotContain(text);
        }
    }

    @Test
    void noTitleNameFilterOrTextOfAReportOnAnObjectOrOnApprovalsIsLoggedAuditedPublishedOrEchoed()
            throws IOException {
        Labelled world = labelled();
        var setting = world.plants().world().setting();
        Person sharer = maker(setting, "reports.build", "reports.share");
        TestBrowser reader = holding(setting, "Observer").browser();
        String name = typed("objname");
        String title = typed("charttitle");
        String subtitle = typed("subtitle");
        String xTitle = typed("xtitle");
        String yTitle = typed("ytitle");
        String filterWord = typed("filterword");
        String junkTitle = typed("badtitle");
        String junkField = typed("nofield");
        String chart = "\"chart\":{\"kind\":\"STACKED_BAR\",\"title\":\"" + title + "\",\"subtitle\":\"" + subtitle
                + "\",\"xTitle\":\"" + xTitle + "\",\"yTitle\":\"" + yTitle + "\",\"axis\":\"k0\",\"split\":\"k1\","
                + "\"bars\":[\"t0\"],\"colours\":{\"t0\":2}}";
        String choices = "{\"formatVersion\":1,\"dataset\":{\"kind\":\"OBJECT\",\"object\":\"InspectionFill\"},"
                + "\"objectQuestion\":{\"filter\":{\"op\":\"EQ\",\"field\":\"period\",\"values\":[\"" + filterWord
                + "\"]},\"keys\":[{\"field\":\"period\"},{\"field\":\"status\"}],\"totals\":[{\"aggregate\":"
                + "\"COUNT\"}]}," + chart + "}";
        String approvals = "{\"formatVersion\":1,\"dataset\":{\"kind\":\"APPROVAL\",\"object\":\"InspectionFill\"},"
                + "\"approvalQuestion\":{\"keys\":[\"STATUS\"],\"totals\":[\"COUNT\"]},\"chart\":{\"kind\":"
                + "\"BAR\",\"title\":\"" + title + "\",\"axis\":\"STATUS\",\"bars\":[\"COUNT\"]}}";
        String list = "/api/v1/reports/definitions?application=" + CORE;

        Response made = sharer.browser().postJson(list, request(name, "SHARED", choices, null));
        assertThat(made.status()).as(made.body()).isEqualTo(201);
        String id = JsonPathId.of(made);
        Response madeApprovals = sharer.browser().postJson(list, request(typed("apprname"), "PERSONAL", approvals,
                null));
        assertThat(madeApprovals.status()).as(madeApprovals.body()).isEqualTo(201);
        List<Response> answers = new ArrayList<>();
        answers.add(sharer.browser().get(list));
        answers.add(sharer.browser().get(definition(id)));
        answers.add(reader.postJson(running(id), "{}"));
        answers.add(reader.postJson(list.replace("definitions?", "definitions/preview?"), "{\"definition\":" + choices
                + "}"));
        answers.add(reader.postJson(running(JsonPathId.of(madeApprovals)), "{}")); // not theirs: a personal one
        List<Response> refusals = new ArrayList<>();
        refusals.add(sharer.browser().postJson(list, request(typed("other"), "PERSONAL", choices.replace("\"split\":"
                + "\"k1\"", "\"split\":\"k0\"").replace(title, junkTitle), null)));
        refusals.add(reader.postJson(list.replace("definitions?", "definitions/preview?"), "{\"definition\":"
                + choices.replace("\"field\":\"status\"", "\"field\":\"" + junkField + "\"").replace(title, junkTitle)
                + "}"));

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

        assertThat(answers.get(0).status()).isEqualTo(200);
        assertThat(answers.get(2).status()).isEqualTo(200);
        assertThat(answers.get(3).status()).isEqualTo(200);
        assertThat(answers.get(4).status()).as("someone else's personal report does not exist for them")
                .isEqualTo(404);
        assertThat(actions).as("the acts are audited").contains("inspection.report.definition.created");
        for (Response refused : refusals) {
            assertThat(refused.status()).as(refused.body()).isEqualTo(400);
            String withoutIds = refused.body().replaceAll("\"(requestId|traceId)\":\"[^\"]*\"", "");
            for (String text : List.of(junkTitle, junkField, filterWord)) {
                assertThat(withoutIds).as("a refusal does not echo: " + text).doesNotContain(text);
            }
        }
        for (String text : List.of(name, title, subtitle, xTitle, yTitle, filterWord, junkTitle, junkField)) {
            assertThat(log).as("not logged: " + text).doesNotContain(text);
            assertThat(trail).as("not in the audit trail: " + text).doesNotContain(text);
            assertThat(events).as("not in an event: " + text).doesNotContain(text);
            assertThat(notices).as("not in a notice: " + text).doesNotContain(text);
        }
    }

    /** The identifier of a definition just made. */
    private static final class JsonPathId {

        private JsonPathId() {
        }

        static String of(Response made) {
            return com.jayway.jsonpath.JsonPath.read(made.body(), "$.data.id");
        }
    }
}
