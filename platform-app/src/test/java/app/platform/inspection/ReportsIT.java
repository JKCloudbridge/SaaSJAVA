package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestPlatform;
import app.platform.identity.PlatformRole;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * The report engine end to end (R1, ADR-0307, ADR-0308), through the real API against a real PostgreSQL.
 *
 * <p><strong>The proof of the sprint:</strong> the engine reproduces a tile of the Management Core Home page exactly.
 * "Score by plant for a month" is the average of the score label of the approved fill-ins, by plant, between 0 and 100;
 * for every kind of viewer the engine's plants and numbers are the tile's, a plant that did not report is a gap (it is
 * absent, never a zero), and the engine's numbers equal the totals worked out from the lists the same viewer sees. A
 * record shared or taken back changes the next answer; a change of who is in a group changes it too.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {"platform.outbox.enabled=true", "platform.workflow.enabled=false"})
class ReportsIT extends ReportsSupport {

    private static final String FILL_OBJECT = "InspectionFill";

    private static Map<String, BigDecimal> sorted(Map<String, BigDecimal> scores) {
        return scores == null ? null : new TreeMap<>(scores);
    }

    private static Map<String, BigDecimal> expected(String... pairs) {
        Map<String, BigDecimal> scores = new TreeMap<>();
        for (int index = 0; index < pairs.length; index += 2) {
            scores.put(pairs[index], new BigDecimal(pairs[index + 1]).setScale(2));
        }
        return scores;
    }

    // ---- the proof ----

    @Test
    void theEngineReproducesTheScoreByPlantTileForEveryViewerAndAMonthNobodyReportedIsAGap() {
        Labelled world = labelled();
        Plants plants = world.plants();
        String template = plants.template();
        var setting = plants.world().setting();
        Person observer = holding(setting, "Observer");
        Person nobody = outsider(setting);

        Map<String, TestBrowser> viewers = new LinkedHashMap<>();
        viewers.put("view-all", observer.browser());
        viewers.put("approver", plants.world().approver().browser());
        viewers.put("plant head 1", plants.head1().browser());
        viewers.put("plant head 2", plants.head2().browser());

        for (String month : List.of(CURRENT, PREVIOUS)) {
            for (var viewer : viewers.entrySet()) {
                assertThat(sorted(engine(viewer.getValue(), template, month))).as(viewer.getKey() + " in " + month)
                        .isEqualTo(sorted(tile(viewer.getValue(), month)));
            }
        }
        assertThat(sorted(engine(observer.browser(), template, CURRENT))).isEqualTo(expected("PLANT1", "90",
                "PLANT2", "70"));
        assertThat(sorted(engine(observer.browser(), template, PREVIOUS)))
                .as("PLANT2 waits for its review last month: a gap, not a zero").isEqualTo(expected("PLANT1", "60"));
        assertThat(sorted(engine(plants.head1().browser(), template, CURRENT)))
                .as("a plant head sees one plant").isEqualTo(expected("PLANT1", "90"));
        assertThat(engine(nobody.browser(), template, CURRENT)).as("no right to the template: not found").isNull();
        assertThat(tile(nobody.browser(), CURRENT)).isEmpty();
    }

    @Test
    void aScoreCellShownAsAPercentageIsTheFractionInTheEngineAndPercentPointsOnTheTile() {
        Labelled world = labelled();
        Plants plants = world.plants();
        var approver = plants.world().approver().browser();
        NextRevision.inUse(plants.world().setting(), plants.creator(), plants.world().approver(), plants.template(),
                PERCENT);
        String twoAgo = YearMonth.now(ZoneOffset.UTC).minusMonths(2).toString();
        String[] fill = month(plants, plants.head1(), "PLANT1", twoAgo, "90", "100");
        assertThat(approve(plants.reviewerA().browser(), fill[1]).status()).isEqualTo(200);
        assertThat(approve(approver, fill[1]).status()).isEqualTo(200);

        // Known and written down (ADR-0308): the engine answers with the number the label holds, the tile with the
        // score, which is that number in percent points. R4 settles it with a scale for the label.
        assertThat(engine(approver, plants.template(), twoAgo)).isEqualTo(Map.of("PLANT1", new BigDecimal("0.90")));
        assertThat(tile(approver, twoAgo)).isEqualTo(Map.of("PLANT1", new BigDecimal("90.00")));
    }

    // ---- totals equal the lists ----

    /** The cursor of the next page, or null when the answer has none (a missing cursor is left out). */
    private static String next(Response answer) {
        try {
            return JsonPath.read(answer.body(), "$.data.next");
        } catch (com.jayway.jsonpath.PathNotFoundException left) {
            return null;
        }
    }

