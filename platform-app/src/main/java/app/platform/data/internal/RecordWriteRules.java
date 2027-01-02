package app.platform.data.internal;

import app.platform.data.DataRecord;
import app.platform.data.RecordWriteRule;
import app.platform.metadata.ObjectDefinition;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** Lazy discovery avoids a dependency cycle between a domain rule and the public record API it may read. */
@Component
final class RecordWriteRules {
    private final ObjectProvider<RecordWriteRule> rules;

    RecordWriteRules(ObjectProvider<RecordWriteRule> rules) {
        this.rules = rules;
    }

    RecordWriteRule.Changes prepare(ObjectDefinition object, DataRecord current, Map<String, Object> merged,
            Set<String> editable, boolean platform) {
        var set = new java.util.LinkedHashMap<String, Object>();
        var clear = new java.util.ArrayList<String>();
        rules.orderedStream().filter(rule -> rule.serves(object.apiName())).forEach(rule -> {
            RecordWriteRule.Changes changes = rule.prepare(object.apiName(), current, Map.copyOf(merged), editable,
                    platform);
            Set<String> named = new java.util.HashSet<>(changes.set().keySet());
            named.addAll(changes.clear());
            for (String field : named) {
                if (!rule.writes().contains(field)
                        || !object.field(field).map(value -> value.platformWritten()).orElse(false)) {
                    throw new IllegalStateException("A write rule may contribute only its platform-written fields");
                }
            }
            set.putAll(changes.set());
            clear.addAll(changes.clear());
        });
        return new RecordWriteRule.Changes(set, clear);
    }

    Map<String, Object> startingValues(ObjectDefinition object, Map<String, Object> values,
            java.time.LocalDate today) {
        var starting = new java.util.LinkedHashMap<String, Object>();
        rules.orderedStream().filter(rule -> rule.serves(object.apiName())).forEach(rule -> starting.putAll(
                rule.startingValues(object.apiName(), java.util.Collections.unmodifiableMap(values), today)));
        return starting;
    }

    Set<String> requiredFields(ObjectDefinition object, String recordType) {
        return rules.orderedStream().filter(rule -> rule.serves(object.apiName()))
                .flatMap(rule -> rule.requiredFields(object.apiName(), recordType).stream())
                .collect(java.util.stream.Collectors.toSet());
    }

    void removedOrRestored(DataRecord record) {
        rules.orderedStream().filter(rule -> rule.serves(record.objectApiName()))
                .forEach(rule -> rule.removedOrRestored(record));
    }

    void ownerChanged(DataRecord before, DataRecord after) {
        rules.orderedStream().filter(rule -> rule.serves(after.objectApiName()))
                .forEach(rule -> rule.ownerChanged(before, after));
    }

    void stored(DataRecord before, DataRecord after) {
        rules.orderedStream().filter(rule -> rule.serves(after.objectApiName()))
                .forEach(rule -> rule.stored(before, after));
    }

    /**
     * @param recordType the record type the write asks for, or null for no change
     */
    void checkLocked(ObjectDefinition object, DataRecord current, String recordType, Map<String, Object> set,
            java.util.List<String> clear) {
        if (current == null) {
            return;
        }
        boolean otherType = recordType != null && !recordType.equals(current.recordType());
        rules.orderedStream().filter(rule -> rule.serves(object.apiName())).forEach(rule -> {
            boolean changed = rule.lockedFields(current).stream().anyMatch(field ->
                    set.containsKey(field) && !WritePipeline.sameValue(current.fields().get(field), set.get(field))
                            || clear.contains(field) && current.fields().containsKey(field));
            if (changed || otherType && rule.typeLocked(current)) {
                throw app.platformapi.ApiException.validation("fields", rule.lockedWords());
            }
        });
    }

    boolean typeLocked(DataRecord current) {
        return current != null && rules.orderedStream().filter(rule -> rule.serves(current.objectApiName()))
                .anyMatch(rule -> rule.typeLocked(current));
    }

    Set<String> locked(DataRecord current) {
        if (current == null) {
            return Set.of();
        }
        return rules.orderedStream().filter(rule -> rule.serves(current.objectApiName()))
                .flatMap(rule -> rule.lockedFields(current).stream()).collect(java.util.stream.Collectors.toSet());
    }

    String uniqueWords(String object, String field, String fallback) {
        // The words first: this is also asked after the database refused a duplicate, when the transaction can run no
        // statement, and whether a rule serves an object may read the metadata. Only a rule with words is asked.
        return rules.orderedStream().filter(rule -> rule.uniqueWords(field) != null && rule.serves(object))
                .map(rule -> rule.uniqueWords(field)).findFirst().orElse(fallback);
    }
}
