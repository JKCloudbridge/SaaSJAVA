package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.identity.PlatformRole;
import app.platform.sharedkernel.ActorId;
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
 * The object datasets of the report engine (R1D, ADR-0312) against a real PostgreSQL.
 *
 * <p><strong>The proof of the sprint.</strong> For view-all, an approver and two plant heads the engine reproduces two
 * numbers that Java counts today: the chart "fill-ins by month and status" of the Management Core Home page, and the
 * chart "templates by level and document type" of the Quality Management System page (the one record-based number
 * of that page). The dashboards' rule for a month with nothing is a count of zero, the engine has no group for it; the
 * test fills in the zeros. Also: the application narrows the objects several applications share, so a record of
 * another application is never counted; every endpoint is allowed, denied, cross-tenant, forged, platform and
 * unauthenticated as any other; and a refusal is in fixed words with its code.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {"platform.outbox.enabled=true", "platform.workflow.enabled=false"})
class ReportObjectsIT extends ReportsSupport {

    private static final String FILL = "InspectionFill";
    private static final String TEMPLATE = "InspectionTemplate";

    private static String path(String object, String what, String application) {
        return "/api/v1/reports/objects/" + object + "/" + what + "?application=" + application;
    }

    private static Response query(TestBrowser browser, String object, String application, String body) {
        return browser.postJson(path(object, "query", application), body);
    }

    private static String equal(String field, String value) {
        return "{\"op\":\"EQ\",\"field\":\"" + field + "\",\"values\":[\"" + value + "\"]}";
    }

    private static List<List<String>> rows(Response answer) {
        assertThat(answer.status()).as(answer.body()).isEqualTo(200);
        return JsonPath.read(answer.body(), "$.data.rows");
    }

    // ---- proof (a): the chart of fill-ins by month and status ----

    private Map<String, Long> engineByMonthAndStatus(TestBrowser browser, List<String> months) {
        String in = months.stream().map(month -> "\"" + month + "\"").reduce((a, b) -> a + "," + b).orElseThrow();
        Response answer = query(browser, FILL, CORE, "{\"filter\":{\"op\":\"AND\",\"items\":["
                + "{\"op\":\"IS_EMPTY\",\"field\":\"parentFill\"},"
                + "{\"op\":\"IN\",\"field\":\"period\",\"values\":[" + in + "]}]},"
                + "\"keys\":[{\"field\":\"period\"},{\"field\":\"status\"}],\"totals\":[{\"aggregate\":\"COUNT\"}]}");
        Map<String, Long> counts = new TreeMap<>();
        for (List<String> row : rows(answer)) {
            counts.put(row.get(0) + "|" + row.get(1), Long.parseLong(row.get(2)));
        }
        return counts;
    }

    @Test
    void theEngineReproducesTheChartOfFillInsByMonthAndStatusForEveryViewer() {
        Filled filled = filled();
        var setting = filled.plants().world().setting();
        Map<String, TestBrowser> viewers = new LinkedHashMap<>();
        viewers.put("view-all", holding(setting, "Observer").browser());
        viewers.put("approver", filled.plants().world().approver().browser());
        viewers.put("plant head 1", filled.plants().head1().browser());
        viewers.put("plant head 2", filled.plants().head2().browser());

        long seen = 0;
        for (var viewer : viewers.entrySet()) {
            TileTable chartTable = tileTable(viewer.getValue(), "Plant comparison", "t9", null);
            List<String> months = new java.util.ArrayList<>();
            for (int row = 0; row < chartTable.rows().size(); row++) {
                months.add(chartTable.cell(row, "MONTH"));
            }
            if (months.isEmpty()) {
                continue;
            }
            Map<String, Long> engine = engineByMonthAndStatus(viewer.getValue(), months);
            for (int index = 0; index < months.size(); index++) {
                for (String status : List.of("draft", "submitted", "returned", "approved")) {
                    long chart = Long.parseLong(chartTable.cell(index, status.toUpperCase()));
                    long counted = engine.getOrDefault(months.get(index) + "|" + status.toUpperCase(), 0L);
                    assertThat(counted).as(viewer.getKey() + ", " + months.get(index) + ", " + status)
                            .isEqualTo(chart);
                    seen += chart;
                }
            }
        }
        assertThat(seen).as("the comparison is not between two empty answers").isGreaterThan(4);
    }

    // ---- proof (b): templates by level and document type (the page that once drew the chart was removed in R4) ----

