package app.platform.security.internal;

import java.util.Arrays;
import java.util.Optional;

/**
 * How much a record level policy gives of the records it names (ADR-0116, ADR-0324). Each level holds the ones before
 * it. A share of one record has a type of its own with no delete level, so a share can never give one.
 */
enum PolicyAccess {

    /** See the record. */
    READ,

    /** See and change the record. */
    READ_WRITE,

    /** See, change and delete the record: move it to the recycle bin and restore it, never remove it for good. */
    READ_WRITE_DELETE;

    /** The stored and sent form. */
    String key() {
        return name();
    }

    /** Whether the level lets the record be changed. */
    boolean changes() {
        return this != READ;
    }

    /** Whether the level lets the record be deleted. */
    boolean deletes() {
        return this == READ_WRITE_DELETE;
    }

    /** The level with the key, or empty for one this release does not know. */
    static Optional<PolicyAccess> ofKey(String key) {
        return Arrays.stream(values()).filter(level -> level.key().equals(key)).findFirst();
    }
}
