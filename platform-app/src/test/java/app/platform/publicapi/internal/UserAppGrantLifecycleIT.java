package app.platform.publicapi.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.licensing.Entitlements;
import app.platform.sharedkernel.ActorId;
import app.platform.testsupport.IdentityDb;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestApplication;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations.Member;
import app.platform.testsupport.TestOrganizations.Organization;
import com.jayway.jsonpath.JsonPath;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Which events end the grant of a user application, and which do not (Sprint 31A, ADR-0301). The authority is the
 * person's own, so the person's own security events end it (a password change, signing out everywhere, the end of the
 * organization's sessions, a member who is deactivated, suspended or gone), and so do the decisions about the
 * application (the person takes the consent back; the administrator switches it off, narrows it or removes it) and the
 * switches and the plan feature. Each row of the table of the ADR is one test; two instances agree; and the refresh
 * token
 * is replaced on every use, a replayed one ends the whole family, and the idle and absolute limits hold.
 */
@PlatformIntegrationTest
class UserAppGrantLifecycleIT extends UserAppSupport {

    @Autowired
    private Entitlements entitlements;

    private record Setup(Organization organization, TestBrowser admin, Member member, TestBrowser person,
            UserApp app, Delegate delegate) {

        Caller program() {
            return delegate.program();
        }
    }

    private Setup setup() {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        Member member = memberWithAbilitiesAndMatrix(organization, admin, employeeMatrix("read")).member();
        TestBrowser person = as(organization, member);
        UserApp app = registerUserApp(admin, ALL_SCOPES);
        Delegate delegate = authorise(organization, app, person, "objects.read records.read");
        assertThat(delegate.program().get(OBJECTS).status()).isEqualTo(200);
        return new Setup(organization, admin, member, person, app, delegate);
    }

    private static void assertEnded(Setup s) {
        assertThat(s.program().get(OBJECTS).status()).as("the access token").isEqualTo(401);
        assertThat(s.delegate().refreshToken()).isNotNull();
        assertThat(s.delegate().refreshNow(s.delegate().refreshToken()).status()).as("the refresh token")
                .isGreaterThanOrEqualTo(400);
    }

    // ---- the person's own security events end it ----

    @Test
    void aPasswordChangeEndsTheGrantsOfTheUserApplicationsThePersonAuthorised() {
        Setup s = setup();
        String fresh = "Pw-" + UUID.randomUUID() + "-" + UUID.randomUUID();

        Response changed = s.person().postJson("/api/v1/auth/password", "{\"currentPassword\":\""
                + s.member().person().password() + "\",\"newPassword\":\"" + fresh + "\"}");

        assertThat(changed.status()).as(changed.body()).isEqualTo(204);
        assertEnded(s);
    }

    @Test
    void signingOutEverywhereEndsThem() {
        Setup s = setup();

        assertThat(s.person().postJson("/api/v1/auth/sign-out-all", "{}").status()).isEqualTo(204);

        assertEnded(s);
    }

    @Test
    void theOrganizationEndingEveryonesSessionsEndsThem() {
        Setup s = setup();

        Response out = s.admin().postJson("/api/v1/organization/sign-out-all", "{}");

        assertThat(out.status()).as(out.body()).isIn(200, 204);
        assertEnded(s);
    }

    @Test
    void aDeactivatedMembershipEndsThemAndTheConsentIsStillThereWhenTheMemberIsLetBack() {
        Setup s = setup();

        assertThat(s.admin().postJson("/api/v1/members/" + s.member().membership() + "/deactivate", "{}").status())
                .isEqualTo(204);
        assertEnded(s);
        assertThat(s.admin().postJson("/api/v1/members/" + s.member().membership() + "/reactivate", "{}").status())
                .isEqualTo(204);

        assertThat(s.program().get(OBJECTS).status()).as("a token that ended stays ended").isEqualTo(401);
        TestBrowser back = as(s.organization(), s.member());
        String pending = pendingOf(authorize(s.organization().host(), s.app(), CALLBACK, "records.read", "s",
                challenge()));
        assertThat(JsonPath.<Boolean>read(readRequest(back, pending).body(), "$.data.alreadyAllowed"))
                .as("the person agreed before and is not asked again").isTrue();
    }

    @Test
    void aSuspendedOrDeactivatedAccountEndsThem() {
        Setup suspended = setup();
        Setup deactivated = setup();

        users.suspend(suspended.member().person().user().id(), ActorId.SYSTEM);
        users.deactivate(deactivated.member().person().user().id(), ActorId.SYSTEM);

        assertEnded(suspended);
        assertEnded(deactivated);
    }

    @Test
    void aMemberWhoLeavesTheOrganizationEndsThem() {
        Setup s = setup();

        Response left = s.person().postJson("/api/v1/organization/leave", "{}");

        assertThat(left.status()).as(left.body()).isIn(200, 204);
        assertEnded(s);
    }

    // ---- the decisions about the application ----

    @Test
    void theApplicationBeingSwitchedOffEndsThemAndSwitchingItOnAgainDoesNotBringThemBack() {
        Setup s = setup();

        assertThat(disable(s.admin(), s.app().id()).status()).isEqualTo(200);
        assertEnded(s);
        assertInvalidClient(tokenRequest(s.organization().host(), s.app().clientId(), s.app().secret(), null));
        assertThat(enable(s.admin(), s.app().id()).status()).isEqualTo(200);

        assertThat(s.program().get(OBJECTS).status()).as("what ended stays ended").isEqualTo(401);
        assertThat(JsonPath.<Boolean>read(readRequest(s.person(), pendingOf(authorize(s.organization().host(),
                s.app(), CALLBACK, "records.read", "s", challenge()))).body(), "$.data.alreadyAllowed"))
                .as("the consent was not taken back").isTrue();
    }

    @Test
    void narrowingTheApplicationEndsThemAndWideningDoesNot() {
        Setup s = setup();
        long version = versionOfApplication(s.admin(), s.app().id());
        String widened = "{\"name\":\"people\",\"description\":\"for tests\",\"scopes\":" + ALL_SCOPES
                + ",\"tokenMinutes\":15,\"version\":" + version + ",\"redirectUris\":[\"" + CALLBACK + "\"]}";
        assertThat(s.admin().request("PUT", CLIENTS + "/" + s.app().id(), widened).status()).isEqualTo(200);
        assertThat(s.program().get(OBJECTS).status()).as("widened: not ended").isEqualTo(200);

        long next = versionOfApplication(s.admin(), s.app().id());
        String narrowed = "{\"name\":\"people\",\"description\":\"for tests\",\"scopes\":[\"records.read\"],"
                + "\"tokenMinutes\":15,\"version\":" + next + ",\"redirectUris\":[\"" + CALLBACK + "\"]}";
        assertThat(s.admin().request("PUT", CLIENTS + "/" + s.app().id(), narrowed).status()).isEqualTo(200);

        assertEnded(s);
    }

    @Test
    void removingTheApplicationEndsThemAndTheConsentsAndItCannotAskAgain() {
        Setup s = setup();

        assertThat(removeApplication(s.admin(), s.app().id()).status()).isEqualTo(200);

        assertEnded(s);
        assertThat(JsonPath.<List<?>>read(s.person().get(AUTHORISED).body(), "$.data")).isEmpty();
        Response again = authorize(s.organization().host(), s.app(), CALLBACK, "records.read", "s", challenge());
        assertThat(again.header("Location").orElse("")).doesNotContain("/oauth/authorize");
    }

    @Test
    void thePersonTakingTheirConsentBackEndsThemAndTheNextQuestionIsAskedAgain() {
        Setup s = setup();
        String consent = JsonPath.read(s.person().get(AUTHORISED).body(), "$.data[0].id");

        assertThat(s.person().postJson(AUTHORISED + "/" + consent + "/revoke", "{}").status()).isEqualTo(200);

        assertEnded(s);
        String pending = pendingOf(authorize(s.organization().host(), s.app(), CALLBACK, "records.read", "s",
                challenge()));
        assertThat(JsonPath.<Boolean>read(readRequest(s.person(), pending).body(), "$.data.alreadyAllowed")).isFalse();
    }

    @Test
    void anotherPersonsConsentCannotBeTakenBack() {
        Setup s = setup();
        TestBrowser stranger = as(s.organization(), memberWithAbilitiesAndMatrix(s.organization(), s.admin(), null)
                .member());
        String consent = JsonPath.read(s.person().get(AUTHORISED).body(), "$.data[0].id");

        assertThat(stranger.postJson(AUTHORISED + "/" + consent + "/revoke", "{}").status()).isEqualTo(404);

        assertThat(s.program().get(OBJECTS).status()).isEqualTo(200);
    }

    // ---- the switches and the plan feature ----

    @Test
    void losingThePlanFeatureStopsTheTokenAndGettingItBackBringsItBackAsForAMachineApplication() {
        Setup s = setup();

        entitlements.override(s.organization().id(), FEATURE, false, ActorId.SYSTEM);

        assertThat(s.program().get(OBJECTS).status()).isEqualTo(401);
        assertThat(authorize(s.organization().host(), s.app(), CALLBACK, "records.read", "s", challenge())
                .header("Location").orElse("")).doesNotContain("/oauth/authorize");
        entitlements.override(s.organization().id(), FEATURE, null, ActorId.SYSTEM);

        assertThat(s.program().get(OBJECTS).status()).as("refused, not ended").isEqualTo(200);
    }

    @Test
    void theSwitchOfUserApplicationsAndTheKillSwitchOfConnectedApplicationsStopTheTokenOnAnInstanceThatHasThemOff() {
        Setup s = setup();

        try (TestApplication off = TestApplication.start("platform.identity.clients.user-apps.enabled=false")) {
            assertThat(s.program().onInstance(off.port()).get(OBJECTS).status()).isEqualTo(401);
            assertThat(new TestHttp(off.port()).get(AUTHORIZE + "?" + authorizeQuery(s.app().clientId(), CALLBACK,
                    "records.read", "s", challenge()), "Host", s.organization().host(),
                    "X-Forwarded-For", freshSource())
                    .header("Location").orElse("")).doesNotContain("/oauth/authorize");
        }
        try (TestApplication off = TestApplication.start("platform.identity.clients.enabled=false")) {
            assertThat(s.program().onInstance(off.port()).get(OBJECTS).status()).isEqualTo(401);
        }
        assertThat(s.program().get(OBJECTS).status()).as("the instance that has them on").isEqualTo(200);
    }

    @Test
    void twoInstancesAgreeAboutWhenAGrantHasEnded() {
        Setup s = setup();
        try (TestApplication second = TestApplication.start()) {
            Caller onSecond = s.program().onInstance(second.port());
            assertThat(onSecond.get(OBJECTS).status()).isEqualTo(200);

            String consent = JsonPath.read(s.person().get(AUTHORISED).body(), "$.data[0].id");
            assertThat(s.person().postJson(AUTHORISED + "/" + consent + "/revoke", "{}").status()).isEqualTo(200);

            assertThat(s.program().get(OBJECTS).status()).isEqualTo(401);
            assertThat(onSecond.get(OBJECTS).status()).isEqualTo(401);
        }
    }

    // ---- refresh tokens ----

    @Test
    void aRefreshTokenIsReplacedOnEveryUseAndAReplayedOneEndsTheWholeFamily() throws SQLException {
        Setup s = setup();
        String first = s.delegate().refreshToken();

        Response second = s.delegate().refreshNow(first);
        assertThat(second.status()).as(second.body()).isEqualTo(200);
        String secondToken = JsonPath.read(second.body(), "$.refresh_token");
        assertThat(secondToken).isNotEqualTo(first);
        IdentityDb.execute("update oauth2_authorization set refresh_rotated_at = now() - interval '5 minutes', "
                + "updated_by = user_id, version = version + 1 where oauth_client_id = ?",
                UUID.fromString(s.app().id()));

        Response replay = s.delegate().refreshNow(first);

        assertThat(replay.status()).isEqualTo(400);
        assertThat(JsonPath.<String>read(replay.body(), "$.error")).isEqualTo("invalid_grant");
        assertThat(s.delegate().refreshNow(secondToken).status()).as("the newest one of the family ends too")
                .isEqualTo(400);
        assertThat(s.program().withToken(accessToken(second)).get(OBJECTS).status()).isEqualTo(401);
        assertThat(IdentityDb.auditOfType("auth.refresh.reuse_detected")).isNotEmpty();
    }

    @Test
    void aCodeThatIsUsedASecondTimeEndsTheGrantItAlreadyGave() {
        Setup s = setup();
        Challenge challenge = challenge();
        String pending = pendingOf(authorize(s.organization().host(), s.app(), CALLBACK,
                "objects.read records.read", "s-twice", challenge));
        String code = param(redirectOf(decide(s.person(), pending, true)), "code");
        Response given = exchange(s.organization().host(), s.app(), code, challenge.verifier(), CALLBACK);
        assertThat(given.status()).as(given.body()).isEqualTo(200);
        Caller program = s.program().withToken(accessToken(given));
        assertThat(program.get(OBJECTS).status()).as("the token works before the code is used again").isEqualTo(200);

        Response again = exchange(s.organization().host(), s.app(), code, challenge.verifier(), CALLBACK);

        assertThat(again.status()).isEqualTo(400);
        assertThat(program.get(OBJECTS).status()).as("what the code gave ends with the second use").isEqualTo(401);
        assertThat(s.program().get(OBJECTS).status()).as("the other grant of the person is not touched")
                .isEqualTo(200);
    }

    @Test
    void aRefreshTokenOfOneApplicationCannotBeUsedByAnotherOrWithoutItsOwnIdentity() {
        Setup s = setup();
        UserApp other = registerUserApp(s.admin(), ALL_SCOPES);
        UserApp publicOne = registerUserApp(s.admin(), READ_ONLY, false, true, CALLBACK);

        Response byOther = refresh(s.organization().host(), other, s.delegate().refreshToken());
        Response byPublic = refresh(s.organization().host(), publicOne, s.delegate().refreshToken());

        assertThat(byOther.status()).isGreaterThanOrEqualTo(400);
        assertThat(byPublic.status()).isGreaterThanOrEqualTo(400);
        assertThat(byOther.body() + byPublic.body()).doesNotContain("access_token");
        assertThat(s.delegate().refreshNow(s.delegate().refreshToken()).status()).as("its own application still can")
                .isEqualTo(200);
    }

    @Test
    void aRefreshTokenThatHasBeenIdleTooLongIsRefused() throws SQLException {
        Setup s = setup();

        IdentityDb.executeWithoutTriggers("update oauth2_authorization set refresh_token_expires_at = now() - "
                + "interval '1 minute' where oauth_client_id = ?", UUID.fromString(s.app().id()));

        assertThat(s.delegate().refreshNow(s.delegate().refreshToken()).status()).isEqualTo(400);
    }

    @Test
    void aGrantEndsAtItsAbsoluteLifetimeHoweverOftenItWasRefreshed() throws SQLException {
        Setup s = setup();
        assertThat(s.delegate().refreshNow(s.delegate().refreshToken()).status()).isEqualTo(200);

        IdentityDb.executeWithoutTriggers("update oauth2_authorization set created_at = now() - interval '31 days' "
                + "where oauth_client_id = ?", UUID.fromString(s.app().id()));

        assertThat(s.program().get(OBJECTS).status()).isEqualTo(401);
    }

    @Test
    void theGrantOfAUserApplicationIsNotInThePersonsListOfSignIns() {
        Setup s = setup();

        Response sessions = s.person().get("/api/v1/auth/sessions");

        if (sessions.status() == 200) {
            assertThat(sessions.body()).doesNotContain(s.app().clientId());
        }
        assertThat(JsonPath.<List<?>>read(s.person().get(AUTHORISED).body(), "$.data")).hasSize(1);
    }
}
