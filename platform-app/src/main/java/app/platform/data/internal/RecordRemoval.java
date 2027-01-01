package app.platform.data.internal;

import app.platform.data.DataRecord;
import app.platform.data.SlotCopy;
import app.platform.data.StorageStrategy;
import app.platform.data.UniqueValueTakenException;
import app.platform.metadata.FieldConfiguration.ReferenceConfiguration;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.FieldType;
import app.platform.metadata.Metadata;
import app.platform.metadata.ObjectDefinition;
import app.platform.security.Decisions;
import app.platform.security.ObjectAction;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * What removing a record and bringing it back does to the records that point at it and that belong to it (Sprint 16,
 * ADR-0106). The behaviour is a setting of each link field (ADR-0063):
 * <ul>
 *   <li><strong>clear</strong> (a lookup): the pointer of every record that points at the removed one is emptied, in
 *       the same transaction, and the record keeps everything else;</li>
 *   <li><strong>refuse</strong> (a lookup; always for a required one): the record cannot be removed while a live record
 *       points at it. The answer says that records refer to it and names none of them (they may be records the caller
 *       may not see);</li>
 *   <li><strong>cascade</strong> (a master-detail): the details go to the recycle bin together with the master, marked
 *       with it, so that restoring the master brings back exactly those and not the details a person removed on
 *       purpose before.</li>
 * </ul>
 * The whole removal is planned first and carried out only if the plan is allowed, in one transaction with the removal
 * itself, and it is bounded: a removal that would touch more than {@code platform.data.links.max-affected} other
 * records is refused with that bound, so that one request never holds a huge transaction (a job or an administrator
 * decides what to do about such a record).
 *
 * <p>Removing the details needs the permission to delete in each detail object too: a member must not be able to remove
 * through a master what they could not remove directly. Records in the recycle bin do not count: they neither block the
 * removal nor change; when they come back their links are checked (a pointer to a record that is gone is emptied, a
 * detail whose master is gone is not restored).
 */
@Component
class RecordRemoval {

    static final String REFERRED_TO = "Other records refer to this record, so it cannot be removed. Remove or change "
            + "those records first.";
    /** The batches of the link fill a removal may run itself before it asks the caller to try again. */
    private static final int INLINE_BATCHES = 2;

    static final String NOT_READY = "The links of this kind of record are still being prepared. Try again in a few "
            + "minutes.";
    static final String KEPT_DETAILS = "Records that belong to this one are kept, so it cannot be removed.";
    static final String NOT_ALLOWED = "You may not remove the records that belong to this one.";
    static final String MASTER_GONE = "The record this one belongs to is in the recycle bin or gone, so this record "
            + "cannot come back by itself. Restore the record it belongs to instead.";

    private record Doomed(String object, UUID id) {
    }

    private record Pointer(String object, UUID id, String field) {
    }

    private record Plan(List<Doomed> removedWith, List<Pointer> toClear) {
    }

    private final StorageStrategy storage;
    private final RecordLinks links;
    private final RecordSlots slots;
    private final RecordChanges changes;
    private final Metadata metadata;
    private final Decisions decisions;
    private final RecordProperties.Links limits;
    private final LinkBackfill linkFill;
    private final FormulaResults formulas;
    private final RecordPermission permission;
    private final RecordLockGuard lockGuard;
    private final OwnerFromMaster owners;
    private final RecordWriteRules writeRules;

    RecordRemoval(StorageStrategy storage, RecordLinks links, RecordSlots slots, RecordChanges changes,
            Metadata metadata, Decisions decisions, RecordProperties properties, LinkBackfill linkFill,
            FormulaResults formulas, RecordPermission permission, RecordLockGuard lockGuard, OwnerFromMaster owners,
            RecordWriteRules writeRules) {
        this.writeRules = writeRules;
        this.owners = owners;
        this.lockGuard = lockGuard;
        this.permission = permission;
        this.linkFill = linkFill;
        this.formulas = formulas;
        this.storage = storage;
        this.links = links;
        this.slots = slots;
        this.changes = changes;
        this.metadata = metadata;
        this.decisions = decisions;
        this.limits = properties.links();
    }

    // ---- removing ----

