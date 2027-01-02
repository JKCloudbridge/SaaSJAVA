package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.data.BackgroundWrites;
import app.platform.data.BackgroundWrites.Assignment;
import app.platform.data.BackgroundWrites.Source;
import app.platform.data.BackgroundWrites.Value;
import app.platform.data.RecordUpkeep;
import app.platform.sharedkernel.ActorId;
import app.platform.tenant.TenantContext;
import app.platform.tenant.TenantContexts;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestHttp.Response;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The monthly checks of a closed NCR: the job, the review and what follows a check that did not hold (AP6). */
@PlatformIntegrationTest
class MonthlyChecksIT extends ReportPhaseSupport {

    private static final String CHECKS = "/api/v1/objects/MonthlyCheck/records";

    @Autowired
    private List<RecordUpkeep> upkeep;

    @Autowired
    private BackgroundWrites writes;

    @Autowired
    private TenantContexts contexts;

    @Autowired
    private PlatformTransactionManager transactions;

    /** One pass of the job for the organization. */
    private void run(Scene scene) {
        contexts.run(TenantContext.of(scene.world().setting().organization().id()),
                () -> upkeep.forEach(RecordUpkeep::run));
    }

    /** As if the NCR had been closed so many months ago: the platform's own write, which no member can make. */
    private void closedMonthsAgo(Scene scene, String ncr, int months) {
        contexts.run(TenantContext.of(scene.world().setting().organization().id()), () ->
                new TransactionTemplate(transactions).executeWithoutResult(status -> writes.update(
                        Source.solution("test", UUID.fromString(ncr)), "NonConformity", UUID.fromString(ncr),
                        List.of(new Assignment("closedOn", new Value.Literal(LocalDate.now(ZoneOffset.UTC)
                                .minusMonths(months).toString()))))));
    }

    private static List<String> checks(Person person, String view) {
        String query = view == null ? "{\"limit\":50}"
                : "{\"limit\":50,\"filter\":" + view + "}";
        return JsonPath.read(ok(person.browser().postJson(CHECKS + "/query", query)).body(),
                "$.data[*].record.id");
    }

    private static String field(Person person, String records, String id, String name) {
        return read(person.browser().get(records + "/" + id), "$.data.fields." + name);
    }

    private static String month(int ago) {
        return YearMonth.now(ZoneOffset.UTC).minusMonths(ago).toString();
    }

    private static String byMonth(Person person, String month) {
        List<String> found = checks(person, "{\"op\":\"EQ\",\"field\":\"month\",\"values\":[\"" + month + "\"]}");
        assertThat(found).hasSize(1);
        return found.get(0);
    }

    private static Response submit(Person person, String check) {
        return person.browser().postJson(CHECKS + "/" + check + "/buttons/submit", "{}");
    }

    private static int count(String text, String part) {
        return (text.length() - text.replace(part, "").length()) / part.length();
    }

