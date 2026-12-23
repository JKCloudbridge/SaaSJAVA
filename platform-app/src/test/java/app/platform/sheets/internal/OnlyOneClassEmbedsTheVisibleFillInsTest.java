package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The seam of the report engine keeps the two modules apart (R1, ADR-0307 decision 2, ADR-0308): the module that keeps
 * the records names the record table and makes the fragment of what a person may read; the module that keeps the values
 * names the value table and is the one class that embeds the fragment in a statement; the engine only hands the
 * fragment from one to the other. Neither table is named by the other module, and no other class touches a fragment.
 * A source scan, as {@code OnlyTheValueStoreNamesTheTableTest}.
 */
class OnlyOneClassEmbedsTheVisibleFillInsTest {

    private static final Path MAIN = Path.of("src/main/java/app/platform");
    private static final Path KERNEL = Path.of("../platform-shared-kernel/src/main/java/app/platform");

    private static List<Path> sources(Path root) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(path -> path.toString().endsWith(".java")).toList();
        }
    }

    private static Set<String> namesOf(List<Path> files, String text) throws IOException {
        Set<String> names = new TreeSet<>();
        for (Path file : files) {
            if (Files.readString(file).contains(text)) {
                names.add(file.getFileName().toString());
            }
        }
        return names;
    }

    @Test
    void onlyTheNamedClassesTouchAFragmentAndOnlyOneEmbedsIt() throws IOException {
        List<Path> all = new java.util.ArrayList<>(sources(MAIN));
        all.addAll(sources(KERNEL));

        assertThat(namesOf(all, "RecordFragment")).containsExactlyInAnyOrder("RecordFragment.java",
                "VisibleRecords.java", "DefaultVisibleRecords.java", "FillValueReports.java",
                "ReportStatements.java", "DefaultFillValueReports.java", "ReportEngine.java",
                "DefaultApprovalFacts.java");
        assertThat(namesOf(all, "v.fill_id in (")).containsExactly("ReportStatements.java");
        assertThat(namesOf(all, "visible.sql()")).containsExactly("ReportStatements.java");
        // The approval dataset (R1D, ADR-0313) is the one other embedder: the requests of the records a person reads.
        assertThat(namesOf(all, "embed(readable.get()")).containsExactly("DefaultApprovalFacts.java");
    }

    @Test
    void theRecordTableIsNamedOnlyByTheRecordModuleAndTheValueTableOnlyByTheValueModule() throws IOException {
        List<Path> all = sources(MAIN);

        List<Path> outsideData = all.stream().filter(path -> !path.toString().replace('\\', '/')
                .contains("/app/platform/data/")).toList();
        assertThat(namesOf(outsideData, "object_record")).isEmpty();
        List<Path> outsideSheets = all.stream().filter(path -> !path.toString().replace('\\', '/')
                .contains("/app/platform/sheets/")).toList();
        assertThat(namesOf(outsideSheets, "sheet_fill_value")).isEmpty();
    }
}
