package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.util.Map;

/**
 * A button of a record's page that saves declared values through the ordinary change of the record (ADR-0327). Listed
 * only when the signed-in member may make that change to this record.
 *
 * @param key its permanent name
 * @param label what people read
 * @param set the field values to send with the record's version
 */
public record RecordQuickActionView(@NotNull String key, @NotNull String label, @NotNull Map<String, Object> set) {

    public RecordQuickActionView {
        set = Map.copyOf(set);
    }
}
