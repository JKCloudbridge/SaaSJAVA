package app.platform.data.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations.Organization;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A shipped object starts with its own sharing settings, which the administrator may change and remove (Sprint RS1,
 * ADR-0324). No shipped object does so yet, so the proof is a test object, {@code StartingProof}, that is on the
 * classpath of this test alone (its own failsafe execution in {@code platform-app/pom.xml}).
 *
 * <p>The default {@code verify} runs it in its own execution. To run it alone, name that execution:
 * {@code ./mvnw -pl platform-app -am test-compile failsafe:integration-test@starting-sharing
 * -Dit.test=StartingSharingIT -Dfailsafe.failIfNoSpecifiedTests=false}, and read the "Tests run" line, because this
 * reports success even when a test fails. {@code verify -Dit.test=StartingSharingIT} does not work: it also runs the
 * class in the other executions, where the test object is missing.
 */
@PlatformIntegrationTest
class StartingSharingIT extends RecordSecuritySupport {

    private static final String OBJECT = "StartingProof";
    private static final String PROOF_RECORDS = "/api/v1/objects/StartingProof/records";
    private static final String SETTING = SHARING + "/objects/StartingProof";
    private static final String MATRIX = "{\"objects\":[{\"key\":\"StartingProof\",\"actions\":[\"read\","
            + "\"create\",\"update\"]}],\"fields\":[{\"key\":\"StartingProof.name\",\"actions\":[\"edit\"]},"
            + "{\"key\":\"StartingProof.assigneeId\",\"actions\":[\"edit\"]},"
            + "{\"key\":\"StartingProof.status\",\"actions\":[\"edit\"]}]}";

    private record Scene(Organization organization, TestBrowser admin, Person named, Person other) {
    }

    private Person member(Organization organization, TestBrowser admin) {
        Holder holder = holderWithMatrix(organization, admin, MATRIX);
        return new Person(holder.member(), as(organization, holder.member()), holder.profileId());
    }

    private Scene scene() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        return new Scene(organization, admin, member(organization, admin), member(organization, admin));
    }

    private static String proof(TestBrowser browser, Person assignee, String status) {
        Response created = browser.postJson(PROOF_RECORDS, "{\"fields\":{\"name\":\"a\",\"assigneeId\":\""
                + assignee.userId() + "\",\"status\":\"" + status + "\"}}");
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        return JsonPath.read(created.body(), "$.data.id");
    }

    private static int read(Person person, String id) {
        return person.browser().get(PROOF_RECORDS + "/" + id).status();
    }

    private static List<String> policyIds(TestBrowser admin) {
        Response rules = admin.get(SHARING + "/rules");
        assertThat(rules.status()).as(rules.body()).isEqualTo(200);
        return JsonPath.read(rules.body(), "$.data[?(@.object=='" + OBJECT + "')].id");
    }

    @Test
    void theStartingSettingsHoldBeforeAnyoneHasSetAnythingUp() {
        Scene scene = scene();
        String open = proof(scene.admin(), scene.named(), "Open");
        String closed = proof(scene.admin(), scene.named(), "Closed");

        assertThat(read(scene.named(), open)).isEqualTo(200);
        assertThat(read(scene.named(), closed)).as("the condition leaves closed ones out").isEqualTo(404);
        assertThat(read(scene.other(), open)).as("private").isEqualTo(404);
        Response setting = scene.admin().get(SETTING);
        assertThat(JsonPath.<String>read(setting.body(), "$.data.defaultAccess")).isEqualTo("PRIVATE");
    }

    @Test
    void aStartingPolicyThatIsRemovedStaysRemoved() {
        Scene scene = scene();
        String id = proof(scene.admin(), scene.named(), "Open");
        List<String> policies = policyIds(scene.admin());
        assertThat(policies).hasSize(1);
        assertThat(read(scene.named(), id)).as("the same access once it is written down").isEqualTo(200);

        Response removed = scene.admin().request("DELETE", SHARING + "/rules/" + policies.get(0), null);

        assertThat(removed.status()).as(removed.body()).isEqualTo(204);
        assertThat(read(scene.named(), id)).isEqualTo(404);
        assertThat(policyIds(scene.admin())).isEmpty();
        assertThat(policyIds(scene.admin())).isEmpty();
        assertThat(read(scene.named(), id)).isEqualTo(404);
    }

    @Test
    void theAdministratorMayChangeTheDefaultAndItStays() {
        Scene scene = scene();
        String id = proof(scene.admin(), scene.named(), "Open");

        Response set = scene.admin().request("PUT", SETTING,
                "{\"defaultAccess\":\"PUBLIC_READ\",\"grantViaHierarchy\":true}");

        assertThat(set.status()).as(set.body()).isEqualTo(200);
        assertThat(read(scene.other(), id)).isEqualTo(200);
        assertThat(JsonPath.<String>read(scene.admin().get(SETTING).body(), "$.data.defaultAccess"))
                .isEqualTo("PUBLIC_READ");
    }
}
