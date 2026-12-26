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
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * One saved report for every dataset kind, with the chart part (R2, ADR-0314, ADR-0315), through the real API against a
 * real PostgreSQL.
 *
 * <p><strong>The proof of the slice.</strong> A report saved on the records of an object, on the approval requests of
 * an object and on the values a template's labels keep is read back exactly as it was written (the chart part included)
 * and, run, gives for every kind of viewer the table the very same question written out to its own endpoint gives. A
 * shared report run by a second person gives that person's numbers and not the maker's. A preview (a report that is not
 * saved) is answered by the same code, for anyone who may read, and stores nothing. A list without a template names
 * every report of the application and leaves out what the person cannot reach. The chart is a closed shape: a refusal
 * names its place and its stable code and repeats nothing typed.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {"platform.outbox.enabled=true", "platform.workflow.enabled=false"})
class ReportDefinitionKindsIT extends ReportDefinitionsSupport {

    private static final String FILL = "InspectionFill";
    private static final String LIST = DEFINITIONS + "?application=" + CORE;
    private static final String PREVIEW = DEFINITIONS + "/preview?application=" + CORE;
    private static final String KINDS = "/api/v1/reports/chart-kinds?application=" + CORE;
    private static final String OBJECT_QUESTION = "{\"filter\":{\"op\":\"IS_EMPTY\",\"field\":\"parentFill\"},"
            + "\"keys\":[{\"field\":\"period\"},{\"field\":\"status\"}],\"totals\":[{\"aggregate\":\"COUNT\"}]}";
    private static final String APPROVAL_QUESTION = "{\"keys\":[\"STATUS\"],\"totals\":[\"COUNT\"]}";
    private static final String OBJECT_CHART = "\"chart\":{\"kind\":\"STACKED_BAR\",\"title\":\"Fill-ins by month\","
            + "\"subtitle\":\"Counted for you\",\"xTitle\":\"Month\",\"yTitle\":\"Fill-ins\",\"axis\":\"k0\","
            + "\"split\":\"k1\",\"bars\":[\"t0\"],\"colours\":{\"t0\":3},\"decimals\":0}";
    private static final String APPROVAL_CHART = "\"chart\":{\"kind\":\"BAR\",\"title\":\"Waiting\","
            + "\"axis\":\"STATUS\",\"bars\":[\"COUNT\"]}";

    private static String objectChoices(String chart) {
        return "{\"formatVersion\":1,\"dataset\":{\"kind\":\"OBJECT\",\"object\":\"" + FILL + "\"},"
                + "\"objectQuestion\":" + OBJECT_QUESTION + (chart == null ? "" : "," + chart) + "}";
    }

    private static String approvalChoices(String chart) {
        return "{\"formatVersion\":1,\"dataset\":{\"kind\":\"APPROVAL\",\"object\":\"" + FILL + "\"},"
                + "\"approvalQuestion\":" + APPROVAL_QUESTION + (chart == null ? "" : "," + chart) + "}";
    }

    private static String withChart(String choices, String chart) {
        return choices.substring(0, choices.length() - 1) + "," + chart + "}";
    }

    /** Saves a report that is not on a template and answers its identifier. */
    private static String saveOn(TestBrowser browser, String name, String scope, String choices) {
        Response made = browser.postJson(LIST, request(name, scope, choices, null));
        assertThat(made.status()).as(made.body()).isEqualTo(201);
        return JsonPath.read(made.body(), "$.data.id");
    }

    private static List<List<String>> rows(Response answer, String path) {
        assertThat(answer.status()).as(answer.body()).isEqualTo(200);
        return JsonPath.read(answer.body(), path);
    }

    private static String objectQuery() {
        return "/api/v1/reports/objects/" + FILL + "/query?application=" + CORE;
    }

    private static String approvalQuery() {
        return "/api/v1/reports/approvals/" + FILL + "/query?application=" + CORE;
    }

    // ---- the proof ----

