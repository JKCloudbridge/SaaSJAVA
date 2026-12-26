package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.json.JsonMapper;

/**
 * The saved dashboards of the report engine (R3, ADR-0316), through the real API against a real PostgreSQL.
 *
 * <p><strong>The proof of the slice.</strong> A dashboard of the three proof reports (the average score by plant on a
 * template, the fill-ins by month and status, the approval requests by state) is saved and read back as written.
 * Each of its report tiles, run, gives for every kind of viewer exactly what that report gives on its own, which is
 * what the very same question written out gives. The filters of the dashboard (plant and month) <em>add</em> to what
 * a report counts and change exactly the tiles whose dataset has the dimension: the answer is the question written
 * out with the condition in it, a tile that cannot be narrowed says so and is not changed, and "nothing in common" is
 * no data and never every plant. A shared dashboard opened by a second person leaves out the tiles whose report they
 * cannot open and their numbers are theirs; a removed report and one that cannot be opened are told apart by nobody.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {"platform.outbox.enabled=true", "platform.workflow.enabled=false"})
class ReportDashboardsIT extends ReportDashboardsSupport {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String OWN_SCORE = "{\"dimensions\":[\"PLANT\"],\"measures\":[{\"label\":\"" + SCORE_LABEL
            + "\",\"aggregate\":\"AVERAGE\"}],\"filters\":{\"valueFrom\":\"0\",\"valueTo\":\"100\"}}";

    private static String objectQuery() {
        return "/api/v1/reports/objects/" + FILL + "/query?application=" + CORE;
    }

    private static String approvalQuery() {
        return "/api/v1/reports/approvals/" + FILL + "/query?application=" + CORE;
    }

    private static Object resultRows(Response answer) {
        assertThat(answer.status()).as(answer.body()).isEqualTo(200);
        return JsonPath.<Object>read(answer.body(), "$.data.result.rows");
    }

    private static Object writtenRows(Response answer) {
        assertThat(answer.status()).as(answer.body()).isEqualTo(200);
        return JsonPath.<Object>read(answer.body(), "$.data.rows");
    }

    private record Proof(Plants plants, Person maker, String score, String fills, String waiting, String dashboard) {
    }

    /** The dashboard of the three proof reports, made shared by someone who may build and share. */
    private Proof proof() {
        Labelled world = labelled();
        Plants plants = world.plants();
        var setting = plants.world().setting();
        Person maker = maker(setting, "reports.build", "reports.share", "dashboards.build", "dashboards.share");
        TestBrowser browser = maker.browser();
        String score = save(browser, plants.template(), "Score by plant", "SHARED", choices("AVERAGE", null, null));
        String fills = saveObjectReport(browser, "Fill-ins by month", "SHARED", "OBJECT");
        String waiting = saveObjectReport(browser, "Requests by state", "SHARED", "APPROVAL");
        String id = saveDashboard(browser, "Management", "SHARED", body(List.of(
                textTile("t1", 0, 0, 12, 1, "Plants this month", "HEADING"),
                reportTile("t2", score, 0, 1, 6, 4, "Score"),
                reportTile("t3", fills, 6, 1, 6, 4, null),
                reportTile("t4", waiting, 0, 5, 12, 3, "Waiting"),
                textTile("t5", 0, 8, 12, 1, "Counted for you.", "NOTE")),
                plantFilter(), periodFilter(PREVIOUS, CURRENT)));
        return new Proof(plants, maker, score, fills, waiting, id);
    }

    // ---- the proof ----

    @Test
    void aDashboardIsReadBackAsWrittenAndEveryReportTileGivesForEveryViewerWhatItsReportGives() {
        Proof proof = proof();
        var setting = proof.plants().world().setting();
        Response read = proof.maker().browser().get(dashboard(proof.dashboard()));

        assertThat(tileKeys(read)).containsExactly("t1", "t2", "t3", "t4", "t5");
        assertThat(tileStates(read)).containsOnly("READY");
        assertThat(JsonPath.<String>read(read.body(), "$.data.name")).isEqualTo("Management");
        assertThat(JsonPath.<String>read(read.body(), "$.data.scope")).isEqualTo("SHARED");
        assertThat(JsonPath.<Boolean>read(read.body(), "$.data.editable")).isTrue();
        assertThat(JsonPath.<String>read(read.body(), "$.data.tiles[1].report.name")).isEqualTo("Score by plant");
        assertThat(JsonPath.<String>read(read.body(), "$.data.tiles[1].tile.title")).isEqualTo("Score");
        assertThat(JsonPath.<List<String>>read(read.body(), "$.data.filters[*].dimension"))
                .containsExactly("PLANT", "PERIOD");
        assertThat(JsonPath.<String>read(read.body(), "$.data.filters[1].fromMonth")).isEqualTo(PREVIOUS);

        Map<String, TestBrowser> viewers = new LinkedHashMap<>();
        viewers.put("view-all", holding(setting, "Observer").browser());
        viewers.put("approver", proof.plants().world().approver().browser());
        viewers.put("plant head 1", proof.plants().head1().browser());
        viewers.put("plant head 2", proof.plants().head2().browser());
        long seen = 0;
        for (var viewer : viewers.entrySet()) {
            TestBrowser who = viewer.getValue();
            Object score = resultRows(who.postJson(running(proof.score()), "{}"));
            Object fills = resultRows(who.postJson(running(proof.fills()), "{}"));
            Object waiting = resultRows(who.postJson(running(proof.waiting()), "{}"));

            assertThat(score).as(viewer.getKey() + ": score").isEqualTo(
                    writtenRows(who.postJson(reportPath(proof.plants().template(), "query"), OWN_SCORE)));
            assertThat(fills).as(viewer.getKey() + ": fills").isEqualTo(
                    writtenRows(who.postJson(objectQuery(), OBJECT_QUESTION)));
            assertThat(waiting).as(viewer.getKey() + ": waiting").isEqualTo(
                    writtenRows(who.postJson(approvalQuery(), APPROVAL_QUESTION)));
            seen += ((List<?>) score).size() + ((List<?>) fills).size();
        }
        assertThat(seen).as("the comparison is not between empty answers").isGreaterThan(4);
    }

    @Test
    void aFilterAddsAConditionAndChangesExactlyTheTilesWhoseDatasetHasTheDimension() {
        Proof proof = proof();
        var setting = proof.plants().world().setting();
        TestBrowser who = holding(setting, "Observer").browser();
        String template = proof.plants().template();

        Response score = who.postJson(running(proof.score()), narrowedRun(List.of("PLANT1"), CURRENT, CURRENT));
        Response fills = who.postJson(running(proof.fills()), narrowedRun(List.of("PLANT1"), CURRENT, CURRENT));
        Response waiting = who.postJson(running(proof.waiting()), narrowedRun(List.of("PLANT1"), CURRENT, CURRENT));

        assertThat(resultRows(score)).as("the template tile is the question written out with the condition in it")
                .isEqualTo(writtenRows(who.postJson(reportPath(template, "query"),
                        scoreQuestionWith("PLANT1", CURRENT))));
        assertThat(resultRows(fills)).as("the object tile is the question written out with the condition in it")
                .isEqualTo(writtenRows(who.postJson(objectQuery(), objectQuestionWith("PLANT1", CURRENT))));
        assertThat(JsonPath.<List<String>>read(score.body(), "$.data.narrowed.applied"))
                .containsExactly("PLANT", "PERIOD");
        assertThat(JsonPath.<List<String>>read(fills.body(), "$.data.narrowed.applied"))
                .containsExactly("PLANT", "PERIOD");
        assertThat(JsonPath.<Boolean>read(score.body(), "$.data.narrowed.noData")).isFalse();

        Object plainScore = resultRows(who.postJson(running(proof.score()), "{}"));
        Object plainFills = resultRows(who.postJson(running(proof.fills()), "{}"));
        assertThat(resultRows(score)).as("the filter changed the template tile").isNotEqualTo(plainScore);
        assertThat(resultRows(fills)).as("the filter changed the object tile").isNotEqualTo(plainFills);

        assertThat(resultRows(waiting)).as("the approval tile has no plant or month and is not changed")
                .isEqualTo(resultRows(who.postJson(running(proof.waiting()), "{}")));
        assertThat(JsonPath.<List<String>>read(waiting.body(), "$.data.narrowed.applied")).isEmpty();
        assertThat(JsonPath.<List<String>>read(waiting.body(), "$.data.narrowed.notApplied"))
                .containsExactly("PLANT", "PERIOD");
    }

    @Test
    void aTileRunWithNoFilterAsksNothingAndSaysNothingWasNarrowed() {
        Proof proof = proof();
        TestBrowser who = proof.maker().browser();

        Response run = who.postJson(running(proof.score()), "{}");

        assertThat(run.status()).as(run.body()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(run.body(), "$.data.narrowed.applied")).isEmpty();
        assertThat(JsonPath.<List<String>>read(run.body(), "$.data.narrowed.notApplied")).isEmpty();
        assertThat(JsonPath.<Boolean>read(run.body(), "$.data.narrowed.noData")).isFalse();
    }

    @Test
    void aFilterNeverReplacesWhatTheReportCountsAndNothingInCommonIsNoDataAndNotEveryPlant() {
        Labelled world = labelled();
        Plants plants = world.plants();
        var setting = plants.world().setting();
        Person maker = maker(setting, "reports.build");
        TestBrowser who = maker.browser();
        String own = "{\"formatVersion\":1,\"dimensions\":[\"PLANT\"],\"measures\":[{\"label\":\"" + SCORE_LABEL
                + "\",\"aggregate\":\"AVERAGE\"}],\"conditions\":{\"plants\":[\"PLANT1\"],\"fromMonth\":\""
                + CURRENT + "\",\"toMonth\":\"" + CURRENT + "\",\"valueFrom\":\"0\",\"valueTo\":\"100\"}}";
        String report = save(who, plants.template(), "Plant one this month", "PERSONAL", own);

        Response same = who.postJson(running(report), narrowedRun(List.of("PLANT1", "PLANT2"), CURRENT, CURRENT));
        Response otherPlant = who.postJson(running(report), narrowedRun(List.of("PLANT2"), null, null));
        Response otherMonth = who.postJson(running(report), narrowedRun(List.of(), PREVIOUS, PREVIOUS));
        Response wider = who.postJson(running(report), narrowedRun(List.of(), PREVIOUS, CURRENT));

        assertThat(byPlant(same)).as("the report's own plant stays, the filter's other plant adds nothing")
                .isEqualTo(expectedScores("PLANT1", "90"));
        assertThat(byPlant(wider)).as("a wider period cannot widen the report's month")
                .isEqualTo(expectedScores("PLANT1", "90"));
        for (Response none : List.of(otherPlant, otherMonth)) {
            assertThat(none.status()).as(none.body()).isEqualTo(200);
            assertThat(JsonPath.<Boolean>read(none.body(), "$.data.narrowed.noData")).isTrue();
            assertThat(JsonPath.<List<Object>>read(none.body(), "$.data.result.rows")).as("no data, not every plant")
                    .isEmpty();
            assertThat(JsonPath.<List<String>>read(none.body(), "$.data.result.columns[*].name"))
                    .as("the table still has its columns").containsExactly("PLANT", "m0");
        }
    }

    @Test
    void aFilterThatIsNotInTheShapeTheServerAcceptsIsRefusedInFixedWordsForEveryKindOfReport() {
        Proof proof = proof();
        TestBrowser who = proof.maker().browser();
        List<String> reports = List.of(proof.score(), proof.fills(), proof.waiting());

        for (String report : reports) {
            Response badPlant = who.postJson(running(report), narrowedRun(List.of("a b"), null, null));
            Response backwards = who.postJson(running(report), narrowedRun(List.of(), CURRENT, PREVIOUS));
            Response half = who.postJson(running(report), "{\"narrowing\":{\"fromMonth\":\"" + CURRENT + "\"}}");
            Response notAMonth = who.postJson(running(report), narrowedRun(List.of(), "2026-13", "2026-14"));

            assertThat(codes(badPlant)).contains("narrow_plant");
            assertThat(codes(backwards)).contains("narrow_range");
            assertThat(codes(half)).contains("narrow_period_both");
            assertThat(codes(notAMonth)).contains("narrow_month");
            assertThat(badPlant.body()).doesNotContain("a b");
        }
    }

    // ---- sharing ----

    @Test
    void aSharedDashboardOpenedBySomeoneElseLeavesOutTheTilesTheyCannotOpenAndGivesThemTheirOwnNumbers() {
        Proof proof = proof();
        var setting = proof.plants().world().setting();
        TestBrowser head = proof.plants().head1().browser();
        TestBrowser everything = holding(setting, "Observer").browser();
        TestBrowser stranger = outsider(setting).browser();

        Response seenByHead = head.get(dashboard(proof.dashboard()));
        Response seenByStranger = stranger.get(dashboard(proof.dashboard()));

        assertThat(tileKeys(seenByHead)).as("a plant head may open all three reports")
                .containsExactly("t1", "t2", "t3", "t4", "t5");
        assertThat(JsonPath.<Boolean>read(seenByHead.body(), "$.data.editable")).isFalse();
        assertThat(tileKeys(seenByStranger)).as("a person who may read neither the template nor the fill-ins "
                + "sees the texts and the request counts, and not the two reports they cannot open")
                .containsExactly("t1", "t4", "t5");
        assertThat(seenByStranger.body()).doesNotContain("Score by plant").doesNotContain("Fill-ins by month");

        Object theirs = resultRows(head.postJson(running(proof.fills()), "{}"));
        Object all = resultRows(everything.postJson(running(proof.fills()), "{}"));
        assertThat(theirs).as("the plant head counts fewer fill-ins on the very same dashboard")
                .isNotEqualTo(all);
        assertThat(theirs).isEqualTo(writtenRows(head.postJson(objectQuery(), OBJECT_QUESTION)));
    }

    @Test
    void aRemovedReportAndOneThatCannotBeOpenedAreToldApartByNobody() {
        Proof proof = proof();
        var setting = proof.plants().world().setting();
        TestBrowser maker = proof.maker().browser();
        TestBrowser stranger = outsider(setting).browser();
        TestBrowser reader = holding(setting, "Observer").browser();
        String gone = save(maker, proof.plants().template(), "Soon gone", "SHARED", choices("AVERAGE", null, null));
        String withGone = saveDashboard(maker, "Has a removed report", "SHARED", body(List.of(
                textTile("t1", 0, 0, 6, 1, "Heading", "HEADING"),
                reportTile("t2", gone, 0, 1, 6, 3, null),
                reportTile("t3", proof.fills(), 6, 1, 6, 3, null))));
        String withClosed = saveDashboard(maker, "Has a closed report", "SHARED", body(List.of(
                textTile("t1", 0, 0, 6, 1, "Heading", "HEADING"),
                reportTile("t2", proof.score(), 0, 1, 6, 3, null))));
        long version = versionOf(maker, gone);
        assertThat(maker.request("DELETE", definition(gone) + "&version=" + version, null).status()).isEqualTo(204);

        Response forMaker = maker.get(dashboard(withGone));
        Response forReader = reader.get(dashboard(withGone));
        Response removedForStranger = stranger.get(dashboard(withGone));
        Response closedForStranger = stranger.get(dashboard(withClosed));

        assertThat(tileStates(forMaker)).as("whoever may change the dashboard is shown where the gap is")
                .containsExactly("READY", "UNAVAILABLE", "READY");
        assertThat(JsonPath.<Map<String, Object>>read(forMaker.body(), "$.data.tiles[1]")).doesNotContainKey("report");
        assertThat(forMaker.body()).doesNotContain("Soon gone");
        assertThat(tileKeys(forReader)).as("everyone else is shown nothing of it").containsExactly("t1", "t3");
        assertThat(tileKeys(removedForStranger)).containsExactly("t1");
        assertThat(tileKeys(closedForStranger)).as("a removed report and a closed one look alike")
                .containsExactly("t1");
        assertThat(removedForStranger.body()).doesNotContain("UNAVAILABLE");
        assertThat(closedForStranger.body()).doesNotContain("UNAVAILABLE");
    }

    @Test
    void savingTheOpenedViewKeepsAnUnavailableTileAndANewOneMustNameAReportThePersonCanOpen() throws Exception {
        Proof proof = proof();
        TestBrowser maker = proof.maker().browser();
        String gone = save(maker, proof.plants().template(), "Soon gone", "SHARED", choices("AVERAGE", null, null));
        String id = saveDashboard(maker, "Mend me", "SHARED", body(List.of(
                textTile("t1", 0, 0, 6, 1, "Heading", "HEADING"),
                reportTile("t2", gone, 0, 1, 6, 3, null))));
        assertThat(maker.request("DELETE", definition(gone) + "&version=" + versionOf(maker, gone), null).status())
                .isEqualTo(204);
        Response opened = maker.get(dashboard(id));
        List<Object> stored = JsonPath.read(opened.body(), "$.data.tiles[*].tile");
        long version = ((Number) JsonPath.read(opened.body(), "$.data.version")).longValue();
        String kept = "{\"formatVersion\":1,\"tiles\":" + JSON.writeValueAsString(stored) + ",\"filters\":[]}";

        Response saved = maker.request("PUT", dashboard(id), dashboardRequest("Mend me", "SHARED", kept, version));

        assertThat(saved.status()).as(saved.body()).isEqualTo(200);
        assertThat(tileStates(saved)).as("nothing was dropped").containsExactly("READY", "UNAVAILABLE");

        String another = "{\"formatVersion\":1,\"tiles\":" + JSON.writeValueAsString(stored).replaceAll(
                "\\]$", "") + "," + reportTile("t3", UUID.randomUUID().toString(), 6, 1, 6, 3, null)
                + "],\"filters\":[]}";
        long next = ((Number) JsonPath.read(saved.body(), "$.data.version")).longValue();
        Response refused = maker.request("PUT", dashboard(id), dashboardRequest("Mend me", "SHARED", another, next));

        assertThat(codes(refused)).containsExactly("dash_report_unreachable");
        assertThat(JsonPath.<Map<String, Object>>read(refused.body(), "$.error.fields").keySet())
                .contains("definition.tiles[2].reportId");
    }

    // ---- the filters a dashboard may offer ----

    @Test
    void theFiltersOfferThePlantsAPersonHasSomethingToLookAtAndTheBoundsOfADashboard() {
        Proof proof = proof();
        var setting = proof.plants().world().setting();

        Response everything = holding(setting, "Observer").browser().get(filtersPath());
        Response head = proof.plants().head1().browser().get(filtersPath());
        Response stranger = outsider(setting).browser().get(filtersPath());

        assertThat(JsonPath.<List<String>>read(everything.body(), "$.data.filters[*].key"))
                .containsExactly("PLANT", "PERIOD", "FORM", "WINDOW", "LOCATION", "DEPARTMENT");
        assertThat(JsonPath.<List<String>>read(everything.body(), "$.data.filters[0].options[*].code"))
                .containsExactlyInAnyOrder("PLANT1", "PLANT2");
        assertThat(JsonPath.<List<String>>read(everything.body(), "$.data.filters[0].options[*].label"))
                .allSatisfy(label -> assertThat(label).isNotBlank());
        assertThat(JsonPath.<String>read(everything.body(), "$.data.filters[1].kind")).isEqualTo("MONTH_RANGE");
        assertThat(JsonPath.<List<String>>read(head.body(), "$.data.filters[0].options[*].code"))
                .as("a plant head is offered their own plant only").containsExactly("PLANT1");
        assertThat(stranger.status()).as(stranger.body()).isEqualTo(200);
        assertThat(JsonPath.<List<Object>>read(stranger.body(), "$.data.filters[0].options")).isEmpty();
        assertThat(JsonPath.<Integer>read(everything.body(), "$.data.maxMonthSpan")).isEqualTo(36);
        assertThat(JsonPath.<Integer>read(everything.body(), "$.data.maxTiles")).isEqualTo(24);
        assertThat(JsonPath.<Integer>read(everything.body(), "$.data.columns")).isEqualTo(12);
        assertThat(JsonPath.<Integer>read(everything.body(), "$.data.maxTileRows")).isEqualTo(8);
    }
}
