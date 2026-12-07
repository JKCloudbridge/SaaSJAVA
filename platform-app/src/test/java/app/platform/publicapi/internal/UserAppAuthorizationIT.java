package app.platform.publicapi.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations.Organization;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The exit test of Sprint 31A (ADR-0296 to ADR-0303): an administrator registers an application for people, a person is
 * sent to consent from another site, allows, the application exchanges the code with its verifier, calls the public API
 * as that person, refreshes, and when the person revokes the next request fails at once. Both kinds of client are run:
 * a confidential one that sends its secret and a public one that proves itself with PKCE alone.
 */
@PlatformIntegrationTest
class UserAppAuthorizationIT extends UserAppSupport {

    private record World(Organization organization, TestBrowser admin, TestBrowser person) {
    }

    private World world() {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        Integrator who = memberWithAbilitiesAndMatrix(organization, admin, employeeMatrix("read"));
        return new World(organization, admin, as(organization, who.member()));
    }

    @Test
    void anApplicationForPeopleIsRegisteredAPersonAuthorisesItItActsForThemAndTheyTakeItBack() {
        World w = world();
        UserApp app = registerUserApp(w.admin(), ALL_SCOPES);
        newEmployee(administrator(w.organization()), "Seen by software", "Sales");

        Response registered = read(w.admin(), app.id());
        assertThat(app.clientId()).matches("ua_[A-Za-z0-9]{24}");
        assertThat(app.secret()).startsWith("cs_");
        assertThat(JsonPath.<String>read(registered.body(), "$.data.app.kind")).isEqualTo("USER_APP");
        assertThat(JsonPath.<Integer>read(registered.body(), "$.data.app.authorisedBy")).isZero();
        assertThat(JsonPath.<Object>read(registered.body(), "$.data.app.actsAs"))
                .as("it acts as nobody in particular").isNull();
        assertThat(JsonPath.<List<String>>read(registered.body(), "$.data.app.redirectUris")).contains(CALLBACK);

        // 1. The person arrives from the application's site: no cookie, so the platform only keeps the request.
        Challenge challenge = challenge();
        String pending = pendingOf(authorize(w.organization().host(), app, CALLBACK, "objects.read records.read",
                "state-1", challenge));

        // 2. The consent page asks the server what is asked; it needs the person's own session.
        TestBrowser nobody = new TestBrowser(port, w.organization().host());
        assertThat(readRequest(nobody, pending).status()).as("not signed in").isEqualTo(401);
        Response asked = readRequest(w.person(), pending);
        assertThat(asked.status()).as(asked.body()).isEqualTo(200);
        assertThat(asked.header("Cache-Control").orElse("")).contains("no-store");
        assertThat(JsonPath.<String>read(asked.body(), "$.data.redirectHost")).isEqualTo("app.example.test");
        assertThat(JsonPath.<Boolean>read(asked.body(), "$.data.alreadyAllowed"))
                .as("never skipped, even the first time").isFalse();
        assertThat(JsonPath.<List<String>>read(asked.body(), "$.data.scopes[*].key")).containsExactly("objects.read",
                "records.read");
        assertThat(JsonPath.<String>read(asked.body(), "$.data.actingNote")).contains("act as you");

        // 3. The person allows; the application is sent back to its registered address with a code and its own state.
        String back = redirectOf(decide(w.person(), pending, true));
        assertThat(back).startsWith(CALLBACK + "?");
        assertThat(param(back, "state")).isEqualTo("state-1");
        String code = param(back, "code");

        // 4. The application exchanges the code; a wrong verifier fails, the right one works.
        assertThat(exchange(w.organization().host(), app, code, challenge().verifier(), CALLBACK).status())
                .as("a wrong verifier").isEqualTo(400);
        Response token = exchange(w.organization().host(), app, code, challenge.verifier(), CALLBACK);
        assertThat(token.status()).as(token.body()).isEqualTo(200);
        assertThat(token.body()).contains("refresh_token");
        assertThat(scopesOf(token)).containsExactlyInAnyOrder("objects.read", "records.read");

        // 5. The application acts as the person: what the person may read and nothing the scopes leave out.
        Caller program = new Caller(port, w.organization().host(), accessToken(token), null);
        Response query = program.post(EMPLOYEE_RECORDS + "/query", "{}");
        assertThat(query.status()).as(query.body()).isEqualTo(200);
        assertThat(JsonPath.<List<?>>read(query.body(), "$.data")).hasSize(1);
        assertThat(program.post(EMPLOYEE_RECORDS, createBody("{\"name__c\":\"x\"}")).status())
                .as("a scope that was not agreed").isEqualTo(403);
        assertThat(JsonPath.<Integer>read(read(w.admin(), app.id()).body(), "$.data.app.authorisedBy")).isEqualTo(1);

        // 6. The person's list shows it; refreshing replaces both tokens.
        Response list = w.person().get(AUTHORISED);
        assertThat(JsonPath.<List<String>>read(list.body(), "$.data[*].name")).hasSize(1);
        String refresh = JsonPath.read(token.body(), "$.refresh_token");
        Response refreshed = refresh(w.organization().host(), app, refresh);
        assertThat(refreshed.status()).as(refreshed.body()).isEqualTo(200);
        Caller renewed = program.withToken(accessToken(refreshed));
        assertThat(renewed.post(EMPLOYEE_RECORDS + "/query", "{}").status()).isEqualTo(200);

        // 7. The person takes it back: every token of it ends at once.
        String consent = JsonPath.read(list.body(), "$.data[0].id");
        assertThat(w.person().postJson(AUTHORISED + "/" + consent + "/revoke", "{}").status()).isEqualTo(200);
        assertThat(renewed.post(EMPLOYEE_RECORDS + "/query", "{}").status()).isEqualTo(401);
        assertThat(program.post(EMPLOYEE_RECORDS + "/query", "{}").status()).isEqualTo(401);
        assertThat(refresh(w.organization().host(), app, JsonPath.read(refreshed.body(), "$.refresh_token")).status())
                .as("and so does the refresh token").isEqualTo(400);
        assertThat(JsonPath.<List<?>>read(w.person().get(AUTHORISED).body(), "$.data")).isEmpty();
        assertThat(JsonPath.<Integer>read(read(w.admin(), app.id()).body(), "$.data.app.authorisedBy")).isZero();
    }

