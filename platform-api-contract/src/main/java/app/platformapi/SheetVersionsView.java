package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * The versions of one sheet the caller may see, newest first, without their grids (Functional track FA3, ADR-0186).
 *
 * <p>A caller who may only read the record the sheet belongs to sees the versions that are in use or were (active,
 * replaced, retired); a caller who may change the record sees every version. The server decides this again on every
 * request.
 *
 * @param versions the versions, highest number first
 * @param canChange whether the caller may start and change drafts: a hint for the screen, which offers the buttons
 *        only when it is true; every request that follows is decided again
 * @param limits what a grid may hold, so that the screen can say so before the person tries
 * @param canChangeHeld whether the caller may change the draft that is held for an approval request, if there is one
 *        (FA8): the people asked to decide that request and the people who manage access, whatever they may do to the
 *        record; a hint for the screen, decided again by the server
 * @param usedSheetKeys every key a tab of any version of this sheet has had, so that the author's editor gives a
 *        new tab a key no tab ever had (ED1); empty for a caller who may not change a draft; the server refuses a
 *        returning key again at save
 */
public record SheetVersionsView(@NotNull List<SheetVersionSummaryView> versions, @NotNull Boolean canChange,
        @NotNull SheetLimitsView limits, @NotNull Boolean canChangeHeld, @NotNull List<String> usedSheetKeys) {

    /** Copies the lists, so that they cannot be changed from outside. */
    public SheetVersionsView {
        versions = versions == null ? null : List.copyOf(versions);
        usedSheetKeys = usedSheetKeys == null ? List.of() : List.copyOf(usedSheetKeys);
    }
}
