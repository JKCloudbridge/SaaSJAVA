package app.platform.integration.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The shape of the path a page may ask for (CP1, ADR-0323): a file of hostile examples, one per line, every one
 * refused, and the plain paths that are accepted.
 */
class PageServicePathsTest {

    private static final int MAX = 200;

    @Test
    void everyHostilePathIsRefusedWithWordsThatRepeatNothingTyped() throws IOException {
        List<String> lines = Files.readAllLines(Path.of("src/test/resources/pageservice/hostile-paths.txt"),
                StandardCharsets.UTF_8);
        int tried = 0;
        for (String line : lines) {
            if (line.startsWith("#") || line.isBlank()) {
                continue;
            }
            String path = line.split("\t", 2)[0];
            PageServicePaths.Check check = PageServicePaths.check(path, MAX);
            assertThat(check.ok()).as("refused: " + line).isFalse();
            assertThat(check.problem()).isNotBlank();
            if (path.length() > 2) {
                assertThat(check.problem()).as("never repeats the path").doesNotContain(path);
            }
            tried++;
        }
        assertThat(tried).isGreaterThan(15);
    }

    @Test
    void plainShortRelativePathsAreAccepted() {
        for (String path : List.of("/quotes/calculate", "/a", "/v1/quotes/calculate", "/quote_2/price-list.json",
                "/Quotes/Calculate", "/0/1/2")) {
            assertThat(PageServicePaths.check(path, MAX).ok()).as(path).isTrue();
        }
    }

    @Test
    void aPathLongerThanTheBoundOrWithALongPartIsRefused() {
        assertThat(PageServicePaths.check("/" + "a".repeat(MAX), MAX).ok()).isFalse();
        assertThat(PageServicePaths.check("/" + "a".repeat(81), MAX).ok()).isFalse();
        assertThat(PageServicePaths.check("/" + "a".repeat(80), MAX).ok()).isTrue();
        assertThat(PageServicePaths.check(null, MAX).ok()).isFalse();
    }

    @Test
    void theIdentifierOfARequestHasAPlainShape() {
        assertThat(PageServicePaths.isRequestId("req-1_A")).isTrue();
        for (String bad : new String[] {"", " ", "a b", "a/b", "a".repeat(65), "é", null, "a\nb"}) {
            assertThat(PageServicePaths.isRequestId(bad)).as(String.valueOf(bad)).isFalse();
        }
    }
}