    @Test
    void theMonthsAreMadeOnceReviewedAndACheckThatDidNotHoldGivesANewNcr() {
        Scene scene = scene();
        String audit = audit(scene);
        String row = row(scene, audit);
        underWay(scene, audit);
        Person auditee = scene.auditee();
        Person auditor = scene.second();
        Person creator = scene.planner();
        licence(scene, auditor);
        licence(scene, creator);
        reviewProcess(scene, "VerifyNcr");
        String ncr = sent(scene, audit, row);
        ok(change(auditee, NCRS, ncr, ANSWER));
        ok(auditee.browser().postJson(NCRS + "/" + ncr + "/buttons/submit", "{}"));
        ok(verify(auditor, ncr, "Effective"));

        // Closed today: the first month has not begun.
        run(scene);
        assertThat(checks(auditee, null)).isEmpty();

        // The audit is closed; the checks go on.
        String plan = read(creator.browser().get(AUDITS + "/" + audit + "/fill-tabs/plan"), "$.data.fillId");
        String summary = read(scene.lead().browser().postJson(AUDITS + "/" + audit + "/fill-tabs/summary/start",
                "{}"), "$.data.fillId");
        saved(creator.browser(), plan, complete());
        saved(scene.lead().browser(), summary, complete());
        ok(scene.lead().browser().postJson(AUDITS + "/" + audit + "/buttons/report", "{}"));
        ok(creator.browser().postJson(AUDITS + "/" + audit + "/buttons/close", "{}"));

        // Three months of stop, and two servers at once: each month exactly once, and one notice for all of them.
        closedMonthsAgo(scene, ncr, 3);
        CompletableFuture<Void> one = CompletableFuture.runAsync(() -> run(scene));
        CompletableFuture<Void> two = CompletableFuture.runAsync(() -> run(scene));
        CompletableFuture.allOf(one, two).join();
        run(scene);
        assertThat(checks(auditee, null)).hasSize(3);
        assertThat(count(notices(auditee), "Monthly records are waiting for you")).isEqualTo(1);
        assertThat(field(auditee, CHECKS, byMonth(auditee, month(0)), "status")).isEqualTo("Due");
        // The two months that have ended and were not answered are missed, and still open to an answer.
        assertThat(checks(auditee, "{\"op\":\"AND\",\"items\":[{\"op\":\"BEFORE_TODAY\",\"field\":\"dueDate\"},"
                + "{\"op\":\"IN\",\"field\":\"status\",\"values\":[\"Due\",\"SentBack\"]}]}")).hasSize(2);

        String first = byMonth(auditee, month(2));
        Response none = submit(auditee, first);
        assertThat(none.status()).as(none.body()).isEqualTo(409);
        assertThat(none.body()).contains("Ask your administrator");
        process(scene, "MonthlyCheck", "AcceptCheck", "{\"name\":\"Accept\",\"label\":\"Accept\",\"completion\":"
                + "\"ANY\",\"approvers\":[{\"kind\":\"RECORD_USER\",\"value\":\"planCreatorId\"}]}");
        Response unanswered = submit(auditee, first);
        assertThat(unanswered.status()).as(unanswered.body()).isEqualTo(409);
        assertThat(unanswered.body()).contains("Say whether the action holds");
        ok(change(auditee, CHECKS, first, "\"result\":\"Holds\",\"remarks\":\"seen\""));
        assertThat(upload(auditee.browser(), CHECKS, first, "proof.zip").status()).isEqualTo(201);
        ok(submit(auditee, first));
        assertThat(field(auditee, CHECKS, first, "status")).isEqualTo("Submitted");
        assertThat(upload(auditee.browser(), CHECKS, first, "late.zip").status()).isIn(403, 409);
        ok(decide(creator, CHECKS, first, "reject", ",\"comment\":\"Say where\""));
        assertThat(field(auditee, CHECKS, first, "status")).isEqualTo("SentBack");
        assertThat(panel(auditee, CHECKS, first)).contains("Say where");
        ok(change(auditee, CHECKS, first, "\"remarks\":\"rack 2\""));
        ok(submit(auditee, first));
        assertThat(panel(creator, CHECKS, first)).contains("\"approveLabel\":\"Accept\"");
        ok(decide(creator, CHECKS, first, "approve", ""));
        assertThat(field(auditee, CHECKS, first, "status")).isEqualTo("Accepted");
        assertThat(change(auditee, CHECKS, first, "\"remarks\":\"more\"").status()).isEqualTo(400);

        // A check that did not hold, accepted: the plan creator, and nobody else, makes the next NCR.
        String second = byMonth(auditee, month(1));
        ok(change(auditee, CHECKS, second, "\"result\":\"DoesNotHold\""));
        ok(submit(auditee, second));
        ok(decide(creator, CHECKS, second, "approve", ""));
        assertThat(auditee.browser().postJson(CHECKS + "/" + second + "/buttons/new-ncr", "{}").status())
                .isIn(404, 409);
        Response next = ok(creator.browser().postJson(CHECKS + "/" + second + "/buttons/new-ncr", "{}"));
        assertThat(next.body()).contains("was made as a draft for");
        assertThat(status(creator, AUDITS, audit)).isEqualTo("FollowUp");
        assertThat(creator.browser().postJson(CHECKS + "/" + second + "/buttons/new-ncr", "{}").status())
                .isIn(404, 409);
        List<String> followed = JsonPath.read(ok(auditor.browser().postJson(NCRS + "/query",
                "{\"limit\":10,\"filter\":{\"op\":\"EQ\",\"field\":\"status\",\"values\":[\"Draft\"]}}")).body(),
                "$.data[*].record.id");
        assertThat(followed).hasSize(1);
        assertThat(field(auditor, NCRS, followed.get(0), "previousNcrId")).isEqualTo(ncr);
        assertThat(field(auditor, NCRS, followed.get(0), "auditeeId")).isEqualTo(auditee.userId());

        // No further month of the old NCR is made.
        closedMonthsAgo(scene, ncr, 5);
        run(scene);
        assertThat(checks(auditee, null)).hasSize(3);
    }

