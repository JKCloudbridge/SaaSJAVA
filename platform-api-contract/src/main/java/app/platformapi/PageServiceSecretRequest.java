package app.platformapi;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * Replaces the signing secret of the page service (CP1, ADR-0323).
 *
 * @param overlapHours how long the earlier secret keeps signing as well, 0 to 24; 0 ends it at once (the answer to a
 *        secret that leaked)
 */
public record PageServiceSecretRequest(@Min(0) @Max(24) int overlapHours) {
}
