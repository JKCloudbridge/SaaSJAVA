package app.platform.inspection.internal;

import app.platform.data.DataRecord;
import app.platform.data.RecordShares;
import app.platform.data.RecordWriteRule;
import app.platform.data.BackgroundRecords;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.RecordScreens.ChildReaders;
import app.platform.metadata.RecordScreens.FillTab;
import app.platform.sheets.FillLifecycle;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Keeps the readers of a record's fill-ins in step with the people of the record (AP2, ADR-0333): after every save of
 * the record or of a record below it, each named person holds a read share of each fill-in, and a person taken off
 * loses the one the platform made ({@link RecordShares#keepReaders}; a share made by hand is never touched). Taking off
 * a person who still fills in an open draft is refused, and the whole save with it. A tab with rows has one fill-in
 * for each row, and every one of them is shared with the same people (AP3).
 */
@Component
class RecordFillReaders implements RecordWriteRule {

    private static final String HAND_OVER_FIRST = "This person is still filling in a form of this record. Hand the "
            + "draft over first.";

    private final RecordFillLinks links;
    private final BackgroundRecords records;
    private final RecordShares shares;
    private final FillLifecycle fills;

    RecordFillReaders(RecordFillLinks links, BackgroundRecords records, RecordShares shares, FillLifecycle fills) {
        this.links = links;
        this.records = records;
        this.shares = shares;
        this.fills = fills;
    }

    @Override
    public String object() {
        return "";
    }

    @Override
    public boolean serves(String objectApiName) {
        return !links.tabsOf(objectApiName).isEmpty() || !links.parentsOf(objectApiName).isEmpty();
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
        if (before == null) {
            // A new record has no fill-in yet; a new row may bring a person to the fill-ins of the record above.
            rows(after, Set.of());
            return;
        }
        for (FillTab tab : links.tabsOf(after.objectApiName())) {
            Set<UUID> named = RecordFillLinks.named(tab, after);
            if (named.equals(RecordFillLinks.named(tab, before)) && Objects.equals(
                    before.fields().get(tab.fillField()), after.fields().get(tab.fillField()))) {
                continue;
            }
            // The person a field of the record names may be replaced while their draft is open: the owner then hands
            // it over, and until then the gate lets nobody type (AP5).
            Set<UUID> judged = RecordFillLinks.named(tab, before);
            if (tab.rows().isEmpty() && !"ownerId".equals(tab.filledBy())
                    && !Objects.equals(before.fields().get(tab.filledBy()), after.fields().get(tab.filledBy()))) {
                RecordFillLinks.id(before.fields().get(tab.filledBy())).ifPresent(judged::remove);
            }
            keep(tab, after, judged, after.updatedBy());
        }
        for (FieldDefinition link : links.parentsOf(after.objectApiName())) {
            Set<UUID> gone = new LinkedHashSet<>();
            people(after.objectApiName(), link.apiName(), before).forEach(gone::add);
            if (!gone.equals(people(after.objectApiName(), link.apiName(), after))
                    || started(before, after, link.apiName())) {
                rows(after, gone);
                return;
            }
        }
    }

    /** Whether the save of a row gave it its fill-in. */
    private boolean started(DataRecord before, DataRecord after, String link) {
        return links.object(after.objectApiName())
                .map(object -> RecordFillLinks.target(object, link))
                .map(parent -> links.tabsOf(parent).stream()
                        .filter(tab -> tab.holder(parent).equals(after.objectApiName()))
                        .anyMatch(tab -> !Objects.equals(before.fields().get(tab.fillField()),
                                after.fields().get(tab.fillField()))))
                .orElse(false);
    }

    @Override
    public void removedOrRestored(DataRecord row) {
        Set<UUID> gone = new LinkedHashSet<>();
        for (FieldDefinition link : links.parentsOf(row.objectApiName())) {
            gone.addAll(people(row.objectApiName(), link.apiName(), row));
        }
        rows(row, gone);
    }

    @Override
    public void ownerChanged(DataRecord before, DataRecord after) {
        for (FillTab tab : links.tabsOf(after.objectApiName())) {
            keep(tab, after, Set.of(), after.updatedBy());
        }
    }

    /** Brings the fill-ins of the records above a row up to date. */
    private void rows(DataRecord row, Set<UUID> gone) {
        for (FieldDefinition link : links.parentsOf(row.objectApiName())) {
            String parentObject = links.object(row.objectApiName())
                    .map(object -> RecordFillLinks.target(object, link.apiName())).orElse("");
            RecordFillLinks.id(row.fields().get(link.apiName()))
                    .flatMap(parent -> records.find(parentObject, parent))
                    .ifPresent(parent -> links.tabsOf(parentObject)
                            .forEach(tab -> keep(tab, parent, gone, row.updatedBy())));
        }
    }

    /**
     * Shares the tab's fill-ins with the people of the record.
     *
     * @param before people who may have been named before: those no longer named must not be filling an open draft
     */
    void keep(FillTab tab, DataRecord record, Set<UUID> before, UUID actor) {
        List<DataRecord> holders = tab.rows().isPresent() ? links.rows(tab, record.id()) : List.of(record);
        List<UUID> fillIds = holders.stream()
                .flatMap(holder -> RecordFillLinks.id(holder.fields().get(tab.fillField())).stream()).toList();
        if (fillIds.isEmpty()) {
            return;
        }
        String fillObject = links.object(record.objectApiName())
                .map(object -> links.fillObject(object, tab)).orElse("");
        Set<UUID> people = links.people(tab, record);
        Map<UUID, FillLifecycle.Summary> summaries = fills.summaries(fillObject, fillIds);
        for (UUID fillId : fillIds) {
            FillLifecycle.Summary summary = summaries.get(fillId);
            if (summary != null && summary.status().fillerMayChange() && before.contains(summary.startedBy())
                    && !people.contains(summary.startedBy())) {
                throw new ApiException(ErrorCode.CONFLICT, HAND_OVER_FIRST);
            }
            shares.keepReaders(fillObject, fillId, people, actor);
        }
    }

    /** The people a row names for the readers of the record above it. */
    private Set<UUID> people(String object, String link, DataRecord row) {
        Set<UUID> people = new LinkedHashSet<>();
        links.object(object).ifPresent(definition -> links.tabsOf(RecordFillLinks.target(definition, link))
                .forEach(tab -> tab.childReaders().stream().filter(child -> child.object().equals(object))
                        .map(ChildReaders::fields).forEach(fields -> fields.forEach(
                                field -> RecordFillLinks.id(row.fields().get(field)).ifPresent(people::add)))));
        return people;
    }
}
