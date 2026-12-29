package app.platformapi;

import jakarta.validation.constraints.NotNull;

/**
 * Where a permission on an object comes from.
 *
 * @param kind {@code PROFILE}, {@code ACCESS_POLICY} or {@code INDIVIDUAL_GRANT}
 * @param name the profile's or the access policy's name; absent for an individual grant
 */
public record AccessSourceView(@NotNull String kind, String name) {

    @Override
    public String toString() {
        return "AccessSourceView[" + kind + "]";
    }
}
