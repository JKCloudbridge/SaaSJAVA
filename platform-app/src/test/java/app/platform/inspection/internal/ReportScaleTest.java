package app.platform.inspection.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * The scale of a total (R1C, ADR-0309): the number a total gives is multiplied by 1 or 100, as plain digits, so a label
 * that keeps 0.90 reads 90. A gap stays a gap and a text stays a text. No database.
 */
class ReportScaleTest {

    @Test
    void aScaleOfOneLeavesTheDigitsExactlyAsTheStatementGaveThem() {
        assertThat(ReportEngine.scaled("0.9000000000", 1)).isEqualTo("0.9000000000");
        assertThat(ReportEngine.scaled("12", 1)).isEqualTo("12");
    }

    @Test
    void aScaleOfAHundredGivesPlainDigitsWithoutTrailingZeros() {
        assertThat(ReportEngine.scaled("0.9000000000", 100)).isEqualTo("90");
        assertThat(ReportEngine.scaled("0.875", 100)).isEqualTo("87.5");
        assertThat(ReportEngine.scaled("12", 100)).isEqualTo("1200");
        assertThat(ReportEngine.scaled("-0.05", 100)).isEqualTo("-5");
        assertThat(ReportEngine.scaled("0", 100)).isEqualTo("0");
    }

    @Test
    void aGapStaysAGapAndATextStaysAText() {
        assertThat(ReportEngine.scaled(null, 100)).isNull();
        assertThat(ReportEngine.scaled("not a number", 100)).isEqualTo("not a number");
    }

    @Test
    void theScaleIsExactForAnyNumberTheValueStoreKeeps() {
        Random random = new Random(20261223L);
        for (int index = 0; index < 500; index++) {
            BigDecimal number = new BigDecimal(random.nextLong() % 1_000_000_000L).movePointLeft(random.nextInt(11));
            String digits = number.toPlainString();

            String scaled = ReportEngine.scaled(digits, 100);

            assertThat(new BigDecimal(scaled)).as(digits)
                    .isEqualByComparingTo(number.multiply(BigDecimal.valueOf(100)));
            assertThat(scaled).doesNotContain("E");
        }
    }
}
