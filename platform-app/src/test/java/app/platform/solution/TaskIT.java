package app.platform.solution;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sharedkernel.ActorId;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.BytesResponse;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestMail;
import app.platform.testsupport.TestOrganizations.Organization;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.json.JsonMapper;

/**
 * The shipped Task object (ADR-0327): what the platform writes, who sees a task through the shipped record level
 * policies, the buttons a record's page offers each of them, and the plan feature.
 */
@PlatformIntegrationTest
// The mail relay and the runner of imports run by themselves here, as in a deployment.
@TestPropertySource(properties = {"platform.notification.enabled=true", "platform.data.imports.enabled=true"})
class TaskIT extends SolutionSupport {

    private static final String TASKS = "/api/v1/objects/Task/records";
    private static final String PAGE = "/api/v1/objects/Task/record-page?recordId=";
    private static final String VIEWS = "/api/v1/objects/Task/views";
    private static final String NOTIFICATIONS = "/api/v1/notifications";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private record Person(String userId, String email, TestBrowser browser) {
    }

    private record Team(Organization organization, Person owner, Person assignee, Person third) {
    }

    private Team team() {
        Organization organization = organization();
        entitlements.override(organization.id(), "task-management", true, ActorId.SYSTEM);
        TestBrowser admin = adminOf(organization);
        return new Team(organization, taskUser(organization, admin), taskUser(organization, admin),
                taskUser(organization, admin));
    }

    private Person taskUser(Organization organization, TestBrowser admin) {
        var member = memberHolding(organization, admin, "Task user");
        return new Person(member.person().user().id().toString(), member.person().user().email(),
                as(organization, member));
    }

    private static String create(Person person, String more) {
        Response created = person.browser().postJson(TASKS, "{\"fields\":{\"subject\":\"call\"" + more + "}}");
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        return JsonPath.read(created.body(), "$.data.id");
    }

    private static Map<String, Object> fields(Person person, String id) {
        Response read = person.browser().get(TASKS + "/" + id);
        assertThat(read.status()).as(read.body()).isEqualTo(200);
        return JsonPath.read(read.body(), "$.data.fields");
    }

    private static Response change(Person person, String id, String set) {
        Response read = person.browser().get(TASKS + "/" + id);
        Number version = JsonPath.read(read.body(), "$.data.version");
        return person.browser().request("PATCH", TASKS + "/" + id,
                "{\"version\":" + version + ",\"fields\":{" + set + "}}");
    }

    private static List<String> offered(Person person, String id) {
        Response page = person.browser().get(PAGE + id);
        assertThat(page.status()).as(page.body()).isEqualTo(200);
        return JsonPath.read(page.body(), "$.data.actions[*].action");
    }

    @Test
    void thePlatformWritesWhoAssignedAndWhenItWasCompleted() {
        Team team = team();
        Person owner = team.owner();
        String id = create(owner, "");

        assertThat(fields(owner, id)).containsEntry("assignedToId", owner.userId())
                .containsEntry("assignedById", owner.userId()).containsEntry("status", "NotStarted")
                .doesNotContainKey("completedOn");

        Response sent = change(owner, id, "\"assignedById\":\"" + team.third().userId() + "\"");
        assertThat(sent.status()).as(sent.body()).isEqualTo(400);

        assertThat(change(owner, id, "\"status\":\"Completed\"").status()).isEqualTo(200);
        assertThat(fields(owner, id)).containsEntry("completedOn", LocalDate.now(ZoneOffset.UTC).toString());
        assertThat(change(owner, id, "\"status\":\"InProgress\"").status()).isEqualTo(200);
        assertThat(fields(owner, id)).doesNotContainKey("completedOn");
    }

    @Test
    void theAssignedPersonReadsAndChangesButDoesNotDeleteAndOthersSeeNothing() {
        Team team = team();
        String id = create(team.owner(), ",\"assignedToId\":\"" + team.assignee().userId() + "\"");

        assertThat(offered(team.owner(), id)).contains("EDIT", "DELETE");
        assertThat(offered(team.assignee(), id)).contains("EDIT").doesNotContain("DELETE", "SHARE");
        assertThat(team.third().browser().get(TASKS + "/" + id).status()).isEqualTo(404);
        assertThat(change(team.assignee(), id, "\"priority\":\"High\"").status()).isEqualTo(200);
        assertThat(team.assignee().browser().request("DELETE", TASKS + "/" + id, null).status()).isEqualTo(403);
    }

