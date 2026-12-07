package app.platform.publicapi.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.identity.PlatformRole;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations.Organization;
import app.platform.testsupport.TestPlatform;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Every endpoint of the consent screen and of the person's list, by every kind of caller (Sprint 31A, ADR-0299,
 * ADR-0300): the person, another person of the organization, a person of another organization, a forged host, a
 * platform
 * administrator, nobody signed in, the token of an application of either kind, and a person who is not a member. The
 * one-time identifier of a request is a handle that works only on the host it was made on; what a person authorised is
 * theirs alone.
 */
@PlatformIntegrationTest
class ConsentAccessIT extends UserAppSupport {

    private record World(Organization organization, TestBrowser admin, TestBrowser person, UserApp app,
            String pending) {
    }

    private World world() {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        TestBrowser person = as(organization, memberWithAbilitiesAndMatrix(organization, admin,
                employeeMatrix("read")).member());
        UserApp app = registerUserApp(admin, READ_ONLY);
        String pending = pendingOf(authorize(organization.host(), app, CALLBACK, "records.read", "s", challenge()));
        return new World(organization, admin, person, app, pending);
    }

    private static String consentOf(TestBrowser person) {
        return JsonPath.read(person.get(AUTHORISED).body(), "$.data[0].id");
    }

    @Test
    void thePersonReadsAnswersListsAndRevokesTheirOwn() {
        World w = world();

        assertThat(readRequest(w.person(), w.pending()).status()).isEqualTo(200);
        assertThat(decide(w.person(), w.pending(), true).status()).isEqualTo(200);
        assertThat(w.person().get(AUTHORISED).status()).isEqualTo(200);
        String consent = consentOf(w.person());
        assertThat(w.person().postJson(AUTHORISED + "/" + consent + "/revoke", "{}").status()).isEqualTo(200);
        assertThat(w.person().postJson(AUTHORISED + "/" + consent + "/revoke", "{}").status())
                .as("an ended authorisation answers like an unknown one").isEqualTo(404);
    }

    @Test
    void anotherPersonOfTheOrganizationSeesOnlyTheirOwnListAndCannotTakeBackSomeoneElsesConsent() {
        World w = world();
        TestBrowser other = as(w.organization(), memberWithAbilitiesAndMatrix(w.organization(), w.admin(), null)
                .member());
        decide(w.person(), w.pending(), true);

        assertThat(JsonPath.<List<?>>read(other.get(AUTHORISED).body(), "$.data")).isEmpty();
        assertThat(other.postJson(AUTHORISED + "/" + consentOf(w.person()) + "/revoke", "{}").status()).isEqualTo(404);
        assertThat(other.postJson(AUTHORISED + "/" + UUID.randomUUID() + "/revoke", "{}").status()).isEqualTo(404);
        assertThat(JsonPath.<List<?>>read(w.person().get(AUTHORISED).body(), "$.data")).hasSize(1);
    }

    @Test
    void thePendingIdentifierIsAHandleSoAnotherMemberWhoHoldsItAnswersForThemselvesAndNobodyElse() {
        World w = world();
        TestBrowser other = as(w.organization(), memberWithAbilitiesAndMatrix(w.organization(), w.admin(), null)
                .member());

        Response answered = decide(other, w.pending(), true);

        assertThat(answered.status()).isEqualTo(200);
        assertThat(JsonPath.<List<?>>read(other.get(AUTHORISED).body(), "$.data")).as("their own consent").hasSize(1);
        assertThat(JsonPath.<List<?>>read(w.person().get(AUTHORISED).body(), "$.data")).as("not the other's").isEmpty();
    }

    @Test
    void aPersonOfAnotherOrganizationCannotReadOrAnswerARequestAndCannotUseTheirSessionHere() {
        World w = world();
        Organization other = organizationWithClients();
        TestBrowser theirs = adminOf(other);
        decide(w.person(), w.pending(), true);
        String consent = consentOf(w.person());

        assertThat(readRequest(theirs, w.pending()).status()).isEqualTo(404);
        assertThat(decide(theirs, w.pending(), true).status()).isEqualTo(404);
        assertThat(theirs.postJson(AUTHORISED + "/" + consent + "/revoke", "{}").status()).isEqualTo(404);
        assertThat(JsonPath.<List<?>>read(theirs.get(AUTHORISED).body(), "$.data")).isEmpty();

        TestBrowser replayed = new TestBrowser(port, w.organization().host());
        replayed.put("platform_at", theirs.cookie("platform_at").orElseThrow());
        assertThat(readRequest(replayed, w.pending()).status()).as("their session on this host").isEqualTo(401);
        assertThat(replayed.get(AUTHORISED).status()).isEqualTo(401);
    }

