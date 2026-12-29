package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * One thing that was looked at when asking why a person reaches a record.
 *
 * @param kind {@code MODIFY_ALL}, {@code VIEW_ALL}, {@code DEFAULT}, {@code OWNER}, {@code HIERARCHY},
 *        {@code POLICY} (a record level policy) or {@code SHARE} (a share of the record)
 * @param name the policy's name, or the name of the group or role a share goes to; absent otherwise
 * @param status {@code APPLIES} (it gives something on this record), {@code NOT_MET} (looked at, it does not cover this
 *        record), {@code NOT_FOR_PERSON} (a policy that is not meant for this person), {@code NOT_HELD} (the person
 *        does not hold the permission) or {@code OFF} (switched off for the object)
 * @param gives what it gives on this record, before what the person's access policies allow on the object
 * @param grantedBy for {@code MODIFY_ALL} and {@code VIEW_ALL}: what gives the permission
 */
public record AccessReasonView(@NotNull String kind, String name, @NotNull String status,
        @NotNull AccessRightsView gives, @NotNull List<AccessSourceView> grantedBy) {

    /** Copies the list. */
    public AccessReasonView {
        grantedBy = grantedBy == null ? List.of() : List.copyOf(grantedBy);
    }

    @Override
    public String toString() {
        return "AccessReasonView[" + kind + " " + status + "]";
    }
}
