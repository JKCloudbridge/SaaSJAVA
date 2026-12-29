package app.platform.integration;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations.Organization;
import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The whole call of a custom page to the organization's page service (CP1, ADR-0323), on a real database with a
 * small web service started by the test: the signed message holds every fact and is verified the way the guide says,
 * the page is read from the token, only a script's token with a checked page can call, every refusal and every
 * failure of the service is a stable reason in the platform's words, and one organization's slow service leaves
 * another organization answering.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {
    "platform.page-service.deadline=3s",
    "platform.page-service.per-person-per-minute=8",
    "platform.page-service.max-in-progress-per-organization=3",
    "platform.page-service.circuit.failure-threshold=3",
    "platform.page-service.circuit.open-for=30s",
    "platform.page-service.test.min-interval=1s"})
class PageServiceCallIT extends PageServiceSupport {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private PageServiceReceiver service;

    @BeforeEach
    void startService() {
        service = new PageServiceReceiver();
    }

    @AfterEach
    void stopService() {
        service.close();
    }

    private static String reason(Response failed) {
        return JsonPath.read(failed.body(), "$.error.fields.reason[0]");
    }

    private static String outcome(Response failed) {
        return JsonPath.read(failed.body(), "$.error.fields.outcome[0]");
    }

    // ---- the whole call ----

    @Test
    void aPageCallsTheServiceAndTheAnswerComesBackAsDataWithTheSignedMessage() throws Exception {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        String page = page(admin, "Quotes");
        Live live = live(admin, service);
        service.answer(200, "application/json", "{\"total\":42.5,\"lines\":[1,2]}");
        String token = tokenFor(admin, page);

        Response answered = call(organization, token, "/quotes/calculate", "{\"sku\":\"A\",\"count\":3}");

        assertThat(answered.status()).as(answered.body()).isEqualTo(200);
        assertThat(JsonPath.<Integer>read(answered.body(), "$.data.status")).isEqualTo(200);
        assertThat(JsonPath.<Number>read(answered.body(), "$.data.answer.total").doubleValue()).isEqualTo(42.5);
        assertThat(answered.header("Cache-Control"))
                .hasValueSatisfying(value -> assertThat(value).contains("no-store"));
        assertThat(service.calls()).hasSize(1);
        PageServiceReceiver.Received received = service.calls().get(0);
        assertThat(received.method()).isEqualTo("POST");
        assertThat(received.path()).isEqualTo("/service/quotes/calculate");
        assertThat(PageServiceReceiver.verify(received, live.secret(), 60)).as("the signature, checked independently")
                .isTrue();
        JsonNode message = MAPPER.readTree(received.text());
        assertThat(message.get("type").asString()).isEqualTo("call");
        assertThat(message.get("page").asString()).isEqualTo(page);
        assertThat(message.get("path").asString()).isEqualTo("/quotes/calculate");
        assertThat(message.get("organization").asString()).isEqualTo(organization.id().value().toString());
        assertThat(message.get("user").asString()).isEqualTo(organization.admin().person().user().id().toString());
        assertThat(message.get("input").get("count").asInt()).isEqualTo(3);
        assertThat(message.get("callId").asString()).isEqualTo(received.header("Platform-Call-Id"));
        assertThat(received.text()).as("no e-mail, name or token of the person")
                .doesNotContain(organization.admin().person().email()).doesNotContain(token)
                .doesNotContain("Bearer");
        assertThat(received.header("Authorization")).isNull();
        assertThat(received.header("Cookie")).isNull();
    }

    @Test
    void aTamperedBodyOrAWrongSecretDoesNotVerify() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        String page = page(admin, "Quotes");
        Live live = live(admin, service);

        call(organization, tokenFor(admin, page), "/a", "{}");
        PageServiceReceiver.Received received = service.calls().get(0);
        PageServiceReceiver.Received tampered = new PageServiceReceiver.Received("POST", received.path(),
                received.headers(), (received.text() + " ").getBytes(java.nio.charset.StandardCharsets.UTF_8),
                received.at());