    @Test
    void theEngineCountsTemplatesByLevelAndDocumentTypeForEveryViewer() {
        Filled filled = filled();
        var setting = filled.plants().world().setting();
        entitlements.override(setting.organization().id(), "document-management", true, ActorId.SYSTEM);
        TestBrowser creator = filled.plants().creator();
        template(creator, "{\"name\":\"" + newName() + "\",\"level\":\"L1\",\"documentType\":\"DOCA\"}");
        template(creator, "{\"name\":\"" + newName() + "\",\"level\":\"L1\",\"documentType\":\"DOCA\"}");
        template(creator, "{\"name\":\"" + newName() + "\",\"level\":\"L2\",\"documentType\":\"DOCC\"}");

        Map<String, TestBrowser> viewers = new LinkedHashMap<>();
        viewers.put("owner", creator);
        viewers.put("view-all", holding(setting, "Observer").browser());
        viewers.put("approver", filled.plants().world().approver().browser());
        long seen = 0;
        for (var viewer : viewers.entrySet()) {
            Response answer = query(viewer.getValue(), TEMPLATE, "document-management", "{\"filter\":{\"op\":\"OR\","
                    + "\"items\":[{\"op\":\"EQ\",\"field\":\"retired\",\"values\":[false]},"
                    + "{\"op\":\"IS_EMPTY\",\"field\":\"retired\"}]},"
                    + "\"keys\":[{\"field\":\"level\"},{\"field\":\"documentType\"}],"
                    + "\"totals\":[{\"aggregate\":\"COUNT\"}]}");
            Map<String, Long> fromTheEngine = new TreeMap<>();
            for (List<String> row : rows(answer)) {
                fromTheEngine.put((row.get(0) == null ? "" : row.get(0)) + "|" + (row.get(1) == null ? ""
                        : row.get(1)), Long.parseLong(row.get(2)));
            }
            if ("owner".equals(viewer.getKey())) {
                assertThat(fromTheEngine).as("the owner sees the three documents just made")
                        .containsEntry("L1|DOCA", 2L).containsEntry("L2|DOCC", 1L);
            }
            seen += fromTheEngine.values().stream().mapToLong(Long::longValue).sum();
        }
        assertThat(seen).isGreaterThan(3);
    }

    // ---- the application narrows what several applications share ----

    @Test
    void aRecordOfAnotherApplicationIsNeverCounted() {
        Filled filled = filled();
        var setting = filled.plants().world().setting();
        TestBrowser approver = filled.plants().world().approver().browser();
        entitlements.override(setting.organization().id(), "document-management", true, ActorId.SYSTEM);
        TestBrowser creator = filled.plants().creator();
        // Two documents that are not routed to Management Core: Document Management shows them, Management Core never.
        template(creator, "{\"name\":\"" + newName() + "\",\"level\":\"L1\",\"documentType\":\"DOCA\"}");
        template(creator, "{\"name\":\"" + newName() + "\",\"level\":\"L1\",\"documentType\":\"DOCA\"}");
        String all = "{\"keys\":[{\"field\":\"level\"}],\"totals\":[{\"aggregate\":\"COUNT\"}]}";

        long everything = rows(query(approver, TEMPLATE, "document-management", all)).stream()
                .mapToLong(row -> Long.parseLong(row.get(1))).sum();
        long mine = rows(query(approver, TEMPLATE, CORE, all)).stream()
                .mapToLong(row -> Long.parseLong(row.get(1))).sum();

        assertThat(mine).as("the document the world routed to Management Core").isGreaterThanOrEqualTo(1);
        assertThat(everything - mine).as("the two that belong to no application are never counted here")
                .isEqualTo(2);
        assertThat(JsonPath.<Boolean>read(approver.get(path(TEMPLATE, "dataset", CORE)).body(), "$.data.narrowed"))
                .isTrue();
        assertThat(JsonPath.<Boolean>read(approver.get(path(TEMPLATE, "dataset", "document-management")).body(),
                "$.data.narrowed")).isFalse();
        assertThat(rows(query(approver, TEMPLATE, CORE, "{\"filter\":{\"op\":\"IS_EMPTY\",\"field\":"
                + "\"application\"},\"keys\":[{\"field\":\"level\"}],\"totals\":[{\"aggregate\":\"COUNT\"}]}")))
                .as("a condition of the caller cannot widen the application").isEmpty();
    }

    // ---- the dataset ----

