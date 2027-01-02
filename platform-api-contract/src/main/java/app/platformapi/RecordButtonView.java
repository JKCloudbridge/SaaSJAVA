package app.platformapi;

import jakarta.validation.constraints.NotNull;

/**
 * A button of a record's page that a module carries out (AP2, ADR-0334), such as Schedule. Listed only when the
 * signed-in member may press it on this record as it is.
 *
 * @param key its permanent name
 * @param label what people read
 * @param confirm the question asked before it is pressed
 * @param reasonLabel set when pressing needs a reason: the words above the box; null otherwise
 */
public record RecordButtonView(@NotNull String key, @NotNull String label, @NotNull String confirm,
        String reasonLabel) {
}
