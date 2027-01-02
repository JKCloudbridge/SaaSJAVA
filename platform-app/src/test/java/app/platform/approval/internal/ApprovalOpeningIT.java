package app.platform.approval.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.BytesResponse;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations.Organization;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * The fields and the files a step opens to its approver (AP4, ADR-0335), through the real API. The sample object is set
 * to be read by everybody and changed by its owner only, so that the approver reads the record and may not change it:
 * what lets them write is the step alone, only for the fields it opens, and only while it waits.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {
    "platform.outbox.enabled=true",
    "platform.outbox.poll-interval=50ms",
    "platform.workflow.enabled=false"})
class ApprovalOpeningIT extends ApprovalSupport {

    private record Setup(Organization organization, TestBrowser admin, Person submitter, Person approver,
            Person other, String process) {
    }

    private Setup setup() {
        Organization organization = organization();
        TestBrowser admin = adminWithData(organization);
        Person submitter = person(organization, admin);
        Person approver = person(organization, admin);
        Person other = person(organization, admin);
        Response sharing = admin.request("PUT", "/api/v1/sharing/objects/" + OBJECT,
                "{\"defaultAccess\":\"PUBLIC_READ\",\"grantViaHierarchy\":false}");
        assertThat(sharing.status()).as(sharing.body()).isEqualTo(200);
        String process = processExists(admin, "Verify", null, opening("Only", approver.userId(), true));
        return new Setup(organization, admin, submitter, approver, other, process);
    }

    private static String opening(String name, String approver, boolean files) {
        return "{\"name\":\"" + name + "\",\"label\":\"" + name + "\",\"completion\":\"ANY\",\"approvers\":["
                + user(approver) + "],\"openFields\":[{\"field\":\"fieldB__c\",\"requiredToApprove\":true},"
                + "{\"field\":\"fieldC__c\"}],\"mayAddFiles\":" + files + "}";
    }

    private record Waiting(String record, String request) {
    }

    private Waiting waiting(Setup setup) {
        String record = record(setup.submitter().browser(), "{\"fieldA__c\":\"before\"}");
        return new Waiting(record, submitted(setup.submitter().browser(), record, setup.process()));
    }

    private static BytesResponse upload(TestBrowser browser, String record, String name) {
        byte[] bytes = "PK-sample-content".getBytes(StandardCharsets.UTF_8);
        return browser.bytes("POST", RECORDS + "/" + record + "/files", bytes, "Content-Type", "application/zip",
                "X-File-Name", name);
    }

    private static Response approveWith(Setup setup, Waiting waiting, long recordVersion, String fields) {
        TestBrowser browser = setup.approver().browser();
        return browser.postJson(INSTANCES + "/" + waiting.request() + "/approve", "{\"version\":"
                + instanceVersion(browser, waiting.request()) + ",\"changes\":{\"version\":" + recordVersion
                + ",\"fields\":" + fields + "}}");
    }

    // ---- fields ----

    @Test
    void theApproverFillsAnOpenFieldAlthoughTheyMayOnlyReadTheRecord() {
        Setup setup = setup();
        Waiting waiting = waiting(setup);

        Response saved = change(setup.approver().browser(), waiting.record(), "{\"fieldB__c\":\"checked\"}");

        assertThat(saved.status()).as(saved.body()).isEqualTo(200);
        assertThat(fieldOf(setup.admin(), waiting.record(), "fieldB__c")).isEqualTo("checked");
        String panel = setup.approver().browser().get(RECORDS + "/" + waiting.record() + "/approval").body();
        assertThat(JsonPath.<List<String>>read(panel, "$.data.yourStep.openFields[*].field"))
                .containsExactly("fieldB__c", "fieldC__c");
        String request = instance(setup.approver().browser(), waiting.request()).body();
        assertThat(JsonPath.<List<String>>read(request, "$.data.history[?(@.kind=='FIELDS_FILLED')].fields[0]"))
                .containsExactly("Field B");
        assertThat(request).doesNotContain("checked");
        assertThat(audited(setup.organization(), "approval.fields.filled")).isEqualTo(1);
    }

