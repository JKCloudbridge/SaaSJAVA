package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestHttp.Response;
import org.junit.jupiter.api.Test;

/** The summary report of an audit and the Report button (AP5, ADR-0337). */
@PlatformIntegrationTest
class SummaryReportIT extends ReportPhaseSupport {

    private static final String LABEL = "{\"id\":\"ncrtotal01\",\"name\":\"non_conformity_total\","
            + "\"display\":\"NCs\",\"kind\":\"cell\",\"sheet\":\"main\",\"row\":\"r1\",\"column\":\"n\"}";

    private static String tab(String audit) {
        return AUDITS + "/" + audit + "/fill-tabs/summary";
    }

    private static String cellsWith(String number) {
        return cells(row("r1", "\"t\":\"Door open\"" + (number == null ? "" : ",\"n\":\"" + number + "\"")),
                row("r2", "\"t\":\"Bell works\""));
    }

    @Test
    void theLeadAuditorFillsItTheOthersReadItAndReportTellsTheAuditees() {
        Scene scene = scene();
        String audit = audit(scene);
        row(scene, audit);

        Response early = scene.lead().browser().get(tab(audit));
        assertThat(read(early, "$.data.state")).isEqualTo("NOT_STARTED");
        assertThat(early.body()).contains("once the audit is in progress");
        underWay(scene, audit);

        // Report needs a started summary.
        Response tooSoon = scene.lead().browser().postJson(AUDITS + "/" + audit + "/buttons/report", "{}");
        assertThat(tooSoon.status()).as(tooSoon.body()).isEqualTo(409);

        // The lead auditor starts it without access to the document; nobody else does.
        assertThat(scene.planner().browser().postJson(tab(audit) + "/start", "{}").status()).isEqualTo(409);
        String fill = read(scene.lead().browser().postJson(tab(audit) + "/start", "{}"), "$.data.fillId");
        saved(scene.lead().browser(), fill, cellsWith("2"));

        Response view = ok(scene.auditee().browser().get(tab(audit)));
        assertThat(view.body()).contains("Open until the audit is closed.").contains("\"savedAt\"")
                .contains("\"submit\":false").doesNotContain("is not checked");
        assertThat(ok(scene.planner().browser().get(tab(audit))).body())
                .contains("has no label non_conformity_total");
        Response readByAuditee = ok(fillView(scene.auditee().browser(), fill));
        assertThat(saveCells(scene.auditee().browser(), fill, fillVersion(readByAuditee), cellsWith("3")).status())
                .isEqualTo(403);
        Response byHand = scene.lead().browser().postJson(FILL_INS + "/" + fill + "/submit?application=inspection",
                "{}");
        assertThat(byHand.status()).as(byHand.body()).isEqualTo(409);
        assertThat(ok(scene.world().approver().browser().get("/api/v1/reports/templates/" + scene.world().template()
                + "/dataset?application=inspection")).body()).contains("nobody approves it");

        assertThat(scene.planner().browser().postJson(AUDITS + "/" + audit + "/buttons/report", "{}").status())
                .isEqualTo(404);
        ok(scene.lead().browser().postJson(AUDITS + "/" + audit + "/buttons/report", "{}"));
        assertThat(status(scene.planner(), AUDITS, audit)).isEqualTo("Reported");
        assertThat(notices(scene.auditee())).contains("A report is ready").contains("?tab=summary");
        assertThat(notices(scene.observer())).doesNotContain("A report is ready");
        // Still open: the lead auditor goes on typing.
        saved(scene.lead().browser(), fill, cellsWith("3"));
    }

    @Test
    void theCountIsComparedWithTheLabelledCellAndAReplacedLeadHandsTheDraftOver() {
        Scene scene = scene();
        String labelled = sheet(2, "FIXED_AND_REPEATABLE");
        labelled = labelled.substring(0, labelled.lastIndexOf('}')) + ",\"labels\":[" + LABEL + "]}";
        NextRevision.inUse(scene.world().setting(), scene.world().author().browser(), scene.world().approver(),
                scene.world().template(), labelled);
        String audit = audit(scene);
        row(scene, audit);
        underWay(scene, audit);
        String fill = read(scene.lead().browser().postJson(tab(audit) + "/start", "{}"), "$.data.fillId");

        assertThat(ok(scene.lead().browser().get(tab(audit))).body()).doesNotContain("are recorded");
        saved(scene.lead().browser(), fill, cellsWith("2"));
        assertThat(ok(scene.lead().browser().get(tab(audit))).body())
                .contains("0 NCRs are recorded, but the summary counts 2.");
        saved(scene.lead().browser(), fill, cellsWith("0"));
        assertThat(ok(scene.lead().browser().get(tab(audit))).body()).doesNotContain("are recorded");

        // A draft NCR does not count; a sent one does.
        String ncr = made(scene.second().browser().postJson(NCRS, "{\"fields\":{\"auditId\":\"" + audit
                + "\",\"auditeeId\":\"" + scene.auditee().userId() + "\",\"statement\":\"shelf\","
                + "\"objectiveEvidence\":\"rack\",\"clause\":\"7\",\"targetDate\":\"" + today() + "\"}}"));
        assertThat(ok(scene.lead().browser().get(tab(audit))).body()).doesNotContain("is recorded");
        ok(scene.second().browser().postJson(NCRS + "/" + ncr + "/buttons/send", "{}"));
        assertThat(ok(scene.lead().browser().get(tab(audit))).body())
                .contains("1 NCR is recorded, but the summary counts 0.");

        // The lead auditor is taken off: allowed, but they type no more, and the owner hands the draft over.
        ok(change(scene.planner(), AUDITS, audit, "\"auditor1Id\":\"" + scene.second().userId()
                + "\",\"auditor2Id\":null"));
        Response old = ok(fillView(scene.lead().browser(), fill));
        Response refused = saveCells(scene.lead().browser(), fill, fillVersion(old), cellsWith("1"));
        assertThat(refused.status()).as(refused.body()).isIn(403, 404, 409);
        Response offered = ok(scene.planner().browser().get(tab(audit)));
        assertThat(offered.body()).contains("hands the draft over").contains(scene.second().userId());
        ok(scene.planner().browser().postJson(tab(audit) + "/hand-over",
                "{\"userId\":\"" + scene.second().userId() + "\"}"));
        saved(scene.second().browser(), fill, cellsWith("1"));
    }
}