    @Test
    void theDatasetGivesEachFieldItsRoleByTypeAndTheServerHoldsTheList() {
        Filled filled = filled();
        TestBrowser approver = filled.plants().world().approver().browser();

        Response dataset = approver.get(path(FILL, "dataset", CORE));

        assertThat(dataset.status()).as(dataset.body()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(dataset.body(), "$.data.fields[?(@.name=='score')].role").get(0))
                .isEqualTo("MEASURE");
        assertThat(JsonPath.<List<List<String>>>read(dataset.body(), "$.data.fields[?(@.name=='score')].totals").get(0))
                .contains("SUM", "AVERAGE", "SMALLEST", "LARGEST", "COUNT_DISTINCT");
        assertThat(JsonPath.<List<String>>read(dataset.body(), "$.data.fields[?(@.name=='period')].role").get(0))
                .isEqualTo("DIMENSION");
        assertThat(JsonPath.<List<List<String>>>read(dataset.body(),
                "$.data.fields[?(@.name=='createdAt')].grains").get(0))
                .containsExactly("DAY", "MONTH", "YEAR");
        assertThat(JsonPath.<Number>read(dataset.body(), "$.data.limits.maxKeys").intValue()).isEqualTo(3);
        assertThat(JsonPath.<Boolean>read(dataset.body(), "$.data.narrowed")).isTrue();
    }

    @Test
    void totalsOfNumbersAreExactAndAGroupWithNoValueHasNoTotalNeverZero() {
        Filled filled = filled();
        TestBrowser approver = filled.plants().world().approver().browser();

        Response answer = query(approver, FILL, CORE, "{\"filter\":{\"op\":\"IS_EMPTY\",\"field\":\"score\"},"
                + "\"keys\":[{\"field\":\"status\"}],\"totals\":[{\"aggregate\":\"COUNT\"},"
                + "{\"field\":\"score\",\"aggregate\":\"SUM\"}]}");
        Response scored = query(approver, FILL, CORE, "{\"filter\":" + equal("period", CURRENT)
                + ",\"keys\":[{\"field\":\"status\"}],\"totals\":[{\"field\":\"score\",\"aggregate\":\"SUM\"}]}");

        assertThat(rows(answer)).as("fill-ins with no score exist").isNotEmpty();
        for (List<String> row : rows(answer)) {
            assertThat(row.get(2)).as("a group in which nothing has a score has no sum, never zero").isNull();
        }
        assertThat(rows(scored).stream().map(row -> row.get(1)).toList()).contains("90").contains("70");
    }

    // ---- who may ask ----

    @Test
    void everyEndpointIsAllowedDeniedCrossTenantForgedPlatformAndUnauthenticatedLikeAnyOther() {
        Filled filled = filled();
        var setting = filled.plants().world().setting();
        TestBrowser approver = filled.plants().world().approver().browser();
        TestBrowser nobody = outsider(setting).browser();
        String all = "{\"keys\":[{\"field\":\"status\"}],\"totals\":[{\"aggregate\":\"COUNT\"}]}";

        assertThat(approver.get(path(FILL, "dataset", CORE)).status()).isEqualTo(200);
        assertThat(query(approver, FILL, CORE, all).status()).isEqualTo(200);

        // A person who may not read the object, an object that does not exist and an object a platform module owns
        // are answered in the same words.
        Response denied = query(nobody, FILL, CORE, all);
        Response unknown = query(nobody, "NoSuchObject__c", CORE, all);
        Response owned = query(nobody, "User", CORE, all);
        Response ownedByAnApprover = query(approver, "User", CORE, all);
        assertThat(denied.status()).isEqualTo(404);
        assertThat(JsonPath.<String>read(denied.body(), "$.error.message"))
                .isEqualTo(JsonPath.<String>read(unknown.body(), "$.error.message"))
                .isEqualTo(JsonPath.<String>read(owned.body(), "$.error.message"));
        assertThat(ownedByAnApprover.status()).isEqualTo(404);
        assertThat(nobody.get(path(FILL, "dataset", CORE)).status()).isEqualTo(404);
        assertThat(approver.get(path("NoSuchObject__c", "dataset", CORE)).status()).isEqualTo(404);
        assertThat(query(approver, FILL, "no-such-application", all).status()).isEqualTo(404);

        // Another organization counts nothing of mine, and a forged header changes nothing.
        World theirs = world(2, "FIXED_AND_REPEATABLE", false);
        String[] forged = {"X-Tenant-Id", theirs.setting().organization().id().value().toString(),
            "X-Forwarded-Host", theirs.setting().organization().host(), "X-Organization",
            theirs.setting().organization().tenant().slug()};
        Response theirs404 = query(theirs.approver().browser(), "User", CORE, all);
        assertThat(theirs404.status()).isEqualTo(404);
        Response theirView = query(theirs.approver().browser(), FILL, CORE, all);
        assertThat(theirView.status() == 404 || rows(theirView).isEmpty()).isTrue();
        Response forgedView = approver.postJson(path(FILL, "query", CORE), all, forged);
        assertThat(forgedView.status()).as("still mine").isEqualTo(200);
        assertThat(rows(forgedView)).isNotEmpty();

        TestBrowser platform = TestPlatform.signedIn(port, TestPlatform.person(users, PlatformRole.PLATFORM_ADMIN));
        assertThat(platform.get(path(FILL, "dataset", CORE)).status()).isEqualTo(404);
        assertThat(query(platform, FILL, CORE, all).status()).isEqualTo(404);
        TestBrowser anonymous = new TestBrowser(port, setting.organization().host());
        Response unsigned = query(anonymous, FILL, CORE, all);
        assertThat(unsigned.status()).isEqualTo(401);
        assertThat(JsonPath.<String>read(unsigned.body(), "$.error.code")).isEqualTo("UNAUTHENTICATED");
        assertThat(approver.postJsonWithoutCsrfHeader(path(FILL, "query", CORE), all).status()).isEqualTo(403);
    }

