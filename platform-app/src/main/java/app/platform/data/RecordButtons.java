package app.platform.data;

import app.platformapi.RecordButtonView;
import java.util.List;
import java.util.UUID;

/**
 * The buttons a module that owns an object puts on its record's page (AP2, ADR-0334), for an act that is more than
 * saving values. The record store asks only for a caller who may read the record; the module decides who may press
 * which button, by the same check it refuses by.
 *
 * <p>Nothing asked or answered is ever logged.
 */
public interface RecordButtons {

    /** The object of the records. */
    String object();

    /** The buttons offered to the caller on this record as it is. */
    List<RecordButtonView> offered(DataRecord record);

    /**
     * Does what an offered button does.
     *
     * @param reason the reason typed, or null
     * @return what the person should know
     * @throws app.platformapi.ApiException {@code CONFLICT} in words when it cannot be done yet
     */
    List<String> press(String key, UUID recordId, String reason);
}
