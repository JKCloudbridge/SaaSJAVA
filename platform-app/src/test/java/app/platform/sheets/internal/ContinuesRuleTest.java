package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * A label may continue only a label that an earlier revision in use had (L1, ADR-0306): the rule the validator cannot
 * judge because it sees one document. The words name no label.
 */
class ContinuesRuleTest {

    private static SheetLabels labels(String continues) {
        return new SheetLabels(List.of(new SheetLabels.Label("lbl00002", "again", "Again", SheetLabels.Kind.CELL,
                "main", "r1", "c1", null, null, null, continues)), List.of());
    }

    @Test
    void aLabelThatContinuesNothingIsNotJudged() {
        assertThat(SheetVersions.continuesRefusal(labels(null), Set.of())).isNull();
    }

    @Test
    void aLabelThatContinuesOneAnEarlierRevisionHadIsAccepted() {
        assertThat(SheetVersions.continuesRefusal(labels("lbl00001"), Set.of("lbl00001", "lbl00009"))).isNull();
    }

    @Test
    void aLabelThatContinuesOneNoRevisionEverHadIsRefusedInWordsThatNameNothing() {
        String words = SheetVersions.continuesRefusal(labels("lbl0nosuch"), Set.of("lbl00001"));

        assertThat(words).isEqualTo("A label can continue only a label of an earlier revision that was in use.");
        assertThat(words).doesNotContain("lbl0nosuch");
    }
}