    @Test
    void aPublicApplicationProvesItselfWithPkceAloneAndIsGivenARefreshTokenThatRotates() {
        World w = world();
        UserApp app = registerUserApp(w.admin(), READ_ONLY, false, true, CALLBACK);

        Delegate delegate = authorise(w.organization(), app, w.person(), "records.read");

        assertThat(app.secret()).isNull();
        assertThat(delegate.refreshToken()).as("a public client that was allowed one").isNotNull();
        assertThat(delegate.program().post(EMPLOYEE_RECORDS + "/query", "{}").status()).isEqualTo(200);
        Response first = delegate.refreshNow(delegate.refreshToken());
        assertThat(first.status()).as(first.body()).isEqualTo(200);
        assertThat((String) JsonPath.read(first.body(), "$.refresh_token")).isNotEqualTo(delegate.refreshToken());
        assertThat(delegate.refreshNow(JsonPath.read(first.body(), "$.refresh_token")).status()).isEqualTo(200);
    }

    @Test
    void aPublicApplicationThatWasNotAllowedRefreshTokensIsGivenNone() {
        World w = world();
        UserApp app = registerUserApp(w.admin(), READ_ONLY, false, false, CALLBACK);

        Delegate delegate = authorise(w.organization(), app, w.person(), "records.read");

        assertThat(delegate.refreshToken()).isNull();
        assertThat(delegate.program().post(EMPLOYEE_RECORDS + "/query", "{}").status()).isEqualTo(200);
    }

