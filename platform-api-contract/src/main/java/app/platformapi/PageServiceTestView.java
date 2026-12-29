package app.platformapi;

import jakarta.validation.constraints.NotNull;

/**
 * What a signed test of the page service came to (CP1, ADR-0323): whether the address answered, and the platform's own
 * words. Nothing of what the service said is kept or shown.
 *
 * @param passed whether the address answered with a success
 * @param reason a stable key, {@code ok} when it passed
 * @param message the platform's own sentence
 * @param verified whether the service is verified as it stands now, so that it can be switched on
 */
public record PageServiceTestView(boolean passed, @NotNull String reason, @NotNull String message, boolean verified) {
}
