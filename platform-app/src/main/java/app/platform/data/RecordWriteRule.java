package app.platform.data;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Trusted domain contributions inside the ordinary record pipeline, after member input has passed its checks. */
public interface RecordWriteRule {

    /** The API name of the object this rule serves; of the first, when it serves several ({@link #serves}). */
    String object();

    /**
     * Whether the rule serves the object (FA13B, ADR-0226). A rule that serves the objects of several applications of
     * one kind answers for each of them; the default serves {@link #object()} alone.
     */
    default boolean serves(String objectApiName) {
        return object().equals(objectApiName);
    }

    /** Only declared platform-written fields may be contributed. */
    Set<String> writes();

    /**
     * What the rule contributes to a write.
     *
     * @param object the API name of the object being written, so a rule that serves several knows which
     * @param current the record as it is, or null on a create
     */
    Changes prepare(String object, DataRecord current, Map<String, Object> merged, Set<String> editableFields,
            boolean platform);

    /**
     * The values a new record of the object starts with where the caller gave none and emptied none, for fields a
     * person may write (ADR-0331). Unlike {@link #prepare} these are only a start: the caller's own value wins, and
     * each is judged like a value the caller typed.
     *
     * @param values the values the create has so far, as they arrived
     * @param today the day in the deployment's time zone
     */
    default Map<String, Object> startingValues(String object, Map<String, Object> values, LocalDate today) {
        return Map.of();
    }

    /**
     * The fields a record of the type must have beyond the ones its definition requires: the form marks them and a
     * write that leaves one without a value is refused.
     *
     * @param recordType the API name of the record type, or null when the record has none
     */
    default Set<String> requiredFields(String object, String recordType) {
        return Set.of();
    }

    default void stored(DataRecord before, DataRecord after) { }

    /** A record went to the recycle bin or came back, which does not pass the write pipeline; same transaction. */
    default void removedOrRestored(DataRecord record) { }

    /** A record was given to another owner, which does not pass the write pipeline; in the same transaction. */
    default void ownerChanged(DataRecord before, DataRecord after) { }

    default Set<String> lockedFields(DataRecord current) {
        return Set.of();
    }

    /** Whether the record keeps the record type it has; a change is refused in {@link #lockedWords}. */
    default boolean typeLocked(DataRecord current) {
        return false;
    }

    default String uniqueWords(String field) {
        return null;
    }

    default String lockedWords() {
        return "These fields can no longer be changed.";
    }

    record Changes(Map<String, Object> set, List<String> clear) {
        public Changes {
            set = Map.copyOf(set);
            clear = List.copyOf(clear);
        }

        public static Changes none() {
            return new Changes(Map.of(), List.of());
        }

        @Override
        public String toString() {
            return "Changes[redacted]";
        }
    }
}
