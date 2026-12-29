package app.platform.inspection.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.inspection.internal.ReportChartStages.Column;
import app.platform.inspection.internal.ReportDefinitionViews.ReportChartKindsView;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionChart;
import app.platform.inspection.internal.ReportStages.Refusal;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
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
 * The chart part of a saved report (R2, ADR-0314), held to the hostile corpus {@code reports/hostile-charts.txt}: every
 * refusal code has a line, every refusal begins at {@code definition.chart} and no text a line typed may come back in
 * the answer. No database. The registry is held to its own list of eight kinds.
 */
class ReportChartStagesTest {

    private static final String CORPUS = "/reports/hostile-charts.txt";
    private static final List<Column> DEFAULT_COLUMNS = List.of(new Column("PLANT", true), new Column("MONTH", true),
            new Column("m0", false), new Column("m1", false));

    private record Line(String code, String reason, String spec) {
    }

    private record Spec(ReportDefinitionChart chart, List<Column> columns) {
    }

    private static Spec spec(String text) {
        Map<String, String> values = new LinkedHashMap<>();
        Map<String, Integer> colours = new LinkedHashMap<>();
        Map<String, String> renames = new LinkedHashMap<>();
        for (String part : text.split(";")) {
            String[] pair = part.trim().split("=", 2);
            if (pair.length < 2) {
                continue;
            }
            if ("colour".equals(pair[0])) {
                String[] two = pair[1].split(":");
                colours.put(two[0], Integer.valueOf(two[1]));
            } else if ("rename".equals(pair[0])) {
                String[] two = pair[1].split(":", 2);
                renames.put(two[0], words(two[1]));
            } else {
                values.put(pair[0], pair[1]);
            }
        }
        List<Column> columns = DEFAULT_COLUMNS;
        if (values.containsKey("cols")) {
            columns = Arrays.stream(values.get("cols").split(",")).map(one -> new Column(one.split(":")[0],
                    "D".equals(one.split(":")[1]))).toList();
        }
        ReportDefinitionChart chart = new ReportDefinitionChart(none(values.get("kind")), words(values.get("title")),
                words(values.get("subtitle")), words(values.get("xtitle")), words(values.get("ytitle")),
                none(values.get("axis")), none(values.get("split")), list(values.get("bars")),
                list(values.get("lines")), none(values.get("target")), none(values.get("value")), colours,
                values.containsKey("decimals") ? Integer.valueOf(values.get("decimals")) : null,
                none(values.get("compare")), none(values.get("whole")), none(values.get("extra")),
                list(values.get("bands")), none(values.get("mark")), renames);
        return new Spec(chart, columns);
    }

    private static String none(String value) {
        return value == null || "NONE".equals(value) ? null : value;
    }

    private static List<String> list(String value) {
        return value == null ? List.of() : Arrays.asList(value.split(","));
    }

    private static String words(String value) {
        if (value == null) {
            return null;
        }
        return switch (value) {
            case "EMPTY" -> "";
            case "LONG" -> "t".repeat(ReportChartKinds.MAX_TEXT_CHARS + 1);
            case "CONTROL" -> "a\u0007b";
            case "SPACE" -> " Hidden";
            case "BIDI" -> "a\u202Eb";
            default -> value;
        };
    }

