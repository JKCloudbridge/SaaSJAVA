package app.platform.data.internal;

import app.platform.data.DataRecord;
import app.platform.data.StorageStrategy;
import app.platform.metadata.FieldConfiguration.ReferenceConfiguration;
import app.platform.metadata.Metadata;
import app.platform.metadata.ObjectDefinition;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * A detail whose object says {@code ownerFollowsParent} belongs to whoever owns its master (ADR-0331): from the moment
 * it is made, when the master is given to another owner, and when it comes back from the recycle bin. Knows no object
 * by name.
 */
@Component
class OwnerFromMaster {

    private final StorageStrategy storage;
    private final RecordLinks links;
    private final RecordChanges changes;
    private final Metadata metadata;
    private final RecordWriteRules writeRules;
    private final int maxAffected;
    private final RecordLockGuard lockGuard;

    OwnerFromMaster(StorageStrategy storage, RecordLinks links, RecordChanges changes, Metadata metadata,
            RecordWriteRules writeRules, RecordProperties properties, RecordLockGuard lockGuard) {
        this.lockGuard = lockGuard;
        this.storage = storage;
        this.links = links;
        this.changes = changes;
        this.metadata = metadata;
        this.writeRules = writeRules;
        this.maxAffected = properties.links().maxAffected();
    }

    /** The owner of a record being made: its master's owner where the object says so, else the one given. */
    UUID ownerOfNew(ObjectDefinition object, Map<String, Object> values, UUID otherwise) {
        String field = object.behaviour().ownerFrom();
        if (field == null) {
            return otherwise;
        }
        UUID owner = masterOwner(object, field, RecordLinks.uuidOf(values.get(field)));
        return owner == null ? otherwise : owner;
    }

    /** Gives the details of a record that has a new owner to that owner, in the same transaction. */
    void follow(RecordGate.Passed passed, DataRecord master, UUID actor) {
        List<RecordLinkStore.Incoming> pointing = links.incoming(master.id(), maxAffected + 1);
        if (pointing.size() > maxAffected) {
            throw new ApiException(ErrorCode.CONFLICT, "More than " + maxAffected + " records belong to this one or "
                    + "point at it, which is more than one request may change. Ask an administrator.");
        }
        for (RecordLinkStore.Incoming row : pointing) {
            boolean follows = metadata.object(row.sourceObject())
                    .map(object -> row.field().equals(object.behaviour().ownerFrom())).orElse(false);
            if (follows) {
                // The owner is a field of the record, so one that is being approved refuses the change (ADR-0148).
                lockGuard.requireOpenAmong(passed, row.sourceObject(), List.of(row.sourceRecord()));
                DataRecord changed = give(row.sourceObject(), row.sourceRecord(), master.ownerId(), actor);
                if (changed != null) {
                    follow(passed, changed, actor);
                }
            }
        }
    }

    /** The record as it is after it was given back to its master's owner, where the object says it follows. */
    DataRecord restored(ObjectDefinition object, DataRecord record, UUID actor) {
        String field = object.behaviour().ownerFrom();
        if (field == null) {
            return record;
        }
        UUID owner = masterOwner(object, field, RecordLinks.uuidOf(record.fields().get(field)));
        if (owner == null) {
            return record;
        }
        DataRecord changed = give(object.apiName(), record.id(), owner, actor);
        return changed == null ? record : changed;
    }

    private DataRecord give(String object, UUID id, UUID owner, UUID actor) {
        DataRecord record = storage.find(object, id);
        if (record == null || record.deleted() || record.ownerId().equals(owner)) {
            return null;
        }
        DataRecord changed = storage.changeOwner(object, id, record.version(), owner, actor);
        if (changed == null) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        changes.ownerChanged(actor, object, id, changed.version(), record.ownerId(), owner);
        writeRules.ownerChanged(record, changed);
        return changed;
    }

    private UUID masterOwner(ObjectDefinition object, String field, UUID master) {
        if (master == null) {
            return null;
        }
        String masterObject = object.field(field)
                .map(found -> ((ReferenceConfiguration) found.configuration()).firstTarget()).orElseThrow();
        DataRecord found = storage.find(masterObject, master);
        return found == null ? null : found.ownerId();
    }
}
