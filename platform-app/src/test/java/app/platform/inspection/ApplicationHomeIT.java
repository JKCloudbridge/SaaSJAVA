package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * Which dashboard is the Home page of an application (R4 follow-up, ADR-0318), through the real API against a real
 * PostgreSQL. With no choice (and no shipped file flagging itself as Home) there is no Home dashboard and the page
 * keeps
 * what it always drew. An administrator can choose a shipped dashboard or a shared one, everyone then reads the same
 * choice, and only a person who manages application settings may change it. A personal dashboard, a dashboard that does
 * not exist and one of another application cannot be chosen (the same answer for all); a choice that stops being valid
 * (the shared dashboard is removed) is ignored, never an error; going back to the default removes the choice.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {"platform.outbox.enabled=true", "platform.workflow.enabled=false"})
class ApplicationHomeIT extends ReportDashboardsSupport {

    private static final String HOME = DASHBOARDS + "/home?application=" + CORE;

    private static String choice(String dashboard, Long version) {
        return "{" + (dashboard == null ? "" : "\"dashboardId\":\"" + dashboard + "\"")
                + (dashboard != null && version != null ? "," : "")
                + (version == null ? "" : "\"version\":" + version) + "}";
    }

    /** The dashboard of the Home answer, or null: an absent property is no dashboard. */
    private static String homeOf(Response answer) {
        try {
            return JsonPath.read(answer.body(), "$.data.dashboardId");
        } catch (com.jayway.jsonpath.PathNotFoundException none) {
            return null;
        }
    }

    /** A shipped dashboard of the application, by its name. */
    private static String shippedId(TestBrowser browser, String name) {
        Response list = browser.get(DASHBOARDS + "?application=" + CORE);
        assertThat(list.status()).as(list.body()).isEqualTo(200);
        return JsonPath.<List<String>>read(list.body(), "$.data[?(@.shipped == true && @.name == '" + name + "')].id")
                .get(0);
    }

    /**
     * The shipped file that says it is the Home (the plant board), which an application shows until a choice is made.
     */
    private static String defaultHome(TestBrowser browser) {
        return shippedId(browser, "Plant board");
    }

    @Test
    void anApplicationShowsItsFileHomeUntilAnAdministratorChoosesOneAndEveryoneReadsTheChoice() {
        Labelled world = labelled();
        var setting = world.plants().world().setting();
        TestBrowser admin = setting.admin();
        TestBrowser approver = world.plants().world().approver().browser();

        Response none = approver.get(HOME);
        assertThat(none.status()).as(none.body()).isEqualTo(200);
        assertThat(homeOf(none)).as("the file that says it is the Home").isEqualTo(defaultHome(admin));
        assertThat(JsonPath.<Boolean>read(none.body(), "$.data.chosen")).isFalse();
        assertThat(JsonPath.<Boolean>read(none.body(), "$.data.canChoose")).as("the approver manages no settings")
                .isFalse();
        assertThat(JsonPath.<Boolean>read(admin.get(HOME).body(), "$.data.canChoose")).isTrue();

        String shipped = shippedId(admin, "Plant comparison");
        Response chosen = admin.request("PUT", HOME, choice(shipped, null));
        assertThat(chosen.status()).as(chosen.body()).isEqualTo(200);
        assertThat(JsonPath.<String>read(chosen.body(), "$.data.dashboardId")).isEqualTo(shipped);
        assertThat(JsonPath.<Boolean>read(chosen.body(), "$.data.chosen")).isTrue();

        Response seen = approver.get(HOME);
        assertThat(JsonPath.<String>read(seen.body(), "$.data.dashboardId")).isEqualTo(shipped);
        assertThat(JsonPath.<Boolean>read(seen.body(), "$.data.chosen")).isTrue();
    }

