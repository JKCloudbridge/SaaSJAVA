package app.platformapi;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Asks what an application is asking of the person (Sprint 31A, ADR-0300). The request identifier is the one the server
 * made when the application sent the person here; it travels in the body, never in an address, so it reaches no log.
 *
 * @param request the identifier from the address of the consent page
 */
public record ReadAuthorizationRequest(@NotBlank @Size(max = 128) String request) {

    /** Prints nothing: the identifier is a one-time secret. */
    @Override
    public String toString() {
        return "ReadAuthorizationRequest[redacted]";
    }
}
