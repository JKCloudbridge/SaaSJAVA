package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestHttp.Response;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * A fill-in of a template of several tabs, end to end (SH7, ADR-0264): one entry for each tab that takes a fill-in in
 * the order of the Revision it is pinned to, an information tab that has none, what the server says about each tab (how
 * many required values it lacks, whether the caller may type in it, and why not), a save of every tab in one document,
 * the places of a refusal that name their tab, the answers of one tab by its key, and the same "not found" for a person
 * who may not read the fill-in.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {"platform.outbox.enabled=true", "platform.workflow.enabled=false"})
class SeveralTabsFillInIT extends FillSupport {

    private static final String CHECKS = "{\"key\":\"main\",\"title\":\"Checks\",\"dimension\":2,"
            + "\"rowsMode\":\"FIXED\","
            + "\"columns\":[{\"id\":\"t\",\"label\":\"Finding\",\"type\":\"text\",\"required\":true}],"
            + "\"headerRows\":[{\"id\":\"h1\"}],\"rows\":[{\"id\":\"r1\"},{\"id\":\"r2\"}],"
            + "\"cells\":{},\"merges\":[]}";
    private static final String DATA = "{\"key\":\"t2\",\"title\":\"Data\",\"dimension\":2,"
            + "\"rowsMode\":\"FIXED\","
            + "\"columns\":[{\"id\":\"k\",\"label\":\"Quantity\",\"type\":\"number\",\"required\":true}],"
            + "\"headerRows\":[{\"id\":\"h1\"}],\"rows\":[{\"id\":\"q1\"}],\"cells\":{},\"merges\":[]}";
    private static final String NOTES = "{\"key\":\"t3\",\"title\":\"Notes\",\"fillable\":false,\"dimension\":2,"
            + "\"rowsMode\":\"FIXED\",\"columns\":[{\"id\":\"n\",\"label\":\"Note\",\"type\":\"text\"}],"
            + "\"headerRows\":[{\"id\":\"h1\"}],\"rows\":[{\"id\":\"z1\"}],"
            + "\"cells\":{\"z1:n\":{\"value\":\"Read me\"}},"
            + "\"merges\":[]}";
    private static final String THREE_TABS = "{\"formatVersion\":2,\"sheets\":[" + CHECKS + "," + DATA + "," + NOTES
            + "]}";

    private record Setup(Setting setting, Person approver, Person filler, Person outsider, String template) {
    }

    /** A published template of three tabs and the people around it. */
    private Setup setup() {
        Setting setting = setting();
        Person author = author(setting);
        Person approver = approver(setting);
        Person filler = holding(setting, "Filler");
        Person outsider = outsider(setting);
        String templateProcess = process(setting.admin(), "OneStep", step("Only", user(approver.userId())));
        department(setting.admin(), "PLANT1", "PRD", group(setting.admin(), "dept-" + System.nanoTime(), filler));
        beforeTheTemplate(setting);
        String template = template(author.browser(), "WI", "PRD");
        Response started = author.browser().postJson(versions(template), "{\"dimension\":2,\"rowsMode\":\"FIXED\"}");
        assertThat(started.status()).as(started.body()).isEqualTo(201);
        saveSheet(author.browser(), template, 1, THREE_TABS);
        assertThat(approve(approver.browser(), submitted(author.browser(), template, templateProcess)).status())
                .isEqualTo(200);
        assertThat(publish(approver.browser(), template, null, "PLANT1/PRD").status()).isEqualTo(200);
        return new Setup(setting, approver, filler, outsider, template);
    }

    private static Response tabs(app.platform.testsupport.TestBrowser browser, String fill) {
        return browser.get(FILLS + fill + "/tabs");
    }

    private static String both(String mainRows, String dataRows) {
        return "{\"formatVersion\":3,\"sheets\":[{\"key\":\"main\",\"rows\":[" + mainRows + "]},{\"key\":\"t2\","
                + "\"rows\":[" + dataRows + "]}]}";
    }

    @Test
    void aFillInHasOneEntryForEachTabThatTakesAFillInAndNoneForAnInformationTab() {
        Setup world = setup();

        String fill = started(world.filler().browser(), world.template());
        Response view = fillView(world.filler().browser(), fill);

        assertThat(view.status()).as(view.body()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(view.body(), "$.data.grid.sheets[*].key"))
                .containsExactly("main", "t2", "t3");
        assertThat(JsonPath.<List<String>>read(view.body(), "$.data.cells.sheets[*].key"))
                .as("the information tab has no entry").containsExactly("main", "t2");
    }

