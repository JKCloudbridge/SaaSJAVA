package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sharedkernel.ActorId;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations.Organization;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The fill-in tab of a record (AP2, ADR-0333), on the shipped Audit plan application: only a document published to
 * the audit's plant can be chosen, the plan is started once inside the audit, the people of the audit read it without
 * access to the document, and it can be handed over.
 */
@PlatformIntegrationTest
class RecordFillsIT extends FillSupport {

    private static final String AUDITS = "/api/v1/objects/Audit/records";
    private static final String PICKER = "/api/v1/objects/Audit/lookups/planTemplateId/options";

    private record Scene(World world, Person planner, Person auditor, Person other) {

        String tab(String audit) {
            return AUDITS + "/" + audit + "/fill-tabs/plan";
        }
    }

    /** A form published to PLANT1, a plan creator in its group, and an auditor who has no access to the document. */
    private Scene scene() {
        World world = world(2, "FIXED_AND_REPEATABLE");
        Organization organization = world.setting().organization();
        entitlements.override(organization.id(), "audit-management", true, ActorId.SYSTEM);
        Person auditor = holding(world.setting(), "Auditor");
        Person other = holding(world.setting(), "Auditor");
        Person planner = world.filler();
        give(world.setting().admin(), planner.member(), policyId(world.setting().admin(), "Audit planner"));
        return new Scene(world, planner, auditor, other);
    }

    private static String fields(Scene scene, String plant) {
        return "{\"fields\":{\"title\":\"plan\",\"kind\":\"Internal\",\"plant\":\"" + plant + "\",\"startDate\":\""
                + LocalDate.now(ZoneOffset.UTC) + "\",\"planTemplateId\":\"" + scene.world().template()
                + "\",\"auditor1Id\":\"" + scene.auditor().userId() + "\",\"auditee1Id\":\""
                + scene.other().userId() + "\"}}";
    }

    private static String audit(Scene scene) {
        Response made = scene.planner().browser().postJson(AUDITS, fields(scene, "PLANT1"));
        assertThat(made.status()).as(made.body()).isEqualTo(201);
        return JsonPath.read(made.body(), "$.data.id");
    }

    private static String state(Response tab) {
        assertThat(tab.status()).as(tab.body()).isEqualTo(200);
        return JsonPath.read(tab.body(), "$.data.state");
    }

    private static Response change(Person person, String audit, String set) {
        Number version = JsonPath.read(person.browser().get(AUDITS + "/" + audit).body(), "$.data.version");
        return person.browser().request("PATCH", AUDITS + "/" + audit,
                "{\"version\":" + version + ",\"fields\":{" + set + "},\"clear\":[]}");
    }

    @Test
    void onlyAFormPublishedToThePlantOfTheAuditCanBeChosen() {
        Scene scene = scene();
        Response here = scene.planner().browser().postJson(PICKER, "{\"text\":\"\",\"by\":\"PLANT1\"}");
        Response there = scene.planner().browser().postJson(PICKER, "{\"text\":\"\",\"by\":\"PLANT2\"}");
        assertThat(JsonPath.<List<String>>read(here.body(), "$.data[*].id")).containsExactly(scene.world().template());
        assertThat(JsonPath.<List<String>>read(there.body(), "$.data[*].id")).isEmpty();

        Response byHand = scene.planner().browser().postJson(AUDITS, fields(scene, "PLANT2"));
        assertThat(byHand.status()).as(byHand.body()).isEqualTo(400);
        assertThat(byHand.body()).contains("The linked record does not exist.");
    }

    @Test
    void thePlanIsStartedOnceReadByThePeopleOfTheAuditAndHandedOver() {
        Scene scene = scene();
        String audit = audit(scene);
        assertThat(state(scene.planner().browser().get(scene.tab(audit)))).isEqualTo("CAN_START");
        assertThat(state(scene.auditor().browser().get(scene.tab(audit)))).isEqualTo("NOT_STARTED");
        assertThat(scene.auditor().browser().postJson(scene.tab(audit) + "/start", "{}").status()).isEqualTo(409);

        Response started = scene.planner().browser().postJson(scene.tab(audit) + "/start", "{}");
        assertThat(state(started)).isEqualTo("STARTED");
        String fill = JsonPath.read(started.body(), "$.data.fillId");
        Response again = scene.planner().browser().postJson(scene.tab(audit) + "/start", "{}");
        assertThat(JsonPath.<String>read(again.body(), "$.data.fillId")).isEqualTo(fill);

        // It is named after its audit, and it stands on the list of its template.
        assertThat(scene.planner().browser().get(FILL_RECORDS + "/" + fill).body()).contains(", IA-0001");
        Response list = scene.planner().browser()
                .get(FILL_INS + "?application=inspection&templateId=" + scene.world().template());
        assertThat(list.body()).contains(fill);
        assertThat(scene.planner().browser().get("/api/v1/fill-ins/" + fill + "/record").body())
                .contains("Audit IA-0001");

        // A person of the audit reads it without access to the document, and does not type in it.
        Response read = fillView(scene.auditor().browser(), fill);
        assertThat(read.status()).as(read.body()).isEqualTo(200);
        assertThat(saveCells(scene.auditor().browser(), fill, fillVersion(read), complete()).status()).isEqualTo(403);
        saved(scene.planner().browser(), fill, complete());

        // A started form fixes the link and the plant.
        assertThat(change(scene.planner(), audit, "\"plant\":\"PLANT2\"").status()).isEqualTo(400);

        Response handed = scene.planner().browser().postJson(scene.tab(audit) + "/hand-over",
                "{\"userId\":\"" + scene.auditor().userId() + "\"}");
        assertThat(handed.status()).as(handed.body()).isEqualTo(200);
        saved(scene.auditor().browser(), fill, complete());
        Response before = fillView(scene.planner().browser(), fill);
        assertThat(before.status()).as("the owner of the audit goes on reading").isEqualTo(200);
        assertThat(saveCells(scene.planner().browser(), fill, fillVersion(before), complete()).status())
                .isEqualTo(403);

        // Somebody still filling in cannot be taken off the audit.
        Response off = change(scene.planner(), audit, "\"auditor1Id\":\"" + scene.other().userId() + "\"");
        assertThat(off.status()).as(off.body()).isEqualTo(409);
        assertThat(off.body()).contains("Hand the draft over first");
    }
}
