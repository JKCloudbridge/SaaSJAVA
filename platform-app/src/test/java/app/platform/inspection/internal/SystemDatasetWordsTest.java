package app.platform.inspection.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The one rule that turns a table or column name into words (no list of labels). */
class SystemDatasetWordsTest {

    @Test
    void aNameIsSpacedAndStartsWithACapital() {
        assertThat(SystemDatasets.words("PLANTS_SENT")).isEqualTo("Plants sent");
        assertThat(SystemDatasets.words("SCORES")).isEqualTo("Scores");
    }

    @Test
    void aBoardTableSaysItIsOfThePlantBoard() {
        assertThat(SystemDatasets.words("BOARD_GRID")).isEqualTo("Plant board: grid");
        assertThat(SystemDatasets.words("BOARD_PENDING")).isEqualTo("Plant board: pending");
    }

    @Test
    void anAbbreviationKeepsItsCapitals() {
        assertThat(SystemDatasets.words("BOARD_KPIS")).isEqualTo("Plant board: KPIs");
        assertThat(SystemDatasets.words("KPI_SCORE")).isEqualTo("KPI score");
    }

    @Test
    void theBareWordBoardIsNotTreatedAsAPrefix() {
        assertThat(SystemDatasets.words("BOARD_")).isEqualTo("Board ");
        assertThat(SystemDatasets.words("")).isEmpty();
    }
}
