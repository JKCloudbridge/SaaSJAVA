package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * What the consent screen shows, all of it from the server's own record of the pending request (Sprint 31A, ADR-0299,
 * ADR-0300). Nothing here comes from the address of the page or from the application's own request after it was
 * stored. The application's name and description are the words of the organization's administrator: plain text, never
 * markup or a link.
 *
 * @param applicationName the name the administrator gave the application
 * @param applicationDescription what it is for, in the administrator's words; may be empty
 * @param redirectHost the host the person will be sent back to, so a look-alike name can be seen for what it is
 * @param scopes what the application asks for, in plain words, each marked when it is new to this person
 * @param alreadyAllowed whether the person has already agreed to everything asked for, so that no question is needed
 * @param actingNote the words that say the application will act as the person and can do only what the person may
 * @param redirectNote the words that say where the person will be sent
 */
public record AuthorizationRequestView(@NotNull String applicationName, @NotNull String applicationDescription,
        @NotNull String redirectHost, @NotNull List<ConsentScopeView> scopes, boolean alreadyAllowed,
        @NotNull String actingNote, @NotNull String redirectNote) {

    public AuthorizationRequestView {
        scopes = List.copyOf(scopes);
    }

    /** Prints nothing: the name and the description are an administrator's words. */
    @Override
    public String toString() {
        return "AuthorizationRequestView[redacted]";
    }
}
