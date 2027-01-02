package app.platformapi;

import jakarta.validation.constraints.NotNull;

/**
 * One fill-in tab a shipped object declares (AP2, ADR-0333).
 *
 * @param key the identity of the tab
 * @param label the words of the tab
 */
public record FillTabView(@NotNull String key, @NotNull String label) {
}
