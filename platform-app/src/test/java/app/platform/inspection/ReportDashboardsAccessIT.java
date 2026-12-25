package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.identity.PlatformRole;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestPlatform;
import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * Who may do what with a saved dashboard (R3, ADR-0316), every endpoint answered for the right people only: allowed,
 * denied, another organization, forged headers, the platform host, not signed in. Personal and shared; building needs
 * one ability and sharing another; a shared dashboard holds shared reports only; versions, names and limits; a refused
 * dashboard stores nothing and says where.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {"platform.outbox.enabled=true", "platform.workflow.enabled=false",
    "platform.reports.dashboards.max-personal=2", "platform.reports.dashboards.max-shared=2"})
class ReportDashboardsAccessIT extends ReportDashboardsSupport {

    private static final String TEXT = textTile("t1", 0, 0, 6, 1, "Heading", "HEADING");

    private static Response call(TestBrowser browser, String path, String body) {
        return body == null ? browser.get(path) : browser.postJson(path, body);
    }

    private static List<String> ids(Response list) {
        assertThat(list.status()).as(list.body()).isEqualTo(200);
        // The dashboards a solution ships are in every list and are not what these tests are about.
        return JsonPath.read(list.body(), "$.data[?(@.shipped == false)].id");
    }

    private static String justText() {
        return body(List.of(TEXT));
    }

    // ---- every endpoint ----

    @Test
    void everyEndpointIsAnsweredForTheRightPeopleOnly() {
        Labelled world = labelled();
        Plants plants = world.plants();
        var setting = plants.world().setting();
        TestBrowser approver = plants.world().approver().browser();
        Person sharer = maker(setting, "reports.build", "reports.share", "dashboards.build", "dashboards.share");
        String id = saveDashboard(sharer.browser(), "Shared", "SHARED", justText());
        var theirs = world(2, "FIXED_AND_REPEATABLE", false);
        TestBrowser other = theirs.approver().browser();
        TestBrowser platform = TestPlatform.signedIn(port, TestPlatform.person(users, PlatformRole.PLATFORM_ADMIN));
        TestBrowser anonymous = new TestBrowser(port, setting.organization().host());
        String[] forged = {"X-Tenant-Id", theirs.setting().organization().id().value().toString(),
            "X-Forwarded-Host", theirs.setting().organization().host(), "X-Organization",
            theirs.setting().organization().tenant().slug()};

        Map<String, String> reads = new LinkedHashMap<>();
        reads.put("list", dashboards());
        reads.put("read", dashboard(id));
        reads.put("filters", filtersPath());
        for (var read : reads.entrySet()) {
            String path = read.getValue();
            String what = read.getKey();
            assertThat(approver.get(path).status()).as(what).isEqualTo(200);
            assertThat(outsider(setting).browser().get(path).status()).as(what + " by a member with no policy")
                    .isEqualTo(200);
            assertThat(approver.get(path, forged).status()).as(what + " with forged headers").isEqualTo(200);
            assertThat(platform.get(path).status()).as(what + " on the platform host").isEqualTo(404);
            assertThat(anonymous.get(path).status()).as(what + " unsigned").isEqualTo(401);
            assertThat(approver.get(path.replace("application=" + CORE, "application=no-such-application")).status())
                    .as(what + " for an unknown application").isEqualTo(404);
        }
        assertThat(other.get(dashboard(id)).status()).as("read from another organization").isEqualTo(404);
        Response theirList = other.get(dashboards());
        assertThat(theirList.status()).isIn(200, 404);
        assertThat(theirList.body()).as("a list from another organization").doesNotContain(id);
        assertThat(approver.get(dashboard(UUID.randomUUID().toString())).status()).isEqualTo(404);

        String request = dashboardRequest("Y", "PERSONAL", justText(), null);
        assertThat(sharer.browser().postJsonWithoutCsrfHeader(dashboards(), request).status())
                .as("a post without the forgery token").isEqualTo(403);
        for (TestBrowser stranger : List.of(outsider(setting).browser(), approver, other)) {
            assertThat(stranger.postJson(dashboards(), request).status()).as("no ability to build")
                    .isIn(403, 404);
        }
        assertThat(platform.postJson(dashboards(), request).status()).isEqualTo(404);
        assertThat(anonymous.postJson(dashboards(), request).status()).isEqualTo(401);
        long version = dashboardVersion(sharer.browser(), id);
        String change = dashboardRequest("Shared", "SHARED", justText(), version);
        for (TestBrowser stranger : List.of(outsider(setting).browser(), approver)) {
            assertThat(stranger.request("PUT", dashboard(id), change).status()).as("no ability to change")
                    .isEqualTo(403);
            assertThat(stranger.request("DELETE", dashboard(id) + "&version=" + version, null).status())
                    .as("no ability to remove").isEqualTo(403);
        }
        assertThat(other.request("PUT", dashboard(id), change).status()).isEqualTo(404);
        assertThat(other.request("DELETE", dashboard(id) + "&version=" + version, null).status()).isEqualTo(404);
        assertThat(platform.request("PUT", dashboard(id), change).status()).isEqualTo(404);
        assertThat(anonymous.request("PUT", dashboard(id), change).status()).isIn(401, 403);
        assertThat(sharer.browser().get(dashboard(id)).status()).as("nothing above changed it").isEqualTo(200);
    }

