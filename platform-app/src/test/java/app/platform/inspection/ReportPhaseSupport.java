package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sharedkernel.ActorId;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.BytesResponse;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestMembers;
import app.platform.testsupport.TestOrganizations.Organization;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;

/** An audit of the shipped Audit plan application and its people, for the report phase (AP5). */
abstract class ReportPhaseSupport extends FillSupport {

    protected static final String AUDITS = "/api/v1/objects/Audit/records";
    protected static final String ROWS = "/api/v1/objects/AuditProcess/records";
    protected static final String NCRS = "/api/v1/objects/NonConformity/records";

    protected record Scene(World world, Person planner, Person lead, Person second, Person auditee, Person observer,
            Person stranger) {
    }

    protected Scene scene() {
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

    protected static String today() {
        return LocalDate.now(ZoneOffset.UTC).toString();
    }

    protected static String made(Response response) {
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        return JsonPath.read(response.body(), "$.data.id");
    }

    protected static Response ok(Response response) {
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        return response;
    }

    protected static String read(Response response, String path) {
        return JsonPath.read(ok(response).body(), path);
    }

    /** An audit whose summary is the world's document, with the lead and the second auditor named. */
    protected static String audit(Scene scene) {
        return made(scene.planner().browser().postJson(AUDITS, "{\"fields\":{\"title\":\"plan\","
                + "\"kind\":\"Internal\",\"plant\":\"PLANT1\",\"startDate\":\"" + today() + "\",\"planTemplateId\":\""
                + scene.world().template() + "\",\"summaryTemplateId\":\"" + scene.world().template()
                + "\",\"auditor1Id\":\"" + scene.lead().userId() + "\",\"auditor2Id\":\"" + scene.second().userId()
                + "\",\"auditee1Id\":\"" + scene.auditee().userId() + "\",\"observer1Id\":\""
                + scene.observer().userId() + "\"}}"));
    }

    protected static String row(Scene scene, String audit) {
        return made(scene.planner().browser().postJson(ROWS, "{\"fields\":{\"auditId\":\"" + audit
                + "\",\"serialNumber\":\"1\",\"process\":\"process 1\",\"department\":\"PRD\",\"auditorId\":\""
                + scene.second().userId() + "\",\"auditeeId\":\"" + scene.auditee().userId()
                + "\",\"processDate\":\"" + today() + "\"}}"));
    }

    /** Schedules the audit and makes it In progress (no process has a check sheet). */
    protected static void underWay(Scene scene, String audit) {
        ok(scene.planner().browser().postJson(AUDITS + "/" + audit + "/fill-tabs/plan/start", "{}"));
        ok(scene.planner().browser().postJson(AUDITS + "/" + audit + "/buttons/schedule", "{}"));
        ok(scene.lead().browser().postJson(AUDITS + "/" + audit + "/buttons/start", "{}"));
    }

    protected static String status(Person person, String records, String id) {
        return read(person.browser().get(records + "/" + id), "$.data.fields.status");
    }

    protected static Response change(Person person, String records, String id, String set) {
        Number version = JsonPath.read(ok(person.browser().get(records + "/" + id)).body(), "$.data.version");
        return person.browser().request("PATCH", records + "/" + id,
                "{\"version\":" + version + ",\"fields\":{" + set + "},\"clear\":[]}");
    }

    protected static final String ANSWER = "\"rootCause\":\"no printer\",\"disposition\":\"label by hand\","
            + "\"correctiveAction\":\"order one\"";

    /** An NCR of a row, made and sent by the second auditor, due today. */
    protected static String sent(Scene scene, String audit, String row) {
        String ncr = made(scene.second().browser().postJson(NCRS, "{\"fields\":{\"auditId\":\"" + audit
                + "\",\"auditProcessId\":\"" + row + "\",\"statement\":\"shelf\",\"objectiveEvidence\":\"rack\","
                + "\"clause\":\"7\",\"targetDate\":\"" + today() + "\"}}"));
        ok(scene.second().browser().postJson(NCRS + "/" + ncr + "/buttons/send", "{}"));
        return ncr;
    }

    /** The approval process of the NCR as the manual steps describe it, with one or more further steps. */
    protected static void reviewProcess(Scene scene, String name, String... furtherSteps) {
        String first = "{\"name\":\"Verify\",\"label\":\"Verify\",\"completion\":\"ANY\",\"approvers\":"
                + "[{\"kind\":\"RECORD_USER\",\"value\":\"auditorId\"}],\"openFields\":[{\"field\":"
                + "\"verification\",\"requiredToApprove\":true},{\"field\":\"effective\",\"requiredToApprove\":true},"
                + "{\"field\":\"reasonForOpen\"}],\"mayAddFiles\":true}";
        process(scene, "NonConformity", name, first + (furtherSteps.length == 0 ? ""
                : "," + String.join(",", furtherSteps)));
    }

    protected static void process(Scene scene, String object, String name, String steps) {
        Response made = scene.world().setting().admin().postJson(DEFINITIONS + "/" + object,
                "{\"name\":\"" + name + "\",\"label\":\"" + name + "\",\"description\":\"\",\"active\":true,"
                        + "\"entryCriteria\":null,\"allowSelfApproval\":false,\"steps\":[" + steps
                        + "],\"outcomes\":null,\"fallback\":null}");
        assertThat(made.status()).as(made.body()).isEqualTo(201);
    }

    /** Approving asks for a licence. */
    protected static void licence(Scene scene, Person person) {
        TestMembers.giveLicence(scene.world().setting().organization().id(), person.member().membership(), "user");
    }

    protected static String panel(Person person, String records, String id) {
        return ok(person.browser().get(records + "/" + id + "/approval")).body();
    }

    /** Approves or rejects the waiting request of a record. */
    protected static Response decide(Person person, String records, String id, String what, String more) {
        String panel = panel(person, records, id);
        String request = JsonPath.read(panel, "$.data.current.summary.id");
        Number version = JsonPath.read(panel, "$.data.current.summary.version");
        return person.browser().postJson(INSTANCES + "/" + request + "/" + what,
                "{\"version\":" + version + more + "}");
    }

    /** Approves with the two fields the auditor fills in. */
    protected static Response verify(Person person, String ncr, String effective) {
        Number version = JsonPath.read(ok(person.browser().get(NCRS + "/" + ncr)).body(), "$.data.version");
        return decide(person, NCRS, ncr, "approve", ",\"changes\":{\"version\":" + version
                + ",\"fields\":{\"verification\":\"seen\",\"effective\":\"" + effective + "\"}}");
    }

    protected static BytesResponse upload(TestBrowser browser, String records, String id, String name) {
        return browser.bytes("POST", records + "/" + id + "/files",
                "PK-sample-content".getBytes(StandardCharsets.UTF_8), "Content-Type", "application/zip",
                "X-File-Name", name);
    }

    protected static String notices(Person person) {
        return ok(person.browser().get("/api/v1/notifications")).body();
    }
}