    @Test
    void whoeverAssignedKeepsReadingAndIsOfferedNoChange() {
        Team team = team();
        String id = create(team.owner(), ",\"assignedToId\":\"" + team.assignee().userId() + "\"");

        Response handedOn = change(team.assignee(), id, "\"assignedToId\":\"" + team.third().userId() + "\"");
        assertThat(handedOn.status()).as(handedOn.body()).isEqualTo(200);

        assertThat(fields(team.third(), id)).containsEntry("assignedById", team.assignee().userId());
        assertThat(offered(team.assignee(), id)).doesNotContain("EDIT", "DELETE");
        Response refused = change(team.assignee(), id, "\"priority\":\"Low\"");
        assertThat(refused.status()).as(refused.body()).isEqualTo(403);
    }

    @Test
    void markCompleteIsOfferedUntilTheTaskIsCompleted() {
        Team team = team();
        String id = create(team.owner(), "");
        Response before = team.owner().browser().get(PAGE + id);

        assertThat(JsonPath.<List<String>>read(before.body(), "$.data.recordActions[*].key"))
                .containsExactly("complete");
        assertThat(change(team.owner(), id, "\"status\":\"Completed\"").status()).isEqualTo(200);
        Response after = team.owner().browser().get(PAGE + id);
        assertThat(JsonPath.<List<String>>read(after.body(), "$.data.recordActions[*].key")).isEmpty();
    }

    private static String view(Person person, String label) {
        Response views = person.browser().get(VIEWS);
        assertThat(views.status()).as(views.body()).isEqualTo(200);
        List<String> ids = JsonPath.read(views.body(), "$.data[?(@.label == '" + label + "')].id");
        assertThat(ids).as(label).hasSize(1);
        return ids.get(0);
    }

    /** The tasks a view lists for this person, asked the way the list screen asks: its filter and order as a query. */
    private static List<String> listed(Person person, String label) {
        Response views = person.browser().get(VIEWS);
        List<Map<String, Object>> found = JsonPath.read(views.body(), "$.data[?(@.label == '" + label + "')]");
        Map<?, ?> definition = (Map<?, ?>) found.get(0).get("definition");
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("filter", definition.get("filter"));
        query.put("sort", definition.get("sort"));
        Response rows = person.browser().postJson(TASKS + "/query", JSON.writeValueAsString(query));
        assertThat(rows.status()).as(rows.body()).isEqualTo(200);
        return JsonPath.read(rows.body(), "$.data[*].record.id");
    }

    @Test
    void theThreeViewsShowEachPersonTheirOwnTasks() {
        Team team = team();
        Person owner = team.owner();
        Person assignee = team.assignee();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        String past = ",\"dueDate\":\"" + today.minusDays(1) + "\"";
        String ahead = ",\"dueDate\":\"" + today.plusDays(1) + "\"";
        String toAssignee = ",\"assignedToId\":\"" + assignee.userId() + "\"";
        String late = create(owner, past);
        String undated = create(owner, ",\"status\":\"Waiting\"");
        create(owner, past + ",\"status\":\"Completed\"");
        String handedAhead = create(owner, toAssignee + ahead);
        String handedLate = create(owner, toAssignee + past);

        assertThat(listed(owner, "My tasks")).containsExactly(late, undated);
        assertThat(listed(owner, "Assigned by me")).containsExactly(handedLate, handedAhead);
        assertThat(listed(owner, "Overdue")).containsExactlyInAnyOrder(late, handedLate);
        assertThat(listed(assignee, "My tasks")).containsExactly(handedLate, handedAhead);
        assertThat(listed(assignee, "Assigned by me")).isEmpty();
        assertThat(listed(assignee, "Overdue")).containsExactly(handedLate);
        assertThat(listed(team.third(), "My tasks")).isEmpty();
        assertThat(listed(team.third(), "Overdue")).isEmpty();
    }

    @Test
    void aViewThatComesWithTasksIsCopiedAndNeverChangedOrRemoved() {
        Team team = team();
        Person owner = team.owner();
        String id = view(owner, "My tasks");
        String definition = "{\"filter\":{\"op\":\"IS_CURRENT_USER\",\"field\":\"assignedToId\"}}";

        Response changed = owner.browser().request("PUT", VIEWS + "/" + id,
                "{\"label\":\"x\",\"scope\":\"PERSONAL\",\"version\":0,\"definition\":" + definition + "}");
        assertThat(changed.status()).as(changed.body()).isEqualTo(409);
        assertThat(owner.browser().request("DELETE", VIEWS + "/" + id + "?version=0", null).status()).isEqualTo(409);
        Response copied = owner.browser().postJson(VIEWS,
                "{\"label\":\"Mine\",\"scope\":\"PERSONAL\",\"definition\":" + definition + "}");
        assertThat(copied.status()).as(copied.body()).isEqualTo(201);
    }

