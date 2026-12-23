package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.identity.PlatformRole;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestPlatform;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * The saved dataset definitions of the report engine end to end (R1C, ADR-0309), through the real API against a
 * real PostgreSQL.
 *
 * <p><strong>The proof of the slice:</strong> a saved definition reproduces the R1 proof. For every kind of viewer the
 * numbers a definition gives are the tile's of the Management Core Home page and exactly the answer of the same
 * question written out; a plant that did not report is a gap, never a zero; and with a scale of 100 a score cell shown
 * as a percentage now equals the tile, which the plain question (R1) does not. A definition grants nothing: a person
 * who may not read the template learns nothing from it.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {"platform.outbox.enabled=true", "platform.workflow.enabled=false",
    "platform.reports.max-personal-definitions=3", "platform.reports.max-shared-definitions=3"})
class ReportDefinitionsIT extends ReportDefinitionsSupport {

    private static final String LABEL_DETAILS = "/labels/" + SCORE_LABEL + "/details";

    // ---- the proof ----

    @Test
    void aSavedDefinitionReproducesTheScoreByPlantTileForEveryViewerAndEqualsTheQuestionWrittenOut() {
        Labelled world = labelled();
        Plants plants = world.plants();
        String template = plants.template();
        var setting = plants.world().setting();
        Person sharer = maker(setting, "reports.build", "reports.share");
        String id = save(sharer.browser(), template, "Score by plant", "SHARED", choices("AVERAGE", null, "Score"));
        Person observer = holding(setting, "Observer");

        Map<String, TestBrowser> viewers = new LinkedHashMap<>();
        viewers.put("view-all", observer.browser());
        viewers.put("approver", plants.world().approver().browser());
        viewers.put("plant head 1", plants.head1().browser());
        viewers.put("plant head 2", plants.head2().browser());
        viewers.put("the person who made it", sharer.browser());

        for (String month : List.of(CURRENT, PREVIOUS)) {
            for (var viewer : viewers.entrySet()) {
                Response byDefinition = viewer.getValue().postJson(running(id), inMonth(month));
                Response written = viewer.getValue().postJson(reportPath(template, "query"), scoreByPlant(month));

                assertThat(sortedCopy(byPlant(byDefinition))).as(viewer.getKey() + " in " + month)
                        .isEqualTo(sortedCopy(tile(viewer.getValue(), month)));
                assertThat(JsonPath.<Object>read(byDefinition.body(), "$.data.result.rows"))
                        .as(viewer.getKey() + " in " + month + ": the same table as the question written out")
                        .isEqualTo(JsonPath.<Object>read(written.body(), "$.data.rows"));
                assertThat(JsonPath.<Object>read(byDefinition.body(), "$.data.result.columns"))
                        .isEqualTo(JsonPath.<Object>read(written.body(), "$.data.columns"));
            }
        }
        assertThat(byPlant(observer.browser().postJson(running(id), inMonth(CURRENT))))
                .isEqualTo(expectedScores("PLANT1", "90", "PLANT2", "70"));
        assertThat(byPlant(observer.browser().postJson(running(id), inMonth(PREVIOUS))))
                .as("PLANT2 waits for its review last month: a gap, not a zero")
                .isEqualTo(expectedScores("PLANT1", "60"));
        assertThat(byPlant(plants.head1().browser().postJson(running(id), inMonth(CURRENT))))
                .as("a plant head sees one plant").isEqualTo(expectedScores("PLANT1", "90"));
        assertThat(outsider(setting).browser().postJson(running(id), inMonth(CURRENT)).status())
                .as("no right to the template: the definition does not exist for them").isEqualTo(404);
    }

    @Test
    void aScaleOfAHundredMakesAScoreCellShownAsAPercentageEqualTheTile() {
        Labelled world = labelled();
        Plants plants = world.plants();
        var approver = plants.world().approver().browser();
        NextRevision.inUse(plants.world().setting(), plants.creator(), plants.world().approver(), plants.template(),
                PERCENT);
        String twoAgo = YearMonth.now(ZoneOffset.UTC).minusMonths(2).toString();
        String[] fill = month(plants, plants.head1(), "PLANT1", twoAgo, "90", "100");
        assertThat(approve(plants.reviewerA().browser(), fill[1]).status()).isEqualTo(200);
        assertThat(approve(approver, fill[1]).status()).isEqualTo(200);
        Person sharer = maker(plants.world().setting(), "reports.build", "reports.share");
        String plain = save(sharer.browser(), plants.template(), "Fraction", "SHARED", choices("AVERAGE", null, null));
        String scaled = save(sharer.browser(), plants.template(), "Percent", "SHARED", choices("AVERAGE", 100, null));
        String valueRange = "{\"conditions\":{\"fromMonth\":\"" + twoAgo + "\",\"toMonth\":\"" + twoAgo + "\"}}";

        assertThat(byPlant(approver.postJson(running(plain), valueRange)))
                .as("R1: the number the label holds").isEqualTo(Map.of("PLANT1", new BigDecimal("0.90")));
        assertThat(byPlant(approver.postJson(running(scaled), valueRange)))
                .as("R1C: the scale makes it percent points, as the tile says")
                .isEqualTo(tile(approver, twoAgo)).isEqualTo(Map.of("PLANT1", new BigDecimal("90.00")));
    }

