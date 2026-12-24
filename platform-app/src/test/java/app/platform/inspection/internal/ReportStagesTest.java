package app.platform.inspection.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.inspection.internal.ReportStages.Checked;
import app.platform.inspection.internal.ReportStages.Facts;
import app.platform.inspection.internal.ReportStages.Family;
import app.platform.inspection.internal.ReportStages.Outcome;
import app.platform.inspection.internal.ReportStages.Refusal;
import app.platform.sheets.FillValueReports.Aggregate;
import app.platform.sheets.FillValueReports.Dimension;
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
 * The stages of a report question (R1, ADR-0308) held to the hostile corpus {@code reports/hostile-queries.txt}: every
 * refusal the stages can give has at least one line, each line must be refused with the code it names, and nothing the
 * line typed may come back in the answer. No database. The pattern of {@code SheetHostileCorpusTest}.
 *
 * <p>The test can fail: loosen a stage and the line that depended on it is accepted; add a code without a line and the
 * coverage test fails.
 */
class ReportStagesTest {

    private static final String CORPUS = "/reports/hostile-queries.txt";
    private static final ReportProperties LIMITS = ReportProperties.standard();

    private record Line(String code, String reason, String spec) {
    }

    private static Family family(String id, String kind, Aggregate own) {
        return new Family(id, List.of(id), "name" + id, "Display " + id, kind, true, own);
    }

    /** The template of the corpus; a fact word changes what the person may read or how many labels there are. */
    private static Facts facts(String word) {
        Map<String, Family> families = new LinkedHashMap<>();
        families.put("lbl00001", family("lbl00001", "CELL", Aggregate.SUM));
        families.put("lbl00002", family("lbl00002", "SERIES", Aggregate.AVERAGE));
        families.put("lbl00003", family("lbl00003", "LIST", null));
        families.put("lbl00004", family("lbl00004", "CELL", Aggregate.LATEST));
        if ("manylabels".equals(word)) {
            for (int index = 10; index < 70; index++) {
                String id = "lbl000" + index;
                families.put(id, family(id, "CELL", Aggregate.SUM));
            }
        }
        Set<String> readable = new TreeSet<>(Set.of(Fills.PLANT, Fills.PERIOD, Fills.STATUS));
        switch (word == null ? "" : word) {
            case "noplant" -> readable.remove(Fills.PLANT);
            case "noperiod" -> readable.remove(Fills.PERIOD);
            case "nostatus" -> readable.remove(Fills.STATUS);
            default -> { }
        }
        return new Facts(families, readable);
    }

    /** Reads a spec of the corpus into a question. */
    static ReportQuery query(String spec) {
        String kind = null;
        List<String> dimensions = new ArrayList<>();
        List<ReportQuery.ReportMeasure> measures = new ArrayList<>();
        List<String> plants = new ArrayList<>();
        String from = null;
        String to = null;
        List<String> years = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        List<Integer> revisions = new ArrayList<>();
        List<String> points = new ArrayList<>();
        List<String> statuses = new ArrayList<>();
        String valueFrom = null;
        String valueTo = null;
        List<ReportQuery.ReportSort> sort = new ArrayList<>();
        Integer page = null;
        String cursor = null;
        for (String part : spec.split(";")) {
            String[] pair = part.trim().split("=", 2);
            if (pair.length < 2) {
                continue;
            }
            String value = pair[1];
            switch (pair[0]) {
                case "kind" -> kind = value;
                case "dims" -> dimensions.addAll(List.of(value.split(",")));
                case "measure" -> {
                    String[] three = value.split(":", -1);
                    measures.add(new ReportQuery.ReportMeasure(blank(three[0]), blank(three[1]), blank(three[2]),
                            three.length > 3 ? Integer.valueOf(three[3]) : null));
                }
                case "plants" -> {
                    if ("MANY".equals(value)) {
                        for (int index = 0; index < 101; index++) {
                            plants.add("plant-" + index);
                        }
                    } else {
                        plants.addAll(List.of(value.split(",")));
                    }
                }
                case "from" -> from = value;
                case "to" -> to = value;
                case "years" -> years.addAll(List.of(value.split(",")));
                case "labels" -> labels.addAll(List.of(value.split(",")));
                case "revisions" -> revisions.add(Integer.valueOf(value));
                case "points" -> points.add("EMPTY".equals(value) ? "" : value);
                case "statuses" -> statuses.addAll(List.of(value.split(",")));
                case "valueFrom" -> valueFrom = value;
                case "valueTo" -> valueTo = value;
                case "sort" -> sort.add(value.endsWith(":desc")
                        ? new ReportQuery.ReportSort(value.substring(0, value.length() - 5), true)
                        : new ReportQuery.ReportSort(value, false));
                case "page" -> page = Integer.valueOf(value);
                case "cursor" -> cursor = "other".equals(value)
                        ? new ReportCursor("0000000000000000", 0, List.of()).encode() : value;
                case "facts" -> { }
                default -> throw new IllegalArgumentException("Unknown key in the corpus: " + pair[0]);
            }
        }
        return new ReportQuery(kind, dimensions, measures,
                new ReportQuery.ReportFilters(plants, from, to, years, labels, revisions, points, statuses, valueFrom,
                        valueTo), sort, page, cursor);
    }

    private static String blank(String text) {
        return text.isEmpty() ? null : text;
    }

    private static String factsOf(String spec) {
        Matcher matcher = Pattern.compile("facts=([a-z]+)").matcher(spec);
        return matcher.find() ? matcher.group(1) : null;
    }

