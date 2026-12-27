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
 * A formula that reads a cell of another template, end to end against a real PostgreSQL (X1, ADR-0322): the value is
 * read when the person who fills the fill-in saves it, kept with where it came from, shown as "changed" when the source
 * moves on, refreshed only by the filler, and frozen from the moment the fill-in is sent. A person who may not read the
 * source fill-in gets no value and the one sentence that does not say why. A draft that reads a template that cannot be
 * read, a cell that is not there or the template itself is refused with fixed words, and a published Revision
 * writes the graph of templates that read each other.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {"platform.outbox.enabled=true", "platform.workflow.enabled=false"})
class CrossTemplateReadsIT extends FillSupport {

    private static final String NOT_AVAILABLE = "No value is available for this cell yet.";

    /** The sheet of the test: the standard one with a formula cell {@code r2:n} that doubles a cell of another. */
    private static String readingSheet(String owner, String sheet, String row, String column) {
        String grid = sheet(2, "FIXED_AND_REPEATABLE");
        String formula = "@{" + column + "," + row + ",," + sheet + "," + owner + "}*2";
        return grid.replace("\"r1:d\":{\"value\":\"Set by the sheet\"}", "\"r1:d\":{\"value\":\"Set by the sheet\"},"
                + "\"r2:n\":{\"formula\":\"" + formula + "\"}");
    }

    /** Makes a template that reads the cell {@code r1:n} of the source, approves it and publishes it to the fillers. */
    private static String readerOf(World world, String source) {
        TestBrowser author = world.author().browser();
        String template = template(author, "WI", "PRD");
        Response started = author.postJson(versions(template),
                "{\"dimension\":2,\"rowsMode\":\"FIXED_AND_REPEATABLE\"}");
        assertThat(started.status()).as(started.body()).isEqualTo(201);
        saveSheet(author, template, 1, readingSheet(source, "main", "r1", "n"));
        assertThat(approve(world.approver().browser(), submitted(author, template, world.templateProcess())).status())
                .isEqualTo(200);
        assertThat(publish(world.approver().browser(), template, null, "PLANT1/PRD").status()).isEqualTo(200);
        return template;
    }

    private static String sourceFilledWith(World world, String reading) {
        String fill = started(world.filler().browser(), world.template());
        saved(world.filler().browser(), fill, sourceCells(reading));
        return fill;
    }

    private static String sourceCells(String reading) {
        return cells(row("r1", "\"t\":\"Door open\",\"n\":\"" + reading + "\",\"p\":\"Pass\",\"b\":true"),
                row("r2", "\"t\":\"Bell works\""));
    }

    private static String readerCells() {
        return cells(row("r1", "\"t\":\"a\""), row("r2", "\"t\":\"b\""));
    }

    private static Response references(TestBrowser browser, String fill) {
        Response response = browser.get(FILLS + fill + "/references");
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        return response;
    }

    private static String stateOf(TestBrowser browser, String fill) {
        return JsonPath.read(references(browser, fill).body(), "$.data.references[0].state");
    }

    /** The answer of the formula cell {@code r2:n} as the server calculates it now. */
    private static String doubled(TestBrowser browser, String fill) {
        Response calculation = browser.get(FILLS + fill + "/calculation");
        assertThat(calculation.status()).as(calculation.body()).isEqualTo(200);
        List<String> values = JsonPath.read(calculation.body(), "$.data.cells[?(@.cell=='r2:n')].answer.value");
        return values.get(0);
    }

    // ---- the whole story of a figure ----