    @Test
    void aViewerOfARecordNarrowedByShareSeesTheSameCountsAsTheirList() {
        Filled filled = filled();
        TestBrowser head1 = filled.plants().head1().browser();

        Response grouped = query(head1, FILL, CORE, "{\"keys\":[{\"field\":\"plant\"}],"
                + "\"totals\":[{\"aggregate\":\"COUNT\"}]}");
        Response list = head1.postJson(FILL_INS + "/query?application=" + CORE, "{\"size\":200}");

        assertThat(rows(grouped)).as("a plant head sees one plant").hasSize(1);
        long counted = Long.parseLong(rows(grouped).get(0).get(1));
        assertThat(counted).isEqualTo(JsonPath.<List<Object>>read(list.body(), "$.data.rows").size());
    }

    @Test
    void aCountWithoutAGroupingAnswersOneRow() {
        Filled filled = filled();
        TestBrowser approver = filled.plants().world().approver().browser();

        List<List<String>> counted = rows(query(approver, FILL, CORE, "{\"totals\":[{\"aggregate\":\"COUNT\"}]}"));

        assertThat(counted).hasSize(1);
        assertThat(counted.get(0)).hasSize(1);
    }

    // ---- refusals ----

    @Test
    void aRefusalIsInFixedWordsWithItsCodeAndRepeatsNothingTyped() {
        Filled filled = filled();
        TestBrowser approver = filled.plants().world().approver().browser();
        String junk = "zz-typed-zz";

        Response unknownAggregate = query(approver, FILL, CORE, "{\"keys\":[{\"field\":\"status\"}],"
                + "\"totals\":[{\"aggregate\":\"" + junk + "\"}]}");
        Response unknownField = query(approver, FILL, CORE, "{\"keys\":[{\"field\":\"" + junk
                + "\"}],\"totals\":[{\"aggregate\":\"COUNT\"}]}");
        Response badGrain = query(approver, FILL, CORE, "{\"keys\":[{\"field\":\"createdAt\",\"grain\":\"" + junk
                + "\"}],\"totals\":[{\"aggregate\":\"COUNT\"}]}");
        Response noTotal = query(approver, FILL, CORE, "{\"keys\":[{\"field\":\"status\"}]}");
        Response badValue = query(approver, FILL, CORE, "{\"filter\":" + equal("score", junk)
                + ",\"keys\":[{\"field\":\"status\"}],\"totals\":[{\"aggregate\":\"COUNT\"}]}");

        assertThat(codesOf(unknownAggregate)).containsExactly("unknown_aggregate");
        assertThat(codesOf(unknownField)).containsExactly("unknown_key_field");
        assertThat(codesOf(badGrain)).containsExactly("unknown_grain");
        assertThat(codesOf(noTotal)).containsExactly("no_total");
        assertThat(codesOf(badValue)).containsExactly("bad_filter");
        for (Response refused : List.of(unknownAggregate, unknownField, badGrain, noTotal, badValue)) {
            assertThat(refused.status()).isEqualTo(400);
            assertThat(refused.body().replaceAll("\"(requestId|traceId)\":\"[^\"]*\"", "")).doesNotContain(junk);
        }
    }

    private static List<String> codesOf(Response refused) {
        return JsonPath.read(refused.body(), "$.error.fields.code");
    }
}