    @Test
    void aScaleDoesNotChangeTheOrderOrThePagingOfTheGroups() {
        Labelled world = labelled();
        Plants plants = world.plants();
        TestBrowser approver = plants.world().approver().browser();
        Person sharer = maker(plants.world().setting(), "reports.build", "reports.share");
        String choices = "{\"formatVersion\":1,\"dimensions\":[\"PLANT\",\"MONTH\"],\"measures\":[{\"label\":\""
                + SCORE_LABEL + "\",\"aggregate\":\"SUM\",\"scale\":100}],\"sort\":[{\"key\":\"m0\","
                + "\"descending\":true}]}";
        String id = save(sharer.browser(), plants.template(), "Sums", "SHARED", choices);

        List<String> seen = new ArrayList<>();
        String cursor = null;
        for (int page = 0; page < 6; page++) {
            Response answer = approver.postJson(running(id), "{\"pageSize\":1"
                    + (cursor == null ? "" : ",\"cursor\":\"" + cursor + "\"") + "}");
            assertThat(answer.status()).as(answer.body()).isEqualTo(200);
            List<List<String>> rows = JsonPath.read(answer.body(), "$.data.result.rows");
            rows.forEach(row -> seen.add(row.get(0) + "|" + row.get(1) + "=" + row.get(2)));
            try {
                cursor = JsonPath.read(answer.body(), "$.data.result.next");
            } catch (com.jayway.jsonpath.PathNotFoundException left) {
                cursor = null;
            }
            if (cursor == null) {
                break;
            }
        }
        assertThat(seen).as("largest first, the numbers scaled, every group once").containsExactly(
                "PLANT1|" + CURRENT + "=9000", "PLANT2|" + CURRENT + "=7000", "PLANT1|" + PREVIOUS + "=6000");
    }

    // ---- what the stages say ----

    @Test
    void aDefinitionThatCouldNeverRunIsRefusedWithItsPlaceAndCodeAndNothingTypedIsEchoed() {
        Labelled world = labelled();
        Plants plants = world.plants();
        Person sharer = maker(plants.world().setting(), "reports.build", "reports.share");
        TestBrowser browser = sharer.browser();
        String template = plants.template();
        String typed = "typed-" + UUID.randomUUID().toString().substring(0, 8);

        Response noLabel = browser.postJson(definitionsOf(template), request("A", "PERSONAL", choices("SUM", null, null)
                .replace(SCORE_LABEL, typed), null));
        Response countScaled = browser.postJson(definitionsOf(template),
                request("B", "PERSONAL", choices("COUNT", 100, null), null));
        Response badScale = browser.postJson(definitionsOf(template),
                request("C", "PERSONAL", choices("SUM", 7, null), null));
        Response noMeasure = browser.postJson(definitionsOf(template), request("D", "PERSONAL",
                "{\"formatVersion\":1,\"dimensions\":[\"PLANT\"],\"measures\":[]}", null));
        Response badName = browser.postJson(definitionsOf(template), request("", "PERSONAL", choices("SUM", null, null),
                null));
        Response badScope = browser.postJson(definitionsOf(template),
                request("E", "EVERYONE", choices("SUM", null, null), null));
        Response badFormat = browser.postJson(definitionsOf(template),
                request("F", "PERSONAL", choices("SUM", null, null).replace("\"formatVersion\":1",
                        "\"formatVersion\":9"), null));
        Response noBody = browser.postJson(definitionsOf(template), "{\"name\":\"G\",\"scope\":\"PERSONAL\"}");

        assertThat(noLabel.status()).isEqualTo(400);
        assertThat(codes(noLabel)).containsExactly("unknown_label");
        assertThat(JsonPath.<List<String>>read(noLabel.body(), "$.error.fields['definition.measures[0].label']"))
                .hasSize(1);
        assertThat(noLabel.body()).doesNotContain(typed);
        assertThat(codes(countScaled)).containsExactly("scale_on_count");
        assertThat(codes(badScale)).containsExactly("unknown_scale");
        assertThat(codes(noMeasure)).containsExactly("no_measure");
        assertThat(codes(badName)).containsExactly("bad_name");
        assertThat(codes(badScope)).containsExactly("bad_scope");
        assertThat(codes(badFormat)).containsExactly("definition_format");
        assertThat(codes(noBody)).containsExactly("definition_missing");
        assertThat(JsonPath.<List<Object>>read(browser.get(definitionsOf(template)).body(), "$.data"))
                .as("nothing was saved").isEmpty();
    }