    @Test
    void aSharedDashboardCanBeTheHomeAndAChangeNeedsTheVersionReadAndGoingBackRemovesTheChoice() {
        Labelled world = labelled();
        var setting = world.plants().world().setting();
        TestBrowser admin = setting.admin();
        Person sharer = maker(setting, "reports.build", "reports.share", "dashboards.build", "dashboards.share");
        String first = saveDashboard(sharer.browser(), "First", "SHARED", body(List.of(
                textTile("t1", 0, 0, 6, 1, "One", "HEADING"))));
        String second = saveDashboard(sharer.browser(), "Second", "SHARED", body(List.of(
                textTile("t1", 0, 0, 6, 1, "Two", "HEADING"))));

        assertThat(admin.request("PUT", HOME, choice(first, null)).status()).isEqualTo(200);
        long version = JsonPath.<Number>read(admin.get(HOME).body(), "$.data.version").longValue();
        assertThat(admin.request("PUT", HOME, choice(second, null)).status())
                .as("a choice that exists is changed with the version read").isEqualTo(409);
        Response changed = admin.request("PUT", HOME, choice(second, version));
        assertThat(changed.status()).as(changed.body()).isEqualTo(200);
        assertThat(JsonPath.<String>read(changed.body(), "$.data.dashboardId")).isEqualTo(second);

        long now = JsonPath.<Number>read(changed.body(), "$.data.version").longValue();
        assertThat(admin.request("PUT", HOME, choice(null, version)).status()).as("a stale version").isEqualTo(409);
        Response back = admin.request("PUT", HOME, choice(null, now));
        assertThat(back.status()).as(back.body()).isEqualTo(200);
        assertThat(homeOf(back)).isEqualTo(defaultHome(admin));
        assertThat(JsonPath.<Boolean>read(back.body(), "$.data.chosen")).isFalse();
        assertThat(admin.request("PUT", HOME, choice(first, null)).status()).as("a new choice after going back")
                .isEqualTo(200);
    }

    @Test
    void aPersonalDashboardAnUnknownOneAndAnotherPersonsAreNotChosenAndNoOneWithoutTheAbilityChooses() {
        Labelled world = labelled();
        var setting = world.plants().world().setting();
        TestBrowser admin = setting.admin();
        Person maker = maker(setting, "reports.build", "dashboards.build");
        String personal = saveDashboard(maker.browser(), "Mine", "PERSONAL", body(List.of(
                textTile("t1", 0, 0, 6, 1, "Mine", "HEADING"))));

        Response refused = admin.request("PUT", HOME, choice(personal, null));
        assertThat(refused.status()).as(refused.body()).isEqualTo(404);
        Response unknown = admin.request("PUT", HOME, choice(UUID.randomUUID().toString(), null));
        assertThat(unknown.status()).isEqualTo(404);
        assertThat(JsonPath.<String>read(unknown.body(), "$.error.message")).as("the same words for both")
                .isEqualTo(JsonPath.<String>read(refused.body(), "$.error.message"));
        assertThat(admin.request("PUT", HOME, choice("not-an-id", null)).status()).isEqualTo(404);

        assertThat(maker.browser().request("PUT", HOME, choice(defaultHome(admin), null)).status())
                .as("a person who builds dashboards but manages no settings").isEqualTo(403);
        assertThat(world.plants().world().approver().browser().request("PUT", HOME,
                choice(defaultHome(admin), null)).status()).isEqualTo(403);
    }

    @Test
    void aChoiceThatStopsBeingValidIsIgnoredAndTheApplicationOfAnotherNameIsNotFound() {
        Labelled world = labelled();
        var setting = world.plants().world().setting();
        TestBrowser admin = setting.admin();
        Person sharer = maker(setting, "reports.build", "reports.share", "dashboards.build", "dashboards.share");
        String id = saveDashboard(sharer.browser(), "Going", "SHARED", body(List.of(
                textTile("t1", 0, 0, 6, 1, "Going", "HEADING"))));
        assertThat(admin.request("PUT", HOME, choice(id, null)).status()).isEqualTo(200);

        Response removed = sharer.browser().request("DELETE", dashboard(id) + "&version=" + dashboardVersion(
                sharer.browser(), id), null);
        assertThat(removed.status()).as(removed.body()).isIn(200, 204);

        Response after = world.plants().world().approver().browser().get(HOME);
        assertThat(after.status()).as(after.body()).isEqualTo(200);
        assertThat(homeOf(after)).as("the usual Home page shows").isEqualTo(defaultHome(admin));
        assertThat(JsonPath.<Boolean>read(after.body(), "$.data.chosen")).isFalse();

        assertThat(admin.get(DASHBOARDS + "/home?application=nowhere").status()).isEqualTo(404);
        assertThat(new TestBrowser(port, setting.organization().host()).get(HOME).status())
                .as("not signed in").isEqualTo(401);
    }
}
