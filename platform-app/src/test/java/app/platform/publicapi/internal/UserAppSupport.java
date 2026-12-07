package app.platform.publicapi.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations.Organization;
import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * What the tests of user applications share (Sprint 31A): the short ways to register an application for people through
 * the real management API, to be the application (send a person to the authorization address from another site, with no
 * cookie, then exchange the code and refresh), to be the person (read the request and answer it with the person's own
 * session and the forgery token), and a {@link Delegate} that runs the whole flow and then talks to the public
 * interface
 * with the token the application got, the way another program does. Names are generic.
 */
abstract class UserAppSupport extends ClientSupport {

    protected static final String AUTHORIZE = "/api/v1/oauth2/authorize";
    protected static final String REQUESTS = "/api/v1/oauth-requests";
    protected static final String AUTHORISED = "/api/v1/authorised-applications";
    protected static final String CALLBACK = "https://app.example.test/callback";
    protected static final String LOOPBACK = "http://127.0.0.1/cb";
    protected static final String READ_ONLY = "[\"objects.read\",\"records.read\"]";

    /** What registering an application for people answered; the secret is null for a public client. */
    protected record UserApp(String id, String clientId, String secret, Response response) {

        boolean confidential() {
            return secret != null;
        }

        @Override
        public String toString() {
            return "UserApp[" + id + "]";
        }
    }

    /** A PKCE pair: the verifier the application keeps and the challenge it sends. */
    protected record Challenge(String verifier, String challenge) {

        @Override
        public String toString() {
            return "Challenge[redacted]";
        }
    }

