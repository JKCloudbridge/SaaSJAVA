package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.identity.PlatformRole;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestPlatform;
import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * The approval dataset of the report engine (R1D, ADR-0313) against a real PostgreSQL.
 *
 * <p><strong>The proof of the sprint.</strong> The tile "waiting for review" of the Management Core Home page equals
 * the pending requests of the approval dataset for the approver and for each plant head; and for every viewer the
 * dataset equals the list of requests the same person sees, by status (the rule is the approval module's own, never a
 * second one). A person who may only read the fill-in headers, with no approval to decide or submit and no ability to
 * view approvals, is counted nothing here although the tile counts for them: the difference is the rule that an
 * approval grants no access and is shown, not hidden.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {"platform.outbox.enabled=true", "platform.workflow.enabled=false"})
class ReportApprovalsIT extends ReportsSupport {

    private static final String FILL = "InspectionFill";

    private static String query(String object) {
        return "/api/v1/reports/approvals/" + object + "/query?application=" + CORE;
    }

    private static Response ask(TestBrowser browser, String object, String body) {
        return browser.postJson(query(object), body);
    }

    private static List<List<String>> rows(Response answer) {
        assertThat(answer.status()).as(answer.body()).isEqualTo(200);
        return JsonPath.read(answer.body(), "$.data.rows");
    }

    private static Map<String, Long> byStatus(TestBrowser browser) {
        Map<String, Long> counts = new TreeMap<>();
        for (List<String> row : rows(ask(browser, FILL, "{\"keys\":[\"STATUS\"],\"totals\":[\"COUNT\"]}"))) {
            counts.put(row.get(0), Long.parseLong(row.get(1)));
        }
        return counts;
    }

    /** What the list of requests shows the same person, by status. */
    private static Map<String, Long> shownInList(TestBrowser browser) {
        Map<String, Long> counts = new TreeMap<>();
        String cursor = null;
        do {
            Response page = browser.get("/api/v1/approvals/instances?object=" + FILL + "&limit=100"
                    + (cursor == null ? "" : "&cursor=" + cursor));
            assertThat(page.status()).as(page.body()).isEqualTo(200);
            for (String status : JsonPath.<List<String>>read(page.body(), "$.data[*].status")) {
                counts.merge(status, 1L, Long::sum);
            }
            cursor = JsonPath.<Boolean>read(page.body(), "$.pagination.hasMore")
                    ? JsonPath.<String>read(page.body(), "$.pagination.nextCursor") : null;
        } while (cursor != null);
        return counts;
    }

    private static long waitingTile(TestBrowser browser) {
        Response home = browser.postJson(HOME, "{}");
        assertThat(home.status()).as(home.body()).isEqualTo(200);
        return JsonPath.<Number>read(home.body(), "$.data.tiles.waitingForReview.value").longValue();
    }

    @Test
    void theTileWaitingForReviewEqualsThePendingRequestsOfTheDatasetForThoseWhoSeeThemThroughTheirRecords() {
        Filled filled = filled();
        TestBrowser admin = filled.plants().world().setting().admin();
        TestBrowser approver = filled.plants().world().approver().browser();

        // Whoever may view every approval sees the requests of the records they can read: the tile's own number.
        assertThat(byStatus(admin).get("PENDING")).isEqualTo(waitingTile(admin)).isEqualTo(3);
        // A plant head sees what they submitted, and the tile counts what they can read: the same fill-ins.
        assertThat(byStatus(filled.plants().head1().browser()).get("PENDING"))
                .isEqualTo(waitingTile(filled.plants().head1().browser())).isEqualTo(1);
        assertThat(byStatus(filled.plants().head2().browser()).get("PENDING"))
                .isEqualTo(waitingTile(filled.plants().head2().browser())).isEqualTo(2);
        // The approver holds two of the three tasks and may not view every approval: the rule is the list's, so the
        // dataset says 2 where the tile, which counts every pending fill-in they can read, says 3.
        assertThat(waitingTile(approver)).isEqualTo(3);
        assertThat(byStatus(approver).get("PENDING")).isEqualTo(shownInList(approver).get("PENDING")).isEqualTo(2);
    }