    @Test
    void aLabelRemovedByALaterRevisionIsMissingNotZeroAndARenamedLabelChangesNothing() {
        Labelled world = labelled();
        Plants plants = world.plants();
        var setting = plants.world().setting();
        TestBrowser approver = plants.world().approver().browser();
        Person sharer = maker(setting, "reports.build", "reports.share");
        String id = save(sharer.browser(), plants.template(), "Score", "SHARED", choices("AVERAGE", null, null));

        NextRevision.inUse(setting, plants.creator(), plants.world().approver(), plants.template(),
                LABELLED.replace("\"name\":\"score\",\"display\":\"Score\"",
                        "\"name\":\"renamed\",\"display\":\"Renamed\""));
        Response afterRename = approver.postJson(running(id), inMonth(CURRENT));
        Response renamedRead = approver.get(definition(id));

        assertThat(byPlant(afterRename)).as("a rename changes nothing").isEqualTo(expectedScores("PLANT1", "90",
                "PLANT2", "70"));
        assertThat(JsonPath.<List<String>>read(afterRename.body(), "$.data.missingLabels")).isEmpty();
        assertThat(JsonPath.<String>read(renamedRead.body(), "$.data.status")).isEqualTo("OK");
        assertThat(JsonPath.<String>read(approver.get(reportPath(plants.template(), "dataset")).body(),
                "$.data.labels[0].name")).isEqualTo("renamed");

        NextRevision.inUse(setting, plants.creator(), plants.world().approver(), plants.template(), SCORED);
        Response afterRemoval = approver.postJson(running(id), inMonth(CURRENT));
        Response removedRead = approver.get(definition(id));

        assertThat(JsonPath.<List<String>>read(afterRemoval.body(), "$.data.missingLabels")).containsExactly("m0");
        assertThat(byPlant(afterRemoval)).as("the values kept are still there, and the screen can say 'missing'")
                .isEqualTo(expectedScores("PLANT1", "90", "PLANT2", "70"));
        assertThat(JsonPath.<List<String>>read(removedRead.body(), "$.data.missingLabels")).containsExactly("m0");
        assertThat(JsonPath.<String>read(removedRead.body(), "$.data.status")).isEqualTo("OK");
    }

    @Test
    void aDefinitionThatNoLongerPassesTheStagesIsShownBrokenWithTheReasonAndIsNeverRun() {
        Labelled world = labelled();
        Plants plants = world.plants();
        TestBrowser approver = plants.world().approver().browser();
        Person sharer = maker(plants.world().setting(), "reports.build", "reports.share");
        assertThat(plants.creator().request("PUT", TEMPLATES + "/" + plants.template() + LABEL_DETAILS,
                "{\"totalBy\":\"AVERAGE\"}").status()).isEqualTo(200);
        String id = save(sharer.browser(), plants.template(), "Own totalling", "SHARED", choices(null, null, null));
        assertThat(approver.postJson(running(id), inMonth(CURRENT)).status()).isEqualTo(200);

        assertThat(plants.creator().request("PUT", TEMPLATES + "/" + plants.template() + LABEL_DETAILS, "{}")
                .status()).isEqualTo(200);
        Response read = approver.get(definition(id));
        Response run = approver.postJson(running(id), inMonth(CURRENT));

        assertThat(JsonPath.<String>read(read.body(), "$.data.status")).isEqualTo("BROKEN");
        assertThat(JsonPath.<List<String>>read(read.body(), "$.data.problems[*].code")).containsExactly("no_totalling");
        assertThat(JsonPath.<List<String>>read(read.body(), "$.data.problems[*].place"))
                .containsExactly("definition.measures[0].aggregate");
        assertThat(run.status()).as("never run wrongly").isEqualTo(400);
        assertThat(codes(run)).containsExactly("no_totalling");
        assertThat(JsonPath.<Object>read(run.body(), "$.error.fields['definition.measures[0].aggregate']"))
                .isNotNull();
    }

