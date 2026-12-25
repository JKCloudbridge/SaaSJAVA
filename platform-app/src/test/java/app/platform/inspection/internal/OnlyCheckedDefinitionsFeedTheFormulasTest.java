package app.platform.inspection.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The rule of ADR-0310 held by a test: the calculator of the formulas over the totals of a group is fed only through
 * the classes that handle a saved definition, and the text it reads is the text of a definition that passed
 * {@code ReportDefinitionStages}. No other class of the platform names {@code MeasureFormulas}, the engine of the
 * report question never does, and no class outside {@code sheets} reaches the parser or the evaluator of the sheet
 * formulas.
 */
class OnlyCheckedDefinitionsFeedTheFormulasTest {

    private static final Path MAIN = Path.of("src/main/java/app/platform");
    private static final Pattern CALCULATOR = Pattern.compile("\\bMeasureFormulas\\b");
    private static final Pattern PARSER = Pattern.compile("sheets\\.internal\\.formula");

    private static List<String> naming(Pattern what, String underFolder) throws IOException {
        try (Stream<Path> files = Files.walk(MAIN.resolve(underFolder))) {
            return files.filter(path -> path.toString().endsWith(".java")).filter(path -> {
                try {
                    return what.matcher(Files.readString(path)).find();
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }).map(path -> path.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void onlyTheClassesOfADefinitionNameTheCalculatorOutsideTheSheetsModule() throws IOException {
        List<String> all = new java.util.ArrayList<>(naming(CALCULATOR, "inspection"));
        for (String other : List.of("data", "security", "approval", "workflow", "metadata", "identity", "web",
                "integration", "publicapi", "solution")) {
            if (Files.isDirectory(MAIN.resolve(other))) {
                all.addAll(naming(CALCULATOR, other));
            }
        }

        assertThat(all).containsExactlyInAnyOrder("ReportCalculations.java", "ReportDefinitionStages.java",
                "ReportDefinitions.java", "ReportProperties.java", "ShippedDashboards.java");
    }

    @Test
    void theEngineOfTheQuestionNeverReadsAFormula() throws IOException {
        String engine = Files.readString(MAIN.resolve("inspection/internal/ReportEngine.java"));

        assertThat(engine).doesNotContain("MeasureFormulas").doesNotContain("formula");
    }

    @Test
    void nothingOutsideTheSheetsModuleReachesTheParserOrTheEvaluatorOfTheSheetFormulas() throws IOException {
        try (Stream<Path> files = Files.walk(MAIN)) {
            List<String> outside = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !path.toString().replace('\\', '/').contains("/app/platform/sheets/"))
                    .filter(path -> {
                        try {
                            return PARSER.matcher(Files.readString(path)).find();
                        } catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                    }).map(path -> path.getFileName().toString()).toList();

            assertThat(outside).isEmpty();
        }
    }
}
