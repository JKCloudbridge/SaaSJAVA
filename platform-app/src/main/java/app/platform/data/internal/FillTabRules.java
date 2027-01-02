package app.platform.data.internal;

import app.platform.data.BackgroundRecords;
import app.platform.data.DataRecord;
import app.platform.data.RecordWriteRule;
import app.platform.metadata.Metadata;
import app.platform.metadata.RecordScreens.FillRows;
import app.platform.metadata.RecordScreens.FillTab;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import app.platformapi.QueryFilterNode;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * What a started fill-in fixes on its record (AP2, ADR-0333): the link to its document, and the field that gave the
 * fill-in its plant, which the fill-in carries for good. Any object whose file declares a fill-in tab.
 *
 * <p>For a tab with rows (AP3, ADR-0333) the row holds the fill-in: its document is fixed, a person no longer changes
 * who fills it in (a draft is handed over instead, which the platform writes), it cannot be removed, and the record
 * above keeps its plant once any of its rows was started.
 */
@Component
class FillTabRules implements RecordWriteRule {

    private static final String HAND_OVER = "The form of this line was started. Hand the draft over on its tab "
            + "instead.";
    private static final String KEPT = "A form was started for this line, so it cannot be removed.";

    private final Metadata metadata;
    private final BackgroundRecords records;

    FillTabRules(Metadata metadata, BackgroundRecords records) {
        this.metadata = metadata;
        this.records = records;
    }

    @Override
    public String object() {
        return "";
    }

    @Override
    public boolean serves(String objectApiName) {
        return !tabs(objectApiName).isEmpty() || !rowTabs(objectApiName).isEmpty();
    }

    @Override
    public Set<String> writes() {
        return Set.of();
    }

    @Override
    public Changes prepare(String object, DataRecord current, Map<String, Object> merged, Set<String> editable,
            boolean platform) {
        if (current != null && !platform) {
            for (FillTab tab : rowTabs(object)) {
                if (current.fields().get(tab.fillField()) != null && !"ownerId".equals(tab.filledBy())
                        && !Objects.equals(current.fields().get(tab.filledBy()), merged.get(tab.filledBy()))) {
                    throw ApiException.validation(tab.filledBy(), HAND_OVER);
                }
            }
        }
        return Changes.none();
    }

    @Override
    public Set<String> lockedFields(DataRecord current) {
        Set<String> locked = new LinkedHashSet<>();
        for (FillTab tab : tabs(current.objectApiName())) {
            if (tab.rows().isEmpty() && current.fields().get(tab.fillField()) != null) {
                locked.add(tab.templateField());
                locked.add(tab.plantField());
            } else if (tab.rows().filter(rows -> started(rows, tab.fillField(), current.id())).isPresent()) {
                locked.add(tab.plantField());
            }
        }
        for (FillTab tab : rowTabs(current.objectApiName())) {
            if (current.fields().get(tab.fillField()) != null) {
                locked.add(tab.templateField());
            }
        }
        return locked;
    }

    @Override
    public void removedOrRestored(DataRecord record) {
        if (record.deleted() && rowTabs(record.objectApiName()).stream()
                .anyMatch(tab -> record.fields().get(tab.fillField()) != null)) {
            throw new ApiException(ErrorCode.CONFLICT, KEPT);
        }
    }

    @Override
    public String lockedWords() {
        return "A form that was started cannot be changed, and neither can the plant it was started for.";
    }

    private List<FillTab> tabs(String objectApiName) {
        return metadata.object(objectApiName).map(object -> object.behaviour().screens().fillTabs())
                .orElse(List.of());
    }

    /** The tabs of other objects whose rows are records of this one. */
    private List<FillTab> rowTabs(String objectApiName) {
        return metadata.objects().stream().flatMap(object -> object.behaviour().screens().fillTabs().stream())
                .filter(tab -> tab.rows().filter(rows -> rows.object().equals(objectApiName)).isPresent()).toList();
    }

    private boolean started(FillRows rows, String fillField, UUID recordId) {
        QueryFilterNode selection = new QueryFilterNode("AND", List.of(
                new QueryFilterNode("EQ", null, rows.link(), List.of(recordId.toString())),
                new QueryFilterNode("IS_NOT_EMPTY", null, fillField, null)), null, null);
        return !records.scan(rows.object(), selection, null, 1).isEmpty();
    }
}