    // ---- who may do what ----

    @Test
    void theAbilitiesDecideWhoMayBuildAndWhoMayShare() {
        Labelled world = labelled();
        Plants plants = world.plants();
        var setting = plants.world().setting();
        String template = plants.template();
        Person neither = maker(setting);
        Person builder = maker(setting, "reports.build");
        Person shareOnly = maker(setting, "reports.share");
        Person both = maker(setting, "reports.build", "reports.share");
        Person otherBoth = maker(setting, "reports.build", "reports.share");
        String choices = choices("AVERAGE", null, null);

        assertThat(neither.browser().postJson(definitionsOf(template), request("n", "PERSONAL", choices, null))
                .status()).as("reading a template is not building").isEqualTo(403);
        assertThat(shareOnly.browser().postJson(definitionsOf(template), request("s", "SHARED", choices, null))
                .status()).as("sharing needs building too").isEqualTo(403);
        assertThat(builder.browser().postJson(definitionsOf(template), request("b", "PERSONAL", choices, null))
                .status()).isEqualTo(201);
        assertThat(builder.browser().postJson(definitionsOf(template), request("bs", "SHARED", choices, null))
                .status()).as("building is not sharing").isEqualTo(403);
        String shared = save(both.browser(), template, "Everyone", "SHARED", choices);

        long version = versionOf(both.browser(), shared);
        assertThat(builder.browser().request("PUT", definition(shared),
                request("Everyone", "SHARED", choices, version)).status())
                .as("a shared definition is changed only with the ability to share").isEqualTo(403);
        assertThat(builder.browser().request("DELETE", definition(shared) + "&version=" + version, null).status())
                .isEqualTo(403);
        Response turned = otherBoth.browser().request("PUT", definition(shared),
                request("Everyone", "PERSONAL", choices, version));
        assertThat(turned.status()).as("only its maker can make it personal again").isEqualTo(400);
        assertThat(otherBoth.browser().request("PUT", definition(shared),
                request("Everyone renamed", "SHARED", choices, version)).status())
                .as("another sharer may change it").isEqualTo(200);
        Response back = both.browser().request("PUT", definition(shared),
                request("Everyone renamed", "PERSONAL", choices, version + 1));
        assertThat(back.status()).as(back.body()).isEqualTo(200);
        assertThat(neither.browser().get(definition(shared)).status()).as("now it is nobody else's").isEqualTo(404);
    }

    @Test
    void aPersonalDefinitionIsSeenByItsMakerAloneAndASharedOneByEveryoneWhoMayReadTheTemplate() {
        Labelled world = labelled();
        Plants plants = world.plants();
        var setting = plants.world().setting();
        String template = plants.template();
        Person mine = maker(setting, "reports.build");
        Person other = maker(setting, "reports.build", "reports.share");
        TestBrowser reader = plants.world().approver().browser();
        String choices = choices("AVERAGE", null, null);
        String personal = save(mine.browser(), template, "Mine", "PERSONAL", choices);
        String shared = save(other.browser(), template, "Shared", "SHARED", choices);

        assertThat(JsonPath.<List<String>>read(mine.browser().get(definitionsOf(template)).body(), "$.data[*].name"))
                .containsExactly("Shared", "Mine");
        assertThat(JsonPath.<List<String>>read(other.browser().get(definitionsOf(template)).body(), "$.data[*].name"))
                .as("the other person's personal one is not listed, not even to an administrator").containsExactly(
                        "Shared");
        assertThat(JsonPath.<List<String>>read(setting.admin().get(definitionsOf(template)).body(), "$.data[*].name"))
                .containsExactly("Shared");
        assertThat(JsonPath.<List<String>>read(reader.get(definitionsOf(template)).body(), "$.data[*].name"))
                .containsExactly("Shared");
        assertThat(JsonPath.<Boolean>read(mine.browser().get(definition(personal)).body(), "$.data.mine")).isTrue();
        assertThat(JsonPath.<Boolean>read(reader.get(definition(shared)).body(), "$.data.mine")).isFalse();
        long version = versionOf(mine.browser(), personal);
        for (TestBrowser stranger : List.of(other.browser(), reader, setting.admin())) {
            assertThat(stranger.get(definition(personal)).status()).as("read").isEqualTo(404);
            assertThat(stranger.postJson(running(personal), "{}").status()).as("run").isEqualTo(404);
            assertThat(stranger.request("PUT", definition(personal), request("Mine", "PERSONAL", choices, version))
                    .status()).as("change").isEqualTo(404);
            assertThat(stranger.request("DELETE", definition(personal) + "&version=" + version, null).status())
                    .as("remove").isEqualTo(404);
        }
        assertThat(mine.browser().get(definition(personal)).status()).isEqualTo(200);
    }

