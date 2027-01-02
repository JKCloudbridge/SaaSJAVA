package app.platform.inspection.internal;

import app.platform.data.BackgroundRecords;
import app.platform.data.DataRecord;
import app.platform.metadata.FieldConfiguration.ReferenceConfiguration;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.DefinitionKind;
import app.platform.metadata.FieldType;
import app.platform.metadata.Metadata;
import app.platform.metadata.ObjectDefinition;
import app.platform.metadata.RecordScreens.ChildReaders;
import app.platform.metadata.RecordScreens.FillTab;
import app.platformapi.QueryFilterNode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * How a record and the fill-ins of its tabs are tied (AP2, ADR-0333), for the other parts of the feature: which tabs an
 * object declares, which record a fill-in belongs to (the record's own link, kept by the write pipeline) and whose
 * names stand on a record. It decides nothing about who may see anything.
 */
@Component
class RecordFillLinks {

    private static final int PAGE = 200;

    /** A record and the tab of it that holds a fill-in. */
    record Home(ObjectDefinition object, FillTab tab, DataRecord record) {

        @Override
        public String toString() {
            return "Home[" + object.apiName() + "]";
        }
    }

    private final Metadata metadata;
    private final BackgroundRecords records;

    RecordFillLinks(Metadata metadata, BackgroundRecords records) {
        this.metadata = metadata;
        this.records = records;
    }

    Optional<ObjectDefinition> object(String apiName) {
        return metadata.object(apiName);
    }

    List<FillTab> tabsOf(String object) {
        return metadata.object(object).map(found -> found.behaviour().screens().fillTabs()).orElse(List.of());
    }

    /** The object of the records the field links to. */
    static String target(ObjectDefinition object, String field) {
        return object.field(field).map(FieldDefinition::configuration)
                .filter(ReferenceConfiguration.class::isInstance).map(ReferenceConfiguration.class::cast)
                .map(ReferenceConfiguration::firstTarget).orElse("");
    }

    /** The master-detail of an object to a record whose tab counts its people among the readers. */
    List<FieldDefinition> parentsOf(String object) {
        List<FieldDefinition> parents = new ArrayList<>();
        metadata.object(object).ifPresent(definition -> definition.fields().stream()
                .filter(field -> field.type() == FieldType.MASTER_DETAIL)
                .filter(field -> tabsOf(target(definition, field.apiName())).stream().anyMatch(tab -> tab
                        .childReaders().stream().anyMatch(child -> child.object().equals(object)
                                && child.link().equals(field.apiName()))))
                .forEach(parents::add));
        return parents;
    }

    /** The record a fill-in belongs to, or empty for a fill-in that was started from its document. */
    Optional<Home> homeOf(String fillObject, UUID fillId) {
        for (ObjectDefinition object : metadata.objects()) {
            for (FillTab tab : object.behaviour().screens().fillTabs()) {
                if (!target(object, tab.fillField()).equals(fillObject)) {
                    continue;
                }
                for (UUID id : records.pointing(object.apiName(), tab.fillField(), fillId)) {
                    Optional<DataRecord> found = records.find(object.apiName(), id);
                    if (found.isPresent()) {
                        return Optional.of(new Home(object, tab, found.get()));
                    }
                }
            }
        }
        return Optional.empty();
    }

    /** The people named on the record and on the records below it, with its owner. */
    Set<UUID> people(FillTab tab, DataRecord record) {
        Set<UUID> people = named(tab, record);
        for (ChildReaders child : tab.childReaders()) {
            QueryFilterNode below = new QueryFilterNode("EQ", null, child.link(), List.of(record.id().toString()));
            List<DataRecord> page = records.scan(child.object(), below, null, PAGE);
            while (!page.isEmpty()) {
                page.forEach(row -> child.fields().forEach(field -> id(row.fields().get(field))
                        .ifPresent(people::add)));
                page = page.size() < PAGE ? List.of()
                        : records.scan(child.object(), below, page.get(page.size() - 1).id(), PAGE);
            }
        }
        return people;
    }

    /** The people named on the record itself, with its owner. */
    static Set<UUID> named(FillTab tab, DataRecord record) {
        Set<UUID> people = new LinkedHashSet<>();
        people.add(record.ownerId());
        tab.readers().forEach(field -> id(record.fields().get(field)).ifPresent(people::add));
        return people;
    }

    static Optional<UUID> id(Object value) {
        if (!(value instanceof String text) || text.length() != 36) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(text));
        } catch (IllegalArgumentException notAnIdentifier) {
            return Optional.empty();
        }
    }

    /** The number people know the record by: the auto-number its object declares, or empty. */
    static String numberOf(ObjectDefinition object, DataRecord record) {
        // Every record also has the platform's own sequence, which is not a number anybody knows it by.
        return object.fields().stream()
                .filter(field -> field.type() == FieldType.AUTO_NUMBER && field.kind() != DefinitionKind.SYSTEM)
                .map(field -> record.fields().get(field.apiName())).filter(String.class::isInstance)
                .map(String.class::cast).findFirst().orElse("");
    }

    /** Where a person reads the record, on this tab of it. */
    static String address(ObjectDefinition object, DataRecord record, FillTab tab) {
        String page = record.fields().get(RecordSets.APPLICATION_FIELD) instanceof String application
                ? "/apps/" + application + "/o-" + object.apiName() + "/records/" + record.id()
                : "/records/" + object.apiName() + "/" + record.id();
        return page + "?tab=" + tab.key();
    }
}
