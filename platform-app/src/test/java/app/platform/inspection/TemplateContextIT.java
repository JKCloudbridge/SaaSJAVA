package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.tenancy.TenantFixtures;
import com.jayway.jsonpath.JsonPath;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * The context of a template (L1, ADR-0306), on a real PostgreSQL and the real application: the application gives the
 * default (Management Core: Plant and month, so everything that exists behaves as before), the people who may change
 * a template choose another, a financial year is one fill-in for a document and a plant, the first month of the
 * financial year is copied into the fill-in, and the first fill-in fixes the context for good (the application says
 * so and the database holds the same).
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {"platform.outbox.enabled=true", "platform.workflow.enabled=false"})
class TemplateContextIT extends PlantsSupport {

    private Plants published() {
        Plants plants = plants();
        assertThat(publishToPlants(plants.creator(), plants.template(),
                plant("PLANT1", reviewerUser(plants.reviewerA())),
                plant("PLANT2", reviewerUser(plants.reviewerB()))).status()).isEqualTo(200);
        return plants;
    }

    private static String context(Plants plants, String dimension, String grain) {
        return "{\"dimension\":\"" + dimension + "\",\"grain\":\"" + grain + "\"}";
    }

    private static Response put(app.platform.testsupport.TestBrowser browser, Plants plants, String body) {
        return browser.request("PUT", TEMPLATES + "/" + plants.template() + "/context", body);
    }

    @Test
    void anApplicationThatAsksForMonthlyFillInsGivesPlantAndMonthAndTheAuthorMayChangeIt() {
        Plants plants = published();

        Response before = plants.creator().get(TEMPLATES + "/" + plants.template() + "/context");
        assertThat(before.status()).as(before.body()).isEqualTo(200);
        assertThat(JsonPath.<String>read(before.body(), "$.data.dimension")).isEqualTo("PLANT");
        assertThat(JsonPath.<String>read(before.body(), "$.data.grain")).isEqualTo("MONTH");
        assertThat(JsonPath.<Boolean>read(before.body(), "$.data.fromApplication")).isTrue();
        assertThat(JsonPath.<Boolean>read(before.body(), "$.data.canChange")).isTrue();
        assertThat(JsonPath.<Integer>read(before.body(), "$.data.financialYearStartMonth")).isEqualTo(1);

        Response changed = put(plants.creator(), plants, context(plants, "PLANT", "YEAR"));
        assertThat(changed.status()).as(changed.body()).isEqualTo(200);
        assertThat(JsonPath.<String>read(changed.body(), "$.data.grain")).isEqualTo("YEAR");
        assertThat(JsonPath.<Boolean>read(changed.body(), "$.data.fromApplication")).isFalse();

        // A plant head reads the context and may not change it.
        Response read = plants.head1().browser().get(TEMPLATES + "/" + plants.template() + "/context");
        assertThat(read.status()).as(read.body()).isEqualTo(200);
        assertThat(JsonPath.<Boolean>read(read.body(), "$.data.canChange")).isFalse();
        assertThat(put(plants.head1().browser(), plants, context(plants, "NONE", "NONE")).status()).isEqualTo(403);
    }