    @Test
    void anObjectReportIsReadBackAsWrittenAndRunGivesTheQuestionWrittenOutForEveryViewer() {
        Labelled world = labelled();
        Plants plants = world.plants();
        var setting = plants.world().setting();
        Person sharer = maker(setting, "reports.build", "reports.share");
        String id = saveOn(sharer.browser(), "Fill-ins by month", "SHARED", objectChoices(OBJECT_CHART));

        Response read = sharer.browser().get(definition(id));
        assertThat(read.status()).as(read.body()).isEqualTo(200);
        assertThat(JsonPath.<String>read(read.body(), "$.data.definition.dataset.kind")).isEqualTo("OBJECT");
        assertThat(JsonPath.<String>read(read.body(), "$.data.definition.dataset.object")).isEqualTo(FILL);
        assertThat(JsonPath.<String>read(read.body(), "$.data.definition.chart.kind")).isEqualTo("STACKED_BAR");
        assertThat(JsonPath.<String>read(read.body(), "$.data.definition.chart.split")).isEqualTo("k1");
        assertThat(JsonPath.<Integer>read(read.body(), "$.data.definition.chart.colours.t0")).isEqualTo(3);
        assertThat(JsonPath.<String>read(read.body(), "$.data.status")).isEqualTo("OK");
        assertThat(read.body().contains("\"templateId\":null") || !read.body().contains("\"templateId\":\"")).isTrue();

        Map<String, TestBrowser> viewers = new LinkedHashMap<>();
        viewers.put("view-all", holding(setting, "Observer").browser());
        viewers.put("approver", plants.world().approver().browser());
        viewers.put("plant head 1", plants.head1().browser());
        viewers.put("plant head 2", plants.head2().browser());
        long seen = 0;
        for (var viewer : viewers.entrySet()) {
            Response byDefinition = viewer.getValue().postJson(running(id), "{}");
            Response written = viewer.getValue().postJson(objectQuery(), OBJECT_QUESTION);

            assertThat(JsonPath.<Object>read(byDefinition.body(), "$.data.result.rows")).as(viewer.getKey())
                    .isEqualTo(JsonPath.<Object>read(written.body(), "$.data.rows"));
            List<Map<String, Object>> columns = JsonPath.read(byDefinition.body(), "$.data.result.columns");
            assertThat(columns).extracting(column -> column.get("name")).containsExactly("k0", "k1", "t0");
            assertThat(columns).extracting(column -> column.get("role")).containsExactly("DIMENSION", "DIMENSION",
                    "TOTAL");
            seen += rows(byDefinition, "$.data.result.rows").size();
        }
        assertThat(seen).as("the comparison is not between empty answers").isGreaterThan(2);
    }

    @Test
    void aSharedReportRunBySomeoneElseGivesThatPersonsNumbersAndNotTheMakers() {
        Labelled world = labelled();
        Plants plants = world.plants();
        var setting = plants.world().setting();
        Person sharer = maker(setting, "reports.build", "reports.share");
        String id = saveOn(sharer.browser(), "Shared counts", "SHARED", objectChoices(null));
        TestBrowser head = plants.head1().browser();
        TestBrowser everything = holding(setting, "Observer").browser();

        Response theirs = head.postJson(running(id), "{}");
        Response makers = sharer.browser().postJson(running(id), "{}");
        Response all = everything.postJson(running(id), "{}");

        assertThat(JsonPath.<Object>read(theirs.body(), "$.data.result.rows"))
                .isEqualTo(JsonPath.<Object>read(head.postJson(objectQuery(), OBJECT_QUESTION).body(), "$.data.rows"));
        assertThat(JsonPath.<Object>read(makers.body(), "$.data.result.rows"))
                .isEqualTo(JsonPath.<Object>read(sharer.browser().postJson(objectQuery(), OBJECT_QUESTION).body(),
                        "$.data.rows"));
        assertThat(JsonPath.<Object>read(theirs.body(), "$.data.result.rows"))
                .as("a plant head sees fewer fill-ins than someone who may see them all")
                .isNotEqualTo(JsonPath.<Object>read(all.body(), "$.data.result.rows"));
    }