    @Test
    void oneClosedFieldRefusesTheWholeSaveAndIsNamed() {
        Setup setup = setup();
        Waiting waiting = waiting(setup);

        Response refused = change(setup.approver().browser(), waiting.record(),
                "{\"fieldB__c\":\"checked\",\"fieldA__c\":\"after\"}");

        assertThat(refused.status()).as(refused.body()).isEqualTo(409);
        assertThat(code(refused)).isEqualTo("RECORD_LOCKED");
        assertThat(JsonPath.<Map<String, Object>>read(refused.body(), "$.error.fields"))
                .containsOnlyKeys("fieldA__c");
        assertThat(fieldOf(setup.admin(), waiting.record(), "fieldA__c")).isEqualTo("before");
        assertThat(setup.admin().get(RECORDS + "/" + waiting.record()).body()).doesNotContain("checked");
    }

    @Test
    void beforeTheStepAfterItAndAsAnotherPersonTheOpenFieldIsRefused() {
        Setup setup = setup();
        String record = record(setup.submitter().browser(), "{\"fieldA__c\":\"before\"}");
        String open = "{\"fieldB__c\":\"x\"}";
        assertThat(change(setup.approver().browser(), record, open).status()).isEqualTo(403);

        String request = submitted(setup.submitter().browser(), record, setup.process());
        assertThat(change(setup.other().browser(), record, open).status()).isEqualTo(403);
        assertThat(code(change(setup.submitter().browser(), record, open))).isEqualTo("RECORD_LOCKED");

        assertThat(reject(setup.approver().browser(), request, "no").status()).isEqualTo(200);
        assertThat(change(setup.approver().browser(), record, open).status()).isEqualTo(403);
    }

    @Test
    void aBulkChangeGetsNoException() {
        Setup setup = setup();
        Waiting waiting = waiting(setup);

        Response answer = setup.approver().browser().postJson(RECORDS + "/bulk", "{\"operation\":\"UPDATE\","
                + "\"allOrNone\":false,\"records\":[{\"id\":\"" + waiting.record() + "\",\"version\":"
                + recordVersion(setup.admin(), waiting.record()) + ",\"fields\":{\"fieldB__c\":\"x\"}}]}");

        assertThat(JsonPath.<List<String>>read(answer.body(), "$.data.results[*].status")).containsExactly("FAILED");
        assertThat(setup.admin().get(RECORDS + "/" + waiting.record()).body()).doesNotContain("\"x\"");
    }

    @Test
    void approvingAsksForTheRequiredFieldAndSavesAndDecidesInOneStep() {
        Setup setup = setup();
        Waiting waiting = waiting(setup);

        Response empty = approve(setup.approver().browser(), waiting.request());
        assertThat(empty.status()).as(empty.body()).isEqualTo(400);
        assertThat(JsonPath.<Map<String, Object>>read(empty.body(), "$.error.fields")).containsOnlyKeys("fieldB__c");

        long version = recordVersion(setup.admin(), waiting.record());
        Response closed = approveWith(setup, waiting, version, "{\"fieldA__c\":\"after\",\"fieldB__c\":\"ok\"}");
        assertThat(code(closed)).isEqualTo("RECORD_LOCKED");
        Response stale = approveWith(setup, waiting, version + 5, "{\"fieldB__c\":\"ok\"}");
        assertThat(code(stale)).isEqualTo("CONCURRENT_MODIFICATION");
        assertThat(statusOf(setup.approver().browser(), waiting.request())).isEqualTo("PENDING");

        Response approved = approveWith(setup, waiting, version, "{\"fieldB__c\":\"ok\"}");
        assertThat(approved.status()).as(approved.body()).isEqualTo(200);
        assertThat(statusOf(setup.approver().browser(), waiting.request())).isEqualTo("APPROVED");
        assertThat(fieldOf(setup.admin(), waiting.record(), "fieldB__c")).isEqualTo("ok");
    }

    @Test
    void rejectingKeepsWhatTheApproverWrote() {
        Setup setup = setup();
        Waiting waiting = waiting(setup);
        change(setup.approver().browser(), waiting.record(), "{\"fieldC__c\":\"why\"}");

        assertThat(reject(setup.approver().browser(), waiting.request(), "no").status()).isEqualTo(200);

        assertThat(fieldOf(setup.admin(), waiting.record(), "fieldC__c")).isEqualTo("why");
    }