    @Test
    void zeroMonthsAndAnOrganizationWithoutTheFeatureMakeNothing() {
        Scene scene = scene();
        Response set = scene.world().setting().admin().request("PUT", "/api/v1/application-settings",
                "{\"application\":\"audit-management\",\"key\":\"monthlyCheckMonths\",\"value\":0}");
        assertThat(set.status()).as(set.body()).isEqualTo(200);
        String audit = audit(scene);
        String row = row(scene, audit);
        underWay(scene, audit);
        licence(scene, scene.second());
        reviewProcess(scene, "VerifyNcr");
        String ncr = sent(scene, audit, row);
        ok(change(scene.auditee(), NCRS, ncr, ANSWER));
        ok(scene.auditee().browser().postJson(NCRS + "/" + ncr + "/buttons/submit", "{}"));
        ok(verify(scene.second(), ncr, "Effective"));
        closedMonthsAgo(scene, ncr, 3);
        run(scene);
        assertThat(checks(scene.auditee(), null)).isEmpty();

        entitlements.override(scene.world().setting().organization().id(), "audit-management", false,
                ActorId.SYSTEM);
        run(scene);
        entitlements.override(scene.world().setting().organization().id(), "audit-management", true,
                ActorId.SYSTEM);
        assertThat(checks(scene.auditee(), null)).isEmpty();
    }

    @Test
    void aCheckWhoseAuditeeLeftIsGivenToThePersonAnAdministratorNames() {
        Scene scene = scene();
        String audit = audit(scene);
        String row = row(scene, audit);
        underWay(scene, audit);
        licence(scene, scene.second());
        reviewProcess(scene, "VerifyNcr");
        String ncr = sent(scene, audit, row);
        ok(change(scene.auditee(), NCRS, ncr, ANSWER));
        ok(scene.auditee().browser().postJson(NCRS + "/" + ncr + "/buttons/submit", "{}"));
        ok(verify(scene.second(), ncr, "Effective"));
        closedMonthsAgo(scene, ncr, 1);
        run(scene);
        Person admin = new Person(null, scene.world().setting().admin());
        String check = byMonth(admin, month(0));

        Response left = admin.browser().postJson("/api/v1/members/" + scene.auditee().membership() + "/deactivate",
                "{}");
        assertThat(left.status()).as(left.body()).isEqualTo(204);
        run(scene);
        String withoutAPerson = "{\"op\":\"IS_EMPTY\",\"field\":\"auditeeId\"}";
        assertThat(checks(admin, withoutAPerson)).containsExactly(check);

        // "Change owner" names the person; the check is theirs and no longer without one.
        Number version = JsonPath.read(ok(admin.browser().get(CHECKS + "/" + check)).body(), "$.data.version");
        ok(admin.browser().postJson(CHECKS + "/" + check + "/owner",
                "{\"version\":" + version + ",\"ownerId\":\"" + scene.planner().userId() + "\"}"));
        assertThat(checks(admin, withoutAPerson)).isEmpty();
        assertThat(field(admin, CHECKS, check, "auditeeId")).isEqualTo(scene.planner().userId());
    }

    private static final String REPORTS = "/api/v1/reports";
    private static final String APP = "?application=audit-management";

    private static final java.util.Map<String, String> LISTS = java.util.Map.of("Audit", AUDITS, "NonConformity", NCRS,
            "MonthlyCheck", CHECKS);

    /** How many records the list of the object shows the person with this filter. */
    private static int listed(Person person, String object, Object filter) {
        String body = filter == null ? "{\"limit\":100}"
                : "{\"limit\":100,\"filter\":" + new tools.jackson.databind.json.JsonMapper().writeValueAsString(filter)
                        + "}";
        Response rows = person.browser().postJson(LISTS.get(object) + "/query", body);
        assertThat(rows.status()).as(rows.body()).isEqualTo(200);
        return JsonPath.<List<String>>read(rows.body(), "$.data[*].record.id").size();
    }

    /**
     * Every number of every tile of the Home dashboard beside the list it opens, for one person; returns the number of
     * each report tile that has no grouping, by the tile's key.
     */
    private static java.util.Map<String, Integer> home(Person person, String narrowing) {
        String id = read(person.browser().get(REPORTS + "/dashboards/home" + APP), "$.data.dashboardId");
        String opened = ok(person.browser().get(REPORTS + "/dashboards/" + id + APP)).body();
        List<java.util.Map<String, Object>> tiles = JsonPath.read(opened, "$.data.tiles");
        java.util.Map<String, Integer> numbers = new java.util.LinkedHashMap<>();
        for (java.util.Map<String, Object> tile : tiles) {
            if (!"REPORT".equals(JsonPath.read(tile, "$.tile.kind"))) {
                continue;
            }
            String report = JsonPath.read(tile, "$.tile.reportId");
            String object = JsonPath.read(tile, "$.report.definition.dataset.object");
            Response answer = person.browser().postJson(REPORTS + "/definitions/" + report + "/run" + APP,
                    narrowing == null ? "{}" : "{\"narrowing\":" + narrowing + "}");
            assertThat(answer.status()).as(answer.body()).isEqualTo(200);
            List<List<String>> rows = JsonPath.read(answer.body(), "$.data.result.rows");
            List<Object> opens = JsonPath.read(answer.body(), "$.data.opens");
            assertThat(opens).as(answer.body()).hasSameSizeAs(rows);
            boolean single = JsonPath.<List<Object>>read(answer.body(), "$.data.result.columns").size() == 1;
            for (int at = 0; at < rows.size(); at++) {
                int number = Integer.parseInt(rows.get(at).get(rows.get(at).size() - 1));
                assertThat(listed(person, object, opens.get(at))).as(JsonPath.read(tile, "$.tile.key") + " row " + at
                        + ": " + answer.body()).isEqualTo(number);
                if (single) {
                    numbers.put(JsonPath.read(tile, "$.tile.key"), number);
                }
            }
        }
        return numbers;
    }

