package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.util.Map;

/**
 * A new record a module offers from another record (ADR-0337), such as a report about one of its lines. The form of a
 * new record opens with these values; the save is judged as ever.
 *
 * @param object the object of the new record
 * @param link its field that points at the record it is offered from
 * @param label what people read on the button
 * @param values the values the new record starts with
 */
public record RecordStartView(@NotNull String object, @NotNull String link, @NotNull String label,
        @NotNull Map<String, String> values) {

    public RecordStartView {
        values = Map.copyOf(values);
    }
}
