package app.platform.approval.internal;

import app.platform.metadata.ApprovalProcessDefinition;
import app.platform.metadata.MetadataResolver;
import app.platform.sharedkernel.approval.ApprovalTasks;
import app.platform.sharedkernel.approval.ApprovalUsage;
import app.platform.sharedkernel.approval.RecordLocks;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Answers the two contracts the other modules ask of approvals (ADR-0148, ADR-0152): whether a record is locked and
 * whether requests are pending. A record is locked exactly while a request for it is {@code PENDING}: the lock is the
 * request, so it cannot outlive it and nothing has to be released. The answers are read live, never cached, because the
 * record store asks after it has taken the record's row lock and must see what has committed. It also says what the
 * waiting step opens to one person (AP4, ADR-0335), and writes what that person did with it.
 */
@Component
class ApprovalLocks implements RecordLocks, ApprovalUsage, ApprovalTasks {

    private final ApprovalStore store;
    private final ApprovalAudit audit;
    private final ObjectProvider<MetadataResolver> definitions;
    private final ObjectProvider<ApproverResolver> resolver;

    ApprovalLocks(ApprovalStore store, ApprovalAudit audit, ObjectProvider<MetadataResolver> definitions,
            ObjectProvider<ApproverResolver> resolver) {
        this.store = store;
        this.audit = audit;
        this.definitions = definitions;
        this.resolver = resolver;
    }

    /** The open task of a person on the active step of the pending request of a record. */
    private record Waiting(ApprovalStore.InstanceRow instance, ApprovalStore.AssignmentRow task) {
    }

    private Optional<Waiting> waitingFor(String objectApiName, UUID recordId, UUID userId) {
        return store.pendingFor(objectApiName, recordId).flatMap(instance -> {
            Set<UUID> active = store.steps(instance.id()).stream().filter(step -> "ACTIVE".equals(step.status()))
                    .map(ApprovalStore.StepRow::id).collect(Collectors.toSet());
            return store.assignmentsOf(instance.id()).stream()
                    .filter(task -> active.contains(task.stepId()) && task.assigneeId().equals(userId)
                            && "OPEN".equals(task.status()))
                    .findFirst().map(task -> new Waiting(instance, task));
        });
    }

    @Override
    public StepOpening openTo(String objectApiName, UUID recordId, UUID userId) {
        Waiting waiting = waitingFor(objectApiName, recordId, userId).orElse(null);
        if (waiting == null) {
            return StepOpening.NONE;
        }
        ApproverResolution.Person standing = resolver.getObject().standingOf(userId);
        if (standing == null || !standing.active() || !standing.licensed()) {
            return StepOpening.NONE;
        }
        // The definition the request is pinned to, so a later publication changes nothing under way.
        int position = waiting.instance().currentStep() == null ? 0 : waiting.instance().currentStep();
        ApprovalProcessDefinition.Step step = definitions.getObject()
                .approvalProcessVersion(waiting.instance().processVersionId())
                .map(pinned -> pinned.process().definition().steps())
                .filter(steps -> position >= 1 && position <= steps.size())
                .map(steps -> steps.get(position - 1)).orElse(null);
        if (step == null) {
            return StepOpening.NONE;
        }
        return new StepOpening(step.openFields().stream().collect(Collectors.toMap(
                ApprovalProcessDefinition.OpenField::field, ApprovalProcessDefinition.OpenField::requiredToApprove)),
                step.mayAddFiles());
    }

    @Override
    public void fieldsFilled(String objectApiName, UUID recordId, UUID userId, Collection<String> fields) {
        waitingFor(objectApiName, recordId, userId).ifPresent(waiting -> {
            ApprovalStore.InstanceRow instance = waiting.instance();
            store.insertApproverHistory(instance.id(), instance.currentStep(), "FIELDS_FILLED", userId,
                    onBehalfOf(waiting), fields.stream().sorted().collect(Collectors.joining(",")), null,
                    instance.processVersionNumber());
            audit.fieldsFilled(userId, instance, instance.currentStep(), fields.size());
        });
    }

    @Override
    public void fileAdded(String objectApiName, UUID recordId, UUID userId, UUID fileId) {
        waitingFor(objectApiName, recordId, userId).ifPresent(waiting -> {
            ApprovalStore.InstanceRow instance = waiting.instance();
            store.insertApproverHistory(instance.id(), instance.currentStep(), "FILE_ADDED", userId,
                    onBehalfOf(waiting), null, fileId, instance.processVersionNumber());
            audit.fileAdded(userId, instance, instance.currentStep(), fileId);
        });
    }

    private static UUID onBehalfOf(Waiting waiting) {
        return "DELEGATED".equals(waiting.task().via()) ? waiting.task().forUserId() : null;
    }

    @Override
    public boolean locked(String objectApiName, UUID recordId) {
        return store.locked(objectApiName, recordId);
    }

    @Override
    public Set<UUID> lockedAmong(String objectApiName, Collection<UUID> recordIds) {
        return store.lockedAmong(objectApiName, recordIds);
    }

    @Override
    public boolean ownedBy(String objectApiName, UUID recordId, UUID requestId) {
        return store.ownedBy(objectApiName, recordId, requestId);
    }

    @Override
    public boolean holdsOpenTask(UUID requestId, UUID userId) {
        return requestId != null && userId != null && store.holdsOpenTask(requestId, userId);
    }

    @Override
    public void overridden(String objectApiName, UUID recordId, UUID userId) {
        store.pendingFor(objectApiName, recordId).ifPresent(instance -> {
            store.insertHistory(instance.id(), instance.currentStep(), "LOCK_OVERRIDDEN", userId, null, null, null,
                    null, instance.processVersionNumber(), userId);
            audit.lockOverridden(userId, objectApiName, recordId, instance.id());
        });
    }

    @Override
    public int pendingUnder(String objectApiName, String processApiName) {
        return store.pendingUnder(objectApiName, processApiName);
    }

    @Override
    public int pendingOn(String objectApiName) {
        return store.pendingOn(objectApiName);
    }
}