    @Test
    void forEveryViewerTheDatasetEqualsTheListOfRequestsTheSamePersonSees() {
        Filled filled = filled();
        var setting = filled.plants().world().setting();
        Map<String, TestBrowser> viewers = new LinkedHashMap<>();
        viewers.put("approver", filled.plants().world().approver().browser());
        viewers.put("the administrator, who may view every approval", setting.admin());
        viewers.put("plant head 1", filled.plants().head1().browser());
        viewers.put("plant head 2", filled.plants().head2().browser());
        viewers.put("a reviewer who holds tasks", filled.plants().reviewerA().browser());
        viewers.put("a reader of the headers", holding(setting, "Observer").browser());
        viewers.put("a person with no right to the fill-ins", outsider(setting).browser());

        long seen = 0;
        for (var viewer : viewers.entrySet()) {
            Map<String, Long> dataset = viewer.getKey().startsWith("a person with no") ? Map.of()
                    : byStatus(viewer.getValue());
            Map<String, Long> list = shownInList(viewer.getValue());
            assertThat(dataset).as(viewer.getKey()).isEqualTo(list);
            seen += list.values().stream().mapToLong(Long::longValue).sum();
        }
        assertThat(seen).as("not a comparison of empty answers").isGreaterThan(5);
    }

    @Test
    void aPersonWhoOnlyReadsTheHeadersIsCountedNothingAlthoughTheTileCountsForThem() {
        Filled filled = filled();
        TestBrowser reader = holding(filled.plants().world().setting(), "Observer").browser();

        assertThat(waitingTile(reader)).as("the tile counts every pending fill-in they can read").isEqualTo(3);
        assertThat(rows(ask(reader, FILL, "{\"totals\":[\"COUNT\"]}")).get(0).get(0)).as("an approval grants no access")
                .isEqualTo("0");
    }

    @Test
    void theDaysAreWorkedOutForPendingAndDecidedRequestsAndAGroupWithNoneHasNone() {
        Filled filled = filled();
        TestBrowser approver = filled.plants().world().approver().browser();

        List<List<String>> rows = rows(ask(approver, FILL, "{\"keys\":[\"STATUS\"],\"totals\":[\"COUNT\","
                + "\"RECORDS\",\"AVERAGE_WAITING_DAYS\",\"LARGEST_WAITING_DAYS\",\"AVERAGE_DECISION_DAYS\"]}"));

        for (List<String> row : rows) {
            boolean pending = "PENDING".equals(row.get(0));
            assertThat(row.get(3) != null).as(row.get(0) + " has days waiting only while pending").isEqualTo(pending);
            assertThat(row.get(4) != null).isEqualTo(pending);
            assertThat(row.get(5) != null).as(row.get(0) + " has days to decide only once decided")
                    .isEqualTo(!pending);
        }
        assertThat(rows.stream().map(row -> row.get(0)).toList()).contains("PENDING", "APPROVED");
    }

    @Test
    void keysOfTheOtherKindsGroupAndTheApplicationAndTheStatesNarrow() {
        Filled filled = filled();
        TestBrowser approver = filled.plants().world().setting().admin();

        Response grouped = ask(approver, FILL, "{\"statuses\":[\"PENDING\"],\"keys\":[\"PROCESS\",\"STEP\","
                + "\"STARTED_MONTH\"],\"totals\":[\"COUNT\"]}");
        long pending = rows(grouped).stream().mapToLong(row -> Long.parseLong(row.get(3))).sum();
        assertThat(pending).isEqualTo(3);
        assertThat(rows(ask(approver, FILL, "{\"statuses\":[\"PENDING\"],\"keys\":[\"DECIDED_MONTH\"],"
                + "\"totals\":[\"COUNT\"]}")).get(0).get(0)).as("a pending request has no month decided").isNull();
        assertThat(rows(ask(approver, "InspectionTemplate", "{\"totals\":[\"COUNT\"]}")).get(0).get(0))
                .as("the object chooses whose requests").isNotEqualTo("-1");
    }

    // ---- the registry ----

    @Test
    void theRegistryNamesTheThreeKindsAndEachDatasetIsDescribedBytheServer() {
        Filled filled = filled();
        TestBrowser approver = filled.plants().world().approver().browser();

        Response registry = approver.get("/api/v1/reports/datasets?application=" + CORE);
        Response dataset = approver.get("/api/v1/reports/approvals/dataset?application=" + CORE);

        assertThat(registry.status()).as(registry.body()).isEqualTo(200);
        List<String> kinds = JsonPath.read(registry.body(), "$.data[*].kind");
        assertThat(kinds).contains("TEMPLATE", "OBJECT", "APPROVAL").doesNotContain("PIVOT");
        assertThat(kinds.stream().filter("OBJECT"::equals).count()).isGreaterThanOrEqualTo(1);
        assertThat(JsonPath.<List<String>>read(registry.body(), "$.data[?(@.id=='" + FILL + "')].queryPath").get(0))
                .isEqualTo("/api/v1/reports/objects/InspectionFill/query");
        assertThat(JsonPath.<List<String>>read(dataset.body(), "$.data.keys[*].name")).containsExactly("PROCESS",
                "STATUS", "STEP", "ATTENTION", "STARTED_MONTH", "DECIDED_MONTH");
        assertThat(JsonPath.<List<String>>read(dataset.body(), "$.data.totals[*].name")).hasSize(5);
    }

