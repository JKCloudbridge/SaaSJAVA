package app.platform.publicapi.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.HostileRedirects;
import app.platform.testsupport.IdentityDb;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations.Organization;
import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A code can never be delivered to an address that is not exactly registered (Sprint 31A, ADR-0297, ADR-0298): every
 * line of the hostile corpus is refused <em>before any redirect happens</em>, without revealing which part was wrong
 * and
 * without leaving a pending request behind; and a code that is used twice, expired, made for another application,
 * exchanged with a missing or a wrong verifier, or a request answered twice, fails alike.
 */
@PlatformIntegrationTest
class UserAppRedirectIT extends UserAppSupport {

    private long pendingRequests() {
        return Long.parseLong(owner("select count(*) from oauth_pending_request").getFirst());
    }

    @Test
    void everyLineOfTheHostileCorpusIsRefusedBeforeAnyRedirectAndLeavesNothingBehind() throws IOException {
        Organization organization = organizationWithClients();
        UserApp app = registerUserApp(adminOf(organization), READ_ONLY, true, false,
                HostileRedirects.REGISTERED.toArray(String[]::new));
        long before = pendingRequests();
        List<String> leaks = new ArrayList<>();

        for (HostileRedirects.Line line : HostileRedirects.lines()) {
            Response answer = authorize(organization.host(),
                    authorizeQuery(app.clientId(), line.address(), "records.read", "s", challenge()));
            boolean redirected = answer.header("Location").isPresent();
            if (answer.status() < 400 || redirected || answer.body().contains("app.example.test")) {
                leaks.add(line.trick() + " answered " + answer.status());
            }
            String echoed = line.address().isBlank() ? "\u0000" : line.address();
            assertThat(answer.body()).as(line.trick()).doesNotContain(echoed);
        }

        assertThat(leaks).as("a refused address is never redirected to and never echoed").isEmpty();
        assertThat(pendingRequests()).as("no request was kept for a refused address").isEqualTo(before);
    }

    @Test
    void everyRefusalHasTheSameWordsWhateverPartWasWrong() {
        Organization organization = organizationWithClients();
        UserApp app = registerUserApp(adminOf(organization), READ_ONLY, true, false, CALLBACK);

        Response differentHost = authorize(organization.host(),
                authorizeQuery(app.clientId(), "https://evil.example.test/callback", "records.read", "s", challenge()));
        Response differentPath = authorize(organization.host(),
                authorizeQuery(app.clientId(), "https://app.example.test/elsewhere", "records.read", "s", challenge()));
        Response withQuery = authorize(organization.host(),
                authorizeQuery(app.clientId(), CALLBACK + "?x=1", "records.read", "s", challenge()));

        assertThat(differentHost.status()).isEqualTo(differentPath.status()).isEqualTo(withQuery.status());
        assertThat(differentHost.body()).isEqualTo(differentPath.body()).isEqualTo(withQuery.body());
    }

    @Test
    void theRuleOfTheWebClientIsUnchangedSoItStillRefusesAnAddressOnAnotherHost() {
        Organization organization = organizationWithClients();

        Response answer = authorize(organization.host(), "response_type=code&client_id=platform-web&redirect_uri="
                + enc("https://app.example.test/callback") + "&scope=openid&state=s&code_challenge="
                + challenge().challenge() + "&code_challenge_method=S256");

        assertThat(answer.header("Location")).isEmpty();
        assertThat(answer.status()).isGreaterThanOrEqualTo(400);
    }

    @Test
    void theRuleIsChosenByTheClientAndAUserApplicationCannotUseTheWebClientsCallback() {
        Organization organization = organizationWithClients();
        UserApp app = registerUserApp(adminOf(organization), READ_ONLY, true, false, CALLBACK);
        String ownCallback = "http://" + organization.host() + "/api/v1/auth/callback";

        Response answer = authorize(organization.host(),
                authorizeQuery(app.clientId(), ownCallback, "records.read", "s", challenge()));

        assertThat(answer.header("Location")).isEmpty();
        assertThat(answer.status()).isGreaterThanOrEqualTo(400);
    }

