package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sharedkernel.ActorId;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations.Organization;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

/**
 * The check sheets of an audit (AP3, ADR-0333), on the shipped Audit plan application: one fill-in for each process, on
 * one tab of the audit; who lands where, who starts, reads, types and submits; and how far the processes and the audit
 * are.
 */
@PlatformIntegrationTest
class CheckSheetsIT extends FillSupport {

    private static final String AUDITS = "/api/v1/objects/Audit/records";
    private static final String ROWS = "/api/v1/objects/AuditProcess/records";

    private record Scene(World world, Person planner, Person lead, Person second, Person auditee, Person observer,
            Person stranger) {
    }

    private Scene scene() {
        World world = world(2, "FIXED_AND_REPEATABLE", false);
        Organization organization = world.setting().organization();
        entitlements.override(organization.id(), "audit-management", true, ActorId.SYSTEM);
        Person lead = holding(world.setting(), "Auditor");
        Person second = holding(world.setting(), "Auditor");
        Person auditee = holding(world.setting(), "Auditee");
        Person observer = holding(world.setting(), "Audit viewer");
        Person stranger = holding(world.setting(), "Auditor");
        Person planner = world.filler();
        give(world.setting().admin(), planner.member(), policyId(world.setting().admin(), "Audit planner"));
        return new Scene(world, planner, lead, second, auditee, observer, stranger);
    }

    private static String today() {
        return LocalDate.now(ZoneOffset.UTC).toString();
    }

    private static String tab(String audit) {
        return AUDITS + "/" + audit + "/fill-tabs/check";
    }

    private static String line(String audit, String row) {
        return tab(audit) + "?row=" + row;
    }

    private static String start(String audit, String row) {
        return tab(audit) + "/start?row=" + row;
    }

    private static String made(Response response) {
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        return JsonPath.read(response.body(), "$.data.id");
    }

    private static Response ok(Response response) {
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        return response;
    }

    private static String read(Response response, String path) {
        return JsonPath.read(ok(response).body(), path);
    }

    private static String audit(Scene scene) {
        return made(scene.planner().browser().postJson(AUDITS, "{\"fields\":{\"title\":\"plan\","
                + "\"kind\":\"Internal\",\"plant\":\"PLANT1\",\"startDate\":\"" + today() + "\",\"planTemplateId\":\""
                + scene.world().template() + "\",\"auditor1Id\":\"" + scene.lead().userId() + "\",\"auditor2Id\":\""
                + scene.second().userId() + "\",\"auditee1Id\":\"" + scene.auditee().userId()
                + "\",\"observer1Id\":\"" + scene.observer().userId() + "\"}}"));
    }

    private static String row(Scene scene, String audit, String number, Person auditor, boolean withSheet) {
        return made(scene.planner().browser().postJson(ROWS, "{\"fields\":{\"auditId\":\"" + audit
                + "\",\"serialNumber\":\"" + number + "\",\"process\":\"process " + number + "\",\"auditorId\":\""
                + auditor.userId() + "\",\"auditeeId\":\"" + scene.auditee().userId() + "\",\"processDate\":\""
                + today() + "\"" + (withSheet ? ",\"checkTemplateId\":\"" + scene.world().template() + "\"" : "")
                + "}}"));
    }

    private static void schedule(Scene scene, String audit) {
        ok(scene.planner().browser().postJson(AUDITS + "/" + audit + "/fill-tabs/plan/start", "{}"));
        ok(scene.planner().browser().postJson(AUDITS + "/" + audit + "/buttons/schedule", "{}"));
    }

    private static String status(Person person, String records, String id) {
        return read(person.browser().get(records + "/" + id), "$.data.fields.status");
    }

    private static Response change(Person person, String records, String id, String set) {
        Number version = JsonPath.read(ok(person.browser().get(records + "/" + id)).body(), "$.data.version");
        return person.browser().request("PATCH", records + "/" + id,
                "{\"version\":" + version + ",\"fields\":{" + set + "},\"clear\":[]}");
    }

    private static Response send(TestBrowser browser, String fill) {
        return browser.postJson(FILL_INS + "/" + fill + "/submit?application=inspection", "{}");
    }