    @Test
    void theServerSaysWhatEachTabLacksAndWhetherTheCallerMayTypeInIt() {
        Setup world = setup();
        String fill = started(world.filler().browser(), world.template());

        Response answer = tabs(world.filler().browser(), fill);

        assertThat(answer.status()).as(answer.body()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(answer.body(), "$.data.tabs[*].key"))
                .containsExactly("main", "t2", "t3");
        assertThat(JsonPath.<List<String>>read(answer.body(), "$.data.tabs[*].title"))
                .containsExactly("Checks", "Data", "Notes");
        assertThat(JsonPath.<List<Integer>>read(answer.body(), "$.data.tabs[*].requiredEmpty"))
                .as("two rows lack a finding, one row lacks a quantity, information asks nothing")
                .containsExactly(2, 1, 0);
        assertThat(JsonPath.<List<Boolean>>read(answer.body(), "$.data.tabs[*].fillable"))
                .containsExactly(true, true, false);
        assertThat(JsonPath.<List<Boolean>>read(answer.body(), "$.data.tabs[*].editable"))
                .containsExactly(true, true, false);
        assertThat(JsonPath.<String>read(answer.body(), "$.data.tabs[2].note"))
                .isEqualTo("This sheet is for information. Nothing in it is filled in.");
    }

    @Test
    void theCountsFollowTheCellsThatAreStored() {
        Setup world = setup();
        String fill = started(world.filler().browser(), world.template());

        saved(world.filler().browser(), fill, both(row("r1", "\"t\":\"Door open\""), ""));
        Response some = tabs(world.filler().browser(), fill);
        saved(world.filler().browser(), fill, both(row("r1", "\"t\":\"Door open\"") + "," + row("r2",
                "\"t\":\"Bell works\""), row("q1", "\"k\":\"3\"")));
        Response all = tabs(world.filler().browser(), fill);

        assertThat(JsonPath.<List<Integer>>read(some.body(), "$.data.tabs[*].requiredEmpty"))
                .containsExactly(1, 1, 0);
        assertThat(JsonPath.<List<Integer>>read(all.body(), "$.data.tabs[*].requiredEmpty"))
                .containsExactly(0, 0, 0);
    }

    @Test
    void aSaveHoldsEveryTabThatTakesAFillInAndARefusalNamesItsTab() {
        Setup world = setup();
        String fill = started(world.filler().browser(), world.template());
        long now = saved(world.filler().browser(), fill, both(row("r1", "\"t\":\"Door open\""), ""));

        Response onlyOne = saveCells(world.filler().browser(), fill, now, cells(row("r1", "\"t\":\"x\"")));
        Response wrongValue = saveCells(world.filler().browser(), fill, now,
                both("", row("q1", "\"k\":\"zz-typed-value\"")));

        assertThat(onlyOne.status()).as("a tab is missing").isEqualTo(400);
        assertThat(wrongValue.status()).as(wrongValue.body()).isEqualTo(400);
        assertThat(wrongValue.body()).as("the place says which tab").contains("cells.sheets.t2.rows[0].cells.k");
        assertThat(wrongValue.body()).as("a refusal never repeats what was typed").doesNotContain("zz-typed-value");
        Response view = fillView(world.filler().browser(), fill);
        assertThat(JsonPath.<List<String>>read(view.body(), "$.data.cells.sheets[*].key"))
                .containsExactly("main", "t2");
    }

    @Test
    void theAnswersOfATabAreAskedForByItsKey() {
        Setup world = setup();
        String fill = started(world.filler().browser(), world.template());

        Response second = world.filler().browser().get(FILLS + fill + "/calculation?sheet=t2");
        Response unknown = world.filler().browser().get(FILLS + fill + "/calculation?sheet=nope");

        assertThat(second.status()).as(second.body()).isEqualTo(200);
        assertThat(unknown.status()).isEqualTo(404);
    }

    @Test
    void aPersonWhoMayOnlyReadSeesTheTabsAsReadOnlyAndAnOutsiderSeesNothing() {
        Setup world = setup();
        String fill = started(world.filler().browser(), world.template());

        Response reader = tabs(world.approver().browser(), fill);
        Response outsider = tabs(world.outsider().browser(), fill);

        assertThat(reader.status()).as(reader.body()).isEqualTo(200);
        assertThat(JsonPath.<List<Boolean>>read(reader.body(), "$.data.tabs[*].editable"))
                .containsExactly(false, false, false);
        assertThat(JsonPath.<List<Integer>>read(reader.body(), "$.data.tabs[*].requiredEmpty"))
                .containsExactly(2, 1, 0);
        assertThat(outsider.status()).isEqualTo(404);
        assertThat(fillView(world.outsider().browser(), fill).status()).isEqualTo(404);
    }
}
