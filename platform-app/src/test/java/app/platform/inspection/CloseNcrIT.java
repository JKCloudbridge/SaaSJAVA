package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestHttp.Response;
import org.junit.jupiter.api.Test;

/** Verifying and closing an NCR (AP6, ADR-0338). */
@PlatformIntegrationTest
class CloseNcrIT extends ReportPhaseSupport {

    /** A second approval step, asked of one named person. */
    private static String secondStep(Person approver) {
        return "{\"name\":\"Head\",\"label\":\"Head\",\"completion\":\"ANY\",\"approvers\":[{\"kind\":\"USER\","
                + "\"value\":\"" + approver.userId() + "\"}]}";
    }

    private static Response submit(Person auditee, String ncr) {
        return auditee.browser().postJson(NCRS + "/" + ncr + "/buttons/submit", "{}");
    }

    @Test
    void anActionThatDidNotWorkIsNotClosedAndAClosedNcrIsFixed() {
        Scene scene = scene();
        String audit = audit(scene);
        String row = row(scene, audit);
        underWay(scene, audit);
        String ncr = sent(scene, audit, row);
        Person auditee = scene.auditee();
        Person auditor = scene.second();
        // An approval gives no access: the second approver is somebody who reads the NCR, the plan creator.
        Person head = scene.planner();
        licence(scene, auditor);
        licence(scene, head);
        reviewProcess(scene, "VerifyNcr", secondStep(head));

        ok(change(auditee, NCRS, ncr, ANSWER));
        ok(submit(auditee, ncr));
        // The first step closes nothing, so it keeps the ordinary word; the last one says what it does.
        assertThat(panel(auditor, NCRS, ncr)).contains("\"rejectLabel\":\"Send back\"")
                .doesNotContain("\"approveLabel\":\"Close NCR\"");
        Response refused = verify(auditor, ncr, "NotEffective");
        assertThat(refused.status()).as(refused.body()).isEqualTo(409);
        assertThat(refused.body()).contains("did not work cannot be closed");
        // The whole decision is undone, the open fields with it.
        assertThat(read(ok(auditee.browser().get(NCRS + "/" + ncr)), "$.data.fields.status")).isEqualTo("Answered");
        assertThat(ok(auditee.browser().get(NCRS + "/" + ncr)).body()).doesNotContain("\"verification\":\"seen\"");

        ok(verify(auditor, ncr, "Effective"));
        assertThat(status(auditee, NCRS, ncr)).isEqualTo("Answered");
        assertThat(panel(head, NCRS, ncr)).contains("\"approveLabel\":\"Close NCR\"");
        ok(decide(head, NCRS, ncr, "approve", ""));

        Response closed = ok(auditee.browser().get(NCRS + "/" + ncr));
        assertThat(read(closed, "$.data.fields.status")).isEqualTo("Closed");
        assertThat(read(closed, "$.data.fields.closedOn")).isEqualTo(today());
        assertThat(read(closed, "$.data.fields.sentOn")).isEqualTo(today());
        Number months = com.jayway.jsonpath.JsonPath.read(closed.body(), "$.data.fields.checkMonths");
        assertThat(months).hasToString("6");

        // Fixed for its people, its files too.
        assertThat(change(auditee, NCRS, ncr, "\"rootCause\":\"later\"").status()).isEqualTo(400);
        assertThat(change(auditor, NCRS, ncr, "\"statement\":\"later\"").status()).isEqualTo(400);
        assertThat(upload(auditee.browser(), NCRS, ncr, "late.zip").status()).isEqualTo(403);
        assertThat(submit(auditee, ncr).status()).isIn(404, 409);

        // Somebody who may override the lock corrects it.
        Response byAdmin = scene.world().setting().admin().get(NCRS + "/" + ncr);
        Number version = com.jayway.jsonpath.JsonPath.read(ok(byAdmin).body(), "$.data.version");
        ok(scene.world().setting().admin().request("PATCH", NCRS + "/" + ncr,
                "{\"version\":" + version + ",\"fields\":{\"statement\":\"corrected\"},\"clear\":[]}"));
    }
}