    @Test
    void aFinancialYearIsOneFillInForADocumentAndAPlantAndCopiesTheFirstMonthOfTheYear() {
        Plants plants = published();
        assertThat(put(plants.creator(), plants, context(plants, "PLANT", "YEAR")).status()).isEqualTo(200);
        Response month = plants.world().setting().admin().request("PUT", "/api/v1/application-settings",
                "{\"application\":\"organization\",\"key\":\"financialYearStart\",\"value\":4}");
        assertThat(month.status()).as(month.body()).isEqualTo(200);

        Response options = plants.head1().browser().get(TEMPLATES + "/" + plants.template() + "/fill-in-options");
        assertThat(JsonPath.<String>read(options.body(), "$.data.grain")).isEqualTo("YEAR");
        assertThat(JsonPath.<String>read(options.body(), "$.data.currentPeriod")).startsWith("FY");
        assertThat(JsonPath.<String>read(options.body(), "$.data.currentPeriodLabel")).matches("20\\d\\d-\\d\\d");

        Response notAYear = startMonth(plants.head1().browser(), plants.template(),
                "{\"plant\":\"PLANT1\",\"period\":\"2025-04\"}");
        assertThat(notAYear.status()).as(notAYear.body()).isEqualTo(400);
        Response future = startMonth(plants.head1().browser(), plants.template(),
                "{\"plant\":\"PLANT1\",\"period\":\"FY2999\"}");
        assertThat(future.status()).as(future.body()).isEqualTo(400);

        String fill = startedMonth(plants.head1().browser(), plants.template(), "PLANT1", "FY2025");
        assertThat(headerField(plants.head1().browser(), fill, "period")).isEqualTo("FY2025");
        assertThat(headerField(plants.head1().browser(), fill, "plant")).isEqualTo("PLANT1");
        Response rows = plants.head1().browser().get(FILL_INS);
        assertThat(JsonPath.<List<String>>read(rows.body(), "$.data.rows[*].period")).containsExactly("FY2025");
        assertThat(JsonPath.<List<String>>read(rows.body(), "$.data.rows[*].periodLabel"))
                .as("a year that starts in April is read as two calendar years").containsExactly("2025-26");
        assertThat(scalar(plants.world().setting().organization(), "select count(*) from sheet_fill "
                + "where fill_id = ? and context_dimension = 'PLANT1' and context_period = 'FY2025' "
                + "and period_start_month = 4", UUID.fromString(fill))).isEqualTo(1);

        // A change of the setting does not reach the fill-in that has the month already.
        assertThat(plants.world().setting().admin().request("PUT", "/api/v1/application-settings",
                "{\"application\":\"organization\",\"key\":\"financialYearStart\",\"value\":7,\"version\":0}")
                .status()).isEqualTo(200);
        assertThat(scalar(plants.world().setting().organization(),
                "select period_start_month from sheet_fill where fill_id = ?", UUID.fromString(fill))).isEqualTo(4);

        Response again = startMonth(plants.head1b().browser(), plants.template(),
                "{\"plant\":\"PLANT1\",\"period\":\"FY2025\"}");
        assertThat(again.status()).as(again.body()).isEqualTo(409);
        assertThat(JsonPath.<String>read(again.body(), "$.error.message")).contains("this financial year");
        // Another plant and another year are different fill-ins.
        startedMonth(plants.head2().browser(), plants.template(), "PLANT2", "FY2025");
        startedMonth(plants.head1().browser(), plants.template(), "PLANT1", "FY2024");
        assertThat(scalar(plants.world().setting().organization(), "select count(*) from inspection_fill_period "
                + "where template_id = ? and period like 'FY%'", UUID.fromString(plants.template()))).isEqualTo(3);
    }

    @Test
    void theFirstFillInFixesTheContextForGood() {
        Plants plants = published();
        startedMonth(plants.head1().browser(), plants.template(), "PLANT1", "2026-01");

        Response read = plants.creator().get(TEMPLATES + "/" + plants.template() + "/context");
        assertThat(JsonPath.<Boolean>read(read.body(), "$.data.locked")).isTrue();
        assertThat(JsonPath.<Boolean>read(read.body(), "$.data.canChange")).isFalse();
        Response refused = put(plants.creator(), plants, context(plants, "NONE", "NONE"));
        assertThat(refused.status()).as(refused.body()).isEqualTo(409);

        // The database holds the same whatever the application does.
        assertThatThrownBy(() -> TenantFixtures.asTenant(plants.world().setting().organization().id(), connection ->
                TenantFixtures.update(connection, "update inspection_template_context set grain = 'NONE' "
                        + "where template_id = ?", UUID.fromString(plants.template()))))
                .isInstanceOf(SQLException.class).hasMessageContaining("context");
        assertThat(scalar(plants.world().setting().organization(), "select count(*) from "
                + "inspection_template_context where template_id = ? and locked_at is not null and grain = 'MONTH'",
                UUID.fromString(plants.template()))).as("what the default was is what is fixed").isEqualTo(1);
    }

    @Test
    void aContextThatAsksForNothingStartsAFillInWithNoPlantAndNoPeriod() {
        Plants plants = published();
        assertThat(put(plants.creator(), plants, context(plants, "NONE", "NONE")).status()).isEqualTo(200);

        Response options = plants.head1().browser().get(TEMPLATES + "/" + plants.template() + "/fill-in-options");
        assertThat(JsonPath.<Boolean>read(options.body(), "$.data.monthly")).isFalse();
        assertThat(startMonth(plants.head1().browser(), plants.template(), "{\"plant\":\"PLANT1\"}").status())
                .isEqualTo(400);
        Response started = startMonth(plants.head1().browser(), plants.template(), "{}");
        assertThat(started.status()).as(started.body()).isEqualTo(201);
        assertThat(scalar(plants.world().setting().organization(), "select count(*) from inspection_fill_period "
                + "where template_id = ?", UUID.fromString(plants.template()))).isZero();
    }

    @Test
    void theFinancialYearStartIsAMonthAndIsRefusedOtherwise() {
        Plants plants = plants();
        var admin = plants.world().setting().admin();

        Response listed = admin.get("/api/v1/application-settings");
        assertThat(JsonPath.<List<String>>read(listed.body(), "$.data.applications[*].application"))
                .contains("organization");
        assertThat(admin.request("PUT", "/api/v1/application-settings",
                "{\"application\":\"organization\",\"key\":\"financialYearStart\",\"value\":13}").status())
                .isEqualTo(400);
        assertThat(admin.request("PUT", "/api/v1/application-settings",
                "{\"application\":\"organization\",\"key\":\"financialYearStart\",\"value\":4}").status())
                .isEqualTo(200);
    }
}
