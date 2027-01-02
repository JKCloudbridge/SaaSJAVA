package app.platform.data;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The one change of a record the approval module may make on a person's behalf: what the approver typed, saved with
 * their decision (AP4, ADR-0335). It is the screen's change ({@link Records#updateFromScreen}) and nothing else of the
 * record store: the person's own gate, the write pipeline, and the lock that lets through only the open fields.
 */
public interface ApproverChanges {

    /**
     * Saves what the signed-in person changed, in the caller's transaction.
     *
     * @param expectedVersion the version of the record the person read
     * @throws app.platformapi.ApiException as {@link Records#updateFromScreen}
     */
    void save(String objectApiName, UUID recordId, long expectedVersion, Map<String, Object> set, List<String> clear);
}