    @Test
    void twoAuditorsFillInTwoProcessesAndTheStatusesFollow() {
        Scene scene = scene();
        String audit = audit(scene);
        String first = row(scene, audit, "1", scene.lead(), true);
        String other = row(scene, audit, "2", scene.second(), true);

        // Before the audit is scheduled nothing is started.
        Response early = scene.lead().browser().get(line(audit, first));
        assertThat(read(early, "$.data.state")).isEqualTo("NOT_STARTED");
        assertThat(early.body()).contains("once the audit is scheduled");
        assertThat(scene.lead().browser().postJson(start(audit, first), "{}").status()).isEqualTo(409);
        schedule(scene, audit);

        // Each auditor is taken to their own line; anybody else gets the list.
        Response list = ok(scene.lead().browser().get(tab(audit)));
        assertThat(read(list, "$.data.state")).isEqualTo("LIST");
        assertThat(read(list, "$.data.landOn")).isEqualTo(first);
        assertThat(JsonPath.<List<String>>read(list.body(), "$.data.lines[*].progress"))
                .containsExactly("NOT_STARTED", "NOT_STARTED");
        assertThat(read(scene.second().browser().get(tab(audit)), "$.data.landOn")).isEqualTo(other);
        assertThat(ok(scene.auditee().browser().get(tab(audit))).body()).doesNotContain("\"landOn\":\"");

        // Somebody else of the audit cannot start a line; the auditor can, without access to the document.
        assertThat(scene.second().browser().postJson(start(audit, first), "{}").status()).isEqualTo(409);
        assertThat(scene.lead().browser().get(TEMPLATES + "/" + scene.world().template() + "/lifecycle").status())
                .isEqualTo(404);

        // Two presses at once make one fill-in.
        TestBrowser again = as(scene.world().setting().organization(), scene.lead().member());
        CompletableFuture<Response> one = CompletableFuture.supplyAsync(
                () -> scene.lead().browser().postJson(start(audit, first), "{}"));
        CompletableFuture<Response> two = CompletableFuture.supplyAsync(
                () -> again.postJson(start(audit, first), "{}"));
        String fill = read(one.join(), "$.data.fillId");
        assertThat(read(two.join(), "$.data.fillId")).isEqualTo(fill);
        assertThat(status(scene.planner(), ROWS, first)).isEqualTo("InProgress");
        assertThat(status(scene.planner(), AUDITS, audit)).isEqualTo("InProgress");

        String second = read(scene.second().browser().postJson(start(audit, other), "{}"), "$.data.fillId");
        saved(scene.lead().browser(), fill, complete());
        saved(scene.second().browser(), second, complete());
        assertThat(ok(fillView(scene.lead().browser(), fill)).body()).contains("Door open");
        // The form is named after its audit and its process.
        assertThat(scene.lead().browser().get(FILL_RECORDS + "/" + fill).body()).contains(", IA-0001, 1\"");

        // Everyone named reads and does not type or submit; somebody who is not named finds nothing.
        for (Person reader : List.of(scene.planner(), scene.second(), scene.auditee(), scene.observer())) {
            Response view = ok(fillView(reader.browser(), fill));
            assertThat(saveCells(reader.browser(), fill, fillVersion(view), complete()).status()).isEqualTo(403);
            assertThat(send(reader.browser(), fill).status()).isIn(403, 409);
        }
        assertThat(scene.stranger().browser().get(AUDITS + "/" + audit).status()).isEqualTo(404);
        assertThat(scene.stranger().browser().get(tab(audit)).status()).isEqualTo(404);
        assertThat(fillView(scene.stranger().browser(), fill).status()).isEqualTo(404);

        // A started line keeps its sheet and its auditor, and stays; the audit keeps its plant.
        assertThat(change(scene.planner(), ROWS, first, "\"auditorId\":\"" + scene.second().userId() + "\"")
                .status()).isEqualTo(400);
        Number version = JsonPath.read(scene.planner().browser().get(ROWS + "/" + first).body(), "$.data.version");
        assertThat(scene.planner().browser()
                .request("DELETE", ROWS + "/" + first + "?version=" + version, "").status()).isEqualTo(409);
        assertThat(change(scene.planner(), AUDITS, audit, "\"plant\":\"PLANT2\"").status()).isEqualTo(400);

        // Submit refuses an incomplete sheet and names the cell.
        saved(scene.lead().browser(), fill, cells(row("r1", "\"t\":\"Door open\"")));
        Response incomplete = send(scene.lead().browser(), fill);
        assertThat(incomplete.status()).as(incomplete.body()).isEqualTo(409);
        assertThat(incomplete.body()).contains("cells.rows.r2.cells.t");
        saved(scene.lead().browser(), fill, complete());
        ok(send(scene.lead().browser(), fill));
        assertThat(status(scene.planner(), ROWS, first)).isEqualTo("Done");
        assertThat(status(scene.planner(), AUDITS, audit)).isEqualTo("InProgress");
        assertThat(scene.lead().browser().get("/api/v1/notifications").body()).doesNotContain("All forms are done");

        // The last one done: the tab says so and the lead auditor is told; the audit does not move further.
        ok(send(scene.second().browser(), second));
        assertThat(ok(scene.planner().browser().get(tab(audit))).body()).contains("All check sheets are done.");
        assertThat(scene.lead().browser().get("/api/v1/notifications").body()).contains("All forms are done");
        assertThat(status(scene.planner(), AUDITS, audit)).isEqualTo("InProgress");

        // The plan of the audit is not submitted by hand.
        String plan = read(scene.planner().browser().get(AUDITS + "/" + audit + "/fill-tabs/plan"), "$.data.fillId");
        Response byHand = send(scene.planner().browser(), plan);
        assertThat(byHand.status()).as(byHand.body()).isEqualTo(409);
        assertThat(byHand.body()).contains("not submitted by hand");
    }

