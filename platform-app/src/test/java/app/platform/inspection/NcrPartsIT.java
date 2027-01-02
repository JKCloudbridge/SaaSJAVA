package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestHttp.Response;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The first part of an NCR (AP5, ADR-0337): who creates it, who writes which part, Send and what follows. */
@PlatformIntegrationTest
class NcrPartsIT extends ReportPhaseSupport {

    private static final String FINDING = "\"statement\":\"unlabelled shelf\",\"objectiveEvidence\":\"rack 4\","
            + "\"clause\":\"7.5\",\"targetDate\":\"";

    private static String in(int days) {
        return LocalDate.now(ZoneOffset.UTC).plusDays(days).toString();
    }

    private static Response press(Person person, String records, String id, String key, String body) {
        return person.browser().postJson(records + "/" + id + "/buttons/" + key, body);
    }

    private static List<String> buttons(Person person, String id) {
        return JsonPath.read(ok(person.browser().get("/api/v1/objects/NonConformity/record-page?recordId=" + id))
                .body(), "$.data.buttons[*].key");
    }

    private static boolean editable(Person person, String id, String field) {
        List<Boolean> found = JsonPath.read(ok(person.browser()
                .get("/api/v1/objects/NonConformity/form?recordId=" + id)).body(),
                "$.data.fields[?(@.apiName == '" + field + "')].editable");
        return found.get(0);
    }

    private static String fromRow(Scene scene, String audit, String row) {
        return made(scene.second().browser().postJson(NCRS,
                "{\"fields\":{\"auditId\":\"" + audit + "\",\"auditProcessId\":\"" + row + "\"}}"));
    }

