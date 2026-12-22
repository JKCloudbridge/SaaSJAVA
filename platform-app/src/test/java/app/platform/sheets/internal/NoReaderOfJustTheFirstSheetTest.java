package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * A template holds up to eight sheets (tabs, SH7, ADR-0264), and the first one is only the first: a reader that takes
 * "the" sheet of a document would work on a template of one tab and silently ignore the rest of a template of several.
 * This test reads the sources and refuses every place that takes the first sheet of a document, except the few that
 * are listed here with the reason each is right. A new reader that names the sheet it means passes; one that takes the
 * first does not, until it is either changed or added to the list with its reason in front of a reviewer.
 */
class NoReaderOfJustTheFirstSheetTest {

    private static final Path MAIN = Path.of("src/main/java");
    private static final Pattern FIRST = Pattern.compile(
            "sheets\\(\\)\\.(get\\(0\\)|getFirst\\(\\))|path\\(\"sheets\"\\)\\.get\\(0\\)");

    /** The places that may take the first sheet, with the reason. */
    private static final Map<String, String> ALLOWED = new TreeMap<>(Map.of(
            "SheetDocumentValidator.java", "the version row keeps a copy of the first tab's shape (V100)",
            "SheetVersions.java", "the sheet whose answers are asked for is the first one when none is named",
            "SheetImportBuilder.java", "the importer makes one tab named main until the upload reads every worksheet",
            "WorkbookWriter.java", "a body with no document around it is one sheet",
            "PrintRules.java", "the page set-up of the first tab until the print view draws the tab asked for"));

    private static List<String> files() throws IOException {
        List<String> found = new ArrayList<>();
        try (Stream<Path> all = Files.walk(MAIN)) {
            for (Path path : all.filter(file -> file.toString().endsWith(".java")).toList()) {
                String text = Files.readString(path, StandardCharsets.UTF_8);
                if (FIRST.matcher(text).find()) {
                    found.add(path.getFileName().toString());
                }
            }
        }
        return found.stream().sorted().toList();
    }

    @Test
    void noSourceTakesTheFirstSheetOfADocumentExceptTheOnesListedWithTheirReason() throws IOException {
        List<String> unlisted = new ArrayList<>(files());
        unlisted.removeAll(ALLOWED.keySet());

        assertThat(unlisted).as("a reader of the first sheet only; name the sheet it means, or list it with a reason")
                .isEmpty();
    }

    @Test
    void everyListedPlaceStillTakesTheFirstSheetSoTheListDoesNotRot() throws IOException {
        assertThat(files()).containsAll(ALLOWED.keySet());
    }
}
