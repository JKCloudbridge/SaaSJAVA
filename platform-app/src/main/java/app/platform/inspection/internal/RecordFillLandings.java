package app.platform.inspection.internal;

import app.platform.inspection.internal.RecordFillViews.RecordFillLine;
import app.platform.inspection.internal.RecordFillViews.RecordFillProgress;
import app.platform.sheets.FillStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The two small rules of a tab with lines (AP3, ADR-0333), pure: how far a line's form is, and which line a person who
 * asked for none is shown.
 */
final class RecordFillLandings {

    private RecordFillLandings() {
    }

    /** A form that was sent or approved is done; one that exists and can still change is in progress. */
    static RecordFillProgress progress(FillStatus status) {
        if (status == null) {
            return RecordFillProgress.NOT_STARTED;
        }
        return status.fillerMayChange() ? RecordFillProgress.IN_PROGRESS : RecordFillProgress.DONE;
    }

    /** The person's own first line that has a form to fill and is not done; nobody else is sent anywhere. */
    static Optional<UUID> landing(List<RecordFillLine> lines) {
        return lines.stream()
                .filter(line -> line.mine() && line.formName() != null && line.progress() != RecordFillProgress.DONE)
                .map(RecordFillLine::rowId).findFirst();
    }
}
