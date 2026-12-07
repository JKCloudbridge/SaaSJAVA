package app.platformapi;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * The person's answer to an application that asks to act for them (Sprint 31A, ADR-0299). Allow records the consent and
 * lets the application have a one-time code; Deny sends the standard {@code access_denied} to the application. Posted
 * only with the person's own session and the forgery token.
 *
 * @param request the identifier from the address of the consent page
 * @param allow true to allow, false to deny
 */
public record DecideAuthorizationRequest(@NotBlank @Size(max = 128) String request, boolean allow) {

    /** Prints nothing: the identifier is a one-time secret. */
    @Override
    public String toString() {
        return "DecideAuthorizationRequest[redacted]";
    }
}
