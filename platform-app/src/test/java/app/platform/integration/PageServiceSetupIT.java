package app.platform.integration;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.identity.Users;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations;
import app.platform.testsupport.TestOrganizations.Organization;
import app.platform.testsupport.TestSignIn;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/**
 * Who may set the page service up and how it is set up (CP1, ADR-0323): one for each organization; registered
 * switched off; switched on only after a signed test of the address as it stands; the address changes only while it is
 * off; the secret is shown once and replaced with an overlap; the pages that may use it; removal. Every endpoint is
 * decided by the abilities of the caller and by the plan feature, and the platform host and another organization see
 * nothing.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {
    "platform.page-service.deadline=3s",
    "platform.page-service.test.min-interval=1s"})
class PageServiceSetupIT extends PageServiceSupport {

    @Autowired
    private Users people;

    private PageServiceReceiver service;

    @BeforeEach
    void startService() {
        service = new PageServiceReceiver();
    }

    @AfterEach
    void stopService() {
        service.close();
    }

    private static String save(String address, long version) {
        return "{\"address\":\"" + address + "\",\"version\":" + version + "}";
    }

    // ---- who may ----

    @Test
    void aMemberWithoutTheAbilitiesAndAnOrganizationWithoutTheFeatureAreRefusedAndThePlatformHostSeesNothing() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        TestBrowser plain = TestOrganizations.signedIn(serverPort, organization.host(),
                TestOrganizations.join(people, organization.tenant(), false).person());
        Organization withoutFeature = TestOrganizations.create(people);
        TestBrowser noFeature = TestOrganizations.signedIn(serverPort, withoutFeature.host(),
                withoutFeature.admin().person());

        assertThat(plain.get(SERVICE).status()).isEqualTo(403);
        assertThat(plain.get(SERVICE + "/catalogue").status()).isEqualTo(403);
        assertThat(plain.postJson(SERVICE, save(service.address("/s"), 0)).status()).isEqualTo(403);
        assertThat(noFeature.get(SERVICE + "/catalogue").status()).isEqualTo(409);
        assertThat(admin.get(SERVICE).status()).as("none yet").isEqualTo(404);
        TestBrowser platform = TestOrganizations.signedIn(serverPort, TestSignIn.PLATFORM_HOST,
                app.platform.testsupport.TestUsers.create(people));
        assertThat(platform.get(SERVICE).status()).isEqualTo(404);
    }

    @Test
    void anotherOrganizationSeesNoServiceOfThisOne() {
        Organization first = organization();
        TestBrowser admin = adminOf(first);
        live(admin, service);

        Organization second = organization();
        TestBrowser other = adminOf(second);

        assertThat(admin.get(SERVICE).status()).isEqualTo(200);
        assertThat(other.get(SERVICE).status()).isEqualTo(404);
    }

    // ---- the life of the service ----

    @Test
    void theServiceIsRegisteredSwitchedOffWithItsSecretShownOnceAndThereIsOnlyOne() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);

        Response created = admin.postJson(SERVICE, save(service.address("/s"), 0));

        assertThat(created.status()).as(created.body()).isEqualTo(201);
        assertThat(JsonPath.<String>read(created.body(), "$.data.detail.state")).isEqualTo("DISABLED");
        assertThat(JsonPath.<String>read(created.body(), "$.data.secret")).startsWith("whsec_");
        assertThat(created.header("Cache-Control")).hasValueSatisfying(value -> assertThat(value).contains("no-store"));
        assertThat(admin.get(SERVICE).body()).doesNotContain("whsec_");
        assertThat(admin.postJson(SERVICE, save(service.address("/other"), 0)).status()).isEqualTo(409);
    }

    @Test
    void theServiceIsSwitchedOnOnlyAfterASignedTestOfTheAddressAsItStands() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        admin.postJson(SERVICE, save(service.address("/s"), 0));

        Response early = admin.postJson(SERVICE + "/enable", "{\"version\":" + version(admin) + "}");
        Response tested = admin.postJson(SERVICE + "/test", "{}");
        Response on = admin.postJson(SERVICE + "/enable", "{\"version\":" + version(admin) + "}");

        assertThat(early.status()).isEqualTo(409);
        assertThat(JsonPath.<Boolean>read(tested.body(), "$.data.passed")).as(tested.body()).isTrue();
        assertThat(on.status()).as(on.body()).isEqualTo(200);
        assertThat(JsonPath.<String>read(on.body(), "$.data.state")).isEqualTo("ACTIVE");
        assertThat(service.received()).hasSize(1);
        assertThat(service.received().get(0).text()).contains("\"type\":\"ping\"")
                .doesNotContain("\"page\"").doesNotContain("\"input\"");
    }

    @Test
    void aServiceThatAnswersWithAnErrorOrATextIsNotVerified() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        admin.postJson(SERVICE, save(service.address("/s"), 0));

        service.answer(500, "application/json", "{}");
        Response failed = admin.postJson(SERVICE + "/test", "{}");

        assertThat(JsonPath.<Boolean>read(failed.body(), "$.data.passed")).isFalse();
        assertThat(JsonPath.<Boolean>read(failed.body(), "$.data.verified")).isFalse();
        assertThat(admin.postJson(SERVICE + "/enable", "{\"version\":" + version(admin) + "}").status())
                .isEqualTo(409);
    }

    @Test
    void theAddressChangesOnlyWhileOffAndTheChangeVoidsTheTest() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        live(admin, service);

        Response whileOn = admin.request("PUT", SERVICE, save(service.address("/changed"), version(admin)));
        admin.postJson(SERVICE + "/disable", "{}");
        Response whileOff = admin.request("PUT", SERVICE, save(service.address("/changed"), version(admin)));
        Response enable = admin.postJson(SERVICE + "/enable", "{\"version\":" + version(admin) + "}");

        assertThat(whileOn.status()).isEqualTo(409);
        assertThat(whileOff.status()).as(whileOff.body()).isEqualTo(200);
        assertThat(JsonPath.<Boolean>read(whileOff.body(), "$.data.verified")).isFalse();
        assertThat(enable.status()).as("the test belonged to the old address").isEqualTo(409);
    }

    @Test
    void aStaleVersionIsAConflictAndAnAddressThatIsNotPublicIsRefused() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        admin.postJson(SERVICE, save(service.address("/s"), 0));
        admin.postJson(SERVICE + "/test", "{}");

        assertThat(admin.postJson(SERVICE + "/enable", "{\"version\":0}").status()).isEqualTo(409);
        Response privateAddress = admin.request("PUT", SERVICE, save("https://10.0.0.5/service", version(admin)));
        Response notSecure = admin.request("PUT", SERVICE, save("http://service.example.test/s", version(admin)));
        Response withUser = admin.request("PUT", SERVICE, save("https://user@service.example.test/s", version(admin)));
        assertThat(privateAddress.status()).isEqualTo(400);
        assertThat(notSecure.status()).isEqualTo(400);
        assertThat(withUser.status()).isEqualTo(400);
    }

    @Test
    void aServiceIsRemovedOnlyWhileOffAndAnotherCanBeMadeAfterwards() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        live(admin, service);

        assertThat(admin.request("DELETE", SERVICE, null).status()).isEqualTo(409);
        admin.postJson(SERVICE + "/disable", "{}");
        assertThat(admin.request("DELETE", SERVICE, null).status()).isEqualTo(204);
        assertThat(admin.get(SERVICE).status()).isEqualTo(404);
        assertThat(admin.postJson(SERVICE, save(service.address("/again"), 0)).status()).isEqualTo(201);
    }

    // ---- the secret ----

    @Test
    void aReplacedSecretSignsAlongsideTheOldOneForTheOverlapAndThenAloneAndAZeroOverlapEndsTheOldAtOnce() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        String page = page(admin, "Quotes");
        Live first = live(admin, service);

        Response rotated = admin.postJson(SERVICE + "/secret", "{\"overlapHours\":1}");
        String second = JsonPath.read(rotated.body(), "$.data.secret");
        assertThat(call(organization, tokenFor(admin, page), "/a", "{}").status()).isEqualTo(200);
        PageServiceReceiver.Received overlapping = service.calls().get(0);

        assertThat(PageServiceReceiver.verify(overlapping, first.secret(), 60)).as("the old secret").isTrue();
        assertThat(PageServiceReceiver.verify(overlapping, second, 60)).as("the new secret").isTrue();
        assertThat(JsonPath.<Number>read(rotated.body(), "$.data.detail.secretNumber").intValue()).isEqualTo(2);

        Response ended = admin.request("DELETE", SERVICE + "/secret/previous", null);
        assertThat(ended.status()).isEqualTo(200);
        service.clear();
        assertThat(call(organization, tokenFor(admin, page), "/a", "{}").status()).isEqualTo(200);
        PageServiceReceiver.Received alone = service.calls().get(0);
        assertThat(PageServiceReceiver.verify(alone, first.secret(), 60)).isFalse();
        assertThat(PageServiceReceiver.verify(alone, second, 60)).isTrue();

        String third = JsonPath.read(admin.postJson(SERVICE + "/secret", "{\"overlapHours\":0}").body(),
                "$.data.secret");
        service.clear();
        call(organization, tokenFor(admin, page), "/a", "{}");
        assertThat(PageServiceReceiver.verify(service.calls().get(0), second, 60)).isFalse();
        assertThat(PageServiceReceiver.verify(service.calls().get(0), third, 60)).isTrue();
    }

    @Test
    void anOverlapOverTheCeilingIsRefused() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        live(admin, service);

        assertThat(admin.postJson(SERVICE + "/secret", "{\"overlapHours\":25}").status()).isEqualTo(400);
        assertThat(admin.postJson(SERVICE + "/secret", "{\"overlapHours\":-1}").status()).isEqualTo(400);
    }

    // ---- what the screen draws ----

    @Test
    void theCatalogueListsThePagesAndTheBoundsAndTheViewShowsTheLastFailureInTheWordsOfThePlatform() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        String page = page(admin, "Quotes");
        live(admin, service);

        Response catalogue = admin.get(SERVICE + "/catalogue");
        assertThat(JsonPath.<Integer>read(catalogue.body(), "$.data.deadlineSeconds")).isEqualTo(3);
        assertThat(JsonPath.<String>read(catalogue.body(), "$.data.pages[0].apiName")).isEqualTo(page);
        assertThat(JsonPath.<Boolean>read(catalogue.body(), "$.data.pages[0].allowed")).isTrue();

        service.answer(500, "application/json", "{\"detail\":\"secret words\"}");
        call(organization, tokenFor(admin, page), "/a", "{}");
        Response view = admin.get(SERVICE);

        assertThat(JsonPath.<String>read(view.body(), "$.data.lastFailureReason")).isEqualTo("service_failed");
        assertThat(JsonPath.<String>read(view.body(), "$.data.lastFailureWords")).contains("reported an error");
        assertThat(view.body()).doesNotContain("secret words");
    }
}
