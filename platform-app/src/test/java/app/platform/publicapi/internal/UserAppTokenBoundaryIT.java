package app.platform.publicapi.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations.Organization;
import app.platform.testsupport.TestSignIn;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * The token of a user application reaches the public API and nothing else (Sprint 31A, ADR-0301), proved by walking
 * every mapped endpoint of the internal interface as Sprint 31 does for a machine application. The application is
 * third-party code: it cannot register applications, answer a consent question for a person, read or take back what a
 * person authorised, or reach the platform host or another organization. The token is bound to the host of the
 * organization it was made on.
 */
@PlatformIntegrationTest
class UserAppTokenBoundaryIT extends UserAppSupport {

    @Autowired
    private RequestMappingHandlerMapping mappings;

    private record Endpoint(String method, String path) {

        String key() {
            return method + " " + path;
        }
    }

    private List<Endpoint> internalEndpoints() {
        Set<String> seen = new TreeSet<>();
        List<Endpoint> found = new ArrayList<>();
        for (RequestMappingInfo info : mappings.getHandlerMethods().keySet()) {
            if (info.getPathPatternsCondition() == null) {
                continue;
            }
            for (var pattern : info.getPathPatternsCondition().getPatterns()) {
                String path = pattern.getPatternString().replaceAll("\\{[^}]+}", "x");
                if (!path.startsWith("/api/v1/")) {
                    continue;
                }
                Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
                if (methods.isEmpty()) {
                    methods = Set.of(RequestMethod.GET);
                }
                for (RequestMethod method : methods) {
                    Endpoint endpoint = new Endpoint(method.name(), path);
                    if (seen.add(endpoint.key())) {
                        found.add(endpoint);
                    }
                }
            }
        }
        return found;
    }

    private Delegate delegate(Organization organization) {
        TestBrowser admin = adminOf(organization);
        TestBrowser person = as(organization, memberWithAbilitiesAndMatrix(organization, admin,
                employeeMatrix("read", "create")).member());
        return authorise(organization, registerUserApp(admin, ALL_SCOPES), person,
                "objects.read records.read records.write");
    }

    @Test
    void everyMappedEndpointOfTheInternalInterfaceRefusesTheTokenOfAUserApplication() {
        Organization organization = organizationWithClients();
        Delegate delegate = delegate(organization);
        List<Endpoint> all = internalEndpoints();
        assertThat(all).as("the walk found the endpoints, the consent ones among them").hasSizeGreaterThan(100);
        assertThat(all.stream().map(Endpoint::path)).contains(REQUESTS + "/read", REQUESTS + "/decide", AUTHORISED);

        List<String> reached = new ArrayList<>();
        for (Endpoint endpoint : all) {
            Response answer = delegate.program().request(endpoint.method(), endpoint.path(), "{}");
            if (answer.status() != 403) {
                reached.add(endpoint.key() + " answered " + answer.status());
            }
        }

        assertThat(reached).as("a user application's token is refused with 403 everywhere but the public API")
                .isEmpty();
    }

    @Test
    void theSamePersonsOwnSessionIsNotRefusedAtTheConsentAddressesSoTheRuleIsAboutTheApplication() {
        Organization organization = organizationWithClients();
        Delegate delegate = delegate(organization);

        assertThat(delegate.person().get(AUTHORISED).status()).isEqualTo(200);
        assertThat(delegate.program().get(AUTHORISED).status()).isEqualTo(403);
    }

    @Test
    void anApplicationCannotAnswerAConsentQuestionForAPersonOrSeeOrRevokeWhatTheyAuthorised() {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        Delegate delegate = delegate(organization);
        TestBrowser other = as(organization, memberWithAbilitiesAndMatrix(organization, admin,
                employeeMatrix("read")).member());
        String pending = pendingOf(authorize(organization.host(), delegate.app(), CALLBACK, "records.read", "s",
                challenge()));

        assertThat(delegate.program().post(REQUESTS + "/read", "{\"request\":\"" + pending + "\"}").status())
                .isEqualTo(403);
        assertThat(delegate.program().post(REQUESTS + "/decide", "{\"request\":\"" + pending + "\",\"allow\":true}")
                .status()).isEqualTo(403);
        assertThat(delegate.program().get(AUTHORISED).status()).isEqualTo(403);
        assertThat(delegate.program().post(AUTHORISED + "/00000000-0000-4000-8000-000000000000/revoke", "{}").status())
                .isEqualTo(403);
        assertThat(readRequest(other, pending).status()).as("the request is still open for a person").isEqualTo(200);
    }

