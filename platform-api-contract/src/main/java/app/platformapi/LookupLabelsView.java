package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.util.Map;

/**
 * The names of linked records (Sprint 19, ADR-0129), by identifier. An identifier that is not here names a record the
 * member may not read, one that does not exist and one that is no longer available, and the answer does not say which.
 * The names are typed by people, so the answer never prints.
 *
 * @param labels the name of each record that could be named
 * @param links for each of those that has a page (a record, not a person): its object and, where the record has a
 *        screen of its own, the address of it (ADR-0326)
 */
public record LookupLabelsView(@NotNull Map<String, String> labels, @NotNull Map<String, LookupLinkView> links) {

    /** Copies the maps. */
    public LookupLabelsView {
        labels = labels == null ? Map.of() : Map.copyOf(labels);
        links = links == null ? Map.of() : Map.copyOf(links);
    }

    @Override
    public String toString() {
        return "LookupLabelsView[redacted]";
    }
}
