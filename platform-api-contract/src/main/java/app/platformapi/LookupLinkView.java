package app.platformapi;

import jakarta.validation.constraints.NotNull;

/**
 * Where a linked record lives (ADR-0326): the object it belongs to and, for a record that has a screen of its own, the
 * address of that screen. Given only for a record the member may read.
 *
 * @param object the API name of the record's object
 * @param path the address of the record's own screen, or null: the record's ordinary page is the place to open
 */
public record LookupLinkView(@NotNull String object, String path) {
}
