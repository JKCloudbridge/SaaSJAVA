package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * The tabs of a fill-in with what the server says about each (SH7, ADR-0264), in the order of the Revision it is pinned
 * to.
 *
 * @param tabs every tab of the Revision, the ones that take a fill-in and the information tabs
 */
public record SheetFillTabsView(@NotNull List<SheetFillTabView> tabs) {

    /** Copies the list, so that it cannot be changed from outside. */
    public SheetFillTabsView {
        tabs = tabs == null ? List.of() : List.copyOf(tabs);
    }
}
