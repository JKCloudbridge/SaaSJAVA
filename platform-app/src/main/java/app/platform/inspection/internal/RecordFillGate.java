package app.platform.inspection.internal;

import app.platform.data.DataRecord;
import app.platform.metadata.FieldConfiguration.PicklistConfiguration;
import app.platform.metadata.ObjectDefinition;
import app.platform.metadata.RecordScreens.FillTab;
import app.platform.sharedkernel.solution.FillGate;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Nothing more is typed into a fill-in whose record is in one of the statuses its tab calls closed (ADR-0333). */
@Component
class RecordFillGate implements FillGate {

    private final RecordFillLinks links;

    RecordFillGate(RecordFillLinks links) {
        this.links = links;
    }

    @Override
    public Optional<String> closed(String fillObject, UUID fillId) {
        return links.homeOf(fillObject, fillId)
                .filter(home -> home.tab().closedIn().contains(
                        String.valueOf(home.record().fields().get(home.tab().statusField()))))
                .map(RecordFillGate::words);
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
