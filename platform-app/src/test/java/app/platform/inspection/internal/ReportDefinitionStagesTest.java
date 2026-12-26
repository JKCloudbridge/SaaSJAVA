package app.platform.inspection.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionBody;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionCalculated;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionMeasure;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionRun;
import app.platform.inspection.internal.ReportQuery.ReportFilters;
import app.platform.inspection.internal.ReportQuery.ReportSort;
import app.platform.inspection.internal.ReportStages.Facts;
import app.platform.inspection.internal.ReportStages.Family;
import app.platform.inspection.internal.ReportStages.Refusal;
import app.platform.sheets.FillValueReports.Aggregate;
import app.platform.sheets.MeasureFormulas;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The own shape of a saved definition and the way it becomes a question (R1C, ADR-0309), held to the hostile corpus
 * {@code reports/hostile-definitions.txt}: every refusal code has a line, and no text a line typed may come back in the
 * answer. A definition then passes the very stages of a question; this test shows the two meet and that a problem is
 * named in the words of the definition. No database. The pattern of {@code ReportStagesTest}.
 */
class ReportDefinitionStagesTest {

    private static final String CORPUS = "/reports/hostile-definitions.txt";
    private static final ReportProperties LIMITS = ReportProperties.standard();
    private static final MeasureFormulas FORMULAS = MeasureFormulas.create();

    private record Line(String code, String reason, String spec) {
    }

    /** What a corpus line asks for, before it is a request. */
    private record Spec(String name, String scope, ReportDefinitionBody body) {
    }

    private static Spec spec(String text) {
        String name = "Mine";
        String scope = "PERSONAL";
        Integer format = null;
        boolean noBody = false;
        List<ReportDefinitionMeasure> measures = new ArrayList<>();
        List<String> dimensions = new ArrayList<>();
        List<ReportSort> sort = new ArrayList<>();
        List<ReportDefinitionCalculated> calculated = new ArrayList<>();
        ReportDefinitionViews.ReportDefinitionDataset dataset = null;
        boolean objectQuestion = false;
        boolean approvalQuestion = false;
        ReportDefinitionViews.ReportDefinitionJoin join = null;
        for (String part : text.split(";")) {
            String[] pair = part.trim().split("=", 2);
            if (pair.length < 2) {
                continue;
            }
            String value = pair[1];
            switch (pair[0]) {
                case "name" -> name = switch (value) {
                    case "EMPTY" -> "";
                    case "LONG" -> "x".repeat(81);
                    case "CONTROL" -> "a\u0007b";
                    default -> value;
                };
                case "scope" -> scope = "NONE".equals(value) ? null : value;
                case "format" -> format = "NONE".equals(value) ? null : Integer.valueOf(value);
                case "body" -> noBody = "NONE".equals(value);
                case "measure" -> measures.add("NULL".equals(value) ? null : measure(value));
                case "dim" -> dimensions.add("NULL".equals(value) ? null : value);
                case "sort" -> sort.add("NULL".equals(value) ? null : new ReportSort(value, false));
                case "calc" -> calculated.add("NULL".equals(value) ? null : calculation(value));
                case "dataset" -> {
                    String[] two = value.split(":", 2);
                    dataset = new ReportDefinitionViews.ReportDefinitionDataset(two[0], two.length < 2 ? null : two[1]);
                }
                case "join" -> {
                    String[] two = value.split(":", 2);
                    List<ReportDefinitionMeasure> added = new ArrayList<>();
                    for (int count = 0; count < Integer.parseInt(two[1]); count++) {
                        added.add(new ReportDefinitionMeasure("lbl0000" + (2 + count), null, "SUM", null, null));
                    }
                    join = new ReportDefinitionViews.ReportDefinitionJoin("BAD".equals(two[0]) ? "not-an-id"
                            : "00000000-0000-0000-0000-000000000001", added);
                }
                case "objq" -> objectQuestion = true;
                case "appq" -> approvalQuestion = true;
                case "calcs" -> {
                    for (int count = 0; count < Integer.parseInt(value); count++) {
                        calculated.add(new ReportDefinitionCalculated("@{m0}+" + count, null));
                    }
                }
                default -> throw new IllegalArgumentException("Unknown key in the corpus: " + pair[0]);
            }
        }
        ReportDefinitionBody body = noBody ? null
                : new ReportDefinitionBody(format, dimensions, measures, calculated, null, sort, dataset,
                        objectQuestion ? new ReportDefinitionViews.ReportDefinitionObjectQuestion(null, null, null,
                                null) : null,
                        approvalQuestion ? new ReportDefinitionViews.ReportDefinitionApprovalQuestion(null, null,
                                null) : null, null, null, join);
        return new Spec(name, scope, body);
    }