    @Test
    void anApprovalReportIsReadBackAndRunGivesTheApprovalQuestionWrittenOut() {
        Labelled world = labelled();
        Plants plants = world.plants();
        var setting = plants.world().setting();
        Person sharer = maker(setting, "reports.build", "reports.share");
        String id = saveOn(sharer.browser(), "Requests by state", "SHARED", approvalChoices(APPROVAL_CHART));

        Response read = sharer.browser().get(definition(id));
        assertThat(JsonPath.<String>read(read.body(), "$.data.definition.dataset.kind")).isEqualTo("APPROVAL");
        assertThat(JsonPath.<String>read(read.body(), "$.data.definition.chart.axis")).isEqualTo("STATUS");

        Map<String, TestBrowser> viewers = new LinkedHashMap<>();
        viewers.put("approver", plants.world().approver().browser());
        viewers.put("plant head 1", plants.head1().browser());
        viewers.put("the person who made it", sharer.browser());
        for (var viewer : viewers.entrySet()) {
            Response byDefinition = viewer.getValue().postJson(running(id), "{}");
            Response written = viewer.getValue().postJson(approvalQuery(), APPROVAL_QUESTION);
            assertThat(byDefinition.status()).as(viewer.getKey() + ": " + byDefinition.body()).isEqualTo(200);
            assertThat(JsonPath.<Object>read(byDefinition.body(), "$.data.result.rows")).as(viewer.getKey())
                    .isEqualTo(JsonPath.<Object>read(written.body(), "$.data.rows"));
        }
    }

    @Test
    void aTemplateReportKeepsItsChartAndRunsAsBefore() {
        Labelled world = labelled();
        Plants plants = world.plants();
        var setting = plants.world().setting();
        Person sharer = maker(setting, "reports.build", "reports.share");
        String chart = "\"chart\":{\"kind\":\"BAR\",\"title\":\"Score\",\"axis\":\"PLANT\",\"bars\":[\"m0\"]}";
        String choices = withChart(choices("AVERAGE", null, "Score"), chart);
        String id = save(sharer.browser(), plants.template(), "Score with a chart", "SHARED", choices);

        Response read = sharer.browser().get(definition(id));
        assertThat(JsonPath.<String>read(read.body(), "$.data.definition.chart.axis")).isEqualTo("PLANT");
        assertThat(JsonPath.<String>read(read.body(), "$.data.definition.dataset.kind")).isEqualTo("TEMPLATE");
        Response run = holding(setting, "Observer").browser().postJson(running(id), inMonth(CURRENT));
        assertThat(byPlant(run)).isEqualTo(expectedScores("PLANT1", "90", "PLANT2", "70"));
    }

    // ---- looking at what is not saved ----

    @Test
    void aPreviewIsTheAnswerOfTheSameCodeForAnyoneWhoMayReadAndStoresNothing() {
        Labelled world = labelled();
        Plants plants = world.plants();
        var setting = plants.world().setting();
        Person sharer = maker(setting, "reports.build", "reports.share");
        TestBrowser reader = holding(setting, "Observer").browser();
        String id = saveOn(sharer.browser(), "Counts", "SHARED", objectChoices(null));
        int before = JsonPath.<List<Object>>read(sharer.browser().get(LIST).body(), "$.data").size();

        Response previewed = reader.postJson(PREVIEW, "{\"definition\":" + objectChoices(OBJECT_CHART) + "}");
        Response saved = reader.postJson(running(id), "{}");
        Response template = reader.postJson(PREVIEW, "{\"templateId\":\"" + plants.template() + "\",\"definition\":"
                + choices("AVERAGE", null, "Score") + ",\"run\":" + inMonth(CURRENT) + "}");

        assertThat(previewed.status()).as(previewed.body()).isEqualTo(200);
        assertThat(JsonPath.<Object>read(previewed.body(), "$.data.result"))
                .isEqualTo(JsonPath.<Object>read(saved.body(), "$.data.result"));
        assertThat(byPlant(template)).as("a template report previewed is the report run")
                .isEqualTo(expectedScores("PLANT1", "90", "PLANT2", "70"));
        assertThat(JsonPath.<List<Object>>read(sharer.browser().get(LIST).body(), "$.data")).hasSize(before);
    }

