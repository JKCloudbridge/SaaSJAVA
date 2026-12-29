package app.platform.integration;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestDatabase;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations.Organization;
import app.platform.testsupport.tenancy.TenantFixtures;
import com.jayway.jsonpath.JsonPath;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/**
 * The leak test of the page service (CP1, ADR-0323): a service is registered, tested and switched on, pages call it
 * with a path, an input and an answer that carry canary words, the service refuses, fails and is too slow, the secret
 * is replaced, with the application logging at debug level. The address, the path, the input, the answer, the secret
 * and the signature are never logged, never written to the audit trail, never put in a metric, never found in the rows
 * of the page service tables (except the address of the service itself and its sealed secret, where they legitimately
 * live) and never echoed by a refusal. The trail does show what was done, by identifiers.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {
    "logging.file.name=" + PageServiceLogsAreCleanIT.LOG_FILE,
    "logging.level.app.platform=DEBUG",
    "logging.level.org.springframework.web=DEBUG",
    "platform.page-service.deadline=2s",
    "platform.page-service.test.min-interval=1s"})
class PageServiceLogsAreCleanIT extends PageServiceSupport {

    static final String LOG_FILE = "target/it-logs/page-service-flows-clean.log";

    @Autowired
    private MeterRegistry meters;

    private PageServiceReceiver service;

    @BeforeAll
    static void startWithAnEmptyLogFile() throws IOException {
        Files.deleteIfExists(Path.of(LOG_FILE));
    }

    @BeforeEach
    void startService() {
        service = new PageServiceReceiver();
    }

    @AfterEach
    void stopService() {
        service.close();
    }

    /** Every row of the page service tables of one organization as text, without the column of the address. */
    private static String rowsOf(Organization organization) throws SQLException {
        StringBuilder rows = new StringBuilder();
        try (Connection owner = TestDatabase.ownerConnection()) {
            owner.setAutoCommit(false);
            TenantFixtures.setTenant(owner, organization.id());
            Statement statement = owner.createStatement();
            for (String table : List.of("page_service", "page_service_call", "secret_entry", "secret_version",
                    "embedded_token", "notification")) {
                String remove = table.equals("page_service") ? " - 'address'" : "";
                String column = table.equals("embedded_token") ? "bound_tenant_id" : "tenant_id";
                try (ResultSet found = statement.executeQuery("select to_jsonb(t)" + remove + "::text from " + table
                        + " t where " + column + " = '" + organization.id().value() + "'")) {
                    while (found.next()) {
                        rows.append(found.getString(1)).append('\n');
                    }
                }
            }
            statement.close();
            owner.commit();
        }
        return rows.toString();
    }

    @Test
    void noAddressPathInputAnswerSecretOrSignatureIsLoggedAuditedEchoedMeasuredOrStored() throws Exception {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        String page = page(admin, "Quotes");
        String path = "/" + unique("path");
        String input = unique("input-text");
        String answer = unique("answer-text");
        Live live = live(admin, service);
        service.answer(200, "application/json", "{\"note\":\"" + answer + "\"}");

        Response ok = call(organization, tokenFor(admin, page), "{\"path\":\"" + path + "\",\"input\":{\"text\":\""
                + input + "\"},\"requestId\":\"req-1\"}");
        String signature = service.calls().get(0).header("Platform-Signature");
        service.answer(500, "application/json", "{\"note\":\"" + answer + "\"}");
        Response failed = call(organization, tokenFor(admin, page), path, "{\"text\":\"" + input + "\"}");
        service.answer(422, "application/json", "{\"note\":\"" + answer + "\"}");
        Response refused = call(organization, tokenFor(admin, page), path, "{\"text\":\"" + input + "\"}");
        service.delay(4_000);
        Response slow = call(organization, tokenFor(admin, page), path, "{\"text\":\"" + input + "\"}");
        Response rotated = admin.postJson(SERVICE + "/secret", "{\"overlapHours\":1}");
        String replacement = JsonPath.read(rotated.body(), "$.data.secret");

        String trail = admin.get("/api/v1/audit-events?limit=200").body();
        String log = Files.readString(Path.of(LOG_FILE));
        String tables = rowsOf(organization);
        String metrics = meters.getMeters().stream().map(meter -> meter.getId().toString())
                .collect(Collectors.joining("\n"));

        assertThat(ok.status()).isEqualTo(200);
        assertThat(JsonPath.<String>read(ok.body(), "$.data.requestId")).isEqualTo("req-1");
        assertThat(failed.status()).isEqualTo(503);
        assertThat(JsonPath.<Integer>read(refused.body(), "$.data.status")).isEqualTo(422);
        assertThat(slow.status()).isEqualTo(503);
        List<String> secrets = List.of(live.secret(), replacement, signature, answer, input, path,
                service.address("/service"), service.address("/service" + path));
        for (String leaked : secrets) {
            assertThat(log).as("log: " + shorten(leaked)).doesNotContain(leaked);
            assertThat(trail).as("trail: " + shorten(leaked)).doesNotContain(leaked);
            assertThat(metrics).as("metrics: " + shorten(leaked)).doesNotContain(leaked);
            assertThat(tables).as("tables: " + shorten(leaked)).doesNotContain(leaked);
            assertThat(failed.body()).as("refusal: " + shorten(leaked)).doesNotContain(leaked);
            assertThat(slow.body()).as("refusal: " + shorten(leaked)).doesNotContain(leaked);
        }
        assertThat(trail).as("the trail shows what was done").contains("page_service.created")
                .contains("page_service.tested").contains("page_service.enabled")
                .contains("page_service.secret_rotated");
        assertThat(log).as("the log is a file that the test could read").isNotEmpty();
    }

    private static String shorten(String text) {
        return text.length() <= 12 ? text : text.substring(0, 12) + "...";
    }
}