    /**
     * Moves a live record to the recycle bin, carrying out what its links say.
     *
     * @return the record as it is in the recycle bin, or null when there is no live record with the identifier
     */
    DataRecord delete(RecordGate.Passed passed, UUID id) {
        DataRecord root = storage.find(passed.object().apiName(), id);
        if (root == null || root.deleted()) {
            return null;
        }
        requireDeletable(passed.object(), root);
        Plan plan = plan(passed, root);
        requireNoneLocked(passed, plan);
        for (Doomed doomed : plan.removedWith()) {
            DataRecord removed = storage.softDelete(doomed.object(), doomed.id(), passed.userId(), root.id());
            if (removed != null) {
                changes.removedWithAnother(removed.objectApiName(), removed.id(), removed.version());
                writeRules.removedOrRestored(removed);
            }
        }
        for (Pointer pointer : plan.toClear()) {
            clearPointer(pointer.object(), pointer.id(), pointer.field(), passed.userId());
        }
        DataRecord deleted = storage.softDelete(passed.object().apiName(), id, passed.userId());
        if (deleted != null) {
            writeRules.removedOrRestored(deleted);
        }
        if (deleted != null && (!plan.removedWith().isEmpty() || !plan.toClear().isEmpty())) {
            changes.removalSummary(passed.userId(), deleted.objectApiName(), deleted.id(),
                    plan.removedWith().size(), plan.toClear().size());
        }
        return deleted;
    }

    /** An object may say with which values of a field a record can be removed at all (ADR-0331). */
    private static void requireDeletable(ObjectDefinition object, DataRecord record) {
        object.behaviour().deletableWhile().ifPresent(rule -> {
            if (!(record.fields().get(rule.field()) instanceof String value && rule.values().contains(value))) {
                throw new ApiException(ErrorCode.CONFLICT, rule.words());
            }
        });
    }

    /**
     * A removal changes other records too: the details it takes with it and the pointers it clears. None of them may be
     * being approved (ADR-0148); the records of one object are locked in identifier order, the objects in name order.
     */
    private void requireNoneLocked(RecordGate.Passed passed, Plan plan) {
        Map<String, Set<UUID>> reached = new java.util.TreeMap<>();
        plan.removedWith().forEach(doomed -> reached.computeIfAbsent(doomed.object(), name -> new HashSet<>())
                .add(doomed.id()));
        plan.toClear().forEach(pointer -> reached.computeIfAbsent(pointer.object(), name -> new HashSet<>())
                .add(pointer.id()));
        reached.forEach((object, ids) -> lockGuard.requireOpenAmong(passed, object, ids));
    }