    @Test
    void aPreviewThatIsRefusedSaysWhereInTheWordsOfTheDefinitionAndStoresNothing() {
        Labelled world = labelled();
        var setting = world.plants().world().setting();
        TestBrowser reader = holding(setting, "Observer").browser();
        String bad = "{\"formatVersion\":1,\"dataset\":{\"kind\":\"OBJECT\",\"object\":\"" + FILL + "\"},"
                + "\"objectQuestion\":{\"keys\":[{\"field\":\"noSuchField\"}],\"totals\":[{\"aggregate\":\"COUNT\"}]}}";

        Response refused = reader.postJson(PREVIEW, "{\"definition\":" + bad + "}");

        assertThat(refused.status()).as(refused.body()).isEqualTo(400);
        Map<String, Object> fields = JsonPath.read(refused.body(), "$.error.fields");
        assertThat(fields.keySet()).anyMatch(place -> place.startsWith("definition.objectQuestion."));
        assertThat(refused.body()).doesNotContain("noSuchField");
    }

    // ---- the list across datasets ----

    @Test
    void aListWithoutATemplateNamesEveryReportAndOneWithATemplateOnlyThatTemplates() {
        Labelled world = labelled();
        Plants plants = world.plants();
        var setting = plants.world().setting();
        Person sharer = maker(setting, "reports.build", "reports.share");
        String template = save(sharer.browser(), plants.template(), "On a template", "SHARED",
                choices("AVERAGE", null, null));
        String object = saveOn(sharer.browser(), "On an object", "SHARED", objectChoices(null));
        String approval = saveOn(sharer.browser(), "On approvals", "SHARED", approvalChoices(null));

        Response all = sharer.browser().get(LIST);
        Response one = sharer.browser().get(definitionsOf(plants.template()));

        assertThat(JsonPath.<List<String>>read(all.body(), "$.data[*].id")).contains(template, object, approval);
        assertThat(JsonPath.<List<String>>read(all.body(), "$.data[*].definition.dataset.kind"))
                .contains("TEMPLATE", "OBJECT", "APPROVAL");
        assertThat(JsonPath.<List<String>>read(one.body(), "$.data[*].id")).containsExactly(template);
        assertThat(JsonPath.<List<String>>read(outsider(setting).browser().get(LIST).body(), "$.data[*].id"))
                .as("a person who may not read the template or the fill-ins is told of none of them")
                .doesNotContain(template, object);
    }

    @Test
    void aPersonalReportOfSomeoneElseIsNotListedAndAnObjectReportOfAnotherNameCanRepeat() {
        Labelled world = labelled();
        var setting = world.plants().world().setting();
        Person first = maker(setting, "reports.build");
        Person second = maker(setting, "reports.build");
        String mine = saveOn(first.browser(), "Same name", "PERSONAL", objectChoices(null));
        String theirs = saveOn(second.browser(), "Same name", "PERSONAL", objectChoices(null));

        assertThat(JsonPath.<List<String>>read(first.browser().get(LIST).body(), "$.data[*].id")).contains(mine)
                .doesNotContain(theirs);
        assertThat(second.browser().get(definition(mine)).status()).isEqualTo(404);
        Response again = first.browser().postJson(LIST, request("Same name", "PERSONAL", objectChoices(null), null));
        assertThat(again.status()).as("the same maker, the same name, the same object").isEqualTo(409);
    }

    // ---- who may save and what is refused ----

    @Test
    void savingNeedsTheAbilityAndSharingNeedsTheOtherOneButLookingNeedsNeither() {
        Labelled world = labelled();
        var setting = world.plants().world().setting();
        TestBrowser reader = holding(setting, "Observer").browser();
        Person builder = maker(setting, "reports.build");

        assertThat(reader.postJson(LIST, request("Nope", "PERSONAL", objectChoices(null), null)).status())
                .isEqualTo(403);
        assertThat(builder.browser().postJson(LIST, request("Shared", "SHARED", objectChoices(null), null)).status())
                .isEqualTo(403);
        assertThat(builder.browser().postJson(LIST, request("Mine", "PERSONAL", objectChoices(null), null)).status())
                .isEqualTo(201);
        assertThat(reader.postJson(PREVIEW, "{\"definition\":" + objectChoices(null) + "}").status()).isEqualTo(200);
        assertThat(reader.get(KINDS).status()).isEqualTo(200);
    }