    private static String fingerprint(Map<String, String> byGroup) {
        return new TreeMap<>(byGroup).toString();
    }

    /** What the lists of the viewer say, added up from the values of the approved fill-ins (plant|month: sum/count). */
    private Map<String, String> fromTheLists(TestBrowser viewer, String template) {
        Response page = viewer.postJson(FILL_INS + "/query?application=" + CORE,
                "{\"status\":\"APPROVED\",\"templateId\":\"" + template + "\",\"size\":200}");
        if (page.status() == 404) {
            return new LinkedHashMap<>();
        }
        assertThat(page.status()).as(page.body()).isEqualTo(200);
        List<String> ids = JsonPath.read(page.body(), "$.data.rows[*].fillId");
        Map<String, String> totals = new LinkedHashMap<>();
        if (ids.isEmpty()) {
            return totals;
        }
        for (String line : owner("select context_dimension || '|' || to_char(period, 'YYYY-MM') || '=' || "
                + "sum(number_value) || '/' || count(*) from sheet_fill_value where label_id = ? and part = 'VALUE' "
                + "and fill_id = any(cast(string_to_array(?, ',') as uuid[])) group by context_dimension, period",
                SCORE_LABEL, String.join(",", ids))) {
            String[] parts = line.split("=");
            String[] numbers = parts[1].split("/");
            totals.put(parts[0], new BigDecimal(numbers[0]).stripTrailingZeros().toPlainString() + "/" + numbers[1]);
        }
        return totals;
    }

    /** What the engine says for the same question: plant|month to sum|count. */
    private Map<String, String> fromTheEngine(TestBrowser viewer, String template) {
        Response answer = viewer.postJson(reportPath(template, "query"),
                "{\"dimensions\":[\"PLANT\",\"MONTH\"],\"measures\":[{\"label\":\"" + SCORE_LABEL
                        + "\",\"aggregate\":\"SUM\"},{\"label\":\"" + SCORE_LABEL + "\",\"aggregate\":\"COUNT\"}]}");
        if (answer.status() == 404) {
            return new LinkedHashMap<>();
        }
        assertThat(answer.status()).as(answer.body()).isEqualTo(200);
        Map<String, String> totals = new LinkedHashMap<>();
        List<List<String>> rows = JsonPath.read(answer.body(), "$.data.rows");
        for (List<String> row : rows) {
            totals.put(row.get(0) + "|" + row.get(1), new BigDecimal(row.get(2)).stripTrailingZeros().toPlainString()
                    + "/" + row.get(3));
        }
        return totals;
    }

    @Test
    void forEachKindOfViewerTheEnginesTotalsEqualTheTotalsOfTheListsThatViewerSees() {
        Labelled world = labelled();
        Plants plants = world.plants();
        String template = plants.template();
        var setting = plants.world().setting();
        Map<String, TestBrowser> viewers = new LinkedHashMap<>();
        viewers.put("view-all", holding(setting, "Observer").browser());
        viewers.put("plant by group share", plants.head1().browser());
        viewers.put("none", outsider(setting).browser());

        List<String> seen = new ArrayList<>();
        for (var viewer : viewers.entrySet()) {
            Map<String, String> lists = fromTheLists(viewer.getValue(), template);
            assertThat(fingerprint(fromTheEngine(viewer.getValue(), template))).as(viewer.getKey())
                    .isEqualTo(fingerprint(lists));
            seen.add(viewer.getKey() + "=" + lists.size());
        }
        assertThat(seen).containsExactly("view-all=3", "plant by group share=2", "none=0");

        // A record shared with the plant head by name is counted at the next question, and taken back it is not.
        TestBrowser head = plants.head1().browser();
        String user = plants.head1().member().person().user().id().toString();
        Response shared = plants.head2().browser().request("PUT", "/api/v1/objects/" + FILL_OBJECT + "/records/"
                + world.filled().top() + "/shares", "{\"granteeType\":\"USER\",\"granteeId\":\"" + user
                + "\",\"accessLevel\":\"READ\"}");
        assertThat(shared.status()).as(shared.body()).isEqualTo(200);
        Map<String, String> after = fromTheLists(head, template);
        assertThat(after).as("the share adds the other plant's month").hasSize(3);
        assertThat(fingerprint(fromTheEngine(head, template))).isEqualTo(fingerprint(after));
        Response taken = plants.head2().browser().request("DELETE", "/api/v1/objects/" + FILL_OBJECT + "/records/"
                + world.filled().top() + "/shares/" + user, null);
        assertThat(taken.status()).isEqualTo(204);
        assertThat(fromTheEngine(head, template)).hasSize(2);
    }