    @Test
    void aFigureIsReadWhenTheFillerSavesKeptWithItsSourceAndFollowsTheSourceOnlyOnRefresh() {
        World world = world();
        String reader = readerOf(world, world.template());
        TestBrowser filler = world.filler().browser();
        String sourceFill = sourceFilledWith(world, "12.5");
        String fill = started(filler, reader);

        assertThat(stateOf(filler, fill)).as("nothing was read yet").isEqualTo("NOT_READ");

        saved(filler, fill, readerCells());

        Response kept = references(filler, fill);
        assertThat(JsonPath.<String>read(kept.body(), "$.data.references[0].state")).isEqualTo("KEPT");
        assertThat(JsonPath.<String>read(kept.body(), "$.data.references[0].value")).isEqualTo("12.5");
        assertThat(JsonPath.<String>read(kept.body(), "$.data.references[0].kind")).isEqualTo("NUMBER");
        assertThat(JsonPath.<String>read(kept.body(), "$.data.references[0].sourceStatus")).isEqualTo("DRAFT");
        assertThat(JsonPath.<String>read(kept.body(), "$.data.references[0].sourceFillId")).isEqualTo(sourceFill);
        assertThat(JsonPath.<Boolean>read(kept.body(), "$.data.references[0].changed")).isFalse();
        assertThat(JsonPath.<Boolean>read(kept.body(), "$.data.canRefresh")).isTrue();
        assertThat(doubled(filler, fill)).isEqualTo("25");

        // The source moves on. Opening the fill-in writes nothing: it still shows the kept figure, and says so.
        saved(filler, sourceFill, sourceCells("20"));

        Response moved = references(filler, fill);
        assertThat(JsonPath.<String>read(moved.body(), "$.data.references[0].value")).isEqualTo("12.5");
        assertThat(JsonPath.<Boolean>read(moved.body(), "$.data.references[0].changed")).isTrue();
        assertThat(doubled(filler, fill)).as("the calculation uses what was kept").isEqualTo("25");

        // Refresh is the filler's own act.
        assertThat(world.colleague().browser().postJson(FILLS + fill + "/references/refresh", "{}").status())
                .as("someone else").isIn(403, 404);
        Response refreshed = filler.postJson(FILLS + fill + "/references/refresh", "{}");
        assertThat(refreshed.status()).as(refreshed.body()).isEqualTo(200);
        assertThat(JsonPath.<String>read(refreshed.body(), "$.data.references[0].value")).isEqualTo("20");
        assertThat(JsonPath.<Boolean>read(refreshed.body(), "$.data.references[0].changed")).isFalse();
        assertThat(doubled(filler, fill)).isEqualTo("40");
    }

    @Test
    void aPersonWhoMayNotReadTheSourceFillInGetsNoValueAndTheOneSentence() {
        World world = world();
        String reader = readerOf(world, world.template());
        sourceFilledWith(world, "12.5");
        TestBrowser colleague = world.colleague().browser();
        String fill = started(colleague, reader);

        saved(colleague, fill, readerCells());

        Response shown = references(colleague, fill);
        assertThat(JsonPath.<String>read(shown.body(), "$.data.references[0].state")).isEqualTo("CANNOT_READ");
        assertThat(JsonPath.<String>read(shown.body(), "$.data.references[0].words")).isEqualTo(NOT_AVAILABLE);
        assertThat(shown.body()).doesNotContain("12.5").doesNotContain("sourceFillId\":\"");
        assertThat(doubled(colleague, fill)).as("not available, and never zero").isEqualTo("#N/A");
    }

    @Test
    void aSourceThatDoesNotExistYetIsTheSameSentenceAsOneThatMayNotBeRead() {
        World world = world();
        String reader = readerOf(world, world.template());
        TestBrowser filler = world.filler().browser();
        String fill = started(filler, reader);

        saved(filler, fill, readerCells());

        Response shown = references(filler, fill);
        assertThat(JsonPath.<String>read(shown.body(), "$.data.references[0].state")).isEqualTo("CANNOT_READ");
        assertThat(JsonPath.<String>read(shown.body(), "$.data.references[0].words")).isEqualTo(NOT_AVAILABLE);
    }

