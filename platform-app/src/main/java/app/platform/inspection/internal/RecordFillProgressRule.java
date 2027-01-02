package app.platform.inspection.internal;

import app.platform.data.BackgroundRecords;
import app.platform.data.DataRecord;
import app.platform.data.RecordWriteRule;
import app.platform.metadata.RecordScreens.FillRows;
import app.platform.metadata.RecordScreens.Progress;
import app.platform.sheets.FillStatus;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Moves how far a line is when the status of its form moves (AP3, ADR-0333): a form that was sent makes the line done,
 * one that came back makes it started again. It follows the header's status, so every way a form is sent counts. The
 * record is held first, so that two lines finished at the same moment are seen one after the other. A line whose value
 * is neither of the two (a cancelled one) is left alone.
 */
@Component
class RecordFillProgressRule implements RecordWriteRule {

    private final RecordFillLinks links;
    private final BackgroundRecords records;
    private final FillHeaders headers;
    private final RecordSets sets;

    RecordFillProgressRule(RecordFillLinks links, BackgroundRecords records, FillHeaders headers, RecordSets sets) {
        this.links = links;
        this.records = records;
        this.headers = headers;
        this.sets = sets;
    }

    @Override
    public String object() {
        return "";
    }

    @Override
    public boolean serves(String objectApiName) {
        return sets.ofFill(objectApiName).isPresent();
    }

    @Override
    public Set<String> writes() {
        return Set.of();
    }

    @Override
    public Changes prepare(String object, DataRecord current, Map<String, Object> merged, Set<String> editable,
            boolean platform) {
        return Changes.none();
    }

    @Override
    public void stored(DataRecord before, DataRecord after) {
        if (before == null || Objects.equals(before.fields().get(Fills.STATUS), after.fields().get(Fills.STATUS))) {
            return;
        }
        RecordFillLinks.Home home = links.homeOf(after.objectApiName(), after.id()).orElse(null);
        if (home == null || home.row() == null) {
            return;
        }
        Progress progress = home.tab().rows().map(FillRows::progress).orElse(null);
        if (progress == null) {
            return;
        }
        boolean sent = Objects.equals(after.fields().get(Fills.STATUS), FillStatus.SUBMITTED.name())
                || Objects.equals(after.fields().get(Fills.STATUS), FillStatus.APPROVED.name());
        String wanted = sent ? progress.done() : progress.started();
        records.findAndHold(home.object().apiName(), home.record().id());
        String lineObject = home.row().objectApiName();
        records.find(lineObject, home.row().id())
                .map(line -> line.fields().get(progress.field()))
                .filter(now -> !wanted.equals(now)
                        && (progress.started().equals(now) || progress.done().equals(now)))
                .ifPresent(now -> headers.progress(lineObject, home.row().id(), progress.field(), wanted));
    }
}