    /** Looks at everything the removal would touch and refuses, or lists what to do. Writes nothing. */
    private Plan plan(RecordGate.Passed passed, DataRecord root) {
        int max = limits.maxAffected();
        List<Doomed> removedWith = new ArrayList<>();
        List<Pointer> toClear = new ArrayList<>();
        Set<UUID> going = new HashSet<>();
        going.add(root.id());
        Deque<Doomed> queue = new ArrayDeque<>();
        queue.add(new Doomed(root.objectApiName(), root.id()));
        while (!queue.isEmpty()) {
            Doomed current = queue.poll();
            if (links.incomplete(current.object())) {
                // A new field, or one on a small object, is finished here; only a large object waits for the sweep.
                linkFill.fill(INLINE_BATCHES);
                if (links.incomplete(current.object())) {
                    throw new ApiException(ErrorCode.CONFLICT, NOT_READY);
                }
            }
            List<RecordLinkStore.Incoming> pointing = links.incoming(current.id(), max + 1);
            Map<String, Set<UUID>> live = liveAmong(pointing);
            // The details the member may remove, one question per object (ADR-0125), asked only when one is needed.
            Map<String, Set<UUID>> removable = new HashMap<>();
            for (RecordLinkStore.Incoming row : pointing) {
                if (!live.getOrDefault(row.sourceObject(), Set.of()).contains(row.sourceRecord())
                        || going.contains(row.sourceRecord())) {
                    continue;
                }
                FieldDefinition field = metadata.object(row.sourceObject()).flatMap(o -> o.field(row.field()))
                        .orElse(null);
                if (field == null) {
                    continue;
                }
                switch (RecordLinks.behaviourOf(field)) {
                    case REFUSE -> throw new ApiException(ErrorCode.CONFLICT, REFERRED_TO);
                    case CLEAR -> toClear.add(new Pointer(row.sourceObject(), row.sourceRecord(), row.field()));
                    case CASCADE -> {
                        if (metadata.object(row.sourceObject()).map(ObjectDefinition::retainRecords).orElse(false)) {
                            // The records that belong to this one are kept, so this one cannot go with them (ADR-0181).
                            throw new ApiException(ErrorCode.CONFLICT, KEPT_DETAILS);
                        }
                        if (!decisions.can(passed.membershipId(), row.sourceObject(), ObjectAction.DELETE)
                                .allowed()) {
                            throw new ApiException(ErrorCode.FORBIDDEN, NOT_ALLOWED);
                        }
                        // Not through a master what they could not remove directly, record by record (ADR-0125).
                        // The answer names no record: the member may not even see the detail.
                        if (!removable.computeIfAbsent(row.sourceObject(), object -> permission.deletable(
                                passed.membershipId(), object, live.getOrDefault(object, Set.of()), false))
                                .contains(row.sourceRecord())) {
                            throw new ApiException(ErrorCode.FORBIDDEN, NOT_ALLOWED);
                        }
                        metadata.object(row.sourceObject())
                                .filter(object -> object.behaviour().deletableWhile().isPresent())
                                .ifPresent(object -> requireDeletable(object,
                                        storage.find(row.sourceObject(), row.sourceRecord())));
                        going.add(row.sourceRecord());
                        Doomed doomed = new Doomed(row.sourceObject(), row.sourceRecord());
                        removedWith.add(doomed);
                        queue.add(doomed);
                    }
                    default -> throw new IllegalStateException("a delete behaviour this release does not know");
                }
                if (removedWith.size() + toClear.size() > max) {
                    throw new ApiException(ErrorCode.CONFLICT, "Removing this record would remove or change more "
                            + "than " + max + " other records, which is more than one request may do. Ask an "
                            + "administrator.");
                }
            }
        }
        return new Plan(removedWith, toClear);
    }

    /** Which of the pointing records are alive: one question per object. */
    private Map<String, Set<UUID>> liveAmong(List<RecordLinkStore.Incoming> pointing) {
        Map<String, List<UUID>> byObject = new LinkedHashMap<>();
        pointing.forEach(row -> byObject.computeIfAbsent(row.sourceObject(), name -> new ArrayList<>())
                .add(row.sourceRecord()));
        Map<String, Set<UUID>> live = new HashMap<>();
        byObject.forEach((object, ids) -> live.put(object, storage.liveIds(object, ids)));
        return live;
    }

    /** Empties one link of a record, as a change of that record by the platform (a new version, its pointer gone). */
    private void clearPointer(String object, UUID id, String field, UUID actor) {
        DataRecord record = storage.find(object, id);
        if (record == null || record.deleted()) {
            return;
        }
        ObjectDefinition definition = metadata.object(object).orElseThrow();
        Map<String, Object> after = new HashMap<>(record.fields());
        after.remove(field);
        SlotCopy copies = slots.copyIndexed(definition, after);
        DataRecord updated = storage.update(object, id, record.version(), record.recordType(), Map.of(),
                List.of(field), actor, copies);
        if (updated == null) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        links.sync(definition, id, Map.of(), List.of(field), actor);
        changes.pointerCleared(object, id, updated.version(), field);
    }

    // ---- bringing back ----