    @Test
    void theFindingIsTheAuditorsTheAnswerTheAuditeesAndASentNcrStays() {
        Scene scene = scene();
        // The auditee holds both policies, so only the parts of the record can refuse them the finding.
        give(scene.world().setting().admin(), scene.auditee().member(),
                policyId(scene.world().setting().admin(), "Auditor"));
        String audit = audit(scene);
        String row = row(scene, audit);
        Response early = scene.second().browser().postJson(NCRS, "{\"fields\":{\"auditId\":\"" + audit + "\"}}");
        assertThat(early.status()).as(early.body()).isEqualTo(409);
        underWay(scene, audit);

        // Offered to an auditor on the NCRs tab of the audit and beside the process, and to nobody else.
        String page = ok(scene.second().browser().get("/api/v1/objects/Audit/record-page?recordId=" + audit)).body();
        assertThat(page).contains("New NCR");
        assertThat(ok(scene.observer().browser().get("/api/v1/objects/Audit/record-page?recordId=" + audit)).body())
                .doesNotContain("New NCR");
        assertThat(ok(scene.second().browser().get(AUDITS + "/" + audit + "/fill-tabs/check?row=" + row)).body())
                .contains("New NCR").contains(row);

        String ncr = fromRow(scene, audit, row);
        Response made = ok(scene.second().browser().get(NCRS + "/" + ncr));
        assertThat(read(made, "$.data.fields.auditeeId")).isEqualTo(scene.auditee().userId());
        assertThat(read(made, "$.data.fields.auditorId")).isEqualTo(scene.second().userId());
        assertThat(read(made, "$.data.fields.department")).isEqualTo("PRD");

        // A draft is its auditor's alone.
        for (Person other : List.of(scene.auditee(), scene.lead(), scene.planner())) {
            assertThat(other.browser().get(NCRS + "/" + ncr).status()).isEqualTo(404);
        }
        Response answerByAuditor = change(scene.second(), NCRS, ncr, "\"rootCause\":\"x\"");
        assertThat(answerByAuditor.status()).as(answerByAuditor.body()).isEqualTo(400);
        assertThat(answerByAuditor.body()).contains("rootCause");
        assertThat(editable(scene.second(), ncr, "statement")).isTrue();
        assertThat(editable(scene.second(), ncr, "rootCause")).isFalse();

        Response missing = press(scene.second(), NCRS, ncr, "send", "{}");
        assertThat(missing.status()).as(missing.body()).isEqualTo(409);
        assertThat(missing.body()).contains("statement", "clause", "target date");
        ok(change(scene.second(), NCRS, ncr, FINDING + in(-1) + "\""));
        assertThat(press(scene.second(), NCRS, ncr, "send", "{}").body()).contains("cannot be in the past");
        ok(change(scene.second(), NCRS, ncr, "\"targetDate\":\"" + in(10) + "\""));
        ok(press(scene.second(), NCRS, ncr, "send", "{}"));
        assertThat(status(scene.second(), NCRS, ncr)).isEqualTo("Sent");
        assertThat(notices(scene.auditee())).contains("You were given a record to answer")
                .doesNotContain("unlabelled shelf");
        // One mail goes with the notice, to the auditee alone.
        assertThat(owner("select user_id::text from mail_queue where template = 'RECORD_GIVEN' and "
                + "variables->>'record_id' = ?", ncr)).containsExactly(scene.auditee().userId());

        // The auditee answers and cannot touch the finding; the auditor cannot touch the answer.
        ok(change(scene.auditee(), NCRS, ncr, "\"rootCause\":\"no label printer\""));
        Response finding = change(scene.auditee(), NCRS, ncr,
                "\"statement\":\"nothing wrong\",\"disposition\":\"label it\"");
        assertThat(finding.status()).as(finding.body()).isEqualTo(400);
        assertThat(finding.body()).contains("written only by the Auditor").contains("statement");
        assertThat(ok(scene.auditee().browser().get(NCRS + "/" + ncr)).body()).doesNotContain("label it");
        for (String field : List.of("\"targetDate\":\"" + in(30) + "\"", "\"verification\":\"fine\"",
                "\"auditorId\":\"" + scene.auditee().userId() + "\"", "\"clause\":\"1\"")) {
            assertThat(change(scene.auditee(), NCRS, ncr, field).status()).as(field).isEqualTo(400);
        }
        assertThat(change(scene.second(), NCRS, ncr, "\"rootCause\":\"y\"").status()).isEqualTo(400);
        assertThat(change(scene.second(), NCRS, ncr, "\"statement\":\"changed\"").status()).isEqualTo(400);
        assertThat(editable(scene.auditee(), ncr, "statement")).isFalse();
        assertThat(editable(scene.auditee(), ncr, "correctiveAction")).isTrue();

        // A bulk change goes the same way.
        Number version = JsonPath.read(ok(scene.auditee().browser().get(NCRS + "/" + ncr)).body(), "$.data.version");
        Response bulk = ok(scene.auditee().browser().postJson(NCRS + "/bulk",
                "{\"operation\":\"UPDATE\",\"allOrNone\":false,\"records\":[{\"id\":\"" + ncr + "\",\"version\":"
                        + version + ",\"fields\":{\"statement\":\"by bulk\"}}]}"));
        assertThat(read(bulk, "$.data.results[0].status")).isEqualTo("FAILED");

        // An administrator who may override corrects the finding.
        var admin = scene.world().setting().admin();
        Number now = JsonPath.read(ok(admin.get(NCRS + "/" + ncr)).body(), "$.data.version");
        ok(admin.request("PATCH", NCRS + "/" + ncr,
                "{\"version\":" + now + ",\"fields\":{\"clause\":\"7.6\"},\"clear\":[]}"));

        // A sent NCR is never deleted; a draft is, by its auditor.
        assertThat(scene.second().browser().request("DELETE", NCRS + "/" + ncr, null).status()).isEqualTo(409);
        String draft = fromRow(scene, audit, row);
        assertThat(scene.second().browser().request("DELETE", NCRS + "/" + draft, null).status()).isEqualTo(204);
    }

