package app.platform.data.internal;

import app.platform.data.DataRecord;
import app.platform.data.RecordWriteRule;
import app.platform.metadata.ObjectBehaviour;
import app.platform.metadata.ObjectDefinition;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The values a shipped object's file declares the platform writes (ADR-0327), worked out inside the write pipeline from
 * the record as it is and as it will be. Knows no object by name.
 */
@Component
final class DeclaredValues {

    private final Today today;

    DeclaredValues(Today today) {
        this.today = today;
    }

    /**
     * What the save adds to the record.
     *
     * @param object the object being written
     * @param current the record as it is, or null on a create
     * @param merged the record as the save makes it
     * @param saver the member who saves, or null when the platform writes
     */
    RecordWriteRule.Changes apply(ObjectDefinition object, DataRecord current, Map<String, Object> merged,
            UUID saver) {
        List<ObjectBehaviour.PlatformValue> values = object.behaviour().values();
        if (values.isEmpty()) {
            return RecordWriteRule.Changes.none();
        }
        Map<String, Object> held = current == null ? Map.of() : current.fields();
        Map<String, Object> set = new LinkedHashMap<>();
        List<String> clear = new ArrayList<>();
        for (ObjectBehaviour.PlatformValue value : values) {
            if (value.writes() == ObjectBehaviour.Writes.VALUE) {
                // Written when the record is made, unless the platform itself gave one (a member never can).
                if (current == null && merged.get(value.field()) == null) {
                    set.put(value.field(), value.is());
                }
                continue;
            }
            Object before = held.get(value.when());
            Object after = merged.get(value.when());
            if (WritePipeline.sameValue(before, after)) {
                continue;
            }
            Object written = switch (value.writes()) {
                case SAVER -> after == null || saver == null ? null : saver.toString();
                case TODAY -> value.is().equals(after) ? today.date().toString() : null;
                case VALUE -> throw new IllegalStateException("a fixed value watches no field");
            };
            boolean leaves = value.writes() == ObjectBehaviour.Writes.SAVER || value.is().equals(before);
            if (written != null) {
                set.put(value.field(), written);
            } else if (leaves && held.containsKey(value.field())) {
                clear.add(value.field());
            }
        }
        return new RecordWriteRule.Changes(set, clear);
    }
}
