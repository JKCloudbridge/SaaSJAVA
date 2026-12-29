package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * Asks why a person does or does not reach a record (ADR-0324). The person travels in the body, never in an address.
 *
 * @param userId the person asked about
 */
public record ExplainAccessRequest(@NotNull UUID userId) {
}