    // ---- who may ask, and refusals ----

    @Test
    void everyEndpointIsAllowedDeniedCrossTenantForgedPlatformAndUnauthenticatedLikeAnyOther() {
        Filled filled = filled();
        var setting = filled.plants().world().setting();
        TestBrowser approver = filled.plants().world().approver().browser();
        String all = "{\"totals\":[\"COUNT\"]}";

        assertThat(ask(approver, FILL, all).status()).isEqualTo(200);
        Response unknown = ask(approver, "NoSuchObject__c", all);
        assertThat(rows(unknown).get(0).get(0)).as("an object with no request they may see: no request").isEqualTo("0");
        assertThat(ask(approver, FILL, all).status()).isEqualTo(200);
        assertThat(approver.postJson("/api/v1/reports/approvals/" + FILL + "/query?application=no-such-application",
                all).status()).isEqualTo(404);

        World theirs = world(2, "FIXED_AND_REPEATABLE", false);
        String[] forged = {"X-Tenant-Id", theirs.setting().organization().id().value().toString(),
            "X-Forwarded-Host", theirs.setting().organization().host(), "X-Organization",
            theirs.setting().organization().tenant().slug()};
        Response theirView = ask(theirs.approver().browser(), FILL, all);
        assertThat(theirView.status() == 404 || "0".equals(rows(theirView).get(0).get(0))).isTrue();
        Response forgedView = approver.postJson(query(FILL), all, forged);
        assertThat(rows(forgedView).get(0).get(0)).as("still mine").isNotEqualTo("0");

        TestBrowser platform = TestPlatform.signedIn(port, TestPlatform.person(users, PlatformRole.PLATFORM_ADMIN));
        assertThat(ask(platform, FILL, all).status()).isEqualTo(404);
        assertThat(platform.get("/api/v1/reports/approvals/dataset?application=" + CORE).status()).isEqualTo(404);
        assertThat(platform.get("/api/v1/reports/datasets?application=" + CORE).status()).isEqualTo(404);
        TestBrowser anonymous = new TestBrowser(port, setting.organization().host());
        assertThat(ask(anonymous, FILL, all).status()).isEqualTo(401);
        assertThat(approver.postJsonWithoutCsrfHeader(query(FILL), all).status()).isEqualTo(403);
    }

    @Test
    void aRefusalIsInFixedWordsWithItsCodeAndRepeatsNothingTyped() {
        Filled filled = filled();
        TestBrowser approver = filled.plants().world().approver().browser();
        String junk = "zz-typed-zz";

        Response noTotal = ask(approver, FILL, "{\"keys\":[\"STATUS\"]}");
        Response badKey = ask(approver, FILL, "{\"keys\":[\"" + junk + "\"],\"totals\":[\"COUNT\"]}");
        Response badTotal = ask(approver, FILL, "{\"totals\":[\"" + junk + "\"]}");
        Response badStatus = ask(approver, FILL, "{\"statuses\":[\"" + junk + "\"],\"totals\":[\"COUNT\"]}");
        Response tooMany = ask(approver, FILL, "{\"keys\":[\"PROCESS\",\"STATUS\",\"STEP\",\"ATTENTION\"],"
                + "\"totals\":[\"COUNT\"]}");
        Response twice = ask(approver, FILL, "{\"keys\":[\"STATUS\",\"STATUS\"],\"totals\":[\"COUNT\"]}");

        assertThat(codes(noTotal)).containsExactly("no_total");
        assertThat(codes(badKey)).containsExactly("unknown_key");
        assertThat(codes(badTotal)).containsExactly("unknown_total");
        assertThat(codes(badStatus)).containsExactly("bad_status");
        assertThat(codes(tooMany)).containsExactly("too_many_keys");
        assertThat(codes(twice)).containsExactly("repeated_key");
        for (Response refused : List.of(noTotal, badKey, badTotal, badStatus, tooMany, twice)) {
            assertThat(refused.status()).isEqualTo(400);
            assertThat(refused.body().replaceAll("\"(requestId|traceId)\":\"[^\"]*\"", "")).doesNotContain(junk);
        }
    }

    private static List<String> codes(Response refused) {
        return JsonPath.read(refused.body(), "$.error.fields.code");
    }
}
