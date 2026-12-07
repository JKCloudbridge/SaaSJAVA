package app.platform.publicapi.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.licensing.Entitlements;
import app.platform.sharedkernel.ActorId;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestApplication;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations.Organization;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The plan feature {@code integrations} and the switch of user applications gate registering and using applications for
 * people, apart from permission and licence (Sprint 31A, ADR-0302): the three mechanisms are asked separately and never
 * merged. With the switch off everything answers as if user applications did not exist; with the feature off the
 * management refuses and the authorization and token endpoints answer as for a client that does not exist; getting the
 * feature back brings the application back.
 */
@PlatformIntegrationTest
class UserAppEntitlementIT extends UserAppSupport {

    @Autowired
    private Entitlements entitlements;

    @Test
    void aPlanWithoutTheFeatureCannotRegisterAnApplicationForPeople() {
        Organization organization = organizationWithoutTheFeature();

        Response refused = adminOf(organization).postJson(CLIENTS, userAppBody("no-plan", ALL_SCOPES, true, false,
                CALLBACK));

        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.body()).contains("not part of this organization's plan");
    }

    @Test
    void anOverrideThatSwitchesTheFeatureOnLetsAnOrganizationOffThePlanUseOne() {
        Organization organization = organizationWithoutTheFeature();
        entitlements.override(organization.id(), FEATURE, true, ActorId.SYSTEM);
        TestBrowser admin = adminOf(organization);
        TestBrowser person = as(organization, memberWithAbilitiesAndMatrix(organization, admin,
                employeeMatrix("read")).member());

        Delegate delegate = authorise(organization, registerUserApp(admin, ALL_SCOPES), person, "records.read");

        assertThat(delegate.program().post(EMPLOYEE_RECORDS + "/query", "{}").status()).isEqualTo(200);
    }

    @Test
    void losingTheFeatureStopsTheFlowAtEveryStepAndGettingItBackBringsItBack() {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        TestBrowser person = as(organization, memberWithAbilitiesAndMatrix(organization, admin,
                employeeMatrix("read")).member());
        UserApp app = registerUserApp(admin, ALL_SCOPES);
        Challenge challenge = challenge();
        String pending = pendingOf(authorize(organization.host(), app, CALLBACK, "records.read", "s", challenge));

        entitlements.override(organization.id(), FEATURE, false, ActorId.SYSTEM);

        assertThat(readRequest(person, pending).status()).as("a request that waits").isEqualTo(404);
        assertThat(decide(person, pending, true).status()).isEqualTo(404);
        assertThat(authorize(organization.host(), app, CALLBACK, "records.read", "s", challenge()).header("Location")
                .orElse("")).doesNotContain("/oauth/authorize");
        assertThat(admin.get(CLIENTS).status()).as("the screens").isEqualTo(409);

        entitlements.override(organization.id(), FEATURE, null, ActorId.SYSTEM);

        assertThat(readRequest(person, pending).status()).as("the request was only held back").isEqualTo(200);
    }

    @Test
    void withTheSwitchOffEverythingAnswersAsIfUserApplicationsDidNotExist() {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        UserApp app = registerUserApp(admin, ALL_SCOPES);
        Registered machine = register(admin, ALL_SCOPES);

        try (TestApplication off = TestApplication.start("platform.identity.clients.user-apps.enabled=false")) {
            Caller onOff = caller(organization.host(), admin).onInstance(off.port());

            assertThat(onOff.post(CLIENTS, userAppBody("x", ALL_SCOPES, true, false, CALLBACK)).status())
                    .as("registering").isEqualTo(404);
            List<String> listed = JsonPath.read(onOff.get(CLIENTS).body(), "$.data[*].id");
            assertThat(listed).as("the list holds no user application").doesNotContain(app.id()).contains(machine.id());
            assertThat(onOff.get(CLIENTS + "/" + app.id()).status()).as("reading one").isEqualTo(404);
            assertThat(onOff.post(CLIENTS + "/" + app.id() + "/disable", "{}").status()).isEqualTo(404);
            assertThat(JsonPath.<Boolean>read(onOff.get(CLIENTS + "/catalogue").body(), "$.data.userApps")).isFalse();
            Response authorize = new app.platform.testsupport.TestHttp(off.port()).get(AUTHORIZE + "?"
                    + authorizeQuery(app.clientId(), CALLBACK, "records.read", "s", challenge()), "Host",
                    organization.host(), "X-Forwarded-For", freshSource());
            assertThat(authorize.header("Location").orElse("")).doesNotContain("/oauth/authorize");
            assertThat(new app.platform.testsupport.TestHttp(off.port()).post(TOKEN, "grant_type=authorization_code"
                    + "&code=x&code_verifier=" + challenge().verifier() + "&client_id=" + app.clientId(),
                    "Host", organization.host(), "X-Forwarded-For", freshSource(), "Authorization", "Basic "
                            + java.util.Base64.getEncoder().encodeToString((app.clientId() + ":" + app.secret())
                                    .getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                    "Content-Type", "application/x-www-form-urlencoded").status()).isEqualTo(401);
            assertThat(onOff.get(CLIENTS + "/catalogue").status()).isEqualTo(200);
        }
        assertThat(JsonPath.<String>read(read(admin, app.id()).body(), "$.data.app.kind")).as("nothing was lost")
                .isEqualTo("USER_APP");
    }

    @Test
    void theAbilityIsAskedBeforeThePlanSoAMemberWithoutItIsForbiddenAndNotToldAboutThePlan() {
        Organization organization = organizationWithoutTheFeature();
        TestBrowser admin = adminOf(organization);
        TestBrowser nobody = as(organization, memberWithAbilitiesAndMatrix(organization, admin, null).member());

        assertThat(nobody.postJson(CLIENTS, userAppBody("x", ALL_SCOPES, true, false, CALLBACK)).status())
                .isEqualTo(403);
    }

    @Test
    void aPersonWhoHoldsNoAbilityCanStillSeeAndRevokeTheirOwnAuthorisations() {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        TestBrowser person = as(organization, memberWithAbilitiesAndMatrix(organization, admin,
                employeeMatrix("read")).member());
        authorise(organization, registerUserApp(admin, ALL_SCOPES), person, "records.read");

        assertThat(person.get(AUTHORISED).status()).isEqualTo(200);
        assertThat(person.get(CLIENTS).status()).as("but not the management of applications").isEqualTo(403);
    }
}
