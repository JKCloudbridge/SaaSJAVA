package app.platform.inspection.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardBody;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardFilter;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardTile;
import app.platform.inspection.internal.ReportStages.Refusal;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The shape of a saved dashboard (R3, ADR-0316), held to the hostile corpus {@code reports/hostile-dashboards.txt}:
 * every refusal code has a line, every refusal begins at the name, the scope or the definition, and no text a line
 * typed may come back in the answer. No database.
 */
class DashboardStagesTest {

    private static final String CORPUS = "/reports/hostile-dashboards.txt";
    private static final String GOOD_REPORT = "0190c7a4-3b1e-7d2a-9c11-5f2d9e3a4b60";
    private static final DashboardProperties LIMITS = DashboardProperties.standard();

    private record Line(String code, String reason, String spec) {
    }

    /** A dashboard built from a spec, and the words a line typed (which must never come back). */
    private record Built(String name, String scope, ReportDashboardBody body, List<String> typed) {
    }

    private static String words(String value, List<String> typed) {
        if (value == null || "NONE".equals(value)) {
            return null;
        }
        String text = switch (value) {
            case "EMPTY" -> "";
            case "LONG" -> "t".repeat(500);
            case "CONTROL" -> "a\u0007b";
            case "SPACE" -> " Hidden";
            case "BIDI" -> "a\u202Eb";
            default -> value;
        };
        if (text.length() > 3) {
            typed.add(text);
        }
        return text;
    }

    private static Integer number(String value) {
        return "NONE".equals(value) ? null : Integer.valueOf(value);
    }

    private static ReportDashboardTile tile(String text, List<String> typed) {
        if ("NULL".equals(text)) {
            return null;
        }
        String[] parts = text.split(",");
        String kind = "NONE".equals(parts[1]) ? null : parts[1];
        String report = "REPORT".equals(kind) ? GOOD_REPORT : null;
        String body = "TEXT".equals(kind) ? "Hello" : null;
        String style = "TEXT".equals(kind) ? "HEADING" : null;
        String title = null;
        for (int index = 6; index < parts.length; index++) {
            String[] pair = parts[index].split("=", 2);
            String value = pair[1];
            switch (pair[0]) {
                case "report" -> report = "NONE".equals(value) ? null : "GOOD".equals(value) ? GOOD_REPORT
                        : "BAD".equals(value) ? "not-an-identifier" : value;
                case "text" -> body = words(value, typed);
                case "style" -> style = "NONE".equals(value) ? null : value;
                case "title" -> title = words(value, typed);
                default -> throw new IllegalArgumentException(pair[0]);
            }
        }
        String key = "EMPTY".equals(parts[0]) ? "" : parts[0];
        return new ReportDashboardTile(key, kind, report, body, style, title, number(parts[2]), number(parts[3]),
                number(parts[4]), number(parts[5]));
    }

    private static ReportDashboardFilter filter(String text) {
        String[] parts = text.split(",");
        List<String> plants = new ArrayList<>();
        String from = null;
        String to = null;
        Integer width = null;
        for (int index = 1; index < parts.length; index++) {
            String[] pair = parts[index].split("=", 2);
            switch (pair[0]) {
                case "plants" -> {
                    if ("MANY".equals(pair[1])) {
                        IntStream.range(0, DashboardFilters.MAX_PLANTS + 1).forEach(at -> plants.add("p" + at));
                    } else {
                        plants.addAll(List.of(pair[1].split("\\+")));
                    }
                }
                case "from" -> from = pair[1];
                case "to" -> to = pair[1];
                case "width" -> width = Integer.valueOf(pair[1]);
                default -> throw new IllegalArgumentException(pair[0]);
            }
        }
        return new ReportDashboardFilter(parts[0], plants, from, to, width);
    }