    @Test
    void aChangeOfWhoIsInAGroupThatSharesTheFillInsChangesTheNextAnswer() {
        Labelled world = labelled();
        Plants plants = world.plants();
        TestBrowser head = plants.head1().browser();
        assertThat(sorted(engine(head, plants.template(), CURRENT))).isEqualTo(expected("PLANT1", "90"));

        Response removed = plants.world().setting().admin().request("DELETE", "/api/v1/groups/" + plants.group1()
                + "/members/people/" + plants.head1().member().membership(), null);
        assertThat(removed.status()).as(removed.body()).isIn(200, 204);

        Map<String, BigDecimal> now = engine(head, plants.template(), CURRENT);
        assertThat(now == null || now.isEmpty()).as("the group no longer reaches the plant's fill-ins").isTrue();
    }

    // ---- what the template offers, and who may ask ----

    @Test
    void theTemplateOffersItsFieldsLabelsAndStandardConditionsFromTheServer() {
        Labelled world = labelled();
        Plants plants = world.plants();

        Response answer = holding(plants.world().setting(), "Observer").browser()
                .get(reportPath(plants.template(), "dataset"));

        assertThat(answer.status()).as(answer.body()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(answer.body(), "$.data.fields[*].name"))
                .contains("PLANT", "MONTH", "FINANCIAL_YEAR", "LABEL", "POINT", "VALUE", "REVISION", "STATUS");
        assertThat(JsonPath.<List<String>>read(answer.body(), "$.data.labels[*].id")).containsExactly(SCORE_LABEL);
        assertThat(JsonPath.<String>read(answer.body(), "$.data.labels[0].kind")).isEqualTo("CELL");
        assertThat(JsonPath.<Boolean>read(answer.body(), "$.data.labels[0].removed")).isFalse();
        assertThat(JsonPath.<List<String>>read(answer.body(), "$.data.defaultStatuses")).containsExactly("APPROVED");
        assertThat(JsonPath.<List<String>>read(answer.body(), "$.data.aggregates"))
                .contains("SUM", "AVERAGE", "SMALLEST", "LARGEST", "LATEST", "COUNT", "COUNT_DISTINCT");
        assertThat(JsonPath.<Integer>read(answer.body(), "$.data.revision")).isGreaterThan(0);
    }

    @Test
    void everyEndpointIsAnsweredForTheRightPeopleOnly() {
        Labelled world = labelled();
        Plants plants = world.plants();
        String template = plants.template();
        var setting = plants.world().setting();
        TestBrowser approver = plants.world().approver().browser();
        var theirs = world(2, "FIXED_AND_REPEATABLE", false);
        for (String what : List.of("dataset", "query")) {
            String path = reportPath(template, what);
            String body = scoreByPlant(CURRENT);
            // allowed
            assertThat(what.equals("query") ? approver.postJson(path, body).status() : approver.get(path).status())
                    .as(what).isEqualTo(200);
            // denied: a person who may not read the template
            TestBrowser nobody = outsider(setting).browser();
            assertThat(what.equals("query") ? nobody.postJson(path, body).status() : nobody.get(path).status())
                    .as(what + " by a stranger").isEqualTo(404);
            // cross-tenant: the other organization's approver with this organization's template
            TestBrowser other = theirs.approver().browser();
            assertThat(what.equals("query") ? other.postJson(path, body).status() : other.get(path).status())
                    .as(what + " from another organization").isEqualTo(404);
            // a forged tenant header changes nothing
            String[] forged = {"X-Tenant-Id", theirs.setting().organization().id().value().toString(),
                "X-Forwarded-Host", theirs.setting().organization().host(), "X-Organization",
                theirs.setting().organization().tenant().slug()};
            Response forgedAnswer = what.equals("query") ? approver.postJson(path, body, forged)
                    : approver.get(path, forged);
            assertThat(forgedAnswer.status()).as(what + " with forged headers").isEqualTo(200);
            assertThat(forgedAnswer.body()).contains(what.equals("query") ? "PLANT1" : SCORE_LABEL);
            // the platform address
            TestBrowser platform = TestPlatform.signedIn(port, TestPlatform.person(users, PlatformRole.PLATFORM_ADMIN));
            assertThat(what.equals("query") ? platform.postJson(path, body).status() : platform.get(path).status())
                    .as(what + " on the platform host").isEqualTo(404);
            // not signed in
            TestBrowser anonymous = new TestBrowser(port, setting.organization().host());
            assertThat(what.equals("query") ? anonymous.postJson(path, body).status()
                    : anonymous.get(path).status()).as(what + " unsigned").isEqualTo(401);
            // an application the organization does not have, and a template that does not exist
            String elsewhere = path.replace("application=" + CORE, "application=no-such-application");
            assertThat(what.equals("query") ? approver.postJson(elsewhere, body).status()
                    : approver.get(elsewhere).status()).isEqualTo(404);
            String missing = path.replace(template, UUID.randomUUID().toString());
            assertThat(what.equals("query") ? approver.postJson(missing, body).status()
                    : approver.get(missing).status()).isEqualTo(404);
        }
        assertThat(approver.postJsonWithoutCsrfHeader(reportPath(template, "query"), scoreByPlant(CURRENT)).status())
                .as("a post without the forgery token").isEqualTo(403);
    }