    @Test
    void theFigureIsFrozenFromTheMomentTheFillInIsSent() {
        World world = world();
        String reader = readerOf(world, world.template());
        TestBrowser filler = world.filler().browser();
        String sourceFill = sourceFilledWith(world, "12.5");
        String fill = started(filler, reader);
        saved(filler, fill, readerCells());
        saved(filler, sourceFill, sourceCells("20"));

        sent(filler, fill, world.process());

        Response frozen = references(filler, fill);
        assertThat(JsonPath.<String>read(frozen.body(), "$.data.references[0].value"))
                .as("what is sent is what was just read").isEqualTo("20");
        assertThat(JsonPath.<Boolean>read(frozen.body(), "$.data.canRefresh")).isFalse();

        saved(filler, sourceFill, sourceCells("30"));

        assertThat(JsonPath.<String>read(references(filler, fill).body(), "$.data.references[0].value"))
                .as("a later correction of the source never reaches a fill-in that was sent").isEqualTo("20");
        assertThat(doubled(filler, fill)).isEqualTo("40");
        Response refused = filler.postJson(FILLS + fill + "/references/refresh", "{}");
        assertThat(refused.status()).as(refused.body()).isEqualTo(403);
        assertThat(scalar(world.setting().organization(), "select count(*) from sheet_fill_read where fill_id = ? "
                + "and number_value = 20", UUID.fromString(fill))).isEqualTo(1);
    }

    @Test
    void aFillInThatReadsNothingHasNoReferencesAndCostsNothing() {
        World world = world();
        TestBrowser filler = world.filler().browser();
        String fill = started(filler, world.template());

        Response shown = references(filler, fill);

        assertThat(JsonPath.<List<Object>>read(shown.body(), "$.data.references")).isEmpty();
        assertThat(JsonPath.<Boolean>read(shown.body(), "$.data.canRefresh")).isFalse();
    }

    // ---- what an author is told when they save a draft ----

    private static Response draftReading(World world, String grid) {
        TestBrowser author = world.author().browser();
        String template = template(author, "WI", "PRD");
        Response started = author.postJson(versions(template),
                "{\"dimension\":2,\"rowsMode\":\"FIXED_AND_REPEATABLE\"}");
        assertThat(started.status()).as(started.body()).isEqualTo(201);
        Response read = version(author, template, 1);
        return saveGrid(author, template, 1, rowVersion(read), grid);
    }

    @Test
    void aTemplateThatCannotBeNamedIsRefusedWithWordsThatDoNotSayWhy() {
        World world = world();

        Response refused = draftReading(world, readingSheet(UUID.randomUUID().toString(), "main", "r1", "n"));

        assertThat(refused.status()).isIn(400, 422);
        assertThat(refused.body()).contains("No template with this number is available to you");
    }

    @Test
    void aTemplateWithNoRevisionInUseCannotBeRead() {
        World world = world();
        TestBrowser author = world.author().browser();
        String draft = template(author, "WI", "PRD");

        Response refused = draftReading(world, readingSheet(draft, "main", "r1", "n"));

        assertThat(refused.status()).isIn(400, 422);
        assertThat(refused.body()).contains("no Revision in use yet");
    }

    @Test
    void aTabOrACellThatIsNotThereIsRefusedAtSave() {
        World world = world();

        Response noTab = draftReading(world, readingSheet(world.template(), "nothere", "r1", "n"));
        Response noCell = draftReading(world, readingSheet(world.template(), "main", "r9", "n"));

        assertThat(noTab.status()).isIn(400, 422);
        assertThat(noTab.body()).contains("no tab with that name");
        assertThat(noCell.status()).isIn(400, 422);
        assertThat(noCell.body()).contains("no such cell");
    }

    @Test
    void aDraftThatReadsAGoodCellIsAccepted() {
        World world = world();

        Response saved = draftReading(world, readingSheet(world.template(), "main", "r1", "n"));

        assertThat(saved.status()).as(saved.body()).isEqualTo(200);
    }