    @Test
    void theDelegateOfTheApproverFillsInTheOpenFieldToo() {
        Setup setup = setup();
        Response delegation = setup.approver().browser().postJson(DELEGATIONS, "{\"delegateId\":\""
                + setup.other().userId() + "\",\"startsOn\":\"" + today() + "\",\"endsOn\":\"" + inDays(1)
                + "\",\"timeZone\":\"UTC\"}");
        assertThat(delegation.status()).as(delegation.body()).isEqualTo(201);
        Waiting waiting = waiting(setup);

        Response saved = change(setup.other().browser(), waiting.record(), "{\"fieldB__c\":\"checked\"}");

        assertThat(saved.status()).as(saved.body()).isEqualTo(200);
        assertThat(code(change(setup.other().browser(), waiting.record(), "{\"fieldA__c\":\"after\"}")))
                .isEqualTo("RECORD_LOCKED");
    }

    // ---- files ----

    @Test
    void aFileIsAddedDuringTheStepAndCannotBeRemovedWithoutTheOverride() {
        Setup setup = setup();
        Waiting waiting = waiting(setup);

        BytesResponse added = upload(setup.approver().browser(), waiting.record(), "photo.zip");
        assertThat(added.status()).isEqualTo(201);
        assertThat(upload(setup.other().browser(), waiting.record(), "other.zip").status()).isEqualTo(403);
        assertThat(upload(setup.submitter().browser(), waiting.record(), "own.zip").status()).isEqualTo(409);

        String files = setup.approver().browser().get(RECORDS + "/" + waiting.record() + "/files").body();
        String file = JsonPath.read(files, "$.data[0].id");
        String path = RECORDS + "/" + waiting.record() + "/files/" + file;
        assertThat(setup.approver().browser().request("DELETE", path, null).status()).isEqualTo(403);
        assertThat(setup.submitter().browser().request("DELETE", path, null).status()).isEqualTo(409);
        String request = instance(setup.approver().browser(), waiting.request()).body();
        assertThat(JsonPath.<List<String>>read(request, "$.data.history[?(@.kind=='FILE_ADDED')].fileName"))
                .containsExactly("photo.zip");
        assertThat(setup.admin().request("DELETE", path, null).status()).isEqualTo(204);
    }

    @Test
    void aStepWithoutTheSwitchAddsNoFile() {
        Setup setup = setup();
        Response update = setup.admin().request("PUT", DEFINITIONS + "/" + OBJECT + "/" + setup.process(),
                updateRequest("Verify", true, null, false, null, null, processVersion(setup.admin(), setup.process()),
                        opening("Only", setup.approver().userId(), false)));
        assertThat(update.status()).as(update.body()).isEqualTo(200);
        Waiting waiting = waiting(setup);

        assertThat(upload(setup.approver().browser(), waiting.record(), "photo.zip").status()).isEqualTo(403);
    }

    // ---- the definition ----

    @Test
    void aFieldTheProcessReadsCannotBeOpenedAndTheChoicesLeaveItOut() {
        Setup setup = setup();
        String readsIt = createRequest("Reads", "fieldB__c = 'x'", false, null, null,
                opening("Only", setup.approver().userId(), false));

        Response refused = setup.admin().postJson(DEFINITIONS + "/" + OBJECT, readsIt);
        assertThat(refused.status()).as(refused.body()).isEqualTo(409);

        Response choices = setup.admin().postJson(DEFINITIONS + "/" + OBJECT + "/open-fields",
                "{\"entryCriteria\":\"fieldB__c = 'x'\"}");
        assertThat(JsonPath.<List<String>>read(choices.body(), "$.data[*].field")).contains("fieldC__c", "quantity__c")
                .doesNotContain("fieldB__c", "ownerId", "createdAt");
        assertThat(setup.other().browser().postJson(DEFINITIONS + "/" + OBJECT + "/open-fields", "{}").status())
                .isEqualTo(403);
        assertThat(setup.other().browser().get(DEFINITIONS + "/overview").status()).isEqualTo(403);
        assertThat(JsonPath.<List<String>>read(setup.admin().get(DEFINITIONS + "/overview").body(),
                "$.data.sections[*].key")).containsExactly("other");
        Organization elsewhere = organization();
        assertThat(adminOf(elsewhere).postJson(DEFINITIONS + "/Missing__c/open-fields", "{}").status())
                .isEqualTo(404);
    }
}
