package app.platform.data.internal;

import app.platform.data.DataRecord;
import app.platform.data.StorageStrategy;
import app.platform.metadata.FieldConfiguration.ReferenceConfiguration;
import app.platform.metadata.Metadata;
import app.platform.metadata.ObjectDefinition;
import app.platform.metadata.RecordScreens.LinkOffer;
import app.platform.sharedkernel.solution.LinkOfferRule;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * The links that offer only some records (AP2, ADR-0333): the one place that reads the value an offer depends on and
 * asks the rule, for the picker and for the save, so what is not offered cannot be linked by hand either. Who may read
 * a record stays the record store's own question.
 */
@Component
class OfferedLinks {

    private final Metadata metadata;
    private final StorageStrategy storage;
    private final ObjectProvider<LinkOfferRule> rules;

    OfferedLinks(Metadata metadata, StorageStrategy storage, ObjectProvider<LinkOfferRule> rules) {
        this.metadata = metadata;
        this.storage = storage;
        this.rules = rules;
    }

    /** Those of the candidates the offer's rule admits for the value; none when no rule answers. */
    Set<UUID> admitted(LinkOffer offer, String targetObject, String value, Collection<UUID> candidates) {
        return rules.orderedStream().filter(rule -> rule.rule().equals(offer.rule())).findFirst()
                .map(rule -> rule.admitted(targetObject, value, candidates)).orElse(Set.of());
    }

    /** The value the offer depends on: of this record, else of the record its {@code from} link points at. */
    String value(ObjectDefinition object, LinkOffer offer, Map<String, Object> record) {
        if (record.get(offer.by()) instanceof String text && !text.isBlank()) {
            return text;
        }
        return offer.from() == null ? null : valueAbove(object, offer, record.get(offer.from()));
    }

    /** The value on the record above, named by the identifier a link holds. */
    String valueAbove(ObjectDefinition object, LinkOffer offer, Object above) {
        UUID id = RecordLinks.uuidOf(above);
        if (id == null) {
            return null;
        }
        String parent = object.field(offer.from()).map(field -> ((ReferenceConfiguration) field.configuration())
                .firstTarget()).orElseThrow();
        DataRecord record = metadata.object(parent).isPresent() ? storage.find(parent, id) : null;
        return record != null && record.fields().get(offer.by()) instanceof String text && !text.isBlank() ? text
                : null;
    }

    /**
     * Judges the offered links of a write. A link that was set to a record that is not admitted is refused in the words
     * of one that does not exist; a link that stops being admitted because the value it depends on changed is emptied.
     */
    void check(ObjectDefinition object, Map<String, Object> held, Map<String, Object> merged,
            Map<String, Object> typed, List<String> cleared, Findings findings) {
        for (LinkOffer offer : object.behaviour().screens().offers().values()) {
            UUID target = RecordLinks.uuidOf(merged.get(offer.field()));
            if (target == null) {
                continue;
            }
            boolean linkChanged = changed(offer.field(), held, typed);
            boolean valueChanged = changed(offer.by(), held, typed) || cleared.contains(offer.by())
                    || offer.from() != null && changed(offer.from(), held, typed);
            if (!linkChanged && !valueChanged) {
                continue;
            }
            String value = value(object, offer, merged);
            String targetObject = object.field(offer.field())
                    .map(field -> ((ReferenceConfiguration) field.configuration()).firstTarget()).orElseThrow();
            boolean admitted = value == null ? offer.optional()
                    : admitted(offer, targetObject, value, List.of(target)).contains(target);
            if (admitted) {
                continue;
            }
            if (linkChanged) {
                findings.add(offer.field(), value == null ? offer.chooseWords() : WritePipeline.MISSING_LINK);
            } else {
                typed.remove(offer.field());
                merged.remove(offer.field());
                if (!cleared.contains(offer.field())) {
                    cleared.add(offer.field());
                }
            }
        }
    }

    private static boolean changed(String field, Map<String, Object> held, Map<String, Object> typed) {
        return typed.containsKey(field) && !Objects.equals(typed.get(field), held.get(field));
    }
}
