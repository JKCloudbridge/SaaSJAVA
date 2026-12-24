package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the tests of the report engine build on (R1, ADR-0308): the Management Core organization of the Home page tests,
 * with the score cell of the document labelled, and the two ways to ask the same thing: the tile of the Home page and
 * the report engine.
 */
abstract class ReportsSupport extends ManagementHomeSupport {

    protected static final String SCORE_LABEL = "scorelbl1";
    private static final String LABEL = "{\"id\":\"" + SCORE_LABEL + "\",\"name\":\"score\",\"display\":\"Score\","
            + "\"kind\":\"cell\",\"sheet\":\"main\",\"row\":\"r3\",\"column\":\"n\"}";

    /** The document of the Home page tests with its score cell labelled. */
    protected static final String LABELLED = SCORED.substring(0, SCORED.lastIndexOf('}')) + ",\"labels\":["
            + LABEL + "]}";

    /** The same document, whose score cell holds a fraction that its look shows as a percentage. */
    protected static final String PERCENT = LABELLED
            .replace("\"formula\":\"@{n,r1}/@{n,r2}*100\"", "\"formula\":\"@{n,r1}/@{n,r2}\","
                    + "\"look\":{\"numberFormat\":\"PERCENT\"}");

    /** The templates of the organization's reports and the tile it is compared with. */
    protected record Labelled(Filled filled) {

        Plants plants() {
            return filled.plants();
        }
    }

    /**
     * The world of the Home page tests (this month: PLANT1 approved at 90, PLANT2 approved at 70; last month: PLANT1
     * approved at 60, PLANT2 waiting at 95, an Action plan being written) with the score cell labelled, as a Revision
     * in use before any fill-in is started.
     */
    protected Labelled labelled() {
        Plants plants = scored();
        var world = plants.world();
        NextRevision.inUse(world.setting(), plants.creator(), world.approver(), plants.template(), LABELLED);
        var approver = world.approver().browser();
        String[] a = month(plants, plants.head1(), "PLANT1", CURRENT, "90", "100");
        assertThat(approve(plants.reviewerA().browser(), a[1]).status()).isEqualTo(200);
        assertThat(approve(approver, a[1]).status()).isEqualTo(200);
        String[] b = month(plants, plants.head2(), "PLANT2", CURRENT, "70", "100");
        assertThat(approve(plants.reviewerC().browser(), b[1]).status()).isEqualTo(200);
        assertThat(approve(approver, b[1]).status()).isEqualTo(200);
        String[] c = month(plants, plants.head2(), "PLANT2", PREVIOUS, "95", "100");
        String[] e = month(plants, plants.head1(), "PLANT1", PREVIOUS, "60", "100");
        assertThat(approve(plants.reviewerA().browser(), e[1]).status()).isEqualTo(200);
        assertThat(approve(approver, e[1]).status()).isEqualTo(200);
        return new Labelled(new Filled(plants, a[0], b[0], c[0], e[0], null));
    }

    protected static String reportPath(String template, String what) {
        return "/api/v1/reports/templates/" + template + "/" + what + "?application=" + CORE;
    }

    /** The question "average of the score label by plant, for one month, approved, between 0 and 100". */
    protected static String scoreByPlant(String month) {
        return "{\"dimensions\":[\"PLANT\"],\"measures\":[{\"label\":\"" + SCORE_LABEL
                + "\",\"aggregate\":\"AVERAGE\"}],\"filters\":{\"fromMonth\":\"" + month + "\",\"toMonth\":\"" + month
                + "\",\"valueFrom\":\"0\",\"valueTo\":\"100\"}}";
    }

    /** What the engine answers for the month, by plant, rounded as the tile rounds; null for a refusal. */
    protected static Map<String, BigDecimal> engine(TestBrowser browser, String template, String month) {
        Response answer = browser.postJson(reportPath(template, "query"), scoreByPlant(month));
        if (answer.status() == 404) {
            return null;
        }
        assertThat(answer.status()).as(answer.body()).isEqualTo(200);
        Map<String, BigDecimal> scores = new LinkedHashMap<>();
        List<List<String>> rows = JsonPath.read(answer.body(), "$.data.rows");
        for (List<String> row : rows) {
            scores.put(row.get(0), new BigDecimal(row.get(1)).setScale(2, java.math.RoundingMode.HALF_UP));
        }
        return scores;
    }

    /** What the tile of the Home page says for the month, by plant: a plant with no score is not in the map. */
    protected static Map<String, BigDecimal> tile(TestBrowser browser, String month) {
        Response answer = browser.postJson(HOME, "{\"month\":\"" + month + "\"}");
        assertThat(answer.status()).as(answer.body()).isEqualTo(200);
        Object charts;
        try {
            charts = JsonPath.read(answer.body(), "$.data.charts.scoresByPlant");
        } catch (com.jayway.jsonpath.PathNotFoundException left) {
            charts = null;
        }
        Map<String, BigDecimal> scores = new LinkedHashMap<>();
        if (charts == null) {
            return scores;
        }
        List<Map<String, Object>> plants = JsonPath.read(answer.body(), "$.data.charts.scoresByPlant");
        for (Map<String, Object> plant : plants) {
            Object score = plant.get("score");
            if (score != null) {
                scores.put((String) plant.get("plant"), new BigDecimal(score.toString()).setScale(2,
                        java.math.RoundingMode.HALF_UP));
            }
        }
        return scores;
    }
}