    @Test
    void aDraftIsHandedOverAndSurvivesTheRetiringOfItsSheet() {
        Scene scene = scene();
        String audit = audit(scene);
        String first = row(scene, audit, "1", scene.lead(), true);
        String other = row(scene, audit, "2", scene.second(), true);
        schedule(scene, audit);
        String fill = read(scene.lead().browser().postJson(start(audit, first), "{}"), "$.data.fillId");
        saved(scene.lead().browser(), fill, complete());

        Response handed = ok(scene.planner().browser().postJson(tab(audit) + "/hand-over?row=" + first,
                "{\"userId\":\"" + scene.second().userId() + "\"}"));
        assertThat(handed.body()).contains(scene.second().userId().isEmpty() ? "" : "STARTED");
        assertThat(read(scene.planner().browser().get(ROWS + "/" + first), "$.data.fields.auditorId"))
                .isEqualTo(scene.second().userId());
        saved(scene.second().browser(), fill, complete());
        Response before = ok(fillView(scene.lead().browser(), fill));
        assertThat(saveCells(scene.lead().browser(), fill, fillVersion(before), complete()).status()).isEqualTo(403);

        ok(retire(scene.world().approver().browser(), scene.world().template()));
        saved(scene.second().browser(), fill, complete());
        ok(send(scene.second().browser(), fill));
        // Nothing new is started from a retired sheet.
        assertThat(scene.second().browser().postJson(start(audit, other), "{}").status()).isEqualTo(409);
    }

    @Test
    void anAuditWithNoCheckSheetIsStartedByItsLeadAuditor() {
        Scene scene = scene();
        String audit = audit(scene);
        String only = row(scene, audit, "1", scene.lead(), false);
        schedule(scene, audit);

        Response view = ok(scene.lead().browser().get(line(audit, only)));
        assertThat(read(view, "$.data.state")).isEqualTo("NO_FORM");
        assertThat(view.body()).contains("can choose one on the Details tab");
        assertThat(scene.planner().browser().postJson(AUDITS + "/" + audit + "/buttons/start", "{}").status())
                .isEqualTo(404);

        ok(scene.lead().browser().postJson(AUDITS + "/" + audit + "/buttons/start", "{}"));

        assertThat(status(scene.planner(), AUDITS, audit)).isEqualTo("InProgress");
    }
}