        assertThat(PageServiceReceiver.verify(received, live.secret(), 60)).isTrue();
        assertThat(PageServiceReceiver.verify(tampered, live.secret(), 60)).isFalse();
        assertThat(PageServiceReceiver.verify(received, live.secret() + "x", 60)).isFalse();
    }

    @Test
    void thePageIsReadFromTheTokenAndNothingTheRequestSaysAboutItIsUsed() throws Exception {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        String page = page(admin, "Quotes");
        live(admin, service);

        Response answered = call(organization, tokenFor(admin, page),
                "{\"path\":\"/a\",\"input\":{},\"page\":\"Other__c\",\"user\":\"someone-else\"}");

        assertThat(answered.status()).as(answered.body()).isEqualTo(200);
        JsonNode message = MAPPER.readTree(service.calls().get(0).text());
        assertThat(message.get("page").asString()).isEqualTo(page);
        assertThat(message.get("user").asString()).isEqualTo(organization.admin().person().user().id().toString());
    }

    @Test
    void aRefusalOfTheServiceItselfIsHandedBackAsDataWithItsStatus() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        String page = page(admin, "Quotes");
        live(admin, service);
        service.answer(422, "application/json", "{\"error\":\"count must be positive\"}");

        Response answered = call(organization, tokenFor(admin, page), "/quotes/calculate", "{}");

        assertThat(answered.status()).as(answered.body()).isEqualTo(200);
        assertThat(JsonPath.<Integer>read(answered.body(), "$.data.status")).isEqualTo(422);
        assertThat(JsonPath.<String>read(answered.body(), "$.data.answer.error")).isEqualTo("count must be positive");
    }

    @Test
    void nothingOfTheServicesAnswerExceptItsJsonReachesTheBrowser() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        String page = page(admin, "Quotes");
        live(admin, service);

        Response answered = call(organization, tokenFor(admin, page), "/a", "{}");

        assertThat(answered.header("Set-Cookie")).as("the service's cookie")
                .satisfiesAnyOf(value -> assertThat(value).isEmpty(),
                        value -> assertThat(value.get()).doesNotContain("tracker"));
        assertThat(answered.header("X-Service-Secret")).isEmpty();
        assertThat(answered.body()).doesNotContain("tracker").doesNotContain("never-forwarded");
    }

    // ---- who may call ----

    @Test
    void aPersonsOwnSessionAndATokenWithNoCheckedPageCannotCall() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        page(admin, "Quotes");
        live(admin, service);

        Response session = admin.postJson(CALLS, "{\"path\":\"/a\",\"input\":{}}");
        Response noPage = call(organization, tokenOf(admin.post(TOKENS)), "/a", "{}");

        assertThat(session.status()).isEqualTo(403);
        assertThat(noPage.status()).isEqualTo(403);
        assertThat(service.calls()).isEmpty();
    }

    private static String tokenOf(Response issued) {
        assertThat(issued.status()).as(issued.body()).isEqualTo(201);
        return JsonPath.read(issued.body(), "$.data.token");
    }

    @Test
    void aScriptsTokenCannotReachTheSetupOfTheServiceOrTheApprovalAddress() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        String page = page(admin, "Quotes");
        live(admin, service);
        String token = tokenFor(admin, page);

        for (String[] refused : new String[][] {{"GET", SERVICE}, {"GET", SERVICE + "/catalogue"},
                {"POST", SERVICE}, {"PUT", SERVICE}, {"PUT", SERVICE + "/pages"}, {"POST", SERVICE + "/test"},
                {"POST", SERVICE + "/enable"}, {"POST", SERVICE + "/disable"}, {"POST", SERVICE + "/secret"},
                {"DELETE", SERVICE}, {"GET", CALLS},
                {"POST", "/api/v1/objects/Deal__c/records/0198f9a0-0000-7000-8000-000000000000/approval"}}) {
            Response answer = bearer(organization, token, refused[0], refused[1], "{}");
            assertThat(answer.status()).as(refused[0] + " " + refused[1]).isIn(403, 404, 405);
        }
    }

    @Test
    void aTokenOfAnotherOrganizationIsNotAcceptedHere() {
        Organization first = organization();
        Organization second = organization();
        TestBrowser admin = adminOf(first);
        String page = page(admin, "Quotes");
        live(admin, service);

        Response answer = call(second, tokenFor(admin, page), "/a", "{}");

        assertThat(answer.status()).isEqualTo(401);
        assertThat(service.calls()).isEmpty();
    }

    @Test
    void aPageThatDoesNotExistGetsNoTokenSoItCannotCall() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        live(admin, service);

        Response forged = admin.postJson(TOKENS, "{\"customPage\":\"Forged__c\"}");

        assertThat(forged.status()).isEqualTo(404);
    }

    // ---- which pages may use it ----

    @Test
    void aPageMadeAfterTheServiceWasSwitchedOnMayUseItAndANarrowedListLeavesOthersOut() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        String first = page(admin, "Quotes");
        live(admin, service);
        String later = page(admin, "Later");

        assertThat(call(organization, tokenFor(admin, later), "/a", "{}").status()).as("made after").isEqualTo(200);

        Response narrowed = admin.request("PUT", SERVICE + "/pages", "{\"allPages\":false,\"pages\":[\"" + first
                + "\"],\"version\":" + version(admin) + "}");
        assertThat(narrowed.status()).as(narrowed.body()).isEqualTo(200);
        Response left = call(organization, tokenFor(admin, later), "/a", "{}");
        assertThat(left.status()).isEqualTo(403);
        assertThat(reason(left)).isEqualTo("page_not_allowed");
        assertThat(call(organization, tokenFor(admin, first), "/a", "{}").status()).isEqualTo(200);

        Response none = admin.request("PUT", SERVICE + "/pages", "{\"allPages\":false,\"pages\":[],\"version\":"
                + version(admin) + "}");
        assertThat(none.status()).isEqualTo(200);
        assertThat(call(organization, tokenFor(admin, first), "/a", "{}").status()).as("an emptied list")
                .isEqualTo(403);

        Response everyone = admin.request("PUT", SERVICE + "/pages", "{\"allPages\":true,\"pages\":[],\"version\":"
                + version(admin) + "}");
        assertThat(everyone.status()).isEqualTo(200);
        assertThat(call(organization, tokenFor(admin, later), "/a", "{}").status()).isEqualTo(200);
    }

    @Test
    void aListThatNamesAPageThatDoesNotExistIsRefused() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        page(admin, "Quotes");
        live(admin, service);

        Response refused = admin.request("PUT", SERVICE + "/pages", "{\"allPages\":false,\"pages\":[\"Nothing__c\"],"
                + "\"version\":" + version(admin) + "}");

        assertThat(refused.status()).isEqualTo(400);
    }

    @Test
    void withNoServiceSwitchedOnTheRefusalIsPlain() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        String page = page(admin, "Quotes");

        Response none = call(organization, tokenFor(admin, page), "/a", "{}");

        assertThat(none.status()).isEqualTo(409);
        assertThat(reason(none)).isEqualTo("not_switched_on");
        assertThat(outcome(none)).isEqualTo("not_done");

        live(admin, service);
        assertThat(admin.postJson(SERVICE + "/disable", "{}").status()).isEqualTo(200);
        Response off = call(organization, tokenFor(admin, page), "/a", "{}");
        assertThat(reason(off)).isEqualTo("not_switched_on");
        assertThat(service.calls()).isEmpty();
    }

    // ---- what a page may ask ----

    @Test
    void aPathThatIsNotAPlainShortRelativePathNeverLeaves() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        String page = page(admin, "Quotes");
        live(admin, service);
        String token = tokenFor(admin, page);

        for (String path : List.of("quotes", "/a/../b", "//evil.example.test/x", "/a?x=1", "/a%2fb", "/a b", "/",
                "http://evil.example.test/x", "/a//b")) {
            Response refused = call(organization, token, "{\"path\":\"" + path + "\",\"input\":{}}");
            assertThat(refused.status()).as(path).isEqualTo(400);
        }
        assertThat(service.calls()).isEmpty();
    }

    @Test
    void aMessageOverTheBoundIsRefusedBeforeAnythingIsSent() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        String page = page(admin, "Quotes");
        live(admin, service);

        Response refused = call(organization, tokenFor(admin, page), "/a",
                "{\"text\":\"" + "x".repeat(70_000) + "\"}");

        assertThat(refused.status()).isEqualTo(413);
        assertThat(reason(refused)).isEqualTo("request_too_large");
        assertThat(service.calls()).isEmpty();
    }

    // ---- what the service may do wrong ----

    @Test
    void aSlowServiceIsATimeoutThatSaysItDoesNotKnowAndNothingIsRepeated() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        String page = page(admin, "Quotes");
        live(admin, service);
        service.delay(5_000);

        Response slow = call(organization, tokenFor(admin, page), "/a", "{}");

        assertThat(slow.status()).isEqualTo(503);
        assertThat(reason(slow)).isEqualTo("timed_out");
        assertThat(outcome(slow)).isEqualTo("unknown");
        assertThat(JsonPath.<String>read(slow.body(), "$.error.message")).contains("do not know whether");
        assertThat(service.calls()).as("never repeated by itself").hasSize(1);
    }

    @Test
    void aRedirectAWrongTypeAServerErrorAndATooLargeAnswerAreFailuresInOurWords() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        String page = page(admin, "Quotes");
        live(admin, service);
        String token = tokenFor(admin, page);
        List<String> reasons = new ArrayList<>();

        service.redirectTo("https://elsewhere.example.test/");
        reasons.add(reason(call(organization, token, "/a", "{}")));
        service.answer(200, "text/html", "<html>a page</html>");
        reasons.add(reason(call(organization, token, "/a", "{}")));
        service.answer(200, "application/json", "{}");
        assertThat(call(organization, token, "/a", "{}").status()).as("a success ends the run of failures")
                .isEqualTo(200);
        service.answer(200, "application/json", "this is not json");
        reasons.add(reason(call(organization, token, "/a", "{}")));
        service.largeAnswer(true);
        reasons.add(reason(call(organization, token, "/a", "{}")));

        assertThat(reasons).containsExactly("redirect_refused", "answer_not_json", "answer_not_json",
                "response_too_large");
        assertThat(service.calls()).as("the redirect was not followed").hasSize(5);
    }

    @Test
    void aServerErrorAnd429AreFailuresAndFourHundredsAreTheServicesOwnAnswer() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        String page = page(admin, "Quotes");
        live(admin, service);
        String token = tokenFor(admin, page);

        service.answer(500, "application/json", "{\"stack\":\"secret\"}");
        Response failed = call(organization, token, "/a", "{}");
        service.answer(429, "application/json", "{}");
        Response busy = call(organization, token, "/a", "{}");

        assertThat(failed.status()).isEqualTo(503);
        assertThat(reason(failed)).isEqualTo("service_failed");
        assertThat(failed.body()).doesNotContain("stack").doesNotContain("secret");
        assertThat(reason(busy)).isEqualTo("service_busy");
    }

    @Test
    void anOutageOfTheServiceIsAStableReasonAndTheBreakerOpensSoNoCallIsMadeForAWhile() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        String page = page(admin, "Quotes");
        live(admin, service);
        String token = tokenFor(admin, page);
        service.outage(true);

        for (int i = 0; i < 3; i++) {
            assertThat(call(organization, token, "/a", "{}").status()).isEqualTo(503);
        }
        int before = service.requests();
        Response held = call(organization, token, "/a", "{}");

        assertThat(reason(held)).isEqualTo("unavailable");
        assertThat(outcome(held)).isEqualTo("not_done");
        assertThat(held.header("Retry-After")).isPresent();
        assertThat(service.requests()).as("no call while the breaker is open").isEqualTo(before);
        assertThat(JsonPath.<String>read(admin.get(SERVICE).body(), "$.data.circuit")).isEqualTo("OPEN");
        assertThat(JsonPath.<String>read(admin.get(SERVICE).body(), "$.data.state")).isEqualTo("FAILING");
    }

    // ---- limits ----

    @Test
    void onePersonCannotMakeMoreCallsAMinuteThanTheLimit() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        String page = page(admin, "Quotes");
        live(admin, service);
        String token = tokenFor(admin, page);

        for (int i = 0; i < 8; i++) {
            assertThat(call(organization, token, "/a", "{}").status()).as("call " + i).isEqualTo(200);
        }
        Response limited = call(organization, token, "/a", "{}");

        assertThat(limited.status()).isEqualTo(429);
        assertThat(reason(limited)).isEqualTo("limited");
        assertThat(limited.header("Retry-After")).isPresent();
        assertThat(service.calls()).hasSize(8);
    }

    @Test
    void callsInProgressAreBoundedForTheOrganizationAndTheOrdinaryApiStaysFree() {
        Organization organization = organization();
        TestBrowser admin = adminOf(organization);
        String page = page(admin, "Quotes");
        live(admin, service);
        service.delay(2_000);
        List<CompletableFuture<Response>> slow = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            String token = tokenFor(admin, page);
            slow.add(CompletableFuture.supplyAsync(() -> call(organization, token, "/a", "{}")));
        }
        waitUntil(() -> service.requests() >= 3);

        Response fourth = call(organization, tokenFor(admin, page), "/a", "{}");
        long started = System.nanoTime();
        Response ordinary = admin.get("/api/v1/auth/me");
        long tookMillis = (System.nanoTime() - started) / 1_000_000;

        assertThat(fourth.status()).isEqualTo(429);
        assertThat(reason(fourth)).isEqualTo("busy");
        assertThat(ordinary.status()).isEqualTo(200);
        assertThat(tookMillis).as("the ordinary API does not wait for the service").isLessThan(1_500);
        slow.forEach(future -> assertThat(future.join().status()).isEqualTo(200));
    }

    @Test
    void aSlowServiceOfOneOrganizationDoesNotSlowAnother() {
        Organization slowOrganization = organization();
        TestBrowser slowAdmin = adminOf(slowOrganization);
        String slowPage = page(slowAdmin, "Quotes");
        live(slowAdmin, service);
        service.delay(2_500);
        List<CompletableFuture<Response>> slow = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            String token = tokenFor(slowAdmin, slowPage);
            slow.add(CompletableFuture.supplyAsync(() -> call(slowOrganization, token, "/a", "{}")));
        }
        waitUntil(() -> service.requests() >= 3);

        try (PageServiceReceiver other = new PageServiceReceiver()) {
            Organization organization = organization();
            TestBrowser admin = adminOf(organization);
            String page = page(admin, "Orders");
            live(admin, other);
            String token = tokenFor(admin, page);
            long started = System.nanoTime();
            Response quick = call(organization, token, "/a", "{}");
            long tookMillis = (System.nanoTime() - started) / 1_000_000;

            assertThat(quick.status()).isEqualTo(200);
            assertThat(tookMillis).as("another organization's slow service holds nothing of ours").isLessThan(1_500);
        }
        slow.forEach(CompletableFuture::join);
    }

    private static void waitUntil(java.util.function.BooleanSupplier condition) {
        long end = System.nanoTime() + java.time.Duration.ofSeconds(15).toNanos();
        while (!condition.getAsBoolean() && System.nanoTime() < end) {
            try {
                Thread.sleep(50);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        assertThat(condition.getAsBoolean()).as("the condition came true in time").isTrue();
    }
}