    /** A calculated measure of a corpus line: the formula, then {@code @@} and the title when there is one. */
    private static ReportDefinitionCalculated calculation(String value) {
        String[] two = value.split("@@", 2);
        String title = two.length < 2 ? null : switch (two[1]) {
            case "EMPTY" -> "";
            case "LONG" -> "t".repeat(81);
            case "CONTROL" -> "a\u0007b";
            default -> two[1].replace("%20", " ");
        };
        return new ReportDefinitionCalculated(two[0], title);
    }

    private static ReportDefinitionMeasure measure(String value) {
        String[] five = value.split(":", -1);
        String title = switch (five[4]) {
            case "" -> null;
            case "EMPTY" -> "";
            case "LONG" -> "t".repeat(81);
            case "CONTROL" -> "a\u0007b";
            default -> five[4].replace("%20", " ");
        };
        return new ReportDefinitionMeasure(blank(five[0]), blank(five[1]), blank(five[2]),
                blank(five[3]) == null ? null : Integer.valueOf(five[3]), title);
    }

    private static String blank(String text) {
        return text.isEmpty() ? null : text;
    }

    private static List<Line> corpus() throws IOException {
        List<Line> lines = new ArrayList<>();
        try (InputStream stream = ReportDefinitionStagesTest.class.getResourceAsStream(CORPUS);
                BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String text;
            while ((text = reader.readLine()) != null) {
                if (text.isBlank() || text.startsWith("#")) {
                    continue;
                }
                String[] parts = text.split(" \\| ", 3);
                lines.add(new Line(parts[0].trim(), parts[1].trim(), parts[2].trim()));
            }
        }
        return lines;
    }

