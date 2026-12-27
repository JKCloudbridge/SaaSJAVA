package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * The references of a fill-in to cells of other templates, in the order of the formulas (X1, ADR-0322): empty for the
 * usual fill-in. Asking never changes anything; the values are kept by a save, by Submit and by a refresh.
 *
 * @param references one for each reference
 * @param canRefresh whether the caller may ask for a refresh now (the person who fills it, while it can still
 *        change); presentation only: the request is decided again
 */
public record SheetFillReferencesView(@NotNull List<SheetFillReferenceView> references, @NotNull Boolean canRefresh) {

    /** Copies the list. */
    public SheetFillReferencesView {
        references = List.copyOf(references);
    }
}