    @Test
    void aUserApplicationCannotRegisterChangeOrRemoveApplications() {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        Delegate delegate = delegate(organization);
        Registered other = register(admin, ALL_SCOPES);

        assertThat(delegate.program().post(CLIENTS, registerBody("by-software", ALL_SCOPES, null, null)).status())
                .isEqualTo(403);
        assertThat(delegate.program().get(CLIENTS).status()).isEqualTo(403);
        assertThat(delegate.program().delete(CLIENTS + "/" + other.id()).status()).isEqualTo(403);
        assertThat(delegate.program().delete(CLIENTS + "/" + delegate.app().id()).status()).isEqualTo(403);
        assertThat(read(admin, delegate.app().id()).status()).as("it still exists").isEqualTo(200);
    }

    @Test
    void theTokenOfAUserApplicationDoesNotWorkOnThePlatformHostOrOnAnotherOrganizationsHost() {
        Organization mine = organizationWithClients();
        Organization other = organizationWithClients();
        Delegate delegate = delegate(mine);

        Response onPlatformHost = delegate.program().onHost(TestSignIn.PLATFORM_HOST).get(OBJECTS);
        Response onOtherHost = delegate.program().onHost(other.host()).get(OBJECTS);

        assertThat(onPlatformHost.status()).isIn(401, 403, 404);
        assertThat(onOtherHost.status()).isEqualTo(401);
        assertThat(delegate.program().onHost(other.host()).get("/api/v1/members").status()).isEqualTo(401);
        assertThat(delegate.program().get(OBJECTS).status()).isEqualTo(200);
    }

    @Test
    void forgedTenantHeadersChangeNothingForAUserApplication() {
        Organization mine = organizationWithClients();
        Organization other = organizationWithClients();
        newEmployee(administrator(other), "Theirs", "Sales");
        Delegate delegate = delegate(mine);
        Caller forged = delegate.program().withHeaders("X-Tenant-Id", other.id().value().toString(),
                "X-Forwarded-Host", other.host(), "X-Organization", other.tenant().slug());

        Response records = forged.post(EMPLOYEE_RECORDS + "/query", "{}");

        assertThat(records.status()).isEqualTo(200);
        assertThat(records.body()).as("none of the other organization's records").doesNotContain("Theirs");
    }

    @Test
    void theAuthorizationAndTokenEndpointsOfAnotherOrganizationDoNotKnowTheApplication() {
        Organization mine = organizationWithClients();
        Organization other = organizationWithClients();
        UserApp app = registerUserApp(adminOf(mine), READ_ONLY);

        Response onOther = authorize(other.host(), app, CALLBACK, "records.read", "s", challenge());
        Response onPlatform = authorize(TestSignIn.PLATFORM_HOST, app, CALLBACK, "records.read", "s", challenge());

        assertThat(onOther.header("Location").orElse("")).doesNotContain("/oauth/authorize");
        assertThat(onPlatform.header("Location").orElse("")).doesNotContain("/oauth/authorize");
        assertInvalidClient(tokenRequest(other.host(), app.clientId(), app.secret(), null));
    }

    @Test
    void theTokenOfAUserApplicationIsNotAcceptedWhenSentOnlyAsACookie() {
        Organization organization = organizationWithClients();
        Delegate delegate = delegate(organization);

        Response viaCookie = delegate.program().withToken(null).get(OBJECTS, "Cookie",
                "platform_at=" + delegate.program().token());

        assertThat(viaCookie.status()).isEqualTo(401);
    }

    @Test
    void aClientOfOneKindCannotUseTheOthersFlow() {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        UserApp userApp = registerUserApp(admin, READ_ONLY);
        Registered machine = register(admin, ALL_SCOPES);

        Response userAppAsksForCredentials = tokenRequest(organization.host(), userApp.clientId(), userApp.secret(),
                null);
        TestBrowser person = as(organization, memberWithAbilitiesAndMatrix(organization, admin,
                employeeMatrix("read")).member());
        Challenge challenge = challenge();
        String pending = pendingOf(authorize(organization.host(), userApp, CALLBACK, "records.read", "s", challenge));
        String code = param(redirectOf(decide(person, pending, true)), "code");
        String basic = java.util.Base64.getEncoder().encodeToString((machine.clientId() + ":" + machine.secret())
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Response machineAsksForCode = new app.platform.testsupport.TestHttp(port).post(TOKEN,
                "grant_type=authorization_code&code=" + enc(code) + "&redirect_uri=" + enc(CALLBACK)
                        + "&code_verifier=" + challenge.verifier(), "Host", organization.host(), "X-Forwarded-For",
                freshSource(), "Authorization", "Basic " + basic, "Content-Type",
                "application/x-www-form-urlencoded");

        assertInvalidClient(userAppAsksForCredentials);
        assertInvalidClient(machineAsksForCode);
    }
}