    protected static Challenge challenge() {
        byte[] bytes = new byte[32];
        ThreadLocalRandom.current().nextBytes(bytes);
        String verifier = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return new Challenge(verifier, Base64.getUrlEncoder().withoutPadding().encodeToString(digest));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- registering ----

    protected static String userAppBody(String name, String scopesJson, boolean confidential, boolean refresh,
            String... addresses) {
        String listed = String.join(",", java.util.Arrays.stream(addresses).map(a -> "\"" + a + "\"").toList());
        return "{\"name\":\"" + name + "\",\"description\":\"for tests\",\"scopes\":" + scopesJson
                + ",\"kind\":\"USER_APP\",\"redirectUris\":[" + listed + "],\"confidential\":" + confidential
                + ",\"allowsRefresh\":" + refresh + "}";
    }

    protected UserApp registerUserApp(TestBrowser admin, String scopesJson, boolean confidential, boolean refresh,
            String... addresses) {
        Response response = admin.postJson(CLIENTS,
                userAppBody("people-" + UUID.randomUUID().toString().substring(0, 8), scopesJson, confidential,
                        refresh, addresses));
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        String secret = confidential ? JsonPath.read(response.body(), "$.data.clientSecret") : null;
        return new UserApp(JsonPath.read(response.body(), "$.data.detail.app.id"),
                JsonPath.read(response.body(), "$.data.detail.app.clientId"), secret, response);
    }

    protected UserApp registerUserApp(TestBrowser admin, String scopesJson) {
        return registerUserApp(admin, scopesJson, true, true, CALLBACK, LOOPBACK);
    }

    // ---- the application: from another site, so no cookie ----

    protected static String enc(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    protected static String authorizeQuery(String clientId, String redirect, String scope, String state,
            Challenge challenge) {
        return "response_type=code&client_id=" + enc(clientId) + "&redirect_uri=" + enc(redirect)
                + "&scope=" + enc(scope) + (state == null ? "" : "&state=" + enc(state))
                + "&code_challenge=" + challenge.challenge() + "&code_challenge_method=S256";
    }

    /** The first step: a navigation that started on the application's site, so with no cookie of the platform. */
    protected Response authorize(String host, String query) {
        return new TestHttp(port).get(AUTHORIZE + "?" + query, "Host", host, "X-Forwarded-For", freshSource());
    }

    protected Response authorize(String host, UserApp app, String redirect, String scope, String state,
            Challenge challenge) {
        return authorize(host, authorizeQuery(app.clientId(), redirect, scope, state, challenge));
    }

    /** The one-time identifier the platform put in the address of the consent page. */
    protected static String pendingOf(Response authorize) {
        assertThat(authorize.status()).as(authorize.body()).isEqualTo(302);
        String location = authorize.header("Location").orElseThrow();
        assertThat(location).startsWith("/oauth/authorize?request=");
        return location.substring("/oauth/authorize?request=".length());
    }

    // ---- the person ----

    protected static Response readRequest(TestBrowser person, String secret) {
        return person.postJson(REQUESTS + "/read", "{\"request\":\"" + secret + "\"}");
    }

    protected static Response decide(TestBrowser person, String secret, boolean allow) {
        return person.postJson(REQUESTS + "/decide", "{\"request\":\"" + secret + "\",\"allow\":" + allow + "}");
    }

    protected static String redirectOf(Response decision) {
        assertThat(decision.status()).as(decision.body()).isEqualTo(200);
        return JsonPath.read(decision.body(), "$.data.redirectTo");
    }

    /** An error answer without the two identifiers that differ from one request to the next. */
    protected static String words(Response answer) {
        return answer.body().replaceAll("\"(requestId|traceId)\":\"[^\"]*\"", "");
    }

    /** The value of a query parameter of an address, decoded; null when it is not there. */
    protected static String param(String address, String name) {
        String query = URI.create(address).getRawQuery();
        if (query == null) {
            return null;
        }
        for (String pair : query.split("&")) {
            int equals = pair.indexOf('=');
            if (equals > 0 && pair.substring(0, equals).equals(name)) {
                return URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    // ---- the application again: the token endpoint ----

    protected Response exchange(String host, UserApp app, String code, String verifier, String redirect) {
        String form = "grant_type=authorization_code&code=" + enc(code) + "&redirect_uri=" + enc(redirect)
                + (verifier == null ? "" : "&code_verifier=" + enc(verifier))
                + (app.confidential() ? "" : "&client_id=" + enc(app.clientId()));
        return token(host, app, form);
    }

    protected Response refresh(String host, UserApp app, String refreshToken) {
        String form = "grant_type=refresh_token&refresh_token=" + enc(refreshToken)
                + (app.confidential() ? "" : "&client_id=" + enc(app.clientId()));
        return token(host, app, form);
    }

    private Response token(String host, UserApp app, String form) {
        if (app.confidential()) {
            String basic = Base64.getEncoder().encodeToString((app.clientId() + ":" + app.secret())
                    .getBytes(StandardCharsets.UTF_8));
            return new TestHttp(port).post(TOKEN, form, "Host", host, "X-Forwarded-For", freshSource(),
                    "Authorization", "Basic " + basic, "Content-Type", "application/x-www-form-urlencoded");
        }
        return new TestHttp(port).post(TOKEN, form, "Host", host, "X-Forwarded-For", freshSource(),
                "Content-Type", "application/x-www-form-urlencoded");
    }

    // ---- the whole flow ----

    /** A person who has authorised an application, and the application's token for them. */
    protected final class Delegate {

        private final Organization organization;
        private final UserApp app;
        private final TestBrowser person;
        private final Caller program;
        private final String refreshToken;

        Delegate(Organization organization, UserApp app, TestBrowser person, Caller program, String refreshToken) {
            this.organization = organization;
            this.app = app;
            this.person = person;
            this.program = program;
            this.refreshToken = refreshToken;
        }

        /** The application calling the public interface for the person. */
        Caller program() {
            return program;
        }

        TestBrowser person() {
            return person;
        }

        UserApp app() {
            return app;
        }

        Organization organization() {
            return organization;
        }

        /** The refresh token the application was given, or null. */
        String refreshToken() {
            return refreshToken;
        }

        /** The application asks for a new token with its refresh token. */
        Response refreshNow(String token) {
            return refresh(organization.host(), app, token);
        }
    }

    /**
     * Runs the flow end to end: the application sends the person to the authorization address, the person (already
     * signed
     * in) reads the request and allows it, and the application exchanges the code with its verifier. Every step must
     * succeed.
     */
    protected Delegate authorise(Organization organization, UserApp app, TestBrowser person, String scope) {
        Challenge challenge = challenge();
        String state = "state-" + UUID.randomUUID();
        String pending = pendingOf(authorize(organization.host(), app, CALLBACK, scope, state, challenge));
        Response read = readRequest(person, pending);
        assertThat(read.status()).as(read.body()).isEqualTo(200);
        String back = redirectOf(decide(person, pending, true));
        assertThat(back).startsWith(CALLBACK);
        assertThat(param(back, "state")).isEqualTo(state);
        Response token = exchange(organization.host(), app, param(back, "code"), challenge.verifier(), CALLBACK);
        String access = accessToken(token);
        String refresh = token.body().contains("refresh_token") ? JsonPath.read(token.body(), "$.refresh_token") : null;
        return new Delegate(organization, app, person, new Caller(port, organization.host(), access, null), refresh);
    }

    /** The scopes of the public API a read-only person's application holds, as the words of the token endpoint. */
    protected static List<String> scopesOf(Response token) {
        return List.of(JsonPath.<String>read(token.body(), "$.scope").split(" "));
    }
}
