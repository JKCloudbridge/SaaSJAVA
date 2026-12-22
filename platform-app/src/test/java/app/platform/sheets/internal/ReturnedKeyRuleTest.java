package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The rule that a tab a revision left out cannot come back under its key (ED1, ADR-0305), without a database: a tab
 * with a new key and a tab the latest revision still has are fine, and the words name no key and no title.
 */
class ReturnedKeyRuleTest {

    private static SheetVersionStore.Tab tab(String key, int place) {
        return new SheetVersionStore.Tab(key, place, 2, "FIXED");
    }

    @Test
    void aTabWhoseKeyAnEarlierRevisionLeftOutIsRefused() {
        String words = SheetVersions.returnedKeyRefusal(List.of(tab("main", 1), tab("t2", 2)), List.of("t2"));

        assertThat(words).isEqualTo(
                "A sheet that an earlier revision left out cannot come back. Add a new sheet instead.");
        assertThat(words).doesNotContain("t2").doesNotContain("main");
    }

    @Test
    void aNewKeyAndAKeyTheLatestRevisionStillHasAreAllowed() {
        assertThat(SheetVersions.returnedKeyRefusal(List.of(tab("main", 1), tab("t3", 2)), List.of("t2"))).isNull();
        assertThat(SheetVersions.returnedKeyRefusal(List.of(tab("main", 1), tab("t2", 2)), List.of())).isNull();
        assertThat(SheetVersions.returnedKeyRefusal(List.of(), List.of("t2"))).isNull();
    }
}
