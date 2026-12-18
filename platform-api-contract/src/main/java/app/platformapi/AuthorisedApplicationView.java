package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * An application the person has authorised, as the person sees it in their own list (Sprint 31A, ADR-0299). Taking
 * the consent back ends it and every access token and refresh token the application holds for the person, at once.
 *
 * @param id the identifier of the consent (used in the address that revokes it)
 * @param name the name the administrator gave the application
 * @param description what it is for, in the administrator's words; may be empty
 * @param redirectHosts the hosts the application sends the person back to
 * @param scopes what the person agreed to, in plain words
 * @param allowedAt when the person agreed
 * @param lastUsedAt when the application last used a token of the person (at most one minute behind), or null
 */
public record AuthorisedApplicationView(@NotNull UUID id, @NotNull String name, @NotNull String description,
        @NotNull List<String> redirectHosts, @NotNull List<ConsentScopeView> scopes, @NotNull Instant allowedAt,
        Instant lastUsedAt) {

    public AuthorisedApplicationView {
        redirectHosts = List.copyOf(redirectHosts);
        scopes = List.copyOf(scopes);
    }

    /** Prints nothing: the name and the description are an administrator's words. */
    @Override
    public String toString() {
        return "AuthorisedApplicationView[redacted]";
    }
}