    private static List<Line> corpus() throws IOException {
        List<Line> lines = new ArrayList<>();
        try (InputStream stream = ReportChartStagesTest.class.getResourceAsStream(CORPUS);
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
    void everyHostileChartIsRefusedWithItsCodeAtTheChartAndRepeatsNothingTyped(String name, Line line) {
        Spec spec = spec(line.spec());

        List<Refusal> problems = ReportChartStages.check(spec.chart(), spec.columns());

        assertThat(problems.stream().map(Refusal::code)).as(name).contains(line.code());
        assertThat(problems.stream().map(Refusal::place)).allMatch(place -> place.startsWith("definition.chart."));
        assertThat(problems.toString()).as(name + " does not repeat what was typed").doesNotContain("Hidden")
                .doesNotContain("tttt").doesNotContain("SOMETHING");
    }

    @Test
    void everyCodeTheChartStagesCanGiveHasALineInTheCorpus() throws IOException {
        String source = Files.readString(
                Path.of("src/main/java/app/platform/inspection/internal/ReportChartStages.java"));
        Set<String> inSource = new TreeSet<>();
        Matcher matcher = Pattern.compile("refusal\\(\"([a-z_]+)\"").matcher(source);
        while (matcher.find()) {
            inSource.add(matcher.group(1));
        }
        Set<String> inCorpus = new TreeSet<>(corpus().stream().map(Line::code).toList());

        assertThat(inSource).isNotEmpty();
        assertThat(inCorpus).containsAll(inSource);
        assertThat(inSource).containsAll(inCorpus);
    }

    @Test
    void aChartWithNothingToDrawHasNoProblem() {
        assertThat(ReportChartStages.check(null, DEFAULT_COLUMNS)).isEmpty();
    }

    @Test
    void aGoodChartOfEveryKindPasses() {
        List<Column> two = List.of(new Column("PLANT", true), new Column("MONTH", true), new Column("m0", false),
                new Column("m1", false));
        Map<String, Integer> colours = Map.of("m0", 2, "m1", 6);

        assertThat(ReportChartStages.check(new ReportDefinitionChart("ACTUAL_VS_TARGET", "Score", "by month", "Month",
                "Percent", "MONTH", "PLANT", List.of("m0"), List.of(), "m1", null, colours, 1), two)).isEmpty();
        assertThat(ReportChartStages.check(new ReportDefinitionChart("ACTUAL_VS_TARGET", null, null, null, null,
                "MONTH", null, List.of("m0"), List.of(), "m1", null, null, null),
                List.of(new Column("MONTH", true), new Column("m0", false), new Column("m1", false)))).isEmpty();
        assertThat(ReportChartStages.check(new ReportDefinitionChart("BAR", null, null, null, null, "MONTH", null,
                List.of("m0", "m1"), List.of(), null, null, null, 0), two.subList(1, 4))).isEmpty();
        assertThat(ReportChartStages.check(new ReportDefinitionChart("LINE", null, null, null, null, "MONTH",
                "PLANT", List.of(), List.of("m0"), null, null, null, null), two)).isEmpty();
        assertThat(ReportChartStages.check(new ReportDefinitionChart("STACKED_BAR", null, null, null, null, "MONTH",
                "PLANT", List.of("m0"), List.of(), null, null, null, null), two.subList(0, 3))).isEmpty();
        assertThat(ReportChartStages.check(new ReportDefinitionChart("NUMBER_TILE", null, null, null, null, null,
                null, List.of(), List.of(), null, "m0", null, null), List.of(new Column("m0", false)))).isEmpty();
        assertThat(ReportChartStages.check(new ReportDefinitionChart("BAR_OR_LINE", "Score", null, null, null, "MONTH",
                "PLANT", List.of("m0"), List.of(), null, null, null, 2), two.subList(0, 3))).isEmpty();
        assertThat(ReportChartStages.check(new ReportDefinitionChart("HEAT_MAP", "Score", null, null, null, "MONTH",
                "PLANT", List.of(), List.of(), null, "m0", null, 1, null, null, null, List.of("85", "90")),
                two.subList(0, 3))).isEmpty();
        assertThat(ReportChartStages.check(new ReportDefinitionChart("HEAT_MAP", null, null, null, null, "MONTH",
                "PLANT", List.of(), List.of(), null, "m0", null, null), two.subList(0, 3))).isEmpty();
        assertThat(ReportChartStages.check(new ReportDefinitionChart("HEAT_MAP", "Score", null, null, null, "MONTH",
                "PLANT", List.of(), List.of(), null, "m0", null, null, null, null, null, List.of("85"), "PLAN"),
                List.of(new Column("PLANT", true), new Column("MONTH", true), new Column("PLAN", true),
                        new Column("m0", false)))).isEmpty();
        assertThat(ReportChartStages.check(new ReportDefinitionChart("TABLE", "All", null, null, null, null, null,
                List.of(), List.of(), null, null, null, null), two)).isEmpty();
        assertThat(ReportChartStages.check(new ReportDefinitionChart("TABLE", null, null, null, null, null, null,
                List.of(), List.of(), null, null, null, null), List.of())).isEmpty();
    }

    @Test
    void theRegistryHoldsTheEightKindsOfTheReleaseAndTheBoundsOfADescription() {
        ReportChartKindsView view = ReportChartKinds.view();

        assertThat(view.kinds()).extracting(ReportDefinitionViews.ReportChartKindView::key).containsExactly(
                "ACTUAL_VS_TARGET", "BAR", "LINE", "BAR_OR_LINE", "STACKED_BAR", "HEAT_MAP", "NUMBER_TILE", "TABLE");
        assertThat(view.families()).extracting(ReportDefinitionViews.ReportChartFamilyView::key)
                .containsExactly("BAR", "MAPS", "LINE", "COMBO", "PIE", "OTHER");
        assertThat(view.kinds()).allSatisfy(kind -> assertThat(view.families())
                .extracting(ReportDefinitionViews.ReportChartFamilyView::key).contains(kind.family()));
        assertThat(view.kinds()).filteredOn(kind -> "PIE".equals(kind.family())).isEmpty();
        assertThat(view.kinds()).filteredOn(kind -> "BAR".equals(kind.family()))
                .extracting(ReportDefinitionViews.ReportChartKindView::key).containsExactly("BAR", "STACKED_BAR");
        assertThat(view.seriesColours()).isEqualTo(6);
        assertThat(view.maxTextChars()).isEqualTo(120);
        assertThat(view.maxDecimals()).isEqualTo(4);
        assertThat(view.kinds()).allSatisfy(kind -> {
            assertThat(kind.minDimensions()).isLessThanOrEqualTo(kind.maxDimensions());
            assertThat(kind.minMeasures()).isLessThanOrEqualTo(kind.maxMeasures());
        });
    }

    @Test
    void aChartThatRenamesColumnsOfTheReportPasses() {
        List<Column> columns = List.of(new Column("PLANT", true), new Column("MONTH", true), new Column("m0", false));

        assertThat(ReportChartStages.check(new ReportDefinitionChart("BAR", null, null, null, null, "MONTH", "PLANT",
                List.of("m0"), List.of(), null, null, null, null, null, null, null, null, null,
                Map.of("PLANT", "Site", "m0", "Score of the month")), columns)).isEmpty();
    }

    @Test
    void theChartPrintsItsKindAndNoText() {
        ReportDefinitionChart chart = new ReportDefinitionChart("BAR", "Secret title", null, null, null, null, null,
                List.of(), List.of(), null, null, null, null);

        assertThat(chart.toString()).isEqualTo("ReportDefinitionChart[BAR]");
    }
}
