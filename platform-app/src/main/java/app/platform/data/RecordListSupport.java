package app.platform.data;

import app.platformapi.RecordListActionView;
import app.platformapi.RecordListResultView;
import app.platformapi.RecordListView;
import java.util.UUID;

/**
 * What a module that owns an object adds to the list of its rows on the record above them (AP2, ADR-0333): buttons,
 * and words about rows that are worth a look. The record store asks it only for a caller who may read that record and
 * the rows' object; everything a button does goes through the record store as the caller, who is judged as for any
 * write.
 *
 * <p>Nothing asked or answered is ever logged.
 */
public interface RecordListSupport {

    /** The object of the rows. */
    String object();

    /** The buttons offered to the caller on the rows of this record, and what is worth a look in them. */
    RecordListView describe(UUID parentId);

    /**
     * Does what a button does.
     *
     * @param key the key of a button {@link #describe} offers
     * @return what it did; empty of actions it does not offer
     * @throws app.platformapi.ApiException {@code NOT_FOUND} for a key that is not offered
     */
    RecordListResultView run(String key, UUID parentId);

    /** The button with this key, among those offered. */
    default boolean offers(String key, UUID parentId) {
        return describe(parentId).actions().stream().map(RecordListActionView::key).anyMatch(key::equals);
    }
}