    private static Built build(String spec) {
        List<String> typed = new ArrayList<>();
        String name = "A dashboard";
        String scope = "PERSONAL";
        Integer format = 1;
        boolean none = false;
        boolean many = false;
        List<ReportDashboardTile> tiles = new ArrayList<>();
        List<ReportDashboardFilter> filters = new ArrayList<>();
        for (String part : spec.split(";")) {
            String[] pair = part.trim().split("=", 2);
            switch (pair[0]) {
                case "name" -> name = words(pair[1], typed);
                case "scope" -> scope = pair[1];
                case "format" -> format = number(pair[1]);
                case "body" -> none = true;
                case "tiles" -> many = true;
                case "tile" -> tiles.add(tile(pair[1], typed));
                case "filter" -> filters.add(filter(pair[1]));
                default -> throw new IllegalArgumentException(pair[0]);
            }
        }
        if (many) {
            IntStream.range(0, LIMITS.maxTiles() + 1).forEach(at -> tiles.add(new ReportDashboardTile("t" + at,
                    "TEXT", null, "Hello", "NOTE", null, at % 12, at / 12, 1, 1)));
        }
        return new Built(name, scope, none ? null : new ReportDashboardBody(format, tiles, filters), typed);
    }

    private static List<Line> corpus() throws IOException {
        List<Line> lines = new ArrayList<>();
        try (InputStream stream = DashboardStagesTest.class.getResourceAsStream(CORPUS);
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
    void everyHostileDashboardIsRefusedWithItsCodeAndRepeatsNothingTyped(String name, Line line) {
        Built built = build(line.spec());

        List<Refusal> problems = DashboardStages.check(built.name(), built.scope(), built.body(), LIMITS);

        assertThat(problems).extracting(Refusal::code).contains(line.code());
        assertThat(problems).allSatisfy(problem -> {
            assertThat(problem.place()).matches("(name|scope|definition)(\\..*)?");
            assertThat(problem.words()).isNotBlank();
            built.typed().forEach(typed -> assertThat(problem.words() + problem.place()).doesNotContain(typed));
        });
    }

    @Test
    void everyCodeThatCanBeRefusedHasALineOfTheCorpusAndEveryLineNamesACodeThatExists() throws IOException {
        Set<String> inCorpus = new TreeSet<>();
        corpus().forEach(line -> inCorpus.add(line.code()));

        assertThat(inCorpus).containsExactlyInAnyOrderElementsOf(DashboardStages.CODES);
    }

    @Test
    void aGoodDashboardOfEveryKindOfTilePassesWithItsFilters() {
        ReportDashboardBody body = new ReportDashboardBody(1, List.of(
                new ReportDashboardTile("t1", "TEXT", null, "Plants this month", "HEADING", null, 0, 0, 12, 1),
                new ReportDashboardTile("t2", "REPORT", GOOD_REPORT, null, null, "Score by plant", 0, 1, 6, 4),
                new ReportDashboardTile("t3", "REPORT", GOOD_REPORT, null, null, null, 6, 1, 6, 4),
                new ReportDashboardTile("t4", "TEXT", null, "The score counts approved fill-ins only.", "NOTE", null,
                        0, 5, 12, 1)),
                List.of(new ReportDashboardFilter("PLANT", List.of("PLANT1", "PLANT2"), null, null),
                        new ReportDashboardFilter("PERIOD", List.of(), "2026-01", "2026-06")));

        assertThat(DashboardStages.check("Management", "SHARED", body, LIMITS)).isEmpty();
        assertThat(DashboardStages.reportsOf(body)).containsExactly(UUID.fromString(GOOD_REPORT));
    }

    @Test
    void tilesThatTouchAtAnEdgeDoNotOverlap() {
        ReportDashboardBody body = new ReportDashboardBody(1, List.of(
                new ReportDashboardTile("t1", "TEXT", null, "One", "NOTE", null, 0, 0, 6, 2),
                new ReportDashboardTile("t2", "TEXT", null, "Two", "NOTE", null, 6, 0, 6, 2),
                new ReportDashboardTile("t3", "TEXT", null, "Three", "NOTE", null, 0, 2, 12, 1)), List.of());

        assertThat(DashboardStages.check("Edges", "PERSONAL", body, LIMITS)).isEmpty();
    }

    @Test
    void anEmptyDashboardIsAllowedSoAPersonCanSaveBeforeTheyPlaceAnything() {
        ReportDashboardBody empty = new ReportDashboardBody(1, null, null);

        assertThat(DashboardStages.check("Empty", "PERSONAL", empty, LIMITS)).isEmpty();
    }
}
