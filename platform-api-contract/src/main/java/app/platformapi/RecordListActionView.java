package app.platformapi;

import jakarta.validation.constraints.NotNull;

/**
 * One button on a list of rows (AP2, ADR-0333).
 *
 * @param key what to ask for
 * @param label the words of the button
 */
public record RecordListActionView(@NotNull String key, @NotNull String label) {
}
