package app.platform.inspection.internal;

import app.platform.metadata.FieldConfiguration.PicklistConfiguration;
import app.platform.sharedkernel.solution.FillGate;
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

    /** The words of a closed record, shared with the tab. */
    static String words(RecordFillLinks.Home home) {
        Object status = home.record().fields().get(home.tab().statusField());
        String label = home.object().field(home.tab().statusField())
                .map(field -> field.configuration() instanceof PicklistConfiguration list ? list.values().stream()
                        .filter(value -> value.value().equals(status)).map(value -> value.label()).findFirst()
                        .orElse(null) : null)
                .orElse(String.valueOf(status));
        return "The " + home.object().label().toLowerCase(java.util.Locale.ROOT) + " is " + label.toLowerCase(
                java.util.Locale.ROOT) + ", so nothing more can be typed in its forms.";
    }
}
