package app.platform.inspection.internal;

import app.platform.data.BackgroundRecords;
import app.platform.data.DataRecord;
import app.platform.metadata.DefinitionKind;
import app.platform.metadata.FieldConfiguration.ReferenceConfiguration;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.FieldType;
import app.platform.metadata.Metadata;
import app.platform.metadata.ObjectDefinition;
import app.platform.metadata.RecordScreens.ChildReaders;
import app.platform.metadata.RecordScreens.FillTab;
import app.platformapi.QueryFilterNode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * How a record and the fill-ins of its tabs are tied (AP2, ADR-0333), for the other parts of the feature: which tabs an
 * object declares, which record a fill-in belongs to (the record's own link, or that of a record below it, kept by the
 * write pipeline) and whose names stand on a record. It decides nothing about who may see anything.
 */
@Component
class RecordFillLinks {

    private static final int PAGE = 200;

    /**
     * A record and the tab of it that holds a fill-in.
     *
     * @param row the record below it that holds this fill-in, for a tab with rows; else null
     */
    record Home(ObjectDefinition object, FillTab tab, DataRecord record, DataRecord row) {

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

    /** The object that holds the tab's link to the document and to the fill-in: the record's own, or its rows'. */
    ObjectDefinition holder(ObjectDefinition object, FillTab tab) {
        return tab.rows().flatMap(rows -> metadata.object(rows.object())).orElse(object);
    }

    String fillObject(ObjectDefinition object, FillTab tab) {
        return target(holder(object, tab), tab.fillField());
    }

    String templateObject(ObjectDefinition object, FillTab tab) {
        return target(holder(object, tab), tab.templateField());
    }

    /** The live rows of a tab below a record, in their order. Read as the platform: the caller judges who sees them. */
    List<DataRecord> rows(FillTab tab, UUID recordId) {
        return tab.rows().map(rows -> {
            List<DataRecord> all = below(rows.object(), rows.link(), recordId);
            all.sort(Comparator.comparingLong((DataRecord row) -> row.fields().get(rows.orderField())
                    instanceof Number order ? order.longValue() : Long.MAX_VALUE)
                    .thenComparing(DataRecord::createdAt).thenComparing(DataRecord::id));
            return all;
        }).orElse(List.of());
    }

    /** The live records of the object whose link names the record, read as the platform. */
    List<DataRecord> below(String object, String link, UUID recordId) {
        QueryFilterNode selection = new QueryFilterNode("EQ", null, link, List.of(recordId.toString()));
        List<DataRecord> all = new ArrayList<>();
        List<DataRecord> page = records.scan(object, selection, null, PAGE);
        while (!page.isEmpty()) {
            all.addAll(page);
            page = page.size() < PAGE ? List.of() : records.scan(object, selection, page.get(page.size() - 1).id(),
                    PAGE);
        }
        return all;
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

    /**
     * Whether some record chose the document for a tab whose form nobody submits (AP5): such fill-ins stay drafts, so a
     * report that counts only approved ones leaves them out.
     */
    boolean neverReviewed(String templateObject, UUID templateId) {
        return metadata.objects().stream().anyMatch(object -> object.behaviour().screens().fillTabs().stream()
                .filter(tab -> tab.rows().isEmpty() && !tab.submitByPerson()
                        && target(object, tab.templateField()).equals(templateObject))
                .anyMatch(tab -> !records.pointing(object.apiName(), tab.templateField(), templateId).isEmpty()));
    }

    /** The record a fill-in belongs to, or empty for a fill-in that was started from its document. */
    Optional<Home> homeOf(String fillObject, UUID fillId) {
        for (ObjectDefinition object : metadata.objects()) {
            for (FillTab tab : object.behaviour().screens().fillTabs()) {
                if (!fillObject(object, tab).equals(fillObject)) {
                    continue;
                }
                String holder = tab.holder(object.apiName());
                for (UUID id : records.pointing(holder, tab.fillField(), fillId)) {
                    Optional<Home> home = records.find(holder, id).flatMap(found -> home(object, tab, found));
                    if (home.isPresent()) {
                        return home;
                    }
                }
            }
        }
        return Optional.empty();
    }

    private Optional<Home> home(ObjectDefinition object, FillTab tab, DataRecord holding) {
        if (tab.rows().isEmpty()) {
            return Optional.of(new Home(object, tab, holding, null));
        }
        return id(holding.fields().get(tab.rows().get().link()))
                .flatMap(parent -> records.find(object.apiName(), parent))
                .map(parent -> new Home(object, tab, parent, holding));
    }

    /** The people named on the record and on the records below it, with its owner. */
    Set<UUID> people(FillTab tab, DataRecord record) {
        Set<UUID> people = named(tab, record);
        for (ChildReaders child : tab.childReaders()) {
            below(child.object(), child.link(), record.id()).forEach(row -> child.fields()
                    .forEach(field -> id(row.fields().get(field)).ifPresent(people::add)));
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

    /** Where a person reads the record, on this tab of it, with the row open for a tab with rows. */
    static String address(Home home) {
        DataRecord record = home.record();
        String object = home.object().apiName();
        String page = record.fields().get(RecordSets.APPLICATION_FIELD) instanceof String application
                ? "/apps/" + application + "/o-" + object + "/records/" + record.id()
                : "/records/" + object + "/" + record.id();
        return page + "?tab=" + home.tab().key() + (home.row() == null ? "" : "&row=" + home.row().id());
    }
}