    // ---- personal and shared ----

    @Test
    void buildingAndSharingAreApartAndAPersonalDashboardIsNobodyElses() {
        Labelled world = labelled();
        var setting = world.plants().world().setting();
        Person builder = maker(setting, "dashboards.build");
        Person sharer = maker(setting, "dashboards.build", "dashboards.share");
        Person colleague = maker(setting, "dashboards.build", "dashboards.share");

        String mine = saveDashboard(builder.browser(), "Mine", "PERSONAL", justText());
        Response asShared = builder.browser().postJson(dashboards(), dashboardRequest("Mine too", "SHARED",
                justText(), null));
        String shared = saveDashboard(sharer.browser(), "For everyone", "SHARED", justText());

        assertThat(asShared.status()).as("building is not sharing").isEqualTo(403);
        assertThat(ids(sharer.browser().get(dashboards()))).as("a personal dashboard is listed to its maker only")
                .containsExactly(shared);
        assertThat(ids(builder.browser().get(dashboards()))).containsExactly(shared, mine);
        assertThat(sharer.browser().get(dashboard(mine)).status()).isEqualTo(404);
        assertThat(sharer.browser().request("PUT", dashboard(mine), dashboardRequest("Mine", "PERSONAL", justText(),
                0L)).status()).isEqualTo(404);
        assertThat(JsonPath.<Boolean>read(builder.browser().get(dashboard(shared)).body(), "$.data.editable"))
                .as("a person who may build and not share cannot change a shared dashboard").isFalse();
        assertThat(builder.browser().request("PUT", dashboard(shared), dashboardRequest("For everyone", "SHARED",
                justText(), dashboardVersion(builder.browser(), shared))).status()).isEqualTo(403);
        assertThat(builder.browser().request("DELETE", dashboard(shared) + "&version=" + dashboardVersion(
                builder.browser(), shared), null).status()).isEqualTo(403);

        Response changedByColleague = colleague.browser().request("PUT", dashboard(shared), dashboardRequest(
                "For everyone", "SHARED", body(List.of(TEXT, textTile("t2", 6, 0, 6, 1, "More", "NOTE"))),
                dashboardVersion(colleague.browser(), shared)));
        Response backToPersonal = colleague.browser().request("PUT", dashboard(shared), dashboardRequest(
                "For everyone", "PERSONAL", justText(), dashboardVersion(colleague.browser(), shared)));

        assertThat(changedByColleague.status()).as(changedByColleague.body()).isEqualTo(200);
        assertThat(JsonPath.<Boolean>read(changedByColleague.body(), "$.data.mine")).isFalse();
        assertThat(backToPersonal.status()).as("only its maker can make a shared dashboard personal again")
                .isEqualTo(400);
        Response makerPersonal = sharer.browser().request("PUT", dashboard(shared), dashboardRequest("For everyone",
                "PERSONAL", justText(), dashboardVersion(sharer.browser(), shared)));
        assertThat(makerPersonal.status()).as(makerPersonal.body()).isEqualTo(200);
        assertThat(colleague.browser().get(dashboard(shared)).status()).as("now it is nobody else's").isEqualTo(404);
    }