    @Test
    void denyingSendsAccessDeniedToTheRegisteredAddressAndMakesNoConsentAndNoCode() {
        World w = world();
        UserApp app = registerUserApp(w.admin(), READ_ONLY);
        String pending = pendingOf(authorize(w.organization().host(), app, CALLBACK, "records.read", "state-d",
                challenge()));

        Response denied = decide(w.person(), pending, false);

        String back = redirectOf(denied);
        assertThat(back).startsWith(CALLBACK + "?");
        assertThat(param(back, "error")).isEqualTo("access_denied");
        assertThat(param(back, "state")).isEqualTo("state-d");
        assertThat(param(back, "code")).isNull();
        assertThat(JsonPath.<List<?>>read(w.person().get(AUTHORISED).body(), "$.data")).isEmpty();
        assertThat(decide(w.person(), pending, true).status()).as("the first answer wins").isEqualTo(404);
    }

    @Test
    void aSecondAuthorisationForTheSameScopesIsSilentAndAnApplicationThatAsksForMoreIsAskedAgain() {
        World w = world();
        UserApp app = registerUserApp(w.admin(), ALL_SCOPES);
        authorise(w.organization(), app, w.person(), "records.read");

        String same = pendingOf(authorize(w.organization().host(), app, CALLBACK, "records.read", "s2", challenge()));
        Response sameView = readRequest(w.person(), same);
        assertThat(JsonPath.<Boolean>read(sameView.body(), "$.data.alreadyAllowed")).as("remembered").isTrue();
        assertThat(redirectOf(decide(w.person(), same, true))).contains("code=");

        String more = pendingOf(authorize(w.organization().host(), app, CALLBACK, "objects.read records.read", "s3",
                challenge()));
        Response moreView = readRequest(w.person(), more);
        assertThat(JsonPath.<Boolean>read(moreView.body(), "$.data.alreadyAllowed")).as("asked again for more")
                .isFalse();
        assertThat(JsonPath.<List<Boolean>>read(moreView.body(), "$.data.scopes[*].added")).containsExactly(true,
                false);
        decide(w.person(), more, true);

        String narrower = pendingOf(authorize(w.organization().host(), app, CALLBACK, "records.read", "s4",
                challenge()));
        assertThat(JsonPath.<Boolean>read(readRequest(w.person(), narrower).body(), "$.data.alreadyAllowed")).isTrue();
        assertThat(JsonPath.<List<String>>read(w.person().get(AUTHORISED).body(), "$.data[*].id")).hasSize(1);
    }

    @Test
    void theAdministratorWhoRegisteredAnApplicationIsAskedLikeEveryoneElse() {
        World w = world();
        UserApp app = registerUserApp(w.admin(), READ_ONLY);
        String pending = pendingOf(authorize(w.organization().host(), app, CALLBACK, "records.read", "s", challenge()));

        Response view = readRequest(w.admin(), pending);

        assertThat(JsonPath.<Boolean>read(view.body(), "$.data.alreadyAllowed")).isFalse();
    }

    @Test
    void aNativeApplicationMayUseAnyPortOnItsLoopbackAddress() {
        World w = world();
        UserApp app = registerUserApp(w.admin(), READ_ONLY, false, false, LOOPBACK);
        Challenge challenge = challenge();
        String redirect = "http://127.0.0.1:53211/cb";
        String pending = pendingOf(authorize(w.organization().host(), app, redirect, "records.read", "s", challenge));

        String back = redirectOf(decide(w.person(), pending, true));

        assertThat(back).startsWith(redirect + "?");
        assertThat(exchange(w.organization().host(), app, param(back, "code"), challenge.verifier(), redirect).status())
                .isEqualTo(200);
    }

    @Test
    void theApplicationSeesNothingOfTheAnswerExceptTheCodeAndItsOwnState() {
        World w = world();
        UserApp app = registerUserApp(w.admin(), READ_ONLY);
        String pending = pendingOf(authorize(w.organization().host(), app, CALLBACK, "records.read", "mine",
                challenge()));

        String back = redirectOf(decide(w.person(), pending, true));

        assertThat(back).doesNotContain(pending);
        assertThat(java.net.URI.create(back).getRawQuery().split("&")).hasSize(2);
        assertThat(java.net.URI.create(back).getRawFragment()).isNull();
    }
}