    private static List<Line> corpus() throws IOException {
        List<Line> lines = new ArrayList<>();
        try (InputStream stream = ReportStagesTest.class.getResourceAsStream(CORPUS);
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
    void everyHostileQueryIsRefusedWithItsCodeAndRepeatsNothingTyped(String name, Line line) {
        ReportQuery query = query(line.spec());

        Outcome outcome = ReportStages.check(query, facts(factsOf(line.spec())), LIMITS);

        assertThat(outcome.checked()).as(name).isNull();
        assertThat(outcome.problems().stream().map(Refusal::code)).as(name).contains(line.code());
        String answer = outcome.problems().toString();
        for (String typed : List.of("x'y", "12abc", "garbage", "MEDIAN", "SECRET", "MIDDLE", "PIVOT", "lbl99999",
                "1234567890123456789012345678901")) {
            assertThat(answer).as(name + " does not repeat what was typed").doesNotContain(typed);
        }
    }

    @Test
    void everyCodeTheStagesCanGiveHasALineInTheCorpus() throws IOException {
        String source = Files.readString(Path.of("src/main/java/app/platform/inspection/internal/ReportStages.java"));
        Set<String> inSource = new TreeSet<>();
        Matcher matcher = Pattern.compile("new Refusal\\(\"([a-z_]+)\"").matcher(source);
        Matcher refused = Pattern.compile("refused\\(\"([a-z_]+)\"").matcher(source);
        while (matcher.find()) {
            inSource.add(matcher.group(1));
        }
        while (refused.find()) {
            inSource.add(refused.group(1));
        }
        Set<String> inCorpus = new TreeSet<>(corpus().stream().map(Line::code).toList());

        assertThat(inSource).isNotEmpty();
        assertThat(inCorpus).containsAll(inSource);
        assertThat(inSource).containsAll(inCorpus);
    }

    @Test
    void theFirstStageThatFindsProblemsAnswersAlone() {
        // A shape problem (no total) and a field problem (a dimension that is not there): only the shape is answered.
        ReportQuery both = query("dims=SECRET");

        Outcome outcome = ReportStages.check(both, facts(null), LIMITS);

        assertThat(outcome.problems().stream().map(Refusal::code)).containsExactly("no_measure");
    }

    @Test
    void aGoodQuestionIsSettledInTheEnginesOwnTerms() {
        ReportQuery good = query("dims=PLANT,MONTH; measure=lbl00001::; measure=lbl00002:TARGET:LARGEST; "
                + "plants=plant-01,plant-02; from=2026-01; to=2026-12; years=FY2026; revisions=2; "
                + "valueFrom=0; valueTo=100; sort=m0:desc; page=25");

        Outcome outcome = ReportStages.check(good, facts(null), LIMITS);

        assertThat(outcome.problems()).isEmpty();
        Checked checked = outcome.checked();
        assertThat(checked.dimensions()).containsExactly(Dimension.CONTEXT, Dimension.MONTH);
        assertThat(checked.totals().get(0).aggregate()).as("the way of the label's details").isEqualTo(Aggregate.SUM);
        assertThat(checked.totals().get(1).aggregate()).isEqualTo(Aggregate.LARGEST);
        assertThat(checked.from().toString()).isEqualTo("2026-01-01");
        assertThat(checked.before().toString()).as("the month after the last").isEqualTo("2027-01-01");
        assertThat(checked.years()).containsExactly(2026);
        assertThat(checked.pageSize()).isEqualTo(25);
        assertThat(checked.statuses()).as("none chosen: the platform's own approved-only applies").isEmpty();
        assertThat(checked.families().stream().map(Family::root)).containsExactly("lbl00001", "lbl00002");
    }

    @Test
    void aCursorIsGoodOnlyForTheQuestionThatMadeIt() {
        ReportQuery first = query("dims=PLANT; measure=lbl00001::SUM");
        Checked checked = ReportStages.check(first, facts(null), LIMITS).checked();
        String cursor = new ReportCursor(checked.signature(), 100, List.of("plant-01")).encode();

        Outcome same = ReportStages.check(withCursor(first, cursor), facts(null), LIMITS);
        Outcome other = ReportStages.check(withCursor(query("dims=PLANT; measure=lbl00001::AVERAGE"), cursor),
                facts(null), LIMITS);

        assertThat(same.problems()).isEmpty();
        assertThat(same.checked().cursor().returned()).isEqualTo(100);
        assertThat(other.problems().stream().map(Refusal::code)).containsExactly("cursor_other_question");
    }

    @Test
    void theOrderOfTheNamesOfAConditionDoesNotChangeTheQuestion() {
        String one = ReportStages.check(query("measure=lbl00001::SUM; plants=b,a; revisions=2; labels=lbl00002,"
                + "lbl00001"), facts(null), LIMITS).checked().signature();
        String two = ReportStages.check(query("measure=lbl00001::SUM; plants=a,b; revisions=2; labels=lbl00001,"
                + "lbl00002"), facts(null), LIMITS).checked().signature();

        assertThat(one).isEqualTo(two);
    }

    @Test
    void theStagesAreTheOnesOfTheRecordQueryEngineInTheSameOrder() {
        assertThat(ReportStages.STAGES).containsExactly("shape", "fields", "operators and values", "record security",
                "plan", "statement", "execution");
    }

    private static ReportQuery withCursor(ReportQuery query, String cursor) {
        return new ReportQuery(query.kind(), query.dimensions(), query.measures(), query.filters(), query.sort(),
                query.pageSize(), cursor);
    }
}