    @Test
    void aSharedDashboardHoldsSharedReportsOnlyAndAReportThePersonCannotOpenCannotBeNamed() {
        Labelled world = labelled();
        Plants plants = world.plants();
        var setting = plants.world().setting();
        Person sharer = maker(setting, "reports.build", "reports.share", "dashboards.build", "dashboards.share");
        Person other = maker(setting, "reports.build", "dashboards.build");
        String personal = save(sharer.browser(), plants.template(), "Only mine", "PERSONAL",
                choices("AVERAGE", null, null));
        String open = save(sharer.browser(), plants.template(), "For all", "SHARED", choices("AVERAGE", null, null));
        String theirs = save(other.browser(), plants.template(), "Theirs", "PERSONAL", choices("AVERAGE", null, null));

        Response withPersonal = sharer.browser().postJson(dashboards(), dashboardRequest("Bad", "SHARED",
                body(List.of(reportTile("t1", personal, 0, 0, 6, 3, null))), null));
        Response withSomeoneElses = sharer.browser().postJson(dashboards(), dashboardRequest("Bad two", "PERSONAL",
                body(List.of(reportTile("t1", theirs, 0, 0, 6, 3, null))), null));
        Response nobody = sharer.browser().postJson(dashboards(), dashboardRequest("Bad three", "PERSONAL",
                body(List.of(reportTile("t1", UUID.randomUUID().toString(), 0, 0, 6, 3, null))), null));
        String mixed = saveDashboard(sharer.browser(), "Mixed", "PERSONAL", body(List.of(
                reportTile("t1", personal, 0, 0, 6, 3, null), reportTile("t2", open, 6, 0, 6, 3, null))));
        Response becomesShared = sharer.browser().request("PUT", dashboard(mixed), dashboardRequest("Mixed", "SHARED",
                body(List.of(reportTile("t1", personal, 0, 0, 6, 3, null), reportTile("t2", open, 6, 0, 6, 3, null))),
                dashboardVersion(sharer.browser(), mixed)));

        assertThat(codes(withPersonal)).containsExactly("dash_report_personal");
        assertThat(codes(withSomeoneElses)).as("a report that is someone else's personal one does not exist for me")
                .containsExactly("dash_report_unreachable");
        assertThat(codes(nobody)).as("and neither does one that was never made").containsExactly(
                "dash_report_unreachable");
        assertThat(JsonPath.<Map<String, Object>>read(withPersonal.body(), "$.error.fields").keySet())
                .contains("definition.tiles[0].reportId");
        assertThat(codes(becomesShared)).as("turning a dashboard shared asks about every report on it")
                .containsExactly("dash_report_personal");
        assertThat(ids(sharer.browser().get(dashboards()))).as("nothing refused was stored").containsExactly(mixed);
    }

    // ---- versions, names, limits ----

    @Test
    void aStaleVersionANameInUseAndTheMostDashboardsAllowedAreRefusedWithNothingChanged() {
        Labelled world = labelled();
        var setting = world.plants().world().setting();
        Person sharer = maker(setting, "dashboards.build", "dashboards.share");
        TestBrowser browser = sharer.browser();
        String first = saveDashboard(browser, "First", "PERSONAL", justText());
        String second = saveDashboard(browser, "Second", "PERSONAL", justText());
        long version = dashboardVersion(browser, first);

        Response third = browser.postJson(dashboards(), dashboardRequest("Third", "PERSONAL", justText(), null));
        Response sameName = browser.postJson(dashboards(), dashboardRequest("first", "SHARED", justText(), null));
        Response renamed = browser.request("PUT", dashboard(first), dashboardRequest("First renamed", "PERSONAL",
                justText(), version));
        Response stale = browser.request("PUT", dashboard(first), dashboardRequest("First again", "PERSONAL",
                justText(), version));
        Response clash = browser.request("PUT", dashboard(second), dashboardRequest("FIRST RENAMED", "PERSONAL",
                justText(), dashboardVersion(browser, second)));
        Response staleRemoval = browser.request("DELETE", dashboard(first) + "&version=" + version, null);
        Response noVersion = browser.request("PUT", dashboard(second), "{\"name\":\"Second\",\"scope\":\"PERSONAL\","
                + "\"definition\":" + justText() + "}");

        assertThat(third.status()).as("two personal dashboards is the most here").isEqualTo(409);
        assertThat(sameName.status()).as(sameName.body()).isEqualTo(201);
        assertThat(renamed.status()).as(renamed.body()).isEqualTo(200);
        assertThat(stale.status()).as("the version read is out of date").isEqualTo(409);
        assertThat(clash.status()).as("a name is unique among what a person sees, whatever its capitals")
                .isEqualTo(409);
        assertThat(staleRemoval.status()).isEqualTo(409);
        assertThat(noVersion.status()).as("a change must carry the version it read").isEqualTo(400);
        assertThat(JsonPath.<String>read(browser.get(dashboard(first)).body(), "$.data.name"))
                .isEqualTo("First renamed");

        long current = dashboardVersion(browser, first);
        assertThat(browser.request("DELETE", dashboard(first) + "&version=" + current, null).status())
                .isEqualTo(204);
        assertThat(browser.get(dashboard(first)).status()).as("removed").isEqualTo(404);
        assertThat(ids(browser.get(dashboards()))).doesNotContain(first);
    }