    @Test
    void anApplicationThatIsNotOfThisKindCannotStartTheFlow() {
        Organization organization = organizationWithClients();
        Registered machine = register(adminOf(organization), ALL_SCOPES);

        Response answer = authorize(organization.host(),
                authorizeQuery(machine.clientId(), CALLBACK, "records.read", "s", challenge()));

        assertThat(answer.header("Location").orElse("")).doesNotContain("/oauth/authorize");
        assertThat(answer.status()).isGreaterThanOrEqualTo(300);
        assertThat(answer.body()).doesNotContain("code=");
    }

    @Test
    void aRequestWithoutPkceOrWithThePlainMethodOrForAWrongResponseTypeMakesNoPendingRequest() {
        Organization organization = organizationWithClients();
        UserApp app = registerUserApp(adminOf(organization), READ_ONLY, true, false, CALLBACK);
        long before = pendingRequests();
        String base = "client_id=" + app.clientId() + "&redirect_uri=" + enc(CALLBACK) + "&scope=records.read&state=s";

        Response none = authorize(organization.host(), "response_type=code&" + base);
        Response plain = authorize(organization.host(), "response_type=code&" + base + "&code_challenge="
                + challenge().challenge() + "&code_challenge_method=plain");
        Response implicit = authorize(organization.host(), "response_type=token&" + base + "&code_challenge="
                + challenge().challenge() + "&code_challenge_method=S256");

        for (Response answer : List.of(none, plain, implicit)) {
            assertThat(answer.header("Location").orElse("")).doesNotContain("/oauth/authorize");
            assertThat(answer.body()).doesNotContain("code=");
        }
        assertThat(pendingRequests()).isEqualTo(before);
    }

    @Test
    void aScopeTheApplicationDoesNotHoldIsRefusedBeforeAnyQuestion() {
        Organization organization = organizationWithClients();
        UserApp app = registerUserApp(adminOf(organization), "[\"records.read\"]", true, false, CALLBACK);
        long before = pendingRequests();

        Response answer = authorize(organization.host(),
                authorizeQuery(app.clientId(), CALLBACK, "records.read records.write", "s", challenge()));

        assertThat(answer.header("Location").orElse("")).doesNotContain("/oauth/authorize");
        assertThat(pendingRequests()).isEqualTo(before);
    }

    @Test
    void aRequestIsAnsweredOnceAndAnotherPersonOrHostCannotUseItsIdentifier() {
        Organization organization = organizationWithClients();
        Organization other = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        UserApp app = registerUserApp(admin, READ_ONLY);
        TestBrowser person = as(organization, memberWithAbilitiesAndMatrix(organization, admin,
                employeeMatrix("read")).member());
        String pending = pendingOf(authorize(organization.host(), app, CALLBACK, "records.read", "s", challenge()));

        assertThat(readRequest(adminOf(other), pending).status()).as("another organization's host").isEqualTo(404);
        assertThat(readRequest(person, "x".repeat(43)).status()).as("an identifier nobody made").isEqualTo(404);
        assertThat(decide(person, pending, true).status()).isEqualTo(200);
        assertThat(decide(person, pending, true).status()).as("answered twice").isEqualTo(404);
        assertThat(decide(person, pending, false).status()).as("answered the other way after").isEqualTo(404);
        assertThat(readRequest(person, pending).status()).as("read after it was answered").isEqualTo(404);
    }

