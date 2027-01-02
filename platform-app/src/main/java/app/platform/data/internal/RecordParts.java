package app.platform.data.internal;

import app.platform.data.DataRecord;
import app.platform.metadata.FieldConfiguration.PicklistConfiguration;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.ObjectBehaviour.FixedWhile;
import app.platform.metadata.ObjectBehaviour.Part;
import app.platform.metadata.ObjectBehaviour.PlatformValue;
import app.platform.metadata.ObjectBehaviour.Writes;
import app.platform.metadata.ObjectDefinition;
import app.platform.security.Ability;
import app.platform.security.Permissions;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * The parts of a record that belong to one person at a time (ADR-0337), as the object's file declares them: which
 * fields a member may not write on a record as it is. It only takes away: object, field and record rights are asked
 * as ever. The one rule, for the write and for the form, so a screen offers exactly what a save accepts. A record that
 * is fixed (ADR-0338) is closed as a whole.
 */
@Component
class RecordParts {

    private final Permissions permissions;

    RecordParts(Permissions permissions) {
        this.permissions = permissions;
    }

    /**
     * The fields of parts that are closed to the member.
     *
     * @param current the record as it is, or null for a new one
     * @param merged the record as the write makes it, or empty when only the form of a new record is described
     * @return the closed fields, each with the words that say why; empty for an object with no part
     */
    Map<String, String> closed(ObjectDefinition object, DataRecord current, Map<String, Object> merged, UUID userId,
            UUID membershipId) {
        boolean override = membershipId != null && permissions.has(membershipId, Ability.APPROVALS_OVERRIDE_LOCK);
        Optional<FixedWhile> fixed = object.behaviour().fixedWhile()
                .filter(rule -> current != null && rule.holds(current.fields()) && !(override && rule.override()));
        if (fixed.isPresent()) {
            // A fixed record (ADR-0338): every field is closed, so the form and the save agree.
            return object.fields().stream().collect(Collectors.toUnmodifiableMap(FieldDefinition::apiName,
                    field -> fixed.get().words()));
        }
        List<Part> parts = object.behaviour().parts();
        if (parts.isEmpty() || override) {
            return Map.of();
        }
        return parts.stream().filter(part -> !open(object, part, current, merged, userId))
                .flatMap(part -> part.fields().stream().map(name -> Map.entry(name, words(object, part, name))))
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /** Every field that stands in a part: what a platform write other than a solution's own may not touch. */
    static Set<String> all(ObjectDefinition object) {
        Set<String> names = new LinkedHashSet<>();
        object.behaviour().parts().forEach(part -> names.addAll(part.fields()));
        return names;
    }

    private static boolean open(ObjectDefinition object, Part part, DataRecord current, Map<String, Object> merged,
            UUID userId) {
        if (userId == null) {
            return false;
        }
        // Judged on the record as it is; a new record has the status it starts with and the person it will name.
        Object status = current != null ? current.fields().get(part.status())
                : object.behaviour().values().stream()
                        .filter(value -> value.writes() == Writes.VALUE && value.field().equals(part.status()))
                        .map(PlatformValue::is).findFirst().orElse(null);
        Object person = current != null ? current.fields().get(part.person())
                : merged.isEmpty() && object.behaviour().creatorDefaults().contains(part.person()) ? userId.toString()
                        : merged.get(part.person());
        return status instanceof String now && part.during().contains(now) && userId.toString().equals(person);
    }

    private static String words(ObjectDefinition object, Part part, String name) {
        String who = label(object, part.person());
        List<String> during = object.field(part.status())
                .map(field -> field.configuration() instanceof PicklistConfiguration list ? list.values().stream()
                        .filter(value -> part.during().contains(value.value())).map(value -> value.label()).toList()
                        : part.during())
                .orElse(part.during());
        return "\"" + label(object, name) + "\" is written only by the " + who + " of this record, while its status "
                + "is " + String.join(" or ", during) + ".";
    }

    private static String label(ObjectDefinition object, String field) {
        return object.field(field).map(FieldDefinition::label).orElse(field);
    }
}
