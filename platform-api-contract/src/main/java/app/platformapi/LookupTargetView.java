package app.platformapi;

import jakarta.validation.constraints.NotNull;

/**
 * One kind of record a link that can point to several may be set to by the member (ADR-0326). Only the kinds the
 * organization has and the member may read are listed.
 *
 * @param object the API name
 * @param label what people call one record of it
 */
public record LookupTargetView(@NotNull String object, @NotNull String label) {
}