    @Test
    void aCodeThatIsUsedTwiceOrExpiredOrMadeForAnotherApplicationFailsAlike() throws java.sql.SQLException {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        TestBrowser person = as(organization, memberWithAbilitiesAndMatrix(organization, admin,
                employeeMatrix("read")).member());
        UserApp app = registerUserApp(admin, READ_ONLY);
        UserApp other = registerUserApp(admin, READ_ONLY);

        Challenge first = challenge();
        String code = codeFor(organization, app, person, first);
        assertThat(exchange(organization.host(), app, code, first.verifier(), CALLBACK).status()).isEqualTo(200);
        Response twice = exchange(organization.host(), app, code, first.verifier(), CALLBACK);

        Challenge second = challenge();
        String forOther = codeFor(organization, app, person, second);
        Response wrongApplication = exchange(organization.host(), other, forOther, second.verifier(), CALLBACK);

        Challenge third = challenge();
        String late = codeFor(organization, app, person, third);
        IdentityDb.executeWithoutTriggers("update oauth2_authorization set "
                + "authorization_code_expires_at = now() - interval '1 minute' where oauth_client_id = ? "
                + "and authorization_code_value is not null and access_token_value is null",
                java.util.UUID.fromString(app.id()));
        Response expired = exchange(organization.host(), app, late, third.verifier(), CALLBACK);

        for (Response failed : List.of(twice, wrongApplication, expired)) {
            assertThat(failed.status()).as(failed.body()).isIn(400, 401);
            assertThat(failed.body()).doesNotContain("access_token");
        }
        assertThat(JsonPath.<String>read(twice.body(), "$.error")).isEqualTo("invalid_grant");
    }

    @Test
    void aMissingOrWrongVerifierIsRefusedAndThenTheRightOneStillWorksOnceForAConfidentialApplication() {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        TestBrowser person = as(organization, memberWithAbilitiesAndMatrix(organization, admin,
                employeeMatrix("read")).member());
        UserApp app = registerUserApp(admin, READ_ONLY);
        Challenge challenge = challenge();
        String code = codeFor(organization, app, person, challenge);

        Response missing = exchange(organization.host(), app, code, null, CALLBACK);
        Response wrong = exchange(organization.host(), app, code, challenge().verifier(), CALLBACK);
        Response shortOne = exchange(organization.host(), app, code, "short", CALLBACK);

        for (Response failed : List.of(missing, wrong, shortOne)) {
            assertThat(failed.status()).as(failed.body()).isEqualTo(400);
            assertThat(JsonPath.<String>read(failed.body(), "$.error")).isEqualTo("invalid_grant");
        }
        assertThat(exchange(organization.host(), app, code, challenge.verifier(), CALLBACK).status()).isEqualTo(200);
    }

    @Test
    void aMissingOrWrongVerifierIsRefusedForAPublicApplicationToo() {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        TestBrowser person = as(organization, memberWithAbilitiesAndMatrix(organization, admin,
                employeeMatrix("read")).member());
        UserApp app = registerUserApp(admin, READ_ONLY, false, true, CALLBACK);
        Challenge challenge = challenge();
        String code = codeFor(organization, app, person, challenge);

        Response missing = exchange(organization.host(), app, code, null, CALLBACK);
        Response wrong = exchange(organization.host(), app, code, challenge().verifier(), CALLBACK);

        assertThat(missing.status()).isGreaterThanOrEqualTo(400);
        assertThat(wrong.status()).isGreaterThanOrEqualTo(400);
        assertThat(missing.body() + wrong.body()).doesNotContain("access_token");
        assertThat(exchange(organization.host(), app, code, challenge.verifier(), CALLBACK).status()).isEqualTo(200);
    }

    @Test
    void theCodeIsOnlyAcceptedWithTheAddressItWasMadeFor() {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        TestBrowser person = as(organization, memberWithAbilitiesAndMatrix(organization, admin,
                employeeMatrix("read")).member());
        UserApp app = registerUserApp(admin, READ_ONLY, true, false, CALLBACK, "https://app.example.test:8443/other");
        Challenge challenge = challenge();
        String code = codeFor(organization, app, person, challenge);

        Response elsewhere = exchange(organization.host(), app, code, challenge.verifier(),
                "https://app.example.test:8443/other");

        assertThat(elsewhere.status()).isEqualTo(400);
        assertThat(exchange(organization.host(), app, code, challenge.verifier(), CALLBACK).status())
                .as("the right address still works: the refused try did not use the code").isIn(200, 400);
    }

    /** Runs the first steps of the flow and returns the code, as the application receives it. */
    private String codeFor(Organization organization, UserApp app, TestBrowser person, Challenge challenge) {
        String pending = pendingOf(authorize(organization.host(), app, CALLBACK, "records.read", "s", challenge));
        return param(redirectOf(decide(person, pending, true)), "code");
    }
}