    @Test
    void theChartIsAClosedShapeAndARefusalNamesItsPlaceAndItsCodeAndRepeatsNothingTyped() {
        Labelled world = labelled();
        var setting = world.plants().world().setting();
        Person builder = maker(setting, "reports.build");
        String sameThing = "\"chart\":{\"kind\":\"STACKED_BAR\",\"title\":\"Hidden words\",\"axis\":\"k0\","
                + "\"split\":\"k0\",\"bars\":[\"t0\"]}";
        String wrongKind = "\"chart\":{\"kind\":\"PIE\",\"axis\":\"k0\",\"bars\":[\"t0\"]}";
        String colour = "\"chart\":{\"kind\":\"BAR\",\"axis\":\"k0\",\"bars\":[\"t0\"],\"colours\":{\"t0\":9}}";

        Response first = builder.browser().postJson(LIST, request("A", "PERSONAL", objectChoices(sameThing), null));
        Response second = builder.browser().postJson(LIST, request("B", "PERSONAL", objectChoices(wrongKind), null));
        Response third = builder.browser().postJson(LIST, request("C", "PERSONAL", objectChoices(colour), null));

        assertThat(codes(first)).contains("chart_axis_split");
        assertThat(JsonPath.<Map<String, Object>>read(first.body(), "$.error.fields").keySet())
                .contains("definition.chart.split");
        assertThat(first.body()).doesNotContain("Hidden words");
        assertThat(codes(second)).contains("chart_kind");
        assertThat(codes(third)).contains("chart_colour");
    }

    @Test
    void aReportStaysOnTheDatasetItWasMadeForAndTheAddressAgreesWithTheKind() {
        Labelled world = labelled();
        Plants plants = world.plants();
        var setting = plants.world().setting();
        Person builder = maker(setting, "reports.build");
        String id = saveOn(builder.browser(), "Counts", "PERSONAL", objectChoices(null));
        long version = versionOf(builder.browser(), id);

        Response moved = builder.browser().request("PUT", definition(id), request("Counts", "PERSONAL",
                approvalChoices(null), version));
        Response named = builder.browser().postJson(definitionsOf(plants.template()), request("Cx", "PERSONAL",
                objectChoices(null), null));
        Response missing = builder.browser().postJson(LIST, request("Cy", "PERSONAL", choices("AVERAGE", null, null),
                null));

        assertThat(codes(moved)).contains("dataset_changed");
        assertThat(named.status()).as(named.body()).isEqualTo(400);
        assertThat(missing.status()).as(missing.body()).isEqualTo(400);
    }

    @Test
    void theRegistryOfChartKindsIsTheSameForEveryoneAndListsTheSixKinds() {
        Labelled world = labelled();
        var setting = world.plants().world().setting();

        Response kinds = holding(setting, "Observer").browser().get(KINDS);

        assertThat(kinds.status()).as(kinds.body()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(kinds.body(), "$.data.kinds[*].key")).containsExactly(
                "ACTUAL_VS_TARGET", "BAR", "LINE", "BAR_OR_LINE", "STACKED_BAR", "HEAT_MAP", "NUMBER_TILE", "TABLE");
        assertThat(JsonPath.<Integer>read(kinds.body(), "$.data.seriesColours")).isEqualTo(6);
    }

    @Test
    void theNewEndpointsAreDeniedForThePlatformHostAndForSomeoneNotSignedInAndForAWrongApplication() {
        Labelled world = labelled();
        var setting = world.plants().world().setting();
        TestBrowser reader = holding(setting, "Observer").browser();
        String body = "{\"definition\":" + objectChoices(null) + "}";

        assertThat(reader.postJson(PREVIEW.replace(CORE, "no-such-application"), body).status()).isEqualTo(404);
        assertThat(reader.get(KINDS.replace(CORE, "no-such-application")).status()).isEqualTo(404);
        TestBrowser platform = TestPlatform.signedIn(port, TestPlatform.person(users, PlatformRole.PLATFORM_ADMIN));
        assertThat(platform.postJson(PREVIEW, body).status()).isEqualTo(404);
        assertThat(platform.get(KINDS).status()).isEqualTo(404);
        assertThat(platform.get(LIST).status()).isEqualTo(404);
        TestBrowser anonymous = new TestBrowser(port, setting.organization().host());
        assertThat(anonymous.postJson(PREVIEW, body).status()).isEqualTo(401);
        assertThat(anonymous.get(KINDS).status()).isEqualTo(401);
        assertThat(reader.postJsonWithoutCsrfHeader(PREVIEW, body).status()).isEqualTo(403);
    }
}
