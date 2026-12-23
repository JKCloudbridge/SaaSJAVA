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
 * The rule of ADR-0309 held by a test: only {@code ReportDefinitionStore} names the table of the saved report
 * definitions. Every statement is then a constant with parameters and no module reads another module's table.
 */
class OnlyTheDefinitionStoreNamesTheTableTest {

    private static final Path MAIN = Path.of("src/main/java/app/platform");
    private static final Pattern TABLE = Pattern.compile("(?i)\\binspection_report_definition\\b");

    private static List<Path> naming(Pattern what) throws IOException {
        try (Stream<Path> files = Files.walk(MAIN)) {
            return files.filter(path -> path.toString().endsWith(".java")).filter(path -> {
                try {
                    return what.matcher(Files.readString(path)).find();
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }).toList();
        }
    }

    @Test
    void onlyTheDefinitionStoreNamesTheTable() throws IOException {
        assertThat(naming(TABLE)).extracting(path -> path.getFileName().toString())
                .containsExactly("ReportDefinitionStore.java");
    }
}