    /** The kinds of the notices this person has, newest first. */
    private static List<String> notices(Person person) {
        Response found = person.browser().get(NOTIFICATIONS);
        assertThat(found.status()).as(found.body()).isEqualTo(200);
        return JsonPath.read(found.body(), "$.data[*].kind");
    }

    @Test
    void theAssignedPersonIsToldOnceWithoutAWordOfTheTask() {
        Team team = team();
        String id = create(team.owner(), "");
        assertThat(notices(team.owner())).isEmpty();

        String toAssignee = "\"assignedToId\":\"" + team.assignee().userId() + "\"";
        assertThat(change(team.owner(), id, toAssignee).status()).isEqualTo(200);
        assertThat(change(team.owner(), id, "\"priority\":\"High\"").status()).isEqualTo(200);

        assertThat(notices(team.assignee())).containsExactly("RECORD_ASSIGNED");
        assertThat(notices(team.owner())).isEmpty();
        Response found = team.assignee().browser().get(NOTIFICATIONS);
        assertThat(JsonPath.<String>read(found.body(), "$.data[0].href")).isEqualTo("/records/Task/" + id);
        assertThat(JsonPath.<String>read(found.body(), "$.data[0].body"))
                .isEqualTo("A record of Task was assigned to you.");
        assertThat(found.body()).doesNotContain("call");
    }

    @Test
    void aBulkChangeGivesEachPersonOneNoticeThatOpensTheList() {
        Team team = team();
        String one = "{\"fields\":{\"subject\":\"call\",\"assignedToId\":\""
                + team.assignee().userId() + "\"}}";

        Response made = team.owner().browser().postJson(TASKS + "/bulk",
                "{\"operation\":\"CREATE\",\"records\":[" + one + "," + one + "]}");

        assertThat(made.status()).as(made.body()).isEqualTo(200);
        assertThat(notices(team.assignee())).containsExactly("RECORDS_ASSIGNED");
        Response found = team.assignee().browser().get(NOTIFICATIONS);
        assertThat(JsonPath.<String>read(found.body(), "$.data[0].href")).isEqualTo("/records/Task");
    }

    @Test
    void theAssignedPersonGetsAMailThatLinksToTheTaskAndSaysNothingOfIt() {
        Team team = team();
        String id = create(team.owner(), ",\"assignedToId\":\"" + team.assignee().userId() + "\"");
        String address = team.assignee().email();

        Awaitility.await().atMost(Duration.ofSeconds(30)).until(() -> TestMail.to(address).stream()
                .anyMatch(mail -> "A record was assigned to you".equals(mail.subject())));

        assertThat(TestMail.to(address)).filteredOn(mail -> "A record was assigned to you".equals(mail.subject()))
                .singleElement().satisfies(mail -> assertThat(mail.text()).contains("/records/Task/" + id)
                        .contains("A record of Task was assigned to you").doesNotContain("call"));
    }

    @Test
    void anImportGivesEachPersonOneNotice() {
        Team team = team();
        TestBrowser browser = team.owner().browser();
        Response started = browser.postJson("/api/v1/objects/Task/imports",
                "{\"operation\":\"CREATE\",\"dryRun\":false}");
        assertThat(started.status()).as(started.body()).isEqualTo(201);
        String job = "/api/v1/objects/Task/imports/" + JsonPath.<String>read(started.body(), "$.data.id");
        String to = "," + team.assignee().userId() + "\n";
        String csv = "subject,assignedToId\nfirst" + to + "second" + to + "third" + to;

        BytesResponse sent = browser.bytes("PUT", job + "/file", csv.getBytes(StandardCharsets.UTF_8),
                "Content-Type", "text/csv");

        assertThat(sent.status()).as(sent.text()).isEqualTo(202);
        Awaitility.await().atMost(Duration.ofSeconds(60))
                .until(() -> "COMPLETED".equals(JsonPath.read(browser.get(job).body(), "$.data.state")));
        assertThat(JsonPath.<Number>read(browser.get(job).body(), "$.data.createdRows").intValue()).isEqualTo(3);
        assertThat(notices(team.assignee())).containsExactly("RECORDS_ASSIGNED");
    }

    @Test
    void withoutThePlanFeatureThereIsNoTaskAndItComesBack() {
        Team team = team();
        String id = create(team.owner(), "");

        entitlements.override(team.organization().id(), "task-management", false, ActorId.SYSTEM);
        assertThat(team.owner().browser().get(TASKS + "/" + id).status()).isEqualTo(404);
        entitlements.override(team.organization().id(), "task-management", true, ActorId.SYSTEM);
        assertThat(fields(team.owner(), id)).containsEntry("subject", "call");
    }