    @Test
    void aForgedHostOrTenantHeaderChangesNothing() {
        World w = world();
        Organization other = organizationWithClients();
        newEmployee(administrator(other), "Theirs", "Sales");

        Response read = w.person().postJson(REQUESTS + "/read", "{\"request\":\"" + w.pending() + "\"}",
                "X-Forwarded-Host", other.host(), "X-Tenant-Id", other.id().value().toString());
        Response list = w.person().get(AUTHORISED, "X-Forwarded-Host", other.host());

        assertThat(read.status()).as("still the organization the host names").isEqualTo(200);
        assertThat(list.status()).isEqualTo(200);
        assertThat(JsonPath.<String>read(read.body(), "$.data.applicationName")).isNotBlank();
    }

    @Test
    void aPlatformAdministratorHasNoDoorHere() {
        World w = world();
        TestBrowser platformAdmin = TestPlatform.signedIn(port, TestPlatform.person(users,
                PlatformRole.PLATFORM_ADMIN));

        List<Response> answers = List.of(readRequest(platformAdmin, w.pending()),
                decide(platformAdmin, w.pending(), true), platformAdmin.get(AUTHORISED),
                platformAdmin.postJson(AUTHORISED + "/" + UUID.randomUUID() + "/revoke", "{}"));
        for (Response answer : answers) {
            assertThat(answer.status()).as(answer.body()).isIn(403, 404);
        }
        assertThat(readRequest(w.person(), w.pending()).status()).as("the request was not touched").isEqualTo(200);
    }

    @Test
    void nobodySignedInCanDoAnything() {
        World w = world();
        TestBrowser nobody = new TestBrowser(port, w.organization().host());

        assertThat(readRequest(nobody, w.pending()).status()).isEqualTo(401);
        assertThat(decide(nobody, w.pending(), true).status()).isEqualTo(401);
        assertThat(nobody.get(AUTHORISED).status()).isEqualTo(401);
        assertThat(nobody.postJson(AUTHORISED + "/" + UUID.randomUUID() + "/revoke", "{}").status()).isEqualTo(401);
    }

    @Test
    void theTokenOfAnApplicationOfEitherKindCannotUseAnyOfThem() {
        World w = world();
        Registered machine = register(w.admin(), ALL_SCOPES);
        Caller machineCaller = clientCaller(w.organization(), machine);
        Delegate delegate = authorise(w.organization(), registerUserApp(w.admin(), READ_ONLY), w.person(),
                "records.read");

        for (Caller program : List.of(machineCaller, delegate.program())) {
            assertThat(program.post(REQUESTS + "/read", "{\"request\":\"" + w.pending() + "\"}").status())
                    .isEqualTo(403);
            assertThat(program.post(REQUESTS + "/decide", "{\"request\":\"" + w.pending() + "\",\"allow\":true}")
                    .status()).isEqualTo(403);
            assertThat(program.get(AUTHORISED).status()).isEqualTo(403);
            assertThat(program.post(AUTHORISED + "/" + UUID.randomUUID() + "/revoke", "{}").status()).isEqualTo(403);
        }
    }

    @Test
    void aPersonWhoIsNotAMemberHasNoSessionOnThisHostSoNothingAnswers() {
        World w = world();
        TestBrowser outsider = new TestBrowser(port, w.organization().host());

        assertThat(readRequest(outsider, w.pending()).status()).isEqualTo(401);
        assertThat(outsider.get(AUTHORISED).status()).isEqualTo(401);
        assertThat(w.person().get(AUTHORISED).status()).isEqualTo(200);
    }

    @Test
    void aStateChangingCallWithoutTheForgeryTokenIsRefused() {
        World w = world();

        Response withoutToken = new app.platform.testsupport.TestHttp(port).post(REQUESTS + "/decide",
                "{\"request\":\"" + w.pending() + "\",\"allow\":true}", "Host", w.organization().host(),
                "Content-Type", "application/json", "Cookie", "platform_at=" + w.person().cookie("platform_at")
                        .orElseThrow());

        assertThat(withoutToken.status()).as("a cookie alone never answers a consent question").isEqualTo(403);
        assertThat(readRequest(w.person(), w.pending()).status()).as("the request is still open").isEqualTo(200);
    }

    @Test
    void whenApplicationsForPeopleAreSwitchedOffEveryEndpointAnswersNotFound() {
        World w = world();

        try (app.platform.testsupport.TestApplication off = app.platform.testsupport.TestApplication.start(
                "platform.identity.clients.user-apps.enabled=false")) {
            Caller onOff = caller(w.organization().host(), w.person()).onInstance(off.port());
            assertThat(onOff.post(REQUESTS + "/read", "{\"request\":\"" + w.pending() + "\"}").status()).isEqualTo(404);
            assertThat(onOff.get(AUTHORISED).status()).isEqualTo(404);
            Caller admin = caller(w.organization().host(), w.admin()).onInstance(off.port());
            assertThat(admin.post(CLIENTS, userAppBody("off", READ_ONLY, true, false, CALLBACK)).status())
                    .as("registering one").isEqualTo(404);
            assertThat(admin.post(CLIENTS, registerBody("machine-still-fine", ALL_SCOPES, null, null)).status())
                    .as("the organization's own software is not part of that switch").isEqualTo(201);
        }
    }
}
