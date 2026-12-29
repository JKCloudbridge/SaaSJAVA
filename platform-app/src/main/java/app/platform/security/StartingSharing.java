package app.platform.security;

import app.platformapi.QueryFilterNode;
import java.util.List;

/**
 * The record sharing a shipped object starts with (ADR-0324): a default and record level policies for everyone who may
 * use the object. An administrator can change the default and change or remove each policy, and a removed policy never
 * comes back. It is not the same as a fixed default ({@link ObjectCatalog.ObjectInfo#sharingFixed}), which nobody can
 * change.
 *
 * @param defaultAccess {@code PRIVATE} or {@code PUBLIC_READ} until an administrator saves a setting; null to start as
 *        Public Read/Write like every other object
 * @param policies the policies the object starts with
 */
public record StartingSharing(String defaultAccess, List<Policy> policies) {

    /**
     * One policy an object starts with. It is always for everyone who may use the object: no organization's roles or
     * groups are known to a shipped file.
     *
     * @param key names the declaration for ever, so that a removed policy is not written again
     * @param name what the administrator sees
     * @param criterion the condition, in the query filter model
     * @param accessLevel {@code READ}, {@code READ_WRITE} or {@code READ_WRITE_DELETE}
     */
    public record Policy(String key, String name, QueryFilterNode criterion, String accessLevel) {

        @Override
        public String toString() {
            return "Policy[" + key + "]";
        }
    }

    private static final StartingSharing NONE = new StartingSharing(null, List.of());

    /** Copies the list. */
    public StartingSharing {
        policies = policies == null ? List.of() : List.copyOf(policies);
    }

    /** An object that starts like every other one. */
    public static StartingSharing none() {
        return NONE;
    }
}