    @Test
    void everyNumberOnHomeEqualsItsListForAPlanCreatorAnAuditorAndAViewer() {
        Scene scene = scene();
        String audit = audit(scene);
        String row = row(scene, audit);
        underWay(scene, audit);
        Person creator = scene.planner();
        Person auditor = scene.second();
        licence(scene, auditor);
        reviewProcess(scene, "VerifyNcr");
        // A draft audit whose date has passed: late.
        made(creator.browser().postJson(AUDITS, "{\"fields\":{\"title\":\"old\",\"kind\":\"Process\","
                + "\"plant\":\"PLANT1\",\"startDate\":\"" + LocalDate.now(ZoneOffset.UTC).minusDays(40)
                + "\",\"auditor1Id\":\"" + scene.lead().userId() + "\",\"auditee1Id\":\""
                + scene.auditee().userId() + "\"}}"));
        // One NCR closed, one answered, one sent and overdue, one draft.
        String closed = sent(scene, audit, row);
        ok(change(scene.auditee(), NCRS, closed, ANSWER));
        ok(scene.auditee().browser().postJson(NCRS + "/" + closed + "/buttons/submit", "{}"));
        ok(verify(auditor, closed, "Effective"));
        String answered = sent(scene, audit, row);
        ok(change(scene.auditee(), NCRS, answered, ANSWER));
        ok(scene.auditee().browser().postJson(NCRS + "/" + answered + "/buttons/submit", "{}"));
        String late = sent(scene, audit, row);
        contexts.run(TenantContext.of(scene.world().setting().organization().id()), () ->
                new TransactionTemplate(transactions).executeWithoutResult(status -> writes.update(
                        Source.solution("test", UUID.fromString(late)), "NonConformity", UUID.fromString(late),
                        List.of(new Assignment("targetDate", new Value.Literal(
                                LocalDate.now(ZoneOffset.UTC).minusDays(2).toString()))))));
        made(auditor.browser().postJson(NCRS, "{\"fields\":{\"auditId\":\"" + audit + "\"}}"));
        closedMonthsAgo(scene, closed, 2);
        run(scene);

        java.util.Map<String, Integer> forCreator = home(creator, null);
        // Planned and done this month, late; open, closed, overdue, due soon, to answer, to verify, missed.
        assertThat(forCreator).containsEntry("t1", 1).containsEntry("t3", 1).containsEntry("t4", 2)
                .containsEntry("t5", 1).containsEntry("t6", 1).containsEntry("t7", 1).containsEntry("t8", 1)
                .containsEntry("t9", 1).containsEntry("t10", 1);
        home(auditor, null);
        java.util.Map<String, Integer> forViewer = home(scene.observer(), null);
        assertThat(forViewer).containsEntry("t4", 2);
        // A person named nowhere counts nothing.
        assertThat(home(scene.stranger(), null)).containsEntry("t4", 0).containsEntry("t5", 0);

        // The filters add conditions, and the lists behind the numbers follow them.
        String filters = ok(creator.browser().get(REPORTS + "/dashboards/filters" + APP)).body();
        assertThat(filters).contains("\"key\":\"PLANT\"").contains("\"key\":\"KIND\"")
                .contains("\"key\":\"STANDARD\"").contains("\"key\":\"STATUS\"")
                .contains("\"key\":\"PERIOD\"");
        assertThat(home(creator, "{\"choices\":{\"KIND\":[\"Process\"]}}")).containsEntry("t4", 0);
        assertThat(home(creator, "{\"plants\":[\"PLANT1\"],\"choices\":{\"KIND\":[\"Internal\"]}}"))
                .containsEntry("t4", 2);
        home(creator, "{\"fromMonth\":\"" + month(0) + "\",\"toMonth\":\"" + month(0) + "\"}");
        home(creator, "{\"choices\":{\"STATUS\":[\"Closed\"]}}");
    }
}