    static Stream<Arguments> lines() throws IOException {
        return corpus().stream().map(line -> Arguments.of(line.code() + " | " + line.reason(), line));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("lines")
    void everyHostileDefinitionIsRefusedWithItsCodeAndRepeatsNothingTyped(String name, Line line) {
        Spec spec = spec(line.spec());

        List<Refusal> problems = ReportDefinitionStages.shape(spec.name(), spec.scope(), spec.body(), LIMITS,
                FORMULAS);

        assertThat(problems.stream().map(Refusal::code)).as(name).contains(line.code());
        String answer = problems.toString();
        for (String typed : List.of("Mine", "Hidden", "xxxxxxxx", "tttttttt", "lbl00001")) {
            assertThat(answer).as(name + " does not repeat what was typed").doesNotContain(typed);
        }
    }

    @Test
    void everyCodeTheShapeCanGiveHasALineInTheCorpus() throws IOException {
        String source = Files.readString(
                Path.of("src/main/java/app/platform/inspection/internal/ReportDefinitionStages.java"));
        Set<String> inSource = new TreeSet<>();
        Matcher matcher = Pattern.compile("new Refusal\\(\"([a-z_]+)\"").matcher(source);
        while (matcher.find()) {
            inSource.add(matcher.group(1));
        }
        Set<String> inCorpus = new TreeSet<>(corpus().stream().map(Line::code).toList());

        assertThat(inSource).isNotEmpty();
        assertThat(inCorpus).containsAll(inSource);
        assertThat(inSource).containsAll(inCorpus);
    }

    @Test
    void aGoodDefinitionHasNoProblemInItsOwnShape() {
        ReportDefinitionBody body = good();

        assertThat(ReportDefinitionStages.shape("Score by plant", "SHARED", body, LIMITS, FORMULAS)).isEmpty();
        assertThat(ReportDefinitionStages.shape("  Score by plant  ", "PERSONAL", body, LIMITS, FORMULAS)).isEmpty();
    }

    private static ReportDefinitionBody good() {
        return new ReportDefinitionBody(1, List.of("PLANT"),
                List.of(new ReportDefinitionMeasure("lbl00001", null, "AVERAGE", 100, "Score"),
                        new ReportDefinitionMeasure("lbl00002", "TARGET", null, null, null)),
                new ReportFilters(List.of("plant-01"), "2026-01", "2026-03", null, null, null, null, null, null, null),
                List.of(new ReportSort("m0", true)));
    }

    @Test
    void aDefinitionBecomesTheQuestionWrittenOut() {
        ReportQuery query = ReportDefinitionStages.query(good());

        assertThat(query.kind()).isEqualTo("TOTALS");
        assertThat(query.dimensions()).containsExactly("PLANT");
        assertThat(query.measures()).hasSize(2);
        assertThat(query.measures().get(0).label()).isEqualTo("lbl00001");
        assertThat(query.measures().get(0).aggregate()).isEqualTo("AVERAGE");
        assertThat(query.measures().get(0).scale()).isEqualTo(100);
        assertThat(query.measures().get(1).part()).isEqualTo("TARGET");
        assertThat(query.filters().plants()).containsExactly("plant-01");
        assertThat(query.filters().fromMonth()).isEqualTo("2026-01");
        assertThat(query.sort()).hasSize(1);
        assertThat(query.pageSize()).isNull();
        assertThat(query.cursor()).isNull();
    }

    @Test
    void aGoodDefinitionPassesTheStagesOfAQuestionAndABadOneIsNamedInItsOwnWords() {
        Facts facts = facts();

        assertThat(ReportStages.check(ReportDefinitionStages.query(good()), facts, LIMITS).problems()).isEmpty();

        ReportDefinitionBody gone = new ReportDefinitionBody(1, List.of("PLANT"),
                List.of(new ReportDefinitionMeasure("lbl99999", null, "SUM", null, null)),
                new ReportFilters(List.of("x'y"), null, null, null, null, null, null, null, null, null), List.of());
        List<Refusal> problems = ReportStages.check(ReportDefinitionStages.query(gone), facts, LIMITS).problems();

        assertThat(problems.stream().map(Refusal::code)).contains("unknown_label");
        List<Refusal> inWords = ReportDefinitionStages.inDefinitionWords(problems);
        assertThat(inWords.stream().map(Refusal::place)).contains("definition.measures[0].label");
        assertThat(inWords.toString()).doesNotContain("x'y").doesNotContain("lbl99999");
    }

    @Test
    void aProblemOfAQuestionIsPlacedInTheWordsOfTheDefinition() {
        assertThat(ReportDefinitionStages.place("measures[2].scale")).isEqualTo("definition.measures[2].scale");
        assertThat(ReportDefinitionStages.place("dimensions[0]")).isEqualTo("definition.dimensions[0]");
        assertThat(ReportDefinitionStages.place("sort[1]")).isEqualTo("definition.sort[1]");
        assertThat(ReportDefinitionStages.place("filters")).isEqualTo("definition.conditions");
        assertThat(ReportDefinitionStages.place("filters.plants[3]")).isEqualTo("definition.conditions.plants[3]");
        assertThat(ReportDefinitionStages.place("filters.fromMonth")).isEqualTo("definition.conditions.fromMonth");
        // The page and the place to continue from belong to the run, not to the definition.
        assertThat(ReportDefinitionStages.place("cursor")).isEqualTo("cursor");
        assertThat(ReportDefinitionStages.place("pageSize")).isEqualTo("pageSize");
    }

    @Test
    void aRunLaysItsConditionsOverTheDefinitionsOneByOne() {
        ReportFilters over = new ReportFilters(List.of("plant-02"), null, "2026-06", null, null, null, null, null,
                null, null);

        ReportQuery query = ReportDefinitionStages.query(good(), new ReportDefinitionRun(over, null, 25, "abc"));

        assertThat(query.filters().plants()).containsExactly("plant-02");
        assertThat(query.filters().fromMonth()).as("not named, so the definition's own").isEqualTo("2026-01");
        assertThat(query.filters().toMonth()).isEqualTo("2026-06");
        assertThat(query.pageSize()).isEqualTo(25);
        assertThat(query.cursor()).isEqualTo("abc");
        assertThat(query.dimensions()).containsExactly("PLANT");
        assertThat(query.sort()).hasSize(1);
    }

    @Test
    void aRunWithItsOwnGroupingKeepsOnlyTheOrderKeysThatStillExist() {
        ReportDefinitionBody body = new ReportDefinitionBody(1, List.of("PLANT", "MONTH"),
                List.of(new ReportDefinitionMeasure("lbl00001", null, "SUM", null, null)), null,
                List.of(new ReportSort("PLANT", false), new ReportSort("m0", true)));

        ReportQuery query = ReportDefinitionStages.query(body,
                new ReportDefinitionRun(null, List.of("MONTH"), null, null));

        assertThat(query.dimensions()).containsExactly("MONTH");
        assertThat(query.sort()).extracting(ReportSort::key).containsExactly("m0");
    }

    @Test
    void aRunThatSaysNothingIsTheDefinition() {
        ReportQuery plain = ReportDefinitionStages.query(good());
        ReportQuery run = ReportDefinitionStages.query(good(), new ReportDefinitionRun(null, null, null, null));

        assertThat(run.dimensions()).isEqualTo(plain.dimensions());
        assertThat(run.measures()).isEqualTo(plain.measures());
        assertThat(run.sort()).isEqualTo(plain.sort());
        assertThat(run.filters().plants()).isEqualTo(plain.filters().plants());
        assertThat(run.filters().fromMonth()).isEqualTo(plain.filters().fromMonth());
    }

    @Test
    void aFormulaThatIsNotAcceptedIsNamedAtItsPlaceWithTheCodeOfTheCalculatorAndRepeatsNothingTyped() {
        ReportDefinitionBody body = new ReportDefinitionBody(1, List.of("PLANT"),
                List.of(new ReportDefinitionMeasure("lbl00001", null, "SUM", null, null)),
                List.of(new ReportDefinitionCalculated("@{m0}+1", null),
                        new ReportDefinitionCalculated("@{m7}+secret-name", null),
                        new ReportDefinitionCalculated("SUMIF(@{m0},\">0\")", null),
                        new ReportDefinitionCalculated("1+1", null)),
                null, List.of());

        List<Refusal> problems = ReportDefinitionStages.shape("Mine", "PERSONAL", body, LIMITS, FORMULAS);

        assertThat(problems.stream().map(Refusal::place)).containsExactly("definition.calculated[1].formula",
                "definition.calculated[2].formula", "definition.calculated[3].formula");
        assertThat(problems.stream().map(Refusal::code)).allMatch(code -> code.matches("[a-z_]+"));
        assertThat(problems.toString()).doesNotContain("secret-name");
    }

    @Test
    void aDefinitionWithGoodCalculatedMeasuresHasNoProblemAndTheirCountIsBounded() {
        ReportDefinitionBody body = new ReportDefinitionBody(1, List.of("PLANT"),
                List.of(new ReportDefinitionMeasure("lbl00001", null, "SUM", null, null),
                        new ReportDefinitionMeasure("lbl00002", null, null, null, null)),
                List.of(new ReportDefinitionCalculated("@{m0}-@{m1}", "Gap"),
                        new ReportDefinitionCalculated("IF(@{m1}=0,0,@{m0}/@{m1})", null)),
                null, List.of(new ReportSort("m0", false)));

        assertThat(ReportDefinitionStages.shape("Mine", "PERSONAL", body, LIMITS, FORMULAS)).isEmpty();
        assertThat(LIMITS.maxCalculated()).isEqualTo(8);
    }

    @Test
    void theRecordsPrintAMarkerAndNothingTyped() {
        assertThat(good().toString()).isEqualTo("ReportDefinitionBody[redacted]");
        assertThat(good().measures().get(0).toString()).isEqualTo("ReportDefinitionMeasure[redacted]");
        assertThat(new ReportDefinitionViews.ReportDefinitionRequest("Secret name", "PERSONAL", good(), 3L).toString())
                .doesNotContain("Secret name");
        assertThat(new ReportDefinitionRun(null, null, null, "cursor-text").toString())
                .doesNotContain("cursor-text");
    }

    private static Facts facts() {
        Map<String, Family> families = new LinkedHashMap<>();
        families.put("lbl00001", new Family("lbl00001", List.of("lbl00001"), "n1", "d1", "CELL", true, Aggregate.SUM));
        families.put("lbl00002", new Family("lbl00002", List.of("lbl00002"), "n2", "d2", "SERIES", true,
                Aggregate.AVERAGE));
        return new Facts(families, Set.of(Fills.PLANT, Fills.PERIOD, Fills.STATUS));
    }
}
