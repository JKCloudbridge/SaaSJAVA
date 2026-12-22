package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.tenancy.TenantFixtures;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * The reporting details of a template's labels and its Action plan rule (L1, ADR-0306), on a real PostgreSQL and the
 * real application: the details are kept outside the Revision by the people who may change the template, a label the
 * template never had is refused, a rule that names a cell label of the Revision in use judges a fill-in by that label
 * and its own limit, a rule that is off writes no score and no result, and the database holds the same shapes whatever
 * the application does.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {"platform.outbox.enabled=true", "platform.workflow.enabled=false"})
class TemplateReportingIT extends PlantsSupport {

    private static final String LABEL = "lbl00001";

    /** The scored sheet of ScoreAndActionPlanIT with no score marker: a label on the score cell instead. */
    private static final String LABELLED = "{\"formatVersion\":2,\"sheets\":[{\"key\":\"main\","
            + "\"dimension\":2,\"rowsMode\":\"FIXED_AND_REPEATABLE\","
            + "\"columns\":[{\"id\":\"t\",\"label\":\"Item\",\"type\":\"text\"},"
            + "{\"id\":\"n\",\"label\":\"Value\",\"type\":\"number\"}],\"headerRows\":[{\"id\":\"h1\"}],"
            + "\"rows\":[{\"id\":\"r1\",\"label\":\"Achieved\"},{\"id\":\"r2\",\"label\":\"Possible\"},"
            + "{\"id\":\"r3\",\"label\":\"Score\"}],\"cells\":{\"h1:t\":{\"value\":\"Plant activity\"},"
            + "\"r3:n\":{\"formula\":\"@{n,r1}/@{n,r2}*100\"}},\"merges\":[]}],"
            + "\"labels\":[{\"id\":\"" + LABEL + "\",\"name\":\"score\",\"display\":\"Score\",\"kind\":\"cell\","
            + "\"sheet\":\"main\",\"row\":\"r3\",\"column\":\"n\"},"
            + "{\"id\":\"lbl00002\",\"name\":\"achieved\",\"display\":\"Achieved\",\"kind\":\"cell\","
            + "\"sheet\":\"main\",\"row\":\"r1\",\"column\":\"n\"}]}";

    private Plants labelled() {
        Plants plants = plants();
        var world = plants.world();
        NextRevision.inUse(world.setting(), plants.creator(), world.approver(), plants.template(), LABELLED);
        assertThat(publishToPlants(plants.creator(), plants.template(),
                plant("PLANT1", reviewerUser(plants.reviewerA()))).status()).isEqualTo(200);
        return plants;
    }

    private static long versions(Plants plants) {
        return scalar(plants.world().setting().organization(),
                "select count(*) from sheet_version where owner_id = ?", UUID.fromString(plants.template()));
    }

    private static String reporting(Plants plants) {
        return TEMPLATES + "/" + plants.template() + "/reporting";
    }

    private static Response putRule(Plants plants, String body) {
        return plants.creator().request("PUT", TEMPLATES + "/" + plants.template() + "/action-plan-rule", body);
    }

    private static String values(String achieved, String possible) {
        return "{\"formatVersion\":3,\"sheets\":[{\"key\":\"main\",\"rows\":[" + row("r1", "\"n\":\"" + achieved + "\"")
                + "," + row("r2", "\"n\":\"" + possible + "\"") + "]}]}";
    }

    /** A month filled with these numbers, sent for review and approved by the one reviewer; returns the fill-in. */
    private String approvedMonth(Plants plants, String period, String achieved, String possible) {
        String fill = startedMonth(plants.head1().browser(), plants.template(), "PLANT1", period);
        saved(plants.head1().browser(), fill, values(achieved, possible));
        String request = sent(plants.head1().browser(), fill, oneStepProcess(plants));
        assertThat(approve(plants.reviewerA().browser(), request).status()).isEqualTo(200);
        return fill;
    }