    @Test
    void theListIsPagedAndAPageThatNobodyGaveIsRefused() {
        Labelled world = labelled();
        Plants plants = world.plants();
        String template = plants.template();
        Person sharer = maker(plants.world().setting(), "reports.build", "reports.share");
        for (String name : List.of("A one", "B two", "C three")) {
            save(sharer.browser(), template, name, "SHARED", choices("AVERAGE", null, null));
        }

        Response first = sharer.browser().get(definitionsOf(template) + "&limit=2");
        assertThat(JsonPath.<List<String>>read(first.body(), "$.data[*].name")).containsExactly("A one", "B two");
        assertThat(JsonPath.<Boolean>read(first.body(), "$.pagination.hasMore")).isTrue();
        String cursor = JsonPath.read(first.body(), "$.pagination.nextCursor");
        Response second = sharer.browser().get(definitionsOf(template) + "&limit=2&cursor=" + cursor);

        assertThat(JsonPath.<List<String>>read(second.body(), "$.data[*].name")).containsExactly("C three");
        assertThat(JsonPath.<Boolean>read(second.body(), "$.pagination.hasMore")).isFalse();
        assertThat(sharer.browser().get(definitionsOf(template) + "&cursor=garbage").status()).isEqualTo(400);
    }

    @Test
    void twoPeopleChangingOneSharedDefinitionTheFirstWinsAndTheOtherIsToldNothingWasOverwritten() {
        Labelled world = labelled();
        Plants plants = world.plants();
        String template = plants.template();
        var setting = plants.world().setting();
        Person one = maker(setting, "reports.build", "reports.share");
        Person two = maker(setting, "reports.build", "reports.share");
        String choices = choices("AVERAGE", null, null);
        String id = save(one.browser(), template, "Shared", "SHARED", choices);
        long read = versionOf(two.browser(), id);

        Response won = one.browser().request("PUT", definition(id), request("By one", "SHARED", choices, read));
        Response lost = two.browser().request("PUT", definition(id), request("By two", "SHARED", choices, read));

        assertThat(won.status()).as(won.body()).isEqualTo(200);
        assertThat(lost.status()).isEqualTo(409);
        assertThat(JsonPath.<String>read(two.browser().get(definition(id)).body(), "$.data.name")).isEqualTo("By one");
        assertThat(two.browser().request("DELETE", definition(id) + "&version=" + read, null).status())
                .as("a remove of a stale version is refused too").isEqualTo(409);
    }

    @Test
    void aRemovedDefinitionIsGoneAndItsNameCanBeUsedAgainAndTheNumbersOfDefinitionsAreBounded() {
        Labelled world = labelled();
        Plants plants = world.plants();
        String template = plants.template();
        Person builder = maker(plants.world().setting(), "reports.build");
        String choices = choices("AVERAGE", null, null);
        String id = save(builder.browser(), template, "Same name", "PERSONAL", choices);
        Response twice = builder.browser().postJson(definitionsOf(template),
                request("SAME NAME", "PERSONAL", choices, null));
        assertThat(twice.status()).as("the same name in other capitals is the same name").isEqualTo(409);

        long version = versionOf(builder.browser(), id);
        assertThat(builder.browser().request("DELETE", definition(id) + "&version=" + version, null).status())
                .isEqualTo(204);
        assertThat(builder.browser().get(definition(id)).status()).isEqualTo(404);
        String again = save(builder.browser(), template, "Same name", "PERSONAL", choices);
        save(builder.browser(), template, "Second", "PERSONAL", choices);
        save(builder.browser(), template, "Third", "PERSONAL", choices);

        assertThat(again).isNotEqualTo(id);
        Response fourth = builder.browser().postJson(definitionsOf(template),
                request("Fourth", "PERSONAL", choices, null));
        assertThat(fourth.status()).as("at the most three personal definitions in this test").isEqualTo(409);
    }

    // ---- calculated measures (slice B, ADR-0310) ----

