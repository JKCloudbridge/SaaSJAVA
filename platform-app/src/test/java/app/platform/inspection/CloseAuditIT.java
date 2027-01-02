package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestHttp.Response;
import org.junit.jupiter.api.Test;

/** Closing an audit: the refusals, the forms sent with it, what is fixed afterwards, and reopening (AP6, ADR-0338). */
@PlatformIntegrationTest
class CloseAuditIT extends ReportPhaseSupport {

    private static String tab(String audit, String key) {
        return AUDITS + "/" + audit + "/fill-tabs/" + key;
    }

    private static Response press(Person person, String audit, String button, String body) {
        return person.browser().postJson(AUDITS + "/" + audit + "/buttons/" + button, body);
    }

    @Test
    void closingSaysEverythingInTheWayThenSendsTheFormsAndFixesTheAudit() {
        Scene scene = scene();
        String audit = audit(scene);
        String row = row(scene, audit);
        underWay(scene, audit);
        String plan = read(scene.planner().browser().get(tab(audit, "plan")), "$.data.fillId");
        String summary = read(scene.lead().browser().postJson(tab(audit, "summary") + "/start", "{}"),
                "$.data.fillId");
        ok(press(scene.lead(), audit, "report", "{}"));
        Person auditor = scene.second();
        String draft = made(auditor.browser().postJson(NCRS, "{\"fields\":{\"auditId\":\"" + audit
                + "\",\"auditProcessId\":\"" + row + "\",\"statement\":\"shelf\",\"objectiveEvidence\":\"rack\","
                + "\"clause\":\"7\",\"targetDate\":\"" + today() + "\"}}"));

        // A draft that the lead auditor cannot even open is counted and named, and both empty forms are said.
        Response first = press(scene.lead(), audit, "close", "{}");
        assertThat(first.status()).as(first.body()).isEqualTo(409);
        assertThat(first.body()).contains("1 of ").contains("Audit plan: ").contains("Summary report: ")
                .contains("form.plan.cells").contains("form.summary.cells");
        assertThat(status(scene.planner(), AUDITS, audit)).isEqualTo("Reported");
        // Nothing of the refused press stays: the forms are still being filled in.
        saved(scene.planner().browser(), plan, complete());
        saved(scene.lead().browser(), summary, complete());

        ok(auditor.browser().postJson(NCRS + "/" + draft + "/buttons/send", "{}"));
        Response open = press(scene.planner(), audit, "close", "{}");
        assertThat(open.status()).as(open.body()).isEqualTo(409);
        assertThat(open.body()).contains("These NCRs are not closed: NCR-");
        assertThat(fillStatus(scene.planner().browser(), plan)).isEqualTo("DRAFT");

        licence(scene, auditor);
        reviewProcess(scene, "VerifyNcr");
        ok(change(scene.auditee(), NCRS, draft, ANSWER));
        ok(scene.auditee().browser().postJson(NCRS + "/" + draft + "/buttons/submit", "{}"));
        ok(verify(auditor, draft, "Effective"));

        assertThat(press(scene.observer(), audit, "close", "{}").status()).isIn(404, 409);
        ok(press(scene.planner(), audit, "close", "{}"));
        assertThat(status(scene.auditee(), AUDITS, audit)).isEqualTo("Closed");
        assertThat(fillStatus(scene.planner().browser(), plan)).isEqualTo("SUBMITTED");
        assertThat(fillStatus(scene.lead().browser(), summary)).isEqualTo("SUBMITTED");
        assertThat(notices(scene.auditee())).contains("A record was closed");
        assertThat(notices(scene.planner())).doesNotContain("A record was closed");

        // Every way to write is refused.
        assertThat(change(scene.planner(), AUDITS, audit, "\"title\":\"later\"").status()).isEqualTo(400);
        assertThat(scene.world().setting().admin().get(AUDITS + "/" + audit).status()).isEqualTo(200);
        assertThat(change(scene.planner(), ROWS, row, "\"process\":\"later\"").status()).isEqualTo(409);
        assertThat(scene.planner().browser().postJson(ROWS, "{\"fields\":{\"auditId\":\"" + audit
                + "\",\"process\":\"late\"}}").status()).isEqualTo(409);
        assertThat(scene.planner().browser().request("DELETE", ROWS + "/" + row, null).status()).isIn(403, 409);
        assertThat(auditor.browser().postJson(NCRS, "{\"fields\":{\"auditId\":\"" + audit + "\"}}").status())
                .isEqualTo(409);
        assertThat(upload(scene.planner().browser(), AUDITS, audit, "late.zip").status()).isEqualTo(409);
        assertThat(upload(scene.planner().browser(), ROWS, row, "late.zip").status()).isEqualTo(409);
        Response view = ok(fillView(scene.lead().browser(), summary));
        assertThat(saveCells(scene.lead().browser(), summary, fillVersion(view), complete()).status())
                .isIn(403, 409);

        // Reopening is for somebody who may override the lock, with a reason.
        assertThat(press(scene.planner(), audit, "reopen", "{\"reason\":\"x\"}").status()).isIn(404, 409);
        Person admin = new Person(null, scene.world().setting().admin());
        assertThat(press(admin, audit, "reopen", "{}").status()).isEqualTo(400);
        ok(press(admin, audit, "reopen", "{\"reason\":\"a finding was missed\"}"));
        assertThat(status(scene.planner(), AUDITS, audit)).isEqualTo("FollowUp");
        ok(change(scene.planner(), AUDITS, audit, "\"title\":\"again\""));
        // The forms stay sent, and it can be closed again.
        ok(press(scene.planner(), audit, "close", "{}"));
    }
}
