package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The rules of ADR-0322 held by a test: only {@code FillReadStore} names the table of the values a fill-in kept from
 * other templates, only {@code TemplateReadStore} names the table of which templates read which, and no class of
 * another
 * module names either (never read or write another module's tables). So every statement is a constant with parameters
 * and the window the database asks for is raised in one place.
 */
class OnlyTheReadStoresNameTheTablesTest {

    private static final Path MAIN = Path.of("src/main/java/app/platform");
    private static final Pattern KEPT = Pattern.compile("(?i)\\bsheet_fill_read\\b");
    private static final Pattern GRAPH = Pattern.compile("(?i)\\binspection_template_read\\b");

    private static List<Path> naming(Pattern table, String except) throws IOException {
        try (Stream<Path> files = Files.walk(MAIN)) {
            return files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !path.getFileName().toString().equals(except)).filter(path -> {
                        try {
                            return table.matcher(Files.readString(path)).find();
                        } catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                    }).toList();
        }
    }

    @Test
    void onlyTheStoreOfKeptValuesNamesItsTable() throws IOException {
        assertThat(naming(KEPT, "FillReadStore.java")).isEmpty();
        assertThat(Files.readString(MAIN.resolve("sheets/internal/FillReadStore.java"))).contains("sheet_fill_read");
    }

    @Test
    void onlyTheStoreOfTheGraphNamesItsTable() throws IOException {
        assertThat(naming(GRAPH, "TemplateReadStore.java")).isEmpty();
        assertThat(Files.readString(MAIN.resolve("inspection/internal/TemplateReadStore.java")))
                .contains("inspection_template_read");
    }

    @Test
    void theWindowOfAWriteIsRaisedOnlyByTheStoresThatWrite() throws IOException {
        try (Stream<Path> files = Files.walk(MAIN)) {
            List<String> raising = files.filter(path -> path.toString().endsWith(".java")).filter(path -> {
                try {
                    String text = Files.readString(path);
                    return text.contains("platform.fill_reads") || text.contains("platform.template_read_write");
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }).map(path -> path.getFileName().toString()).sorted().toList();

            assertThat(raising).containsExactly("FillReadStore.java", "TemplateReadStore.java");
        }
    }
}
