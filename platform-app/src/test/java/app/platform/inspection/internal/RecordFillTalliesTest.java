package app.platform.inspection.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** The warning of a count that differs from the number a form holds (ADR-0337). */
class RecordFillTalliesTest {

    @Test
    void itWarnsOnlyWhenTheTwoDiffer() {
        assertThat(RecordFillTallies.warning("NCR", 3, new BigDecimal("2")))
                .isEqualTo("3 NCRs are recorded, but the summary counts 2.");
        assertThat(RecordFillTallies.warning("NCR", 1, new BigDecimal("2.0")))
                .isEqualTo("1 NCR is recorded, but the summary counts 2.");
        assertThat(RecordFillTallies.warning("NCR", 2, new BigDecimal("2.00"))).isNull();
        // A form with text or nothing where the number belongs.
        assertThat(RecordFillTallies.warning("NCR", 2, null))
                .isEqualTo("2 NCRs are recorded, but the summary gives no number for them.");
        assertThat(RecordFillTallies.warning("NCR", 0, null)).isNull();
    }
}
