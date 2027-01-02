package app.platform.sharedkernel.solution;

import java.util.Optional;
import java.util.UUID;

/**
 * Whether the record a fill-in belongs to still lets it be typed in (AP2, ADR-0333). The sheets module keeps the cells
 * and knows nothing of records; the module that ties a fill-in to a record answers. Asked before cells are saved or a
 * fill-in is submitted by a person, as the lock of an approval is.
 */
public interface FillGate {

    /**
     * The words that say why nothing more can be typed in this fill-in, or empty when it is open.
     *
     * @param fillObject the object of the fill-in's header
     * @param fillId the header record
     */
    Optional<String> closed(String fillObject, UUID fillId);

    /**
     * Whether this fill-in can still be saved and sent after the sheet version it was made on is retired. A fill-in
     * started from a document cannot; one that is part of a record's own work can (AP3, ADR-0333).
     */
    default boolean outlivesRetirement(String fillObject, UUID fillId) {
        return false;
    }
}
