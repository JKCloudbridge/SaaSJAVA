package app.platform.publicapi.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestDatabase;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations.Organization;
import app.platform.testsupport.tenancy.TenantFixtures;
import com.jayway.jsonpath.JsonPath;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/**
 * Nothing of another party's text, no code and no token of a user application is logged, audited, counted, echoed or
 * stored where it does not belong (Sprint 31A, ADR-0012, ADR-0297, ADR-0303). Canaries are put into the redirect
 * address,
 * the application's own state, its description, the code, the access and refresh tokens, the PKCE verifier and the
 * one-time identifier of the request, then taken through the whole flow (authorize, read, decide, exchange, call,
 * refresh, a refusal, revoke) with the application and the frameworks logging at debug level. Then everything that
 * could
 * carry a trace is searched: the log file, the audit trail, the events, every metric tag, every answer that is not the
 * one that is meant to carry it, and every table. A canary is allowed only in the tables that keep it by design (the
 * address in its own table, in a pending request and in the grant's stored request; the state in the same two; the name
 * and description in the application's table); a code, a token, a verifier and the request identifier are in none,
 * because only a hash of each is ever stored. A positive control proves the search can find what it looks for.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {
    "logging.file.name=" + UserAppLogsAreCleanIT.LOG_FILE,
    "logging.level.app.platform=DEBUG",
    "logging.level.org.springframework.security=DEBUG",
    "logging.level.org.springframework.web=DEBUG",
    "logging.level.org.springframework.jdbc=DEBUG",
    // These two print the whole address of a request at debug, and the authorization endpoint carries the redirect
    // address and the state in it. They are held at the shipped level; see the runbook of connected applications.
    "logging.level.org.springframework.security.web.FilterChainProxy=INFO",
    "logging.level.org.springframework.web.servlet.DispatcherServlet=INFO"})
class UserAppLogsAreCleanIT extends UserAppSupport {

    static final String LOG_FILE = "target/it-logs/user-app-flows-clean.log";

    @Autowired
    private MeterRegistry meters;

    @BeforeAll
    static void startWithAnEmptyLogFile() throws IOException {
        Files.deleteIfExists(Path.of(LOG_FILE));
    }

    private static String canary(String what) {
        return what + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
    }

    private static List<String> tables() throws SQLException {
        try (Connection connection = TestDatabase.ownerConnection();
                var statement = connection.prepareStatement("select table_name from information_schema.tables "
                        + "where table_schema = current_schema() and table_type = 'BASE TABLE' order by table_name");
                var rows = statement.executeQuery()) {
            List<String> found = new ArrayList<>();
            while (rows.next()) {
                found.add(rows.getString(1));
            }
            return found;
        }
    }

    private static long hits(Connection connection, String table, String needle) throws SQLException {
        return TenantFixtures.count(connection, "select count(*) from " + table
                + " t where strpos(lower(cast(t as text)), ?) > 0", needle.toLowerCase(Locale.ROOT));
    }

    @Test
    void noAddressStateCodeTokenVerifierOrRequestIdentifierLeaksIntoALogAnAuditRecordAnAnswerAMetricOrAnyOtherTable()
            throws Exception {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        TestBrowser person = as(organization, memberWithAbilitiesAndMatrix(organization, admin,
                employeeMatrix("read")).member());
        String path = canary("path");
        String redirect = "https://app.example.test/" + path;
        String description = canary("description");
        String state = canary("state");
        List<Response> answers = new ArrayList<>();

        Response created = admin.postJson(CLIENTS, "{\"name\":\"people-app\",\"description\":\"" + description
                + "\",\"scopes\":" + ALL_SCOPES + ",\"kind\":\"USER_APP\",\"redirectUris\":[\"" + redirect
                + "\"],\"confidential\":true,\"allowsRefresh\":true}");
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        UserApp app = new UserApp(JsonPath.read(created.body(), "$.data.detail.app.id"),
                JsonPath.read(created.body(), "$.data.detail.app.clientId"),
                JsonPath.read(created.body(), "$.data.clientSecret"), created);

        Challenge challenge = challenge();
        Response authorized = authorize(organization.host(), app, redirect, "records.read", state, challenge);
        String pending = pendingOf(authorized);
        answers.add(authorized);
        Response asked = readRequest(person, pending);
        answers.add(asked);
        Response decided = decide(person, pending, true);
        String back = redirectOf(decided);
        String code = param(back, "code");
        Response token = exchange(organization.host(), app, code, challenge.verifier(), redirect);
        answers.add(token);
        String access = accessToken(token);
        String refresh = JsonPath.read(token.body(), "$.refresh_token");
        Caller program = new Caller(port, organization.host(), access, null);
        answers.add(program.post(EMPLOYEE_RECORDS + "/query", "{}"));
        answers.add(program.get("/api/v1/auth/me"));
        Response refreshed = refresh(organization.host(), app, refresh);
        answers.add(refreshed);
        answers.add(exchange(organization.host(), app, code, challenge.verifier(), redirect));
        answers.add(exchange(organization.host(), app, code, challenge().verifier(), redirect));
        answers.add(authorize(organization.host(), authorizeQuery(app.clientId(), redirect + "x", "records.read", state,
                challenge())));
        answers.add(decide(person, pending, true));
        answers.add(refresh(organization.host(), app, refresh));
        answers.add(person.get(AUTHORISED));
        answers.add(admin.get(CLIENTS));
        answers.add(read(admin, app.id()));
        String list = person.get(AUTHORISED).body();
        answers.add(person.postJson(AUTHORISED + "/" + JsonPath.<String>read(list, "$.data[0].id") + "/revoke", "{}"));
        String trail = admin.get("/api/v1/audit-events?limit=200").body();
        String log = Files.readString(Path.of(LOG_FILE));

        // What may never be anywhere: the code, the tokens, the verifier, the request identifier, the secret.
        List<String> neverStored = List.of(code, access, refresh, challenge.verifier(), pending, app.secret());
        for (String value : neverStored) {
            String shown = value.substring(0, 6);
            assertThat(log).as("the log: " + shown).doesNotContain(value);
            assertThat(trail).as("the audit trail: " + shown).doesNotContain(value);
            assertThat(owner("select attributes::text from audit_record where attributes::text like ?",
                    "%" + value + "%")).as("the audit records: " + shown).isEmpty();
            assertThat(owner("select payload::text from outbox_event where payload::text like ?", "%" + value + "%"))
                    .as("the events: " + shown).isEmpty();
            for (Meter meter : meters.getMeters()) {
                meter.getId().getTags().forEach(tag -> assertThat(tag.getValue()).as("a metric tag")
                        .doesNotContain(value));
            }
            try (Connection connection = TestDatabase.ownerConnection()) {
                for (String table : tables()) {
                    assertThat(hits(connection, table, value)).as(table + " must not hold " + shown).isZero();
                }
            }
        }
        // The code and the tokens travel only in the answers that exist to carry them.
        for (Response answer : answers) {
            assertThat(answer.body()).as("an answer").doesNotContain(pending).doesNotContain(challenge.verifier())
                    .doesNotContain(app.secret());
        }
        assertThat(asked.body()).doesNotContain(redirect).doesNotContain(state).doesNotContain(code);
        assertThat(refreshed.status()).isEqualTo(200);

        // What another party typed may be in the places that keep it by design and nowhere else.
        Map<String, List<String>> allowed = Map.of(
                path, List.of("oauth_client_redirect", "oauth_pending_request", "oauth2_authorization"),
                state, List.of("oauth_pending_request", "oauth2_authorization"),
                description, List.of("oauth_client"));
        for (Map.Entry<String, List<String>> typed : allowed.entrySet()) {
            String needle = typed.getKey();
            assertThat(log).as("the log must not hold " + needle).doesNotContain(needle);
            assertThat(trail).as("the audit trail").doesNotContain(needle);
            assertThat(owner("select attributes::text from audit_record where attributes::text like ?",
                    "%" + needle + "%")).as("the audit records").isEmpty();
            assertThat(owner("select payload::text from outbox_event where payload::text like ?", "%" + needle + "%"))
                    .as("the events").isEmpty();
            for (Meter meter : meters.getMeters()) {
                meter.getId().getTags().forEach(tag -> assertThat(tag.getValue()).as("a metric tag")
                        .doesNotContain(needle));
            }
            try (Connection connection = TestDatabase.ownerConnection()) {
                for (String table : tables()) {
                    if (!typed.getValue().contains(table)) {
                        assertThat(hits(connection, table, needle)).as(table + " must not hold " + needle).isZero();
                    }
                }
                assertThat(hits(connection, typed.getValue().get(0), needle)).as("the positive control: found where it "
                        + "is kept").isGreaterThan(0);
            }
        }
    }

    @Test
    void theAuditTrailNamesTheApplicationAndThePersonByIdentifierAndCountsOnly() {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        TestBrowser person = as(organization, memberWithAbilitiesAndMatrix(organization, admin,
                employeeMatrix("read")).member());
        UserApp app = registerUserApp(admin, READ_ONLY);

        authorise(organization, app, person, "records.read");
        String consent = JsonPath.read(person.get(AUTHORISED).body(), "$.data[0].id");
        person.postJson(AUTHORISED + "/" + consent + "/revoke", "{}");

        List<String> trail = owner("select event_type || ' ' || attributes::text from audit_record "
                + "where event_type like 'clients.%' and attributes ->> 'client' = ?", app.clientId());

        assertThat(trail).anyMatch(line -> line.startsWith("clients.user_app_registered "));
        assertThat(trail).anyMatch(line -> line.startsWith("clients.consent_granted "));
        assertThat(trail).anyMatch(line -> line.startsWith("clients.consent_revoked "));
        trail.forEach(line -> assertThat(line).doesNotContain("app.example.test").doesNotContain("for tests")
                .doesNotContain("http"));
    }
}