    @Test
    void aQuestionThatIsNotOfferedIsRefusedInFixedWordsWithItsCodeAndNothingIsEchoed() {
        Labelled world = labelled();
        TestBrowser approver = world.plants().world().approver().browser();
        String path = reportPath(world.plants().template(), "query");
        String typed = "typed-" + UUID.randomUUID().toString().substring(0, 8);

        Response none = approver.postJson(path, "{}");
        Response unknown = approver.postJson(path, "{\"dimensions\":[\"" + typed + "\"],\"measures\":[{\"label\":\""
                + SCORE_LABEL + "\",\"aggregate\":\"SUM\"}]}");
        Response badMonth = approver.postJson(path, "{\"measures\":[{\"label\":\"" + SCORE_LABEL
                + "\",\"aggregate\":\"SUM\"}],\"filters\":{\"fromMonth\":\"" + typed + "\"}}");

        assertThat(none.status()).isEqualTo(400);
        assertThat(JsonPath.<List<String>>read(none.body(), "$.error.fields.code")).containsExactly("no_measure");
        assertThat(unknown.status()).isEqualTo(400);
        assertThat(JsonPath.<List<String>>read(unknown.body(), "$.error.fields.code"))
                .containsExactly("unknown_dimension");
        assertThat(JsonPath.<List<String>>read(badMonth.body(), "$.error.fields.code")).containsExactly("bad_month");
        for (Response refused : List.of(none, unknown, badMonth)) {
            assertThat(refused.body()).doesNotContain(typed);
        }
    }

    @Test
    void thePagesOfAQuestionFollowOneAnotherAndTheBoundIsSaid() {
        Labelled world = labelled();
        TestBrowser approver = world.plants().world().approver().browser();
        String path = reportPath(world.plants().template(), "query");
        String question = "{\"dimensions\":[\"PLANT\",\"MONTH\"],\"measures\":[{\"label\":\"" + SCORE_LABEL
                + "\",\"aggregate\":\"SUM\"}],\"sort\":[{\"key\":\"m0\",\"descending\":true}],\"pageSize\":1";

        List<String> seen = new ArrayList<>();
        String cursor = null;
        for (int page = 0; page < 6; page++) {
            Response answer = approver.postJson(path, question + (cursor == null ? "" : ",\"cursor\":\"" + cursor
                    + "\"") + "}");
            assertThat(answer.status()).as(answer.body()).isEqualTo(200);
            List<List<String>> rows = JsonPath.read(answer.body(), "$.data.rows");
            assertThat(rows.size()).isLessThanOrEqualTo(1);
            rows.forEach(row -> seen.add(row.get(0) + "|" + row.get(1) + "=" + new BigDecimal(row.get(2))
                    .stripTrailingZeros().toPlainString()));
            cursor = next(answer);
            if (cursor == null) {
                break;
            }
        }
        assertThat(seen).as("every group once, largest total first").containsExactly("PLANT1|" + CURRENT + "=90",
                "PLANT2|" + CURRENT + "=70", "PLANT1|" + PREVIOUS + "=60");
    }

    @Test
    void theRowsOfTheValuesComeInTheOrderOfTheirMonthPagedByCursor() {
        Labelled world = labelled();
        TestBrowser approver = world.plants().world().approver().browser();
        String path = reportPath(world.plants().template(), "query");

        List<String> months = new ArrayList<>();
        String cursor = null;
        do {
            Response answer = approver.postJson(path, "{\"kind\":\"ROWS\",\"pageSize\":1"
                    + (cursor == null ? "" : ",\"cursor\":\"" + cursor + "\"") + "}");
            assertThat(answer.status()).as(answer.body()).isEqualTo(200);
            months.addAll(JsonPath.<List<String>>read(answer.body(), "$.data.rows[*][2]"));
            cursor = next(answer);
        } while (cursor != null && months.size() < 10);
        assertThat(months).containsExactly(PREVIOUS, CURRENT, CURRENT);
    }
}
