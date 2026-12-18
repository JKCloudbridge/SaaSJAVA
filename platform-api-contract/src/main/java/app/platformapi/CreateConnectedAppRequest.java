package app.platformapi;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Registers a connected application (Sprint 31, ADR-0267). It acts as the person who registers it; there is no field
 * to choose another member, on purpose.
 *
 * @param name a name for people, 1 to 80 characters
 * @param description what it is for, up to 500 characters; may be absent
 * @param scopes the scopes it will hold, at least one, by key (the list is {@code GET /connected-apps/catalogue})
 * @param objects the API names of the only objects it may use, or absent for every object its member may reach
 * @param tokenMinutes how long its tokens live, within the limits of the catalogue; absent for the default
 * @param kind {@code MACHINE} (the default) or {@code USER_APP}: software made by someone else that acts as each
 *        person who consents (Sprint 31A). A user application acts as nobody in particular, so it is never given a
 *        member
 * @param redirectUris for a user application, the exact addresses it may be sent back to (one to five); none for a
 *        machine application
 * @param confidential for a user application, whether it can keep a secret (the default); false for a public client
 * @param allowsRefresh for a user application, whether it may be given refresh tokens
 */
public record CreateConnectedAppRequest(
        @NotBlank @Size(max = 80) String name,
        @Size(max = 500) String description,
        @NotNull @Size(min = 1, max = 10) List<@NotBlank @Size(max = 40) String> scopes,
        @Size(max = 50) List<@Pattern(regexp = "^[A-Za-z][A-Za-z0-9_]{0,79}$") String> objects,
        Integer tokenMinutes,
        @Pattern(regexp = "^(MACHINE|USER_APP)$") String kind,
        @Size(max = 5) List<@NotBlank @Size(max = 2048) String> redirectUris,
        Boolean confidential,
        Boolean allowsRefresh) {

    public CreateConnectedAppRequest {
        scopes = scopes == null ? null : List.copyOf(scopes);
        objects = objects == null ? null : List.copyOf(objects);
        redirectUris = redirectUris == null ? null : List.copyOf(redirectUris);
    }

    /** Prints nothing typed: the name and the description are an administrator's words. */
    @Override
    public String toString() {
        return "CreateConnectedAppRequest[redacted]";
    }
}
