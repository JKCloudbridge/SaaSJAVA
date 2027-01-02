package app.platform.data.internal;

import app.platform.data.StorageStrategy;
import app.platform.security.Decisions;
import app.platform.security.ObjectAction;
import app.platform.security.RecordAction;
import app.platform.security.RecordRef;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * "May this member read, or change, this one record?" for the things that hang off a record: its shares, its owner and
 * its files (Sprint 17, ADR-0117, ADR-0120). It is the gate of {@link RecordGate} plus the evaluation of record-level
 * security for a single record ({@link Decisions#can(UUID, String, ObjectAction, RecordRef)}), asked in the order that
 * leaks nothing: a record that does not exist and one the member cannot reach answer alike ("not found"); only a record
 * the member can read and not change answers "forbidden", because they know it exists.
 *
 * <p>The writes of the records themselves (change, removal, restore) ask {@link RecordPermission}, which runs the same
 * conditions of {@link RecordVisibility} against the record (Sprint 17A, ADR-0125).
 */
@Component
class RecordAuthorization {

    private static final String NO_RECORD = "This record does not exist.";

    private final RecordGate gate;
    private final StorageStrategy storage;
    private final Decisions decisions;
    private final RecordLockGuard lockGuard;
    private final RecordPermission permission;

    RecordAuthorization(RecordGate gate, StorageStrategy storage, Decisions decisions, RecordLockGuard lockGuard,
            RecordPermission permission) {
        this.gate = gate;
        this.storage = storage;
        this.decisions = decisions;
        this.lockGuard = lockGuard;
        this.permission = permission;
    }

    /** The member may read the record (otherwise it does not exist for them). */
    RecordGate.Passed forRead(String objectApiName, UUID id) {
        RecordGate.Passed passed = gate.pass(objectApiName, ObjectAction.READ);
        requireReachable(passed, id);
        return passed;
    }

    /**
     * The member may change the record: they may use the object and change records of it, the record exists and they
     * can reach it, and they may change it, and the record is not being approved (ADR-0148; asked last, so that a
     * member who may not change the record learns nothing of an approval). Used for what is part of the record: its
     * files.
     */
    RecordGate.Passed forEdit(String objectApiName, UUID id) {
        RecordGate.Passed passed = gate.pass(objectApiName, ObjectAction.UPDATE);
        requireReachable(passed, id);
        requireEdit(passed, id);
        return passed;
    }

    /**
     * Who may add a file, and why.
     *
     * @param passed the member and the object
     * @param byStep whether the waiting step of an approval admits it (AP4, ADR-0335)
     */
    record FileAdd(RecordGate.Passed passed, boolean byStep) {
    }

    /**
     * As {@link #forEdit}, for adding a file: the person a waiting step asks may add one when the step says so, without
     * record-level edit access and despite the lock. Removing a file stays {@link #forEdit}.
     */
    FileAdd forFileAdd(String objectApiName, UUID id) {
        RecordGate.Passed passed = gate.pass(objectApiName, ObjectAction.UPDATE);
        requireReachable(passed, id);
        if (lockGuard.admitsFileAdd(passed, id)) {
            return new FileAdd(passed, true);
        }
        requireEdit(passed, id);
        return new FileAdd(passed, false);
    }

    /** In the transaction that completes an upload a step admitted: the step must still be waiting. */
    void completeStepFile(RecordGate.Passed passed, UUID id, UUID fileId) {
        if (!lockGuard.admitsFileAdd(passed, id)) {
            throw new ApiException(ErrorCode.CONFLICT, "Your step ended while the file was uploading, so it was not "
                    + "added.");
        }
        lockGuard.fileAdded(passed, id, fileId);
    }

    private void requireEdit(RecordGate.Passed passed, UUID id) {
        if (!decisions.can(passed.membershipId(), passed.object().apiName(), ObjectAction.UPDATE,
                new RecordRef(id)).allowed()) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        lockGuard.requireOpen(passed, id);
    }

    /**
     * The member may manage who sees the record: share it and take a share back. It is the right to change the record
     * for a reason other than being named in it by a policy for "the current user" (ADR-0324). The lock of an approval
     * is not asked: who may see the record is not what is approved (ADR-0148 decision 2), and a share grants an
     * approver nothing (ADR-0146).
     */
    RecordGate.Passed forShare(String objectApiName, UUID id) {
        RecordGate.Passed passed = gate.pass(objectApiName, ObjectAction.UPDATE);
        requireReachable(passed, id);
        permission.require(passed, decisions.accessTo(passed.membershipId(), passed.object().apiName()), id,
                RecordAction.MANAGE);
        return passed;
    }

    /** As {@link #forShare}, for a change of owner: the owner is a field of the record, so a locked one is refused. */
    RecordGate.Passed forOwnerChange(String objectApiName, UUID id) {
        RecordGate.Passed passed = forShare(objectApiName, id);
        lockGuard.requireOpen(passed, id);
        return passed;
    }

    private void requireReachable(RecordGate.Passed passed, UUID id) {
        String object = passed.object().apiName();
        if (storage.liveIds(object, List.of(id)).isEmpty()
                || !decisions.can(passed.membershipId(), object, ObjectAction.READ, new RecordRef(id)).allowed()) {
            throw ApiException.notFound(NO_RECORD);
        }
    }
}