    /**
     * Takes a record out of the recycle bin, with the records that were removed together with it.
     *
     * @param binned the record, which the caller found in the recycle bin
     * @return the live record, or null when it was no longer in the recycle bin
     */
    DataRecord restore(RecordGate.Passed passed, DataRecord binned) {
        int[] cleared = new int[1];
        DataRecord restored = bringBack(passed.object(), binned, passed.userId(), cleared);
        if (restored == null) {
            return null;
        }
        int[] counts = new int[1];
        Deque<UUID> queue = new ArrayDeque<>();
        queue.add(restored.id());
        while (!queue.isEmpty()) {
            List<StorageStrategy.Removed> together = storage.removedWith(queue.poll(), limits.maxAffected() + 1);
            Map<String, Set<UUID>> removable = new HashMap<>();
            for (StorageStrategy.Removed removed : together) {
                if (counts[0] >= limits.maxAffected()) {
                    throw new ApiException(ErrorCode.CONFLICT, "Restoring this record would bring back more than "
                            + limits.maxAffected() + " other records, which is more than one request may do.");
                }
                if (!decisions.can(passed.membershipId(), removed.objectApiName(), ObjectAction.DELETE).allowed()
                        || !removable.computeIfAbsent(removed.objectApiName(), object -> permission.deletable(
                                passed.membershipId(), object, together.stream()
                                        .filter(other -> other.objectApiName().equals(object))
                                        .map(StorageStrategy.Removed::id).toList(), true))
                                .contains(removed.id())) {
                    throw new ApiException(ErrorCode.FORBIDDEN, NOT_ALLOWED);
                }
                DataRecord detail = storage.find(removed.objectApiName(), removed.id());
                ObjectDefinition definition = metadata.object(removed.objectApiName()).orElse(null);
                if (detail != null && detail.deleted() && definition != null) {
                    DataRecord back = bringBack(definition, detail, passed.userId(), cleared);
                    if (back != null) {
                        counts[0]++;
                        changes.restoredWithAnother(back.objectApiName(), back.id(), back.version());
                        queue.add(back.id());
                    }
                }
            }
        }
        if (counts[0] > 0) {
            changes.restoreSummary(passed.userId(), restored.objectApiName(), restored.id(), counts[0], cleared[0]);
        }
        return restored;
    }

    /**
     * Brings one record back: its links must point at live records (a master-detail whose master is gone refuses; a
     * lookup whose record is gone is emptied afterwards), its typed copies are computed again and its pointers are
     * written again.
     */
    private DataRecord bringBack(ObjectDefinition definition, DataRecord binned, UUID actor, int[] cleared) {
        List<String> dangling = new ArrayList<>();
        for (FieldDefinition field : RecordLinks.referenceFields(definition)) {
            UUID target = RecordLinks.uuidOf(binned.fields().get(field.apiName()));
            if (target != null && !targetIsAlive(field, target)) {
                if (field.type() == FieldType.MASTER_DETAIL) {
                    throw new ApiException(ErrorCode.CONFLICT, MASTER_GONE);
                }
                dangling.add(field.apiName());
            }
        }
        SlotCopy copies = slots.copyIndexed(definition, binned.fields());
        DataRecord restored;
        try {
            restored = storage.restore(definition.apiName(), binned.id(), actor, copies);
        } catch (UniqueValueTakenException refused) {
            // A record in the recycle bin never blocked the value, so it may be in use now (ADR-0111). The words say
            // that, never whose record holds it: the member may not be able to see it (ADR-0125).
            throw new ApiException(ErrorCode.CONFLICT, "This record cannot be brought back: a value in a unique "
                    + "field (" + copies.uniquePlaces().getOrDefault(refused.constraint(), "a unique field")
                    + ") is already in use, or the two records it links are already linked.");
        }
        if (restored == null) {
            return null;
        }
        links.syncAll(definition, restored, actor);
        // Its master may have been given to another owner while it was in the recycle bin (ADR-0331).
        restored = owners.restored(definition, restored, actor);
        writeRules.removedOrRestored(restored);
        // The formulas may have changed while the record was in the bin, and the recalculation reads only live
        // records: the record comes back with results that belong to the formulas of today (ADR-0113).
        boolean refreshed = formulas.refresh(definition, restored).written();
        for (String field : dangling) {
            clearPointer(definition.apiName(), restored.id(), field, actor);
            cleared[0]++;
        }
        return dangling.isEmpty() && !refreshed ? restored : storage.find(definition.apiName(), restored.id());
    }

    private boolean targetIsAlive(FieldDefinition field, UUID target) {
        ReferenceConfiguration reference = (ReferenceConfiguration) field.configuration();
        String name = reference.firstTarget();
        if (reference.several()) {
            name = storage.objectsOf(List.of(target)).get(target);
            if (name == null || !reference.pointsTo(name)) {
                return false;
            }
        }
        ObjectDefinition targetObject = metadata.object(name).orElse(null);
        if (targetObject == null) {
            return false;
        }
        if (targetObject.managedBy() != null) {
            return true;
        }
        return storage.liveIds(name, List.of(target)).contains(target);
    }

}