    @Test
    void theSamePersonIsAuditorOfOneNcrAndAuditeeOfAnotherWithTheRightFieldsInEach() {
        Scene scene = scene();
        Person both = scene.second();
        give(scene.world().setting().admin(), both.member(),
                policyId(scene.world().setting().admin(), "Auditee"));
        String audit = audit(scene);
        ok(change(scene.planner(), AUDITS, audit, "\"auditee2Id\":\"" + both.userId() + "\""));
        row(scene, audit);
        underWay(scene, audit);
        String theirs = made(both.browser().postJson(NCRS, "{\"fields\":{\"auditId\":\"" + audit
                + "\",\"auditeeId\":\"" + scene.auditee().userId() + "\"," + FINDING + in(3) + "\"}}"));
        String onThem = made(scene.lead().browser().postJson(NCRS, "{\"fields\":{\"auditId\":\"" + audit
                + "\",\"auditeeId\":\"" + both.userId() + "\"," + FINDING + in(3) + "\"}}"));

        // Auditor of the first while it is a draft: the finding, never the answer.
        assertThat(editable(both, theirs, "statement")).isTrue();
        assertThat(editable(both, theirs, "rootCause")).isFalse();
        ok(press(both, NCRS, theirs, "send", "{}"));
        ok(press(scene.lead(), NCRS, onThem, "send", "{}"));

        // Auditee of the second: the answer, never the finding.
        assertThat(editable(both, onThem, "rootCause")).isTrue();
        assertThat(editable(both, onThem, "statement")).isFalse();
        ok(change(both, NCRS, onThem, "\"rootCause\":\"mine to answer\""));
        assertThat(change(both, NCRS, onThem, "\"statement\":\"x\"").status()).isEqualTo(400);
        assertThat(change(both, NCRS, theirs, "\"rootCause\":\"x\"").status()).isEqualTo(400);
    }

    @Test
    void theDateAndThePeopleChangeWithAReasonAndTheAuditMovesToFollowUp() {
        Scene scene = scene();
        Person extra = holding(scene.world().setting(), "Auditee");
        String audit = audit(scene);
        ok(change(scene.planner(), AUDITS, audit, "\"auditee2Id\":\"" + extra.userId() + "\""));
        String row = row(scene, audit);
        underWay(scene, audit);
        ok(scene.lead().browser().postJson(AUDITS + "/" + audit + "/fill-tabs/summary/start", "{}"));
        ok(scene.lead().browser().postJson(AUDITS + "/" + audit + "/buttons/report", "{}"));
        assertThat(status(scene.planner(), AUDITS, audit)).isEqualTo("Reported");

        String ncr = fromRow(scene, audit, row);
        ok(change(scene.second(), NCRS, ncr, FINDING + in(5) + "\""));
        ok(press(scene.second(), NCRS, ncr, "send", "{}"));
        assertThat(status(scene.planner(), AUDITS, audit)).isEqualTo("FollowUp");

        assertThat(buttons(scene.second(), ncr)).containsExactly("move-date");
        assertThat(buttons(scene.planner(), ncr)).containsExactly("name-auditee", "name-auditor");
        assertThat(buttons(scene.auditee(), ncr)).doesNotContain("move-date", "name-auditee");

        assertThat(press(scene.second(), NCRS, ncr, "move-date", "{\"value\":\"" + in(9) + "\"}").status())
                .isEqualTo(400);
        ok(press(scene.second(), NCRS, ncr, "move-date",
                "{\"value\":\"" + in(9) + "\",\"reason\":\"supplier late\"}"));
        assertThat(read(scene.second().browser().get(NCRS + "/" + ncr), "$.data.fields.targetDate")).isEqualTo(in(9));
        assertThat(notices(scene.auditee())).contains("A schedule of yours changed");

        Response outside = press(scene.planner(), NCRS, ncr, "name-auditee",
                "{\"value\":\"" + scene.stranger().userId() + "\",\"reason\":\"left\"}");
        assertThat(outside.status()).as(outside.body()).isEqualTo(400);
        ok(press(scene.planner(), NCRS, ncr, "name-auditee",
                "{\"value\":\"" + extra.userId() + "\",\"reason\":\"left\"}"));
        assertThat(notices(extra)).contains("You were given a record to answer");
        assertThat(change(scene.auditee(), NCRS, ncr, "\"rootCause\":\"mine\"").status()).isIn(403, 404);
        ok(change(extra, NCRS, ncr, "\"rootCause\":\"mine now\""));
        assertThat(read(scene.planner().browser().get(NCRS + "/" + ncr), "$.data.fields.changes"))
                .contains("Target date moved", "supplier late", "Auditee changed");

        ok(press(scene.lead(), NCRS, ncr, "name-auditor",
                "{\"value\":\"" + scene.lead().userId() + "\",\"reason\":\"on leave\"}"));
        assertThat(change(scene.second(), NCRS, ncr, "\"clause\":\"1\"").status()).isIn(400, 403);
        assertThat(buttons(scene.lead(), ncr)).contains("move-date");
    }
}
