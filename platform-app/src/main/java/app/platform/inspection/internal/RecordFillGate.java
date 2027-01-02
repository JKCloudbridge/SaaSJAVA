package app.platform.inspection.internal;

import app.platform.data.BackgroundRecords;
import app.platform.data.DataRecord;
import app.platform.metadata.FieldConfiguration.PicklistConfiguration;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.ObjectDefinition;
import app.platform.metadata.RecordScreens.FillTab;
import app.platform.sharedkernel.solution.FillGate;
import app.platform.tenant.TenantContexts;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Nothing more is typed into a fill-in whose record is in one of the statuses its tab calls closed (ADR-0333), and
 * nothing by a person who filled in a draft and whom the record no longer names for it (AP5, ADR-0337): the draft waits
 * for the owner of the record to hand it over.
 */
@Component
class RecordFillGate implements FillGate {

    private final RecordFillLinks links;
    private final BackgroundRecords records;
    private final TenantContexts contexts;

    RecordFillGate(RecordFillLinks links, BackgroundRecords records, TenantContexts contexts) {
        this.links = links;
        this.records = records;
        this.contexts = contexts;
    }

    @Override
    public Optional<String> closed(String fillObject, UUID fillId) {
        Optional<RecordFillLinks.Home> found = links.homeOf(fillObject, fillId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        RecordFillLinks.Home home = found.get();
        if (home.tab().closedIn().contains(String.valueOf(home.record().fields().get(home.tab().statusField())))) {
            return Optional.of(words(home));
        }
        return replaced(home, fillObject, fillId);
    }

    /** The person asking filled it in and is no longer the one the record names (a tab whose filler is a field). */
    private Optional<String> replaced(RecordFillLinks.Home home, String fillObject, UUID fillId) {
        String field = home.tab().filledBy();
        UUID asking = contexts.current().map(context -> context.userId()).orElse(null);
        if (asking == null || home.row() != null || "ownerId".equals(field)) {
            return Optional.empty();
        }
        boolean holds = records.find(fillObject, fillId).map(header -> header.ownerId().equals(asking)).orElse(false);
        boolean named = RecordFillLinks.id(home.record().fields().get(field)).map(asking::equals).orElse(false);
        return holds && !named ? Optional.of(home.object().field(field).map(FieldDefinition::label).orElse(field)
                + " is now somebody else, who takes this form over.") : Optional.empty();
    }

    /**
     * A form that was started in a record goes on being filled in after its document is retired (AP3, ADR-0333): the
     * work of a record is never left half way.
     */
    @Override
    public boolean outlivesRetirement(String fillObject, UUID fillId) {
        return links.homeOf(fillObject, fillId).isPresent();
    }

    /** The words of a closed record, shared with the tab. */
    static String words(RecordFillLinks.Home home) {
        return words(home.object(), home.tab(), home.record());
    }

    static String words(ObjectDefinition object, FillTab tab, DataRecord record) {
        return "The " + lower(object.label()) + " is " + statusLabel(object, tab,
                record.fields().get(tab.statusField())) + ", so nothing more can be typed in its forms.";
    }

    /** The word people read for a value of the record's status, in small letters. */
    static String statusLabel(ObjectDefinition object, FillTab tab, Object status) {
        return lower(object.field(tab.statusField())
                .map(field -> field.configuration() instanceof PicklistConfiguration list ? list.values().stream()
                        .filter(value -> value.value().equals(status)).map(value -> value.label()).findFirst()
                        .orElse(null) : null)
                .orElse(String.valueOf(status)));
    }

    static String lower(String words) {
        return words.toLowerCase(Locale.ROOT);
    }
}
