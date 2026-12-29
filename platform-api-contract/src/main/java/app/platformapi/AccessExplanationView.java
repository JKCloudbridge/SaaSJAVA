package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

/**
 * Why a person does or does not reach a record (ADR-0324). It is the decision the lists make, taken apart.
 *
 * @param userId the person asked about
 * @param mayReadObject whether their access policies let them read records of the object at all; when they do not,
 *        nothing else is looked at and {@code reasons} is empty
 * @param mayChangeObject the same for changing
 * @param mayDeleteObject the same for deleting; never for an object that keeps its records
 * @param defaultAccess the default of the object
 * @param grantViaHierarchy whether the object grants access using the hierarchy
 * @param hierarchyAccess what the hierarchy gives: {@code READ} or {@code READ_WRITE}
 * @param result what the person may do with this record
 * @param reasons everything that was looked at
 * @param truncated whether a very large set of owners was cut, so that less may be given than the setup says
 */
public record AccessExplanationView(@NotNull UUID userId, boolean mayReadObject, boolean mayChangeObject,
        boolean mayDeleteObject, @NotNull String defaultAccess, boolean grantViaHierarchy,
        @NotNull String hierarchyAccess, @NotNull AccessRightsView result, @NotNull List<AccessReasonView> reasons,
        boolean truncated) {

    /** Copies the list. */
    public AccessExplanationView {
        reasons = List.copyOf(reasons);
    }
}