    @Test
    void aChoiceOfMonthIsRefusedWhenNeitherTemplateIsKeptByPeriod() {
        World world = world();
        String formula = readingSheet(world.template(), "main", "r1", "n").replace(world.template() + "}",
                world.template() + ",c}");

        Response refused = draftReading(world, formula);

        assertThat(refused.status()).isIn(400, 422);
        assertThat(refused.body()).contains("applies only when a yearly template reads a monthly one");
    }

    // ---- the graph of templates that read each other ----

    @Test
    void publishingARevisionThatReadsWritesTheGraphAndUnpublishingEndsIt() {
        World world = world();
        String reader = readerOf(world, world.template());

        assertThat(scalar(world.setting().organization(), "select count(*) from inspection_template_read "
                + "where reader_id = ? and source_id = ? and row_id = 'r1' and column_id = 'n' and deleted_at is null",
                UUID.fromString(reader), UUID.fromString(world.template()))).isEqualTo(1);

        assertThat(unpublish(world.approver().browser(), reader).status()).isEqualTo(200);

        assertThat(scalar(world.setting().organization(), "select count(*) from inspection_template_read "
                + "where reader_id = ? and deleted_at is null", UUID.fromString(reader))).isZero();
        assertThat(scalar(world.setting().organization(), "select count(*) from inspection_template_read "
                + "where reader_id = ?", UUID.fromString(reader))).as("ended, never removed").isEqualTo(1);
    }

    // ---- what the editor is told about another template ----

    private static Response layout(TestBrowser browser, String number) {
        return browser.postJson(TEMPLATES + "/reference-layout", "{\"number\":\"" + number + "\"}");
    }

    @Test
    void theEditorIsToldTheTabsRowsAndColumnsOfTheRevisionInUse() {
        World world = world();
        String number = number(world.author().browser(), world.template());

        Response told = layout(world.author().browser(), number);

        assertThat(told.status()).as(told.body()).isEqualTo(200);
        assertThat(JsonPath.<String>read(told.body(), "$.data.template")).isEqualTo(world.template());
        assertThat(JsonPath.<String>read(told.body(), "$.data.tabs[0].key")).isEqualTo("main");
        assertThat(JsonPath.<List<String>>read(told.body(), "$.data.tabs[0].columns[*].id")).contains("n", "t");
        assertThat(JsonPath.<List<String>>read(told.body(), "$.data.tabs[0].rows[*].id")).containsSequence("h1", "r1");
    }

    @Test
    void aNumberThatDoesNotExistAndATemplateThatMayNotBeReadAnswerAlike() {
        World world = world();
        String number = number(world.author().browser(), world.template());

        Response unknown = layout(world.author().browser(), "NO/SUCH/1");
        Response hidden = layout(world.outsider().browser(), number);

        assertThat(unknown.status()).isEqualTo(404);
        assertThat(hidden.status()).isEqualTo(404);
        assertThat(JsonPath.<String>read(hidden.body(), "$.error.message"))
                .isEqualTo(JsonPath.<String>read(unknown.body(), "$.error.message"));
    }

    @Test
    void thePublishCheckCountsOnlyAndNeedsTheRightToPublish() {
        World world = world();
        readerOf(world, world.template());

        Response counted = world.approver().browser().get(TEMPLATES + "/" + world.template() + "/publish-check");
        Response refused = world.filler().browser().get(TEMPLATES + "/" + world.template() + "/publish-check");

        assertThat(counted.status()).as(counted.body()).isEqualTo(200);
        assertThat(JsonPath.<Integer>read(counted.body(), "$.data.templatesReading")).isZero();
        assertThat(refused.status()).isIn(403, 404);
    }

    @Test
    void aRevisionOfTheSourceCannotReadTheTemplateThatReadsIt() {
        World world = world();
        String reader = readerOf(world, world.template());

        Response refused = NextRevision.tryDraft(world.setting(), world.author().browser(), world.approver(),
                world.template(), readingSheet(reader, "main", "r1", "n"));

        assertThat(refused.status()).isIn(400, 422);
        assertThat(refused.body()).contains("would be a loop");
    }
}