    @Test
    void aDashboardThatDoesNotPassItsShapeIsRefusedWithItsPlacesAndCodesAndStoresNothing() {
        Labelled world = labelled();
        var setting = world.plants().world().setting();
        Person builder = maker(setting, "dashboards.build");
        TestBrowser browser = builder.browser();
        List<String> many = new ArrayList<>();
        for (int at = 0; at <= 24; at++) {
            many.add(textTile("t" + at, at % 12, at / 12, 1, 1, "Hi", "NOTE"));
        }

        Response tooMany = browser.postJson(dashboards(), dashboardRequest("Many", "PERSONAL", body(many), null));
        Response overlapping = browser.postJson(dashboards(), dashboardRequest("Overlap", "PERSONAL",
                body(List.of(textTile("t1", 0, 0, 6, 2, "One", "NOTE"), textTile("t2", 5, 1, 4, 2, "Two", "NOTE"))),
                null));
        Response badFilter = browser.postJson(dashboards(), dashboardRequest("Filter", "PERSONAL",
                body(List.of(TEXT), "{\"dimension\":\"COLOUR\"}"), null));
        Response badMonths = browser.postJson(dashboards(), dashboardRequest("Months", "PERSONAL",
                body(List.of(TEXT), periodFilter("2026-05", "2026-01")), null));
        Response everything = browser.postJson(dashboards(), dashboardRequest("", "EVERYONE", "{\"formatVersion\":2}",
                null));

        assertThat(codes(tooMany)).containsExactly("dash_tiles_many");
        assertThat(codes(overlapping)).containsExactly("dash_tile_overlap");
        assertThat(JsonPath.<Map<String, Object>>read(overlapping.body(), "$.error.fields").keySet())
                .contains("definition.tiles[1]");
        assertThat(codes(badFilter)).containsExactly("dash_filter_dimension");
        assertThat(codes(badMonths)).containsExactly("narrow_range");
        assertThat(JsonPath.<Map<String, Object>>read(badMonths.body(), "$.error.fields").keySet())
                .contains("definition.filters[0].fromMonth");
        assertThat(codes(everything)).contains("dash_name", "dash_scope", "dash_format");
        assertThat(ids(browser.get(dashboards()))).as("nothing was stored").isEmpty();
    }

    @Test
    void removingADashboardLeavesItsReportsAloneAndARemovedReportLeavesTheDashboard() {
        Labelled world = labelled();
        Plants plants = world.plants();
        var setting = plants.world().setting();
        Person sharer = maker(setting, "reports.build", "reports.share", "dashboards.build", "dashboards.share");
        TestBrowser browser = sharer.browser();
        String report = save(browser, plants.template(), "Kept", "SHARED", choices("AVERAGE", null, null));
        String board = saveDashboard(browser, "Holds it", "SHARED", body(List.of(
                reportTile("t1", report, 0, 0, 6, 3, null))));

        assertThat(browser.request("DELETE", dashboard(board) + "&version=" + dashboardVersion(browser, board), null)
                .status()).isEqualTo(204);

        assertThat(browser.get(definition(report)).status()).as("the report is still there").isEqualTo(200);

        String again = saveDashboard(browser, "Holds it again", "SHARED", body(List.of(
                reportTile("t1", report, 0, 0, 6, 3, null))));
        assertThat(browser.request("DELETE", definition(report) + "&version=" + versionOf(browser, report), null)
                .status()).as("a report held by a dashboard can be removed").isEqualTo(204);
        assertThat(browser.get(dashboard(again)).status()).as("and the dashboard is still there").isEqualTo(200);
        assertThat(tileStates(browser.get(dashboard(again)))).containsExactly("UNAVAILABLE");
    }
}
