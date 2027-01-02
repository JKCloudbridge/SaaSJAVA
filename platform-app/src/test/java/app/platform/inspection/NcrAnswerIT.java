package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestHttp.BytesResponse;
import app.platform.testsupport.TestHttp.Response;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

/** The auditee's answer to an NCR and its review by the auditor (AP5, ADR-0337). */
@PlatformIntegrationTest
class NcrAnswerIT extends ReportPhaseSupport {

    private static final String ANSWER = "\"rootCause\":\"no printer\",\"disposition\":\"label by hand\","
            + "\"correctiveAction\":\"order one\"";

    private static Response submit(Person person, String ncr) {
        return person.browser().postJson(NCRS + "/" + ncr + "/buttons/submit", "{}");
    }

    private static Response byEndpoint(Person person, String ncr) {
        return person.browser().postJson(NCRS + "/" + ncr + "/approval", "{}");
    }

    @Test
    void onlyTheAuditeeSubmitsTheAuditorSendsBackAndThenVerifies() {
        Scene scene = scene();
        String audit = audit(scene);
        String row = row(scene, audit);
        underWay(scene, audit);
        String ncr = sent(scene, audit, row);
        Person auditee = scene.auditee();
        Person auditor = scene.second();
        // Somebody an approval asks needs a licence.
        licence(scene, auditor);

        ok(change(auditee, NCRS, ncr, ANSWER));
        // Without a process the submit is refused in words, and nothing moves.
        Response none = submit(auditee, ncr);
        assertThat(none.status()).as(none.body()).isEqualTo(409);
        assertThat(none.body()).contains("Ask your administrator");
        assertThat(status(auditee, NCRS, ncr)).isEqualTo("Sent");

        reviewProcess(scene, "VerifyNcr");
        assertThat(panel(auditee, NCRS, ncr)).contains("\"canSubmit\":false").doesNotContain("\"processes\":[{");
        // The approval endpoint holds to the same: the auditor, and anybody else who may change the record, is refused.
        assertThat(byEndpoint(auditor, ncr).status()).isEqualTo(409);
        Response byAdmin = scene.world().setting().admin().postJson(NCRS + "/" + ncr + "/approval", "{}");
        assertThat(byAdmin.status()).as(byAdmin.body()).isEqualTo(409);
        assertThat(byAdmin.body()).contains("Only the auditee");
        assertThat(submit(auditor, ncr).status()).isEqualTo(404);
        ok(change(auditee, NCRS, ncr, "\"disposition\":null"));
        Response unwritten = submit(auditee, ncr);
        assertThat(unwritten.status()).as(unwritten.body()).isEqualTo(409);
        assertThat(unwritten.body()).contains("Write the root cause");
        ok(change(auditee, NCRS, ncr, ANSWER));

        BytesResponse file = upload(auditee.browser(), NCRS, ncr, "plan.zip");
        assertThat(file.status()).as(file.text()).isEqualTo(201);
        assertThat(upload(auditor.browser(), NCRS, ncr, "other.zip").status()).isEqualTo(403);

        ok(submit(auditee, ncr));
        assertThat(status(auditee, NCRS, ncr)).isEqualTo("Answered");
        assertThat(change(auditee, NCRS, ncr, "\"rootCause\":\"later\"").status()).isEqualTo(409);
        assertThat(upload(auditee.browser(), NCRS, ncr, "late.zip").status()).isIn(403, 409);

        ok(decide(auditor, NCRS, ncr, "reject", ",\"comment\":\"Say who orders it\""));
        assertThat(status(auditee, NCRS, ncr)).isEqualTo("SentBack");
        assertThat(panel(auditee, NCRS, ncr)).contains("\"returnedReason\":\"Say who orders it\"");
        assertThat(notices(auditee)).contains("An approval has ended");
        ok(change(auditee, NCRS, ncr, "\"correctiveAction\":\"stores orders one\""));
        assertThat(upload(auditee.browser(), NCRS, ncr, "order.zip").status()).isEqualTo(201);
        ok(submit(auditee, ncr));

        // The auditor verifies in the step, and approving closes the NCR.
        Number version = JsonPath.read(ok(auditor.browser().get(NCRS + "/" + ncr)).body(), "$.data.version");
        ok(decide(auditor, NCRS, ncr, "approve", ",\"changes\":{\"version\":" + version
                + ",\"fields\":{\"verification\":\"seen\",\"effective\":\"Effective\"}}"));
        Response after = ok(auditee.browser().get(NCRS + "/" + ncr));
        assertThat(read(after, "$.data.fields.status")).isEqualTo("Closed");
        assertThat(read(after, "$.data.fields.verification")).isEqualTo("seen");
        assertThat(change(auditee, NCRS, ncr, "\"rootCause\":\"after\"").status()).isEqualTo(400);
        assertThat(change(auditor, NCRS, ncr, "\"verification\":\"again\"").status()).isEqualTo(400);

        // With two processes that fit, the submit is refused too.
        String other = sent(scene, audit, row);
        ok(change(auditee, NCRS, other, ANSWER));
        reviewProcess(scene, "VerifyNcrAgain");
        Response two = submit(auditee, other);
        assertThat(two.status()).as(two.body()).isEqualTo(409);
        assertThat(two.body()).contains("More than one approval process");
        assertThat(status(auditee, NCRS, other)).isEqualTo("Sent");
    }
}
