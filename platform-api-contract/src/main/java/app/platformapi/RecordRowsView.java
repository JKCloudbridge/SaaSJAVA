package app.platformapi;

import jakarta.validation.constraints.NotNull;

/**
 * How the rows of a related list are kept on the record above them (AP2, ADR-0333): added, changed and removed in a
 * window, and moved.
 *
 * @param orderField the number that gives the rows their order
 * @param words what the rows are for, shown above them
 * @param mayAdd whether the caller may add a row here; the server decides again when they do
 */
public record RecordRowsView(@NotNull String orderField, @NotNull String words, boolean mayAdd) {
}