    @Test
    void theAuthorKeepsTheDetailsOfALabelOutsideTheRevisionAndOthersCannotChangeThem() {
        Plants plants = labelled();
        long revisionsBefore = versions(plants);

        Response before = plants.creator().get(reporting(plants));
        assertThat(before.status()).as(before.body()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(before.body(), "$.data.labels[*].labelId"))
                .containsExactlyInAnyOrder(LABEL, "lbl00002");
        assertThat(JsonPath.<Boolean>read(before.body(), "$.data.canChange")).isTrue();
        assertThat(JsonPath.<Boolean>read(before.body(), "$.data.rule.chosen")).isFalse();

        Response set = plants.creator().request("PUT", TEMPLATES + "/" + plants.template() + "/labels/" + LABEL
                + "/details", "{\"unit\":\"%\",\"totalBy\":\"AVERAGE\",\"better\":\"UP\",\"targetLabelId\":"
                + "\"lbl00002\",\"thresholdLow\":\"60\",\"thresholdHigh\":\"85.5\"}");
        assertThat(set.status()).as(set.body()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(set.body(), "$.data.labels[?(@.labelId=='" + LABEL + "')].unit").get(0))
                .isEqualTo("%");
        assertThat(JsonPath.<List<String>>read(set.body(), "$.data.labels[?(@.labelId=='" + LABEL
                + "')].thresholdHigh").get(0))
                .isEqualTo("85.500000");
        assertThat(versions(plants)).as("no new revision was made").isEqualTo(revisionsBefore);

        // A label the template never had, a target that is the label itself and thresholds in the wrong order.
        assertThat(plants.creator().request("PUT", TEMPLATES + "/" + plants.template()
                + "/labels/lbl99999/details", "{}").status()).isEqualTo(404);
        assertThat(plants.creator().request("PUT", TEMPLATES + "/" + plants.template() + "/labels/" + LABEL
                + "/details", "{\"targetLabelId\":\"" + LABEL + "\"}").status()).isEqualTo(400);
        assertThat(plants.creator().request("PUT", TEMPLATES + "/" + plants.template() + "/labels/" + LABEL
                + "/details", "{\"thresholdLow\":\"9\",\"thresholdHigh\":\"1\"}").status()).isEqualTo(400);
        assertThat(plants.creator().request("PUT", TEMPLATES + "/" + plants.template() + "/labels/" + LABEL
                + "/details", "{\"unit\":\"<b>\"}").status()).isEqualTo(400);

        // A plant head reads the template and may not change it.
        assertThat(plants.head1().browser().request("PUT", TEMPLATES + "/" + plants.template() + "/labels/" + LABEL
                + "/details", "{}").status()).isEqualTo(403);
        assertThat(JsonPath.<Boolean>read(plants.head1().browser().get(reporting(plants)).body(), "$.data.canChange"))
                .isFalse();

        // Clearing: a part left out is cleared.
        plants.creator().request("PUT", TEMPLATES + "/" + plants.template() + "/labels/" + LABEL + "/details", "{}");
        Response cleared = plants.creator().get(reporting(plants));
        assertThat(JsonPath.<List<String>>read(cleared.body(), "$.data.labels[?(@.labelId=='" + LABEL + "')].unit"))
                .isEmpty();
    }

    @Test
    void aRuleThatNamesALabelJudgesAFillInByThatLabelAndItsOwnLimit() {
        Plants plants = labelled();

        Response notACell = putRule(plants, "{\"enabled\":true,\"labelId\":\"lbl99999\",\"limit\":\"90\"}");
        assertThat(notACell.status()).as(notACell.body()).isEqualTo(400);
        Response made = putRule(plants, "{\"enabled\":true,\"labelId\":\"" + LABEL + "\",\"limit\":\"90\"}");
        assertThat(made.status()).as(made.body()).isEqualTo(200);
        assertThat(JsonPath.<Boolean>read(made.body(), "$.data.rule.chosen")).isTrue();
        assertThat(JsonPath.<String>read(made.body(), "$.data.rule.limit")).isEqualTo("90.00");

        String fill = approvedMonth(plants, "2026-01", "85", "100");
        var approver = plants.world().approver().browser();
        assertThat(new BigDecimal(String.valueOf(headerField(approver, fill, "score")))).isEqualByComparingTo("85.00");
        assertThat(headerField(approver, fill, "result")).as("85 is below the template's own limit of 90")
                .isEqualTo("ACTION_PLAN");
    }

    @Test
    void aRuleThatIsOffWritesNoScoreAndNoResult() {
        Plants plants = labelled();
        assertThat(putRule(plants, "{\"enabled\":false}").status()).isEqualTo(200);

        String fill = approvedMonth(plants, "2026-02", "40", "100");

        var approver = plants.world().approver().browser();
        assertThat(headerField(approver, fill, "score")).isNull();
        assertThat(headerField(approver, fill, "result")).isNull();
        assertThat(fillStatus(approver, fill)).isEqualTo("APPROVED");
    }

    @Test
    void aTemplateThatNeverChoseKeepsTheMarkerAndTheDatabaseHoldsTheShapes() {
        Plants plants = labelled();
        UUID template = UUID.fromString(plants.template());
        var organization = plants.world().setting().organization();

        // No row: the sheet has no marker, so nothing is written, exactly as a template with no score always was.
        String fill = approvedMonth(plants, "2026-03", "40", "100");
        assertThat(headerField(plants.world().approver().browser(), fill, "score")).isNull();

        assertThatThrownBy(() -> TenantFixtures.asTenant(organization.id(), connection -> TenantFixtures.update(
                connection, "insert into inspection_action_plan_rule (template_id, enabled, created_by, updated_by) "
                        + "values (?, true, ?, ?)", template, UUID.randomUUID(), UUID.randomUUID())))
                .isInstanceOf(SQLException.class).hasMessageContaining("rule");
        assertThatThrownBy(() -> TenantFixtures.asTenant(organization.id(), connection -> TenantFixtures.update(
                connection, "with allowed as (select set_config('platform.action_plan_rule_write', 'on', true)) "
                        + "insert into inspection_action_plan_rule (template_id, enabled, limit_value, created_by, "
                        + "updated_by) select ?, true, 101, ?, ? from allowed", template, UUID.randomUUID(),
                UUID.randomUUID()))).isInstanceOf(SQLException.class);
        assertThatThrownBy(() -> TenantFixtures.asTenant(organization.id(), connection -> TenantFixtures.update(
                connection, "with allowed as (select set_config('platform.label_detail_write', 'on', true)) "
                        + "insert into inspection_label_detail (template_id, label_id, total_by, created_by, "
                        + "updated_by) select ?, 'lbl00001', 'MEDIAN', ?, ? from allowed", template,
                UUID.randomUUID(), UUID.randomUUID()))).isInstanceOf(SQLException.class);
    }
}