    // ---- the Home dashboard (ADR-0329) ----

    private static final String REPORTS = "/api/v1/reports";
    private static final String APPLICATION = "?application=task-management";

    /** The answers of the five tiles of the Home dashboard for this person, by the key of the tile. */
    private static Map<String, List<List<String>>> home(Person person) {
        Response chosen = person.browser().get(REPORTS + "/dashboards/home" + APPLICATION);
        assertThat(chosen.status()).as(chosen.body()).isEqualTo(200);
        String id = JsonPath.read(chosen.body(), "$.data.dashboardId");
        Response opened = person.browser().get(REPORTS + "/dashboards/" + id + APPLICATION);
        assertThat(opened.status()).as(opened.body()).isEqualTo(200);
        List<String> keys = JsonPath.read(opened.body(), "$.data.tiles[*].tile.key");
        List<String> reports = JsonPath.read(opened.body(), "$.data.tiles[*].tile.reportId");
        Map<String, List<List<String>>> answers = new LinkedHashMap<>();
        for (int at = 0; at < keys.size(); at++) {
            Response answer = person.browser()
                    .postJson(REPORTS + "/definitions/" + reports.get(at) + "/run" + APPLICATION, "{}");
            assertThat(answer.status()).as(keys.get(at) + ": " + answer.body()).isEqualTo(200);
            answers.put(keys.get(at), JsonPath.read(answer.body(), "$.data.result.rows"));
        }
        return answers;
    }

    private static int openListed(Person person) {
        Response rows = person.browser().postJson(TASKS + "/query", "{\"filter\":{\"op\":\"IN\","
                + "\"field\":\"status\",\"values\":[\"NotStarted\",\"InProgress\",\"Waiting\"]}}");
        assertThat(rows.status()).as(rows.body()).isEqualTo(200);
        return JsonPath.<List<String>>read(rows.body(), "$.data[*].record.id").size();
    }

    private static List<List<String>> number(int value) {
        return List.of(List.of(String.valueOf(value)));
    }

    @Test
    void eachNumberOfTheHomeDashboardEqualsItsListForEachViewer() {
        Team team = team();
        Person owner = team.owner();
        Person assignee = team.assignee();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        String past = ",\"dueDate\":\"" + today.minusDays(1) + "\"";
        String ahead = ",\"dueDate\":\"" + today.plusDays(1) + "\"";
        String toAssignee = ",\"assignedToId\":\"" + assignee.userId() + "\"";
        create(owner, past);
        create(owner, ",\"status\":\"Waiting\"");
        create(owner, past + ",\"status\":\"Completed\"");
        create(owner, toAssignee + ahead);
        create(owner, toAssignee + past);

        for (Person viewer : List.of(owner, assignee, team.third())) {
            Map<String, List<List<String>>> answers = home(viewer);
            assertThat(answers).as("five tiles").containsOnlyKeys("t1", "t2", "t3", "t4", "t5");
            assertThat(answers.get("t1")).as("open").isEqualTo(number(openListed(viewer)));
            assertThat(answers.get("t2")).as("overdue").isEqualTo(number(listed(viewer, "Overdue").size()));
            assertThat(answers.get("t3")).as("my open").isEqualTo(number(listed(viewer, "My tasks").size()));
        }
        Map<String, List<List<String>>> mine = home(owner);
        assertThat(mine.get("t4")).containsExactlyInAnyOrder(List.of("Not started", "3"), List.of("Waiting", "1"),
                List.of("Completed", "1"));
        assertThat(mine.get("t5")).extracting(row -> row.get(1)).containsExactly("3", "2");
        assertThat(mine.get("t5").toString()).as("people by name, never by identifier")
                .doesNotContain(owner.userId()).doesNotContain(assignee.userId()).doesNotContain("Unknown");
        assertThat(home(assignee).get("t5")).extracting(row -> row.get(1)).containsExactly("2");
        assertThat(home(team.third()).get("t4")).isEmpty();
    }

    @Test
    void anApplicationWithoutTemplatesReportsOnItsOwnObjectsAlone() {
        Team team = team();
        Person owner = team.owner();

        Response datasets = owner.browser().get(REPORTS + "/datasets" + APPLICATION);
        assertThat(datasets.status()).as(datasets.body()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(datasets.body(), "$.data[*].id")).containsExactly("Task");
        Response other = owner.browser().postJson(REPORTS + "/objects/User/query" + APPLICATION,
                "{\"totals\":[{\"aggregate\":\"COUNT\"}]}");
        assertThat(other.status()).as(other.body()).isEqualTo(404);
    }
}
