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
 * The rule of ADR-0306 held by a test: only {@code TemplateContextStore} names the table of the contexts of the
 * templates. Every statement is then a constant with parameters, the transaction setting the guard asks for is raised
 * in two statements only, and no module reads another module's table.
 */
class OnlyTheContextStoreNamesTheTableTest {

    private static final Pattern DETAIL_TABLE = Pattern.compile("(?i)\\binspection_label_detail\\b");
    private static final Pattern RULE_TABLE = Pattern.compile("(?i)\\binspection_action_plan_rule\\b");

    private static final Path MAIN = Path.of("src/main/java/app/platform");
    private static final Pattern TABLE = Pattern.compile("(?i)\\binspection_template_context\\b");
    private static final Pattern WINDOW = Pattern.compile("platform\\.template_context_write");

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
    void onlyTheContextStoreNamesTheTableAndTheTransactionSetting() throws IOException {
        assertThat(naming(TABLE)).extracting(path -> path.getFileName().toString())
                .containsExactly("TemplateContextStore.java");
        assertThat(naming(WINDOW)).extracting(path -> path.getFileName().toString())
                .containsExactly("TemplateContextStore.java");
    }

    @Test
    void onlyTheirOwnStoresNameTheLabelDetailsAndTheActionPlanRule() throws IOException {
        assertThat(naming(DETAIL_TABLE)).extracting(path -> path.getFileName().toString())
                .containsExactly("LabelDetailStore.java");
        assertThat(naming(RULE_TABLE)).extracting(path -> path.getFileName().toString())
                .containsExactly("ActionPlanRuleStore.java");
    }
}
