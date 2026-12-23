package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.tenancy.TenantFixtures;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * The values of the labels of a fill-in, end to end against a real PostgreSQL (L1, ADR-0306): the copy is made in the
 * transaction of the save, is replaced as a whole, carries the fill-in's context, and a template whose labels were
 * taken away keeps no copy. The context of a fill-in is held by the database, whatever the application does. A new
 * Revision that continues a label of an earlier one is accepted.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {"platform.outbox.enabled=true", "platform.workflow.enabled=false"})
class LabelValuesIT extends FillSupport {

    private static String label(String id, String name, String kind, String column, String row, String continues) {
        return "{\"id\":\"" + id + "\",\"name\":\"" + name + "\",\"display\":\"" + name + "\",\"kind\":\"" + kind
                + "\",\"sheet\":\"main\"" + (row == null ? "" : ",\"row\":\"" + row + "\"") + ",\"column\":\""
                + column + "\"" + (continues == null ? "" : ",\"continues\":\"" + continues + "\"") + "}";
    }

    /** The standard test sheet with these labels in it. */
    private static String labelled(String... labels) {
        String grid = sheet(2, "FIXED_AND_REPEATABLE");
        return grid.substring(0, grid.lastIndexOf('}')) + ",\"labels\":[" + String.join(",", labels) + "]}";
    }

    private static int labelledVersion(World world, String... labels) {
        return NextRevision.inUse(world.setting(), world.author().browser(), world.approver(), world.template(),
                labelled(labels));
    }

    private static long values(World world, String fill, String label) {
        return scalar(world.setting().organization(),
                "select count(*) from sheet_fill_value where fill_id = ? and label_id = ?", UUID.fromString(fill),
                label);
    }

    private static String twoRows(String first, String second) {
        return cells(row("r1", first), row("r2", second));
    }

    @Test
    void aCellAndAListColumnAreCopiedByEverySaveAndTheCopyIsReplacedAsAWhole() {
        World world = world();
        labelledVersion(world, label("lbl00001", "reading", "cell", "n", "r1", null),
                label("lbl00002", "result", "list", "p", null, null));
        TestBrowser filler = world.filler().browser();
        String fill = started(filler, world.template());

        saved(filler, fill, twoRows("\"t\":\"x\",\"n\":\"12.5\",\"p\":\"Pass\"", "\"t\":\"y\",\"p\":\"Fail\""));

        assertThat(values(world, fill, "lbl00001")).isEqualTo(1);
        assertThat(values(world, fill, "lbl00002")).isEqualTo(2);
        assertThat(scalar(world.setting().organization(), "select count(*) from sheet_fill_value where fill_id = ? "
                + "and label_id = 'lbl00001' and number_value = 12.5 and kind = 'NUMBER' and part = 'VALUE'",
                UUID.fromString(fill))).isEqualTo(1);

        saved(filler, fill, twoRows("\"t\":\"x\",\"p\":\"Fail\"", "\"t\":\"y\""));

        assertThat(values(world, fill, "lbl00001")).as("the cell was cleared, so its value is gone").isZero();
        assertThat(values(world, fill, "lbl00002")).as("replaced, not added to").isEqualTo(1);
    }

    @Test
    void aFillInThatStartedWithNoContextCarriesNoneOnItsValues() {
        World world = world();
        labelledVersion(world, label("lbl00001", "reading", "cell", "n", "r1", null));
        String fill = started(world.filler().browser(), world.template());

        saved(world.filler().browser(), fill, twoRows("\"t\":\"x\",\"n\":\"3\"", "\"t\":\"y\""));

        assertThat(scalar(world.setting().organization(), "select count(*) from sheet_fill_value where fill_id = ? "
                + "and context_dimension is null and context_period is null and period is null",
                UUID.fromString(fill))).isEqualTo(1);
    }

    @Test
    void theContextOfAFillInCannotBeChangedByAnyStatement() {
        World world = world();
        String fill = started(world.filler().browser(), world.template());

        assertThatThrownBy(() -> TenantFixtures.asTenant(world.setting().organization().id(), connection ->
                TenantFixtures.update(connection, "update sheet_fill set context_dimension = 'PLANT9' "
                        + "where fill_id = ?", UUID.fromString(fill))))
                .isInstanceOf(SQLException.class).hasMessageContaining("context");
        assertThatThrownBy(() -> TenantFixtures.asTenant(world.setting().organization().id(), connection ->
                TenantFixtures.update(connection, "update sheet_fill set context_period = '2026-05', "
                        + "period_start_month = 4 where fill_id = ?", UUID.fromString(fill))))
                .isInstanceOf(SQLException.class).hasMessageContaining("context");
    }

    @Test
    void aTemplateWithNoLabelKeepsNoCopyEvenWhenItsFillInIsSaved() {
        World world = world();
        String fill = started(world.filler().browser(), world.template());

        saved(world.filler().browser(), fill, twoRows("\"t\":\"x\",\"n\":\"7\"", "\"t\":\"y\""));

        assertThat(scalar(world.setting().organization(), "select count(*) from sheet_fill_value where fill_id = ?",
                UUID.fromString(fill))).isZero();
    }

    @Test
    void aNewRevisionMayContinueALabelThatTheOneBeforeHadAndTheLabelKeepsItsIdentifier() {
        World world = world();
        labelledVersion(world, label("lbl00001", "reading", "cell", "n", "r1", null));

        // the author deleted the label and made another that continues it
        int next = labelledVersion(world, label("lbl00007", "reading_again", "cell", "n", "r1", "lbl00001"));

        assertThat(next).isGreaterThan(1);
        String fill = started(world.filler().browser(), world.template());
        saved(world.filler().browser(), fill, twoRows("\"t\":\"x\",\"n\":\"4\"", "\"t\":\"y\""));
        assertThat(values(world, fill, "lbl00007")).isEqualTo(1);
        assertThat(values(world, fill, "lbl00001")).isZero();
    }
}
