package app.platformapi;

import jakarta.validation.constraints.NotNull;

/**
 * Where to send the person next, after they answered (Sprint 31A, ADR-0300): the exact address the administrator
 * registered for the application, with either the one-time code and the application's own state, or the standard error
 * and the state. The server builds it; the page only navigates to it. It carries a one-time code, so it is never
 * cached,
 * logged or audited.
 *
 * @param redirectTo the address to send the browser to
 * @param allowed whether the person allowed
 */
public record AuthorizationDecisionView(@NotNull String redirectTo, boolean allowed) {

    /** Prints nothing: the address carries a one-time code. */
    @Override
    public String toString() {
        return "AuthorizationDecisionView[redacted]";
    }
}
