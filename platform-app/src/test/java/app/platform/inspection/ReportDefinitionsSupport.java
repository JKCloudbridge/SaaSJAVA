package app.platform.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What the tests of the saved report definitions build on (R1C, ADR-0309): the labelled Management Core organization of
 * the R1 tests, people who hold the abilities to build and to share, and the few ways to write a definition and to
 * read an answer.
 */
abstract class ReportDefinitionsSupport extends ReportsSupport {

    protected static final String DEFINITIONS = "/api/v1/reports/definitions";

    /** The path of the definitions of a template, or of one definition, with the application the tests use. */
    protected static String definitionsOf(String template) {
        return DEFINITIONS + "?application=" + CORE + "&templateId=" + template;
    }

    protected static String definition(String id) {
        return DEFINITIONS + "/" + id + "?application=" + CORE;
    }

    protected static String running(String id) {
        return DEFINITIONS + "/" + id + "/run?application=" + CORE;
    }

    /** A person who may read every template and holds exactly these abilities (given by an access policy). */
    protected Person maker(Setting setting, String... abilities) {
        Person person = holding(setting, "Observer");
        if (abilities.length > 0) {
            String list = "\"" + String.join("\",\"", abilities) + "\"";
            String policy = JsonPath.read(setting.admin().postJson(POLICIES, "{\"name\":\"reports-" + newName()
                    + "\",\"description\":\"\",\"abilities\":[" + list + "]}").body(), "$.data.id");
            give(setting.admin(), person.member(), policy);
        }
        return person;
    }

    /** The choices of a definition: the average of the score label by plant, approved, between 0 and 100. */
    protected static String choices(String aggregate, Integer scale, String title) {
        return "{\"formatVersion\":1,\"dimensions\":[\"PLANT\"],\"measures\":[{\"label\":\"" + SCORE_LABEL + "\""
                + (aggregate == null ? "" : ",\"aggregate\":\"" + aggregate + "\"")
                + (scale == null ? "" : ",\"scale\":" + scale)
                + (title == null ? "" : ",\"title\":\"" + title + "\"")
                + "}],\"conditions\":{\"valueFrom\":\"0\",\"valueTo\":\"100\"}}";
    }

    /** The same choices with calculated measures added, one for each formula (no title). */
    protected static String withCalculated(String choices, String... formulas) {
        StringBuilder list = new StringBuilder();
        for (String formula : formulas) {
            list.append(list.length() == 0 ? "" : ",").append("{\"formula\":\"").append(formula).append("\"}");
        }
        return choices.substring(0, choices.length() - 1) + ",\"calculated\":[" + list + "]}";
    }

    /** What the tile says for a month: the plant to whether its score is below the limit in force now. */
    protected static Map<String, Boolean> tileBelowLimit(TestBrowser browser, String month) {
        Response answer = browser.postJson(HOME, "{\"month\":\"" + month + "\"}");
        assertThat(answer.status()).as(answer.body()).isEqualTo(200);
        Map<String, Boolean> flags = new TreeMap<>();
        try {
            List<Map<String, Object>> plants = JsonPath.read(answer.body(), "$.data.charts.scoresByPlant");
            for (Map<String, Object> plant : plants) {
                if (plant.get("score") != null) {
                    flags.put((String) plant.get("plant"), (Boolean) plant.get("belowCurrentLimit"));
                }
            }
        } catch (com.jayway.jsonpath.PathNotFoundException left) {
            return flags;
        }
        return flags;
    }

    /** The limit of the score that the tile states, in percent points. */
    protected static BigDecimal tileLimit(TestBrowser browser, String month) {
        Response answer = browser.postJson(HOME, "{\"month\":\"" + month + "\"}");
        assertThat(answer.status()).as(answer.body()).isEqualTo(200);
        return new BigDecimal(JsonPath.read(answer.body(), "$.data.legend.limit").toString());
    }

    protected static String request(String name, String scope, String choices, Long version) {
        return "{\"name\":\"" + name + "\",\"scope\":\"" + scope + "\",\"definition\":" + choices
                + (version == null ? "" : ",\"version\":" + version) + "}";
    }

    /** Saves the definition and answers its identifier. */
    protected static String save(TestBrowser browser, String template, String name, String scope, String choices) {
        Response made = browser.postJson(definitionsOf(template), request(name, scope, choices, null));
        assertThat(made.status()).as(made.body()).isEqualTo(201);
        return JsonPath.read(made.body(), "$.data.id");
    }

    protected static long versionOf(TestBrowser browser, String id) {
        Response read = browser.get(definition(id));
        assertThat(read.status()).as(read.body()).isEqualTo(200);
        return ((Number) JsonPath.read(read.body(), "$.data.version")).longValue();
    }

    /** The overrides of a run that ask for one month. */
    protected static String inMonth(String month) {
        return "{\"conditions\":{\"fromMonth\":\"" + month + "\",\"toMonth\":\"" + month + "\"}}";
    }

    /** What a run by definition says by plant, rounded as the tile rounds; null when the run is not found. */
    protected static Map<String, BigDecimal> byPlant(Response answer) {
        if (answer.status() == 404) {
            return null;
        }
        assertThat(answer.status()).as(answer.body()).isEqualTo(200);
        Map<String, BigDecimal> scores = new TreeMap<>();
        List<List<String>> rows = JsonPath.read(answer.body(), "$.data.result.rows");
        for (List<String> row : rows) {
            if (row.get(1) != null) {
                scores.put(row.get(0), new BigDecimal(row.get(1)).setScale(2, RoundingMode.HALF_UP));
            }
        }
        return scores;
    }

    protected static Map<String, BigDecimal> sortedCopy(Map<String, BigDecimal> scores) {
        return scores == null ? null : new TreeMap<>(scores);
    }

    protected static Map<String, BigDecimal> expectedScores(String... pairs) {
        Map<String, BigDecimal> scores = new LinkedHashMap<>();
        for (int index = 0; index < pairs.length; index += 2) {
            scores.put(pairs[index], new BigDecimal(pairs[index + 1]).setScale(2));
        }
        return new TreeMap<>(scores);
    }

    /** The codes under {@code fields.code} of a refusal. */
    protected static List<String> codes(Response refused) {
        assertThat(refused.status()).as(refused.body()).isEqualTo(400);
        return JsonPath.read(refused.body(), "$.error.fields.code");
    }
}