    private static BigDecimal digits(String text) {
        return new BigDecimal(text).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    /** A cell that is a number as plain digits without trailing zeros; any other cell, and a gap, as it is. */
    private static String plain(String cell) {
        return cell != null && cell.matches("-?[0-9]+(\\.[0-9]+)?")
                ? new BigDecimal(cell).stripTrailingZeros().toPlainString() : cell;
    }

    private static List<List<String>> plainRows(Response answer) {
        List<List<String>> rows = JsonPath.read(answer.body(), "$.data.result.rows");
        return rows.stream().map(row -> row.stream().map(ReportDefinitionsIT::plain).toList()).toList();
    }

    @Test
    void aCalculatedMeasureReproducesTheGapToTheLimitAndTheBelowLimitFlagOfTheTileForEveryViewer() {
        Labelled world = labelled();
        Plants plants = world.plants();
        String template = plants.template();
        var setting = plants.world().setting();
        Person sharer = maker(setting, "reports.build", "reports.share");
        TestBrowser admin = plants.world().approver().browser();
        BigDecimal limit = tileLimit(admin, CURRENT);
        // The limit is a number typed in the formula, as the same number of the application's setting.
        String choices = withCalculated(choices("AVERAGE", null, "Score"), "@{m0}-" + limit.toPlainString(),
                "IF(@{m0}<" + limit.toPlainString() + ",1,0)");
        String id = save(sharer.browser(), template, "Gap to the limit", "SHARED", choices);

        Map<String, TestBrowser> viewers = new LinkedHashMap<>();
        viewers.put("view-all", holding(setting, "Observer").browser());
        viewers.put("approver", admin);
        viewers.put("plant head 1", plants.head1().browser());
        viewers.put("plant head 2", plants.head2().browser());
        for (String month : List.of(CURRENT, PREVIOUS)) {
            for (var viewer : viewers.entrySet()) {
                Response answer = viewer.getValue().postJson(running(id), inMonth(month));
                assertThat(answer.status()).as(answer.body()).isEqualTo(200);
                assertThat(JsonPath.<List<String>>read(answer.body(), "$.data.result.columns[*].name"))
                        .containsExactly("PLANT", "m0", "c0", "c1");
                assertThat(JsonPath.<List<String>>read(answer.body(), "$.data.result.columns[*].role"))
                        .containsExactly("DIMENSION", "TOTAL", "CALCULATED", "CALCULATED");
                Map<String, BigDecimal> scores = tile(viewer.getValue(), month);
                Map<String, Boolean> below = tileBelowLimit(viewer.getValue(), month);
                List<List<String>> rows = JsonPath.read(answer.body(), "$.data.result.rows");

                Map<String, BigDecimal> gaps = new java.util.TreeMap<>();
                Map<String, Boolean> flags = new java.util.TreeMap<>();
                for (List<String> row : rows) {
                    gaps.put(row.get(0), digits(row.get(2)));
                    flags.put(row.get(0), "1".equals(row.get(3)));
                }
                Map<String, BigDecimal> expectedGaps = new java.util.TreeMap<>();
                scores.forEach((plant, score) -> expectedGaps.put(plant, score.subtract(limit).setScale(2)));
                assertThat(gaps).as(viewer.getKey() + " in " + month + ": the gap to the limit")
                        .isEqualTo(expectedGaps);
                assertThat(flags).as(viewer.getKey() + " in " + month + ": below the limit").isEqualTo(below);
            }
        }
        assertThat(plainRows(viewers.get("view-all").postJson(running(id), inMonth(CURRENT))))
                .containsExactly(List.of("PLANT1", "90", "5", "0"), List.of("PLANT2", "70", "-15", "1"));
        assertThat(plainRows(viewers.get("view-all").postJson(running(id), inMonth(PREVIOUS))))
                .as("PLANT2 did not report: a gap, never a zero")
                .containsExactly(List.of("PLANT1", "60", "-25", "1"));
    }

    @Test
    void aDivisionByZeroAndAGroupWithNoValueGiveNoValueAndTheCalculatedMeasureNeverOrdersOrPagesTheGroups() {
        Labelled world = labelled();
        Plants plants = world.plants();
        TestBrowser approver = plants.world().approver().browser();
        Person sharer = maker(plants.world().setting(), "reports.build", "reports.share");
        String choices = "{\"formatVersion\":1,\"dimensions\":[\"PLANT\",\"MONTH\"],\"measures\":[{\"label\":\""
                + SCORE_LABEL + "\",\"aggregate\":\"SUM\"}],\"sort\":[{\"key\":\"m0\",\"descending\":true}],"
                + "\"calculated\":[{\"formula\":\"@{m0}/(@{m0}-90)\"},{\"formula\":\"@{m0}*2\"}]}";
        String id = save(sharer.browser(), plants.template(), "Zero", "SHARED", choices);

        List<String> seen = new ArrayList<>();
        String cursor = null;
        for (int page = 0; page < 6; page++) {
            Response answer = approver.postJson(running(id), "{\"pageSize\":1"
                    + (cursor == null ? "" : ",\"cursor\":\"" + cursor + "\"") + "}");
            assertThat(answer.status()).as(answer.body()).isEqualTo(200);
            plainRows(answer).forEach(row -> seen.add(row.get(0) + "|" + row.get(1) + "=" + row.get(2) + "|"
                    + row.get(3) + "|" + row.get(4)));
            try {
                cursor = JsonPath.read(answer.body(), "$.data.result.next");
            } catch (com.jayway.jsonpath.PathNotFoundException left) {
                cursor = null;
            }
            if (cursor == null) {
                break;
            }
        }
        assertThat(seen).as("the groups come in the order of the totals; a zero denominator has no value, not zero")
                .containsExactly("PLANT1|" + CURRENT + "=90|null|180", "PLANT2|" + CURRENT + "=70|-3.5|140",
                        "PLANT1|" + PREVIOUS + "=60|-2|120");
    }

    @Test
    void aCalculatedMeasureThatCouldNeverRunIsRefusedAtItsPlaceAndNothingTypedIsEchoed() {
        Labelled world = labelled();
        Plants plants = world.plants();
        TestBrowser browser = maker(plants.world().setting(), "reports.build").browser();
        String template = plants.template();
        String typed = "typed" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String base = choices("AVERAGE", null, null);

        Response unknownTotal = browser.postJson(definitionsOf(template),
                request("A", "PERSONAL", withCalculated(base, "@{m3}+1"), null));
        Response aName = browser.postJson(definitionsOf(template),
                request("B", "PERSONAL", withCalculated(base, "@{m0}+" + typed), null));
        Response aCall = browser.postJson(definitionsOf(template),
                request("C", "PERSONAL", withCalculated(base, "EXEC(@{m0})"), null));
        Response aRange = browser.postJson(definitionsOf(template),
                request("D", "PERSONAL", withCalculated(base, "SUM(@{m0}:@{m0})"), null));
        Response sorted = browser.postJson(definitionsOf(template), request("E", "PERSONAL",
                withCalculated(base, "@{m0}+1").replace("\"conditions\"", "\"sort\":[{\"key\":\"c0\",\"descending\":false}],"
                        + "\"conditions\""), null));
        Response many = browser.postJson(definitionsOf(template), request("F", "PERSONAL",
                withCalculated(base, "@{m0}+1", "@{m0}+2", "@{m0}+3", "@{m0}+4", "@{m0}+5", "@{m0}+6", "@{m0}+7",
                        "@{m0}+8", "@{m0}+9"), null));

        assertThat(unknownTotal.status()).isEqualTo(400);
        assertThat(codes(unknownTotal)).containsExactly("unknown_total");
        assertThat(JsonPath.<Object>read(unknownTotal.body(), "$.error.fields['definition.calculated[0].formula']"))
                .isNotNull();
        assertThat(codes(aName)).containsExactly("formula_name_not_allowed");
        assertThat(aName.body()).doesNotContain(typed);
        assertThat(codes(aCall)).containsExactly("formula_function_not_allowed");
        assertThat(codes(aRange)).containsExactly("range_not_allowed");
        assertThat(codes(sorted)).containsExactly("sort_calculated");
        assertThat(codes(many)).containsExactly("too_many_calculated");
        assertThat(JsonPath.<List<Object>>read(browser.get(definitionsOf(template)).body(), "$.data"))
                .as("nothing was saved").isEmpty();
    }

    @Test
    void theCalculatedMeasuresAreKeptWithTheDefinitionAndAFormulaIsChangedLikeAnyOtherPart() {
        Labelled world = labelled();
        Plants plants = world.plants();
        String template = plants.template();
        Person builder = maker(plants.world().setting(), "reports.build");
        String id = save(builder.browser(), template, "Gap", "PERSONAL",
                withCalculated(choices("AVERAGE", null, null), "@{m0}-85"));

        Response read = builder.browser().get(definition(id));
        assertThat(JsonPath.<List<String>>read(read.body(), "$.data.definition.calculated[*].formula"))
                .containsExactly("@{m0}-85");
        long version = versionOf(builder.browser(), id);
        Response changed = builder.browser().request("PUT", definition(id), request("Gap", "PERSONAL",
                withCalculated(choices("AVERAGE", null, null), "@{m0}-90", "@{m0}+1"), version));

        assertThat(changed.status()).as(changed.body()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(changed.body(), "$.data.definition.calculated[*].formula"))
                .containsExactly("@{m0}-90", "@{m0}+1");
        Response run = builder.browser().postJson(running(id), inMonth(CURRENT));
        assertThat(JsonPath.<List<String>>read(run.body(), "$.data.result.columns[*].name"))
                .containsExactly("PLANT", "m0", "c0", "c1");
        assertThat(plainRows(run))
                .containsExactly(List.of("PLANT1", "90", "0", "91"), List.of("PLANT2", "70", "-20", "71"));
    }

    @Test
    void everyEndpointIsAnsweredForTheRightPeopleOnly() {
        Labelled world = labelled();
        Plants plants = world.plants();
        String template = plants.template();
        var setting = plants.world().setting();
        TestBrowser approver = plants.world().approver().browser();
        Person sharer = maker(setting, "reports.build", "reports.share");
        String id = save(sharer.browser(), template, "Shared", "SHARED", choices("AVERAGE", null, null));
        var theirs = world(2, "FIXED_AND_REPEATABLE", false);
        TestBrowser other = theirs.approver().browser();
        TestBrowser platform = TestPlatform.signedIn(port, TestPlatform.person(users, PlatformRole.PLATFORM_ADMIN));
        TestBrowser anonymous = new TestBrowser(port, setting.organization().host());
        String[] forged = {"X-Tenant-Id", theirs.setting().organization().id().value().toString(),
            "X-Forwarded-Host", theirs.setting().organization().host(), "X-Organization",
            theirs.setting().organization().tenant().slug()};

        Map<String, String[]> reads = new LinkedHashMap<>();
        reads.put("list", new String[] {definitionsOf(template), null});
        reads.put("read", new String[] {definition(id), null});
        reads.put("run", new String[] {running(id), "{}"});
        for (var read : reads.entrySet()) {
            String path = read.getValue()[0];
            String body = read.getValue()[1];
            String what = read.getKey();
            assertThat(call(approver, path, body).status()).as(what).isEqualTo(200);
            assertThat(call(outsider(setting).browser(), path, body).status()).as(what + " by a stranger")
                    .isEqualTo(404);
            assertThat(call(other, path, body).status()).as(what + " from another organization").isEqualTo(404);
            Response forgedAnswer = body == null ? approver.get(path, forged) : approver.postJson(path, body, forged);
            assertThat(forgedAnswer.status()).as(what + " with forged headers").isEqualTo(200);
            assertThat(call(platform, path, body).status()).as(what + " on the platform host").isEqualTo(404);
            assertThat(call(anonymous, path, body).status()).as(what + " unsigned").isEqualTo(401);
            String elsewhere = path.replace("application=" + CORE, "application=no-such-application");
            assertThat(call(approver, elsewhere, body).status()).as(what + " for an unknown application")
                    .isEqualTo(404);
        }
        assertThat(approver.get(definition(UUID.randomUUID().toString())).status()).isEqualTo(404);
        assertThat(approver.get(DEFINITIONS + "?application=" + CORE + "&templateId=" + UUID.randomUUID())
                .status()).isEqualTo(404);
        assertThat(sharer.browser().postJsonWithoutCsrfHeader(definitionsOf(template),
                request("X", "PERSONAL", choices("AVERAGE", null, null), null)).status())
                .as("a post without the forgery token").isEqualTo(403);
        // The writes: a stranger and another organization find no template; the platform host finds nothing.
        String choices = choices("AVERAGE", null, null);
        for (TestBrowser stranger : List.of(outsider(setting).browser(), other, platform)) {
            assertThat(stranger.postJson(definitionsOf(template), request("Y", "PERSONAL", choices, null)).status())
                    .isEqualTo(404);
        }
        assertThat(anonymous.postJson(definitionsOf(template), request("Y", "PERSONAL", choices, null)).status())
                .isEqualTo(401);
        long version = versionOf(sharer.browser(), id);
        assertThat(other.request("PUT", definition(id), request("Shared", "SHARED", choices, version)).status())
                .isEqualTo(404);
        assertThat(other.request("DELETE", definition(id) + "&version=" + version, null).status()).isEqualTo(404);
    }

    private static Response call(TestBrowser browser, String path, String body) {
        return body == null ? browser.get(path) : browser.postJson(path, body);
    }
}
