package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sheets.FillLifecycle.Score;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** The number of a label read as a score (L1, ADR-0306): the same units and bounds as the sheet's own marker. */
class ScoreReadingNumberTest {

    @Test
    void aNumberInPercentPointsIsTheScoreRoundedToTwoDecimals() {
        Score score = ScoreReading.ofNumber(new BigDecimal("84.456"), null);

        assertThat(score.state()).isEqualTo(Score.State.CALCULATED);
        assertThat(score.percent()).isEqualByComparingTo("84.46");
    }

    @Test
    void aNumberOutsideZeroToOneHundredIsNeverAScore() {
        assertThat(ScoreReading.ofNumber(new BigDecimal("100.01"), null).state())
                .isEqualTo(Score.State.NOT_CALCULATED);
        assertThat(ScoreReading.ofNumber(new BigDecimal("-0.01"), null).state())
                .isEqualTo(Score.State.NOT_CALCULATED);
        assertThat(ScoreReading.ofNumber(new BigDecimal("100"), null).state()).isEqualTo(Score.State.CALCULATED);
        assertThat(ScoreReading.ofNumber(BigDecimal.ZERO, null).state()).isEqualTo(Score.State.CALCULATED);
    }
}
