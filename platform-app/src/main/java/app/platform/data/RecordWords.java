package app.platform.data;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Reading as a member who is not the caller (AP2, ADR-0334): for a text that is made for somebody when no request of
 * theirs is running, such as a mail at the moment it is sent. Everything is judged as for that member's own read.
 */
public interface RecordWords {

    /** Runs the work as the member, in the organization of the thread; empty when they are no member of it. */
    <T> Optional<T> as(UUID userId, String object, Supplier<T> work);

    /**
     * The values of the fields in words, for those the person may read and that hold one; nothing for any other, and
     * nothing at all for a record they cannot read. Never logged.
     */
    Map<String, String> read(String object, UUID recordId, UUID userId, List<String> fields);
}
