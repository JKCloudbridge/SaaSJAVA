package app.platform.inspection.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.inspection.internal.RecordFillViews.RecordFillLine;
import app.platform.inspection.internal.RecordFillViews.RecordFillProgress;
import app.platform.sheets.FillStatus;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The states of a line and where a person who asked for no line is taken (AP3, ADR-0333). No database. */
class RecordFillLandingsTest {

    private static RecordFillLine line(boolean mine, String form, RecordFillProgress progress) {
        return new RecordFillLine(UUID.randomUUID(), null, "process", form, null, null, false, progress, mine);
    }

    @Test
    void aLineIsNotStartedInProgressOrDone() {
        assertThat(RecordFillLandings.progress(null)).isEqualTo(RecordFillProgress.NOT_STARTED);
        assertThat(RecordFillLandings.progress(FillStatus.DRAFT)).isEqualTo(RecordFillProgress.IN_PROGRESS);
        assertThat(RecordFillLandings.progress(FillStatus.RETURNED)).isEqualTo(RecordFillProgress.IN_PROGRESS);
        assertThat(RecordFillLandings.progress(FillStatus.SUBMITTED)).isEqualTo(RecordFillProgress.DONE);
        assertThat(RecordFillLandings.progress(FillStatus.APPROVED)).isEqualTo(RecordFillProgress.DONE);
    }

    @Test
    void aPersonLandsOnTheirFirstLineThatIsNotDone() {
        RecordFillLine others = line(false, "form", RecordFillProgress.NOT_STARTED);
        RecordFillLine done = line(true, "form", RecordFillProgress.DONE);
        RecordFillLine noForm = line(true, null, RecordFillProgress.NOT_STARTED);
        RecordFillLine next = line(true, "form", RecordFillProgress.IN_PROGRESS);

        assertThat(RecordFillLandings.landing(List.of(others, done, noForm, next))).contains(next.rowId());
    }

    @Test
    void anybodyElseAndAFinishedAuditorSeeTheList() {
        assertThat(RecordFillLandings.landing(List.of(line(false, "form", RecordFillProgress.NOT_STARTED))))
                .isEmpty();
        assertThat(RecordFillLandings.landing(List.of(line(true, "form", RecordFillProgress.DONE)))).isEmpty();
        assertThat(RecordFillLandings.landing(List.of())).isEmpty();
    }
}
