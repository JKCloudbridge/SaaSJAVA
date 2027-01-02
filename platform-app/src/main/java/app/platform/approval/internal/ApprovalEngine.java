package app.platform.approval.internal;

import app.platform.approval.ApprovalStartException;
import app.platform.approval.ApprovalStartException.Reason;
import app.platform.approval.Approvals;
import app.platform.approval.internal.ApprovalCaller.Member;
import app.platform.approval.internal.ApprovalMachine.Done;
import app.platform.approval.internal.ApprovalMachine.Effect;
import app.platform.approval.internal.ApprovalMachine.Refused;
import app.platform.approval.internal.ApprovalStore.AssignmentRow;
import app.platform.approval.internal.ApprovalStore.InstanceRow;
import app.platform.approval.internal.ApprovalStore.StepRow;
import app.platform.approval.internal.ApproverResolution.Assignee;
import app.platform.approval.internal.ApproverResolution.Dropped;
import app.platform.approval.internal.ApproverResolution.Resolved;
import app.platform.data.BackgroundRecords;
import app.platform.data.BackgroundWriteException;
import app.platform.data.BackgroundWrites;
import app.platform.data.ApproverChanges;
import app.platform.data.DataRecord;
import app.platform.data.RecordTitles;
import app.platform.licensing.Entitlements;
import app.platform.metadata.ApprovalProcessDefinition;
import app.platform.metadata.ApprovalProcessDefinition.ApproverKind;
import app.platform.metadata.ApprovalProcessDefinition.Outcome;
import app.platform.metadata.CompiledApprovalProcess;
import app.platform.metadata.ConditionOutcome;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.Metadata;
import app.platform.metadata.MetadataResolver;
import app.platform.metadata.ObjectDefinition;
import app.platform.metadata.PinnedApprovalProcess;
import app.platform.security.Ability;
import app.platform.security.Decisions;
import app.platform.security.ObjectAction;
import app.platform.security.RecordRef;
import app.platform.sharedkernel.ActorId;
import app.platform.sharedkernel.Uuids;
import app.platform.sharedkernel.approval.ApprovalApplicability;
import app.platform.sharedkernel.approval.ApprovalHookRefusal;
import app.platform.sharedkernel.approval.ApprovalHooks.SubmitContext;
import app.platform.sharedkernel.approval.ApprovalOutcome;
import app.platform.sharedkernel.approval.ApprovalRefresh;
import app.platform.sharedkernel.approval.ApprovalStartRefusal;
import app.platform.sharedkernel.approval.ApprovalStarter;
import app.platformapi.ApiException;
import app.platformapi.ApprovalDecisionRequest;
import app.platformapi.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The approval engine (ADR-0145 to ADR-0149): submit, approve, reject, recall, reassign, assign, cancel and apply an
 * outcome again. Every action is one transaction that writes the request, its steps, its tasks, the history, the
 * outcome
 * update, the audit record and the {@code approval.*} event <strong>together</strong>, so nothing is half done and a
 * crash leaves nothing locked. Nothing here waits on a clock.
 *
 * <p><strong>Order of locks</strong> (ADR-0148): the record's row first, the request's row second, and the steps and
 * tasks only under the request's. A decision reads the request without a lock, locks the record, then locks and
 * re-reads
 * the request; a submit locks the record before it looks for a pending request. That is the order the record lock guard
 * uses, so the two cannot deadlock and a write is never decided half-way through a submit.
 *
 * <p><strong>Who acts.</strong> An approver acts because of the task they hold, not because of an ability; the task is
 * checked in the transaction of the decision, with the standing of the person (an active member who holds the licence
 * their profile needs). The comment of a person is stored in the history and nowhere else: never logged, never in an
 * event, a mail, an audit record or a metric.
 */
@Service
@Transactional
class ApprovalEngine implements Approvals, ApprovalApplicability, ApprovalStarter, ApprovalRefresh {

    static final String FEATURE = "approvals";

    private static final String ALREADY_PENDING = "This record is already being approved.";
    private static final String NOT_FOUND = "This approval does not exist.";

    /** The reason written in the history when the chosen reviewers of a record changed (2026-11-17). */
    static final String REVIEWERS_CHANGED = "reviewers_changed";

    /** The ways a task was made by resolving the step; a task handed on or added by an administrator is not one. */
    private static final Set<String> RESOLVED_VIA = Set.of("DIRECT", "DELEGATED", "FALLBACK");

    private final ApprovalStore store;
    private final ApproverResolver resolver;
    private final MetadataResolver definitions;
    private final Metadata metadata;
    private final BackgroundRecords records;
    private final BackgroundWrites writes;
    private final RecordTitles titles;
    private final Decisions decisions;
    private final Entitlements entitlements;
    private final ApprovalAudit audit;
    private final ApprovalNotifier notifier;
    private final ApprovalCaller callers;
    private final ApprovalHookCalls hooks;
    private final ApprovalProperties properties;
    private final Clock clock;
    private final TransactionTemplate savepoint;
    private final ApproverChanges approverChanges;

    ApprovalEngine(ApprovalStore store, ApproverResolver resolver, MetadataResolver definitions, Metadata metadata,
            BackgroundRecords records, BackgroundWrites writes, RecordTitles titles, Decisions decisions,
            Entitlements entitlements, ApprovalAudit audit, ApprovalNotifier notifier, ApprovalCaller callers,
            ApprovalHookCalls hooks, ApprovalProperties properties, Clock clock,
            PlatformTransactionManager transactions, ApproverChanges approverChanges) {
        this.approverChanges = approverChanges;
        this.store = store;
        this.resolver = resolver;
        this.definitions = definitions;
        this.metadata = metadata;
        this.records = records;
        this.writes = writes;
        this.titles = titles;
        this.decisions = decisions;
        this.entitlements = entitlements;
        this.audit = audit;
        this.notifier = notifier;
        this.callers = callers;
        this.hooks = hooks;
        this.properties = properties;
        this.clock = clock;
        this.savepoint = new TransactionTemplate(transactions);
        this.savepoint.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
    }

    // ---- submitting ----

    /** Whether a submit of the record would find a process: the plan has approvals and one active process fits it. */
    @Override
    @Transactional(readOnly = true)
    public boolean applies(String objectApiName, UUID recordId) {
        if (!entitlements.enabled(FEATURE)) {
            return false;
        }
        DataRecord record = records.find(objectApiName, recordId).filter(found -> !found.deleted()).orElse(null);
        if (record == null) {
            return false;
        }
        return definitions.approvalProcesses(objectApiName).stream()
                .anyMatch(process -> judge(process, record) != ConditionOutcome.FALSE);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean available(String objectApiName) {
        return entitlements.enabled(FEATURE) && !definitions.approvalProcesses(objectApiName).isEmpty();
    }

    /** Whether the record page offers its own Submit for records of the object (AP5). */
    boolean offersSubmit(String objectApiName) {
        return hooks.offersSubmit(objectApiName);
    }

    /** The words of the buttons a module gives to approving the last step and to rejecting (ADR-0338). */
    String[] buttonLabels(String objectApiName) {
        return hooks.labels(objectApiName);
    }

    /** A module that owns the object starts the review of a record for a person (FA6E, ADR-0199). */
    @Override
    public UUID startForPerson(String objectApiName, UUID recordId, UUID submitter) {
        if (!entitlements.enabled(FEATURE)) {
            throw new ApprovalStartRefusal("feature_off", words(Reason.FEATURE_OFF));
        }
        DataRecord record = records.findAndHold(objectApiName, recordId).filter(found -> !found.deleted())
                .orElseThrow(() -> new ApprovalStartRefusal("record_gone", words(Reason.RECORD_GONE)));
        List<CompiledApprovalProcess> fitting = definitions.approvalProcesses(objectApiName).stream()
                .filter(process -> judge(process, record) == ConditionOutcome.TRUE).toList();
        if (fitting.size() != 1) {
            throw new ApprovalStartRefusal(fitting.isEmpty() ? "no_process" : "several_processes",
                    fitting.isEmpty() ? "No approval process applies to this request."
                            : "More than one approval process applies to this request. Ask your administrator.");
        }
        try {
            return begin(submitter, record, fitting.get(0), null, null).id();
        } catch (ApprovalStartException refused) {
            throw new ApprovalStartRefusal(refused.reason().key(), words(refused.reason()));
        } catch (ApprovalHookRefusal refusal) {
            throw new ApprovalStartRefusal(refusal.reason(), refusal.words());
        }
    }

    /** A member submits a record. */
    InstanceRow submit(Member member, String objectApiName, UUID recordId, String processName, String comment) {
        String note = comment(comment);
        if (!entitlements.enabled(FEATURE)) {
            throw new ApiException(ErrorCode.CONFLICT, "Approvals are not part of this organization's plan.");
        }
        ensureCanSubmit(member, objectApiName, recordId);
        DataRecord record = records.findAndHold(objectApiName, recordId)
                .filter(found -> !found.deleted()).orElseThrow(
                        () -> ApiException.notFound("This record does not exist."));
        Optional<InstanceRow> pending = store.pendingFor(objectApiName, recordId);
        if (pending.isPresent()) {
            if (member.userId().equals(pending.get().submittedBy())) {
                return pending.get();
            }
            throw new ApiException(ErrorCode.CONFLICT, ALREADY_PENDING);
        }
        CompiledApprovalProcess process = chooseProcess(objectApiName, record, processName);
        try {
            return begin(member.userId(), record, process, note, null);
        } catch (ApprovalStartException refused) {
            throw new ApiException(ErrorCode.CONFLICT, words(refused.reason()));
        } catch (ApprovalHookRefusal refusal) {
            // The hook's own fixed words; the stable key is in the audit (ADR-0187).
            throw new ApiException(ErrorCode.CONFLICT, refusal.words());
        }
    }

    /** The platform submits a record for a workflow (ADR-0150). */
    @Override
    public Approvals.Started startByPlatform(String objectApiName, UUID recordId, String processApiName,
            BackgroundWrites.Chain chain) {
        if (!entitlements.enabled(FEATURE)) {
            throw new ApprovalStartException(Reason.FEATURE_OFF);
        }
        DataRecord record = records.findAndHold(objectApiName, recordId)
                .orElseThrow(() -> new ApprovalStartException(Reason.RECORD_GONE));
        if (record.deleted()) {
            throw new ApprovalStartException(Reason.RECORD_IN_BIN);
        }
        Optional<InstanceRow> pending = store.pendingFor(objectApiName, recordId);
        if (pending.isPresent()) {
            return new Approvals.Started(pending.get().id(), true);
        }
        CompiledApprovalProcess process = definitions.approvalProcesses(objectApiName).stream()
                .filter(found -> found.definition().apiName().equals(processApiName)).findFirst().orElse(null);
        if (process == null) {
            boolean exists = metadata.approvalProcesses(objectApiName).stream()
                    .anyMatch(found -> found.apiName().equals(processApiName));
            throw new ApprovalStartException(exists ? Reason.PROCESS_INACTIVE : Reason.PROCESS_MISSING);
        }
        ConditionOutcome met = judge(process, record);
        if (met == ConditionOutcome.FALSE) {
            throw new ApprovalStartException(Reason.ENTRY_CRITERIA_NOT_MET);
        }
        if (met == ConditionOutcome.NOT_EVALUABLE) {
            throw new ApprovalStartException(Reason.ENTRY_CRITERIA_NOT_EVALUABLE);
        }
        BackgroundWrites.Chain kept = chain == null || chain.root() == null ? null : chain;
        try {
            InstanceRow started = begin(null, record, process, null, kept);
            return new Approvals.Started(started.id(), false);
        } catch (ApprovalHookRefusal refusal) {
            // A reason a workflow step reports as a permanent failure; the hook's own key is in the audit.
            throw new ApprovalStartException(Reason.HOOK_REFUSED);
        }
    }

    private void ensureCanSubmit(Member member, String objectApiName, UUID recordId) {
        if (!titles.titlesOf(objectApiName, List.of(recordId)).containsKey(recordId)) {
            throw ApiException.notFound("This record does not exist.");
        }
        if (!decisions.can(member.membershipId(), objectApiName, ObjectAction.UPDATE).allowed()
                || !decisions.can(member.membershipId(), objectApiName, ObjectAction.UPDATE, new RecordRef(recordId))
                        .allowed()) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
    }

    /** The process a submit uses: the one named, or the only active one whose entry criteria the record meets. */
    private CompiledApprovalProcess chooseProcess(String objectApiName, DataRecord record, String name) {
        List<CompiledApprovalProcess> active = definitions.approvalProcesses(objectApiName);
        if (name != null && !name.isBlank()) {
            CompiledApprovalProcess named = active.stream()
                    .filter(found -> found.definition().apiName().equals(name.strip())).findFirst().orElse(null);
            if (named == null) {
                boolean exists = metadata.approvalProcesses(objectApiName).stream()
                        .anyMatch(found -> found.apiName().equals(name.strip()));
                if (exists) {
                    throw new ApiException(ErrorCode.CONFLICT, words(Reason.PROCESS_INACTIVE));
                }
                throw ApiException.notFound("This approval process does not exist.");
            }
            requireMet(named, record);
            return named;
        }
        List<CompiledApprovalProcess> fitting = new ArrayList<>();
        for (CompiledApprovalProcess process : active) {
            if (judge(process, record) == ConditionOutcome.TRUE) {
                fitting.add(process);
            }
        }
        if (fitting.isEmpty()) {
            throw new ApiException(ErrorCode.CONFLICT, "No approval process applies to this record.");
        }
        if (fitting.size() > 1) {
            throw new ApiException(ErrorCode.CONFLICT, "More than one approval process applies to this record ("
                    + fitting.stream().map(found -> found.definition().label()).collect(Collectors.joining(", "))
                    + "). Choose one.");
        }
        return fitting.get(0);
    }

    private void requireMet(CompiledApprovalProcess process, DataRecord record) {
        ConditionOutcome met = judge(process, record);
        if (met == ConditionOutcome.FALSE) {
            throw new ApiException(ErrorCode.CONFLICT, words(Reason.ENTRY_CRITERIA_NOT_MET));
        }
        if (met == ConditionOutcome.NOT_EVALUABLE) {
            throw new ApiException(ErrorCode.CONFLICT, words(Reason.ENTRY_CRITERIA_NOT_EVALUABLE));
        }
    }

    ConditionOutcome judge(CompiledApprovalProcess process, DataRecord record) {
        Map<String, Object> values = records.engineValues(record.objectApiName(), record);
        return process.evaluate(values, clock.instant());
    }

    /** The words a person is told for a reason a request could not start. */
    static String words(Reason reason) {
        return switch (reason) {
            case ENTRY_CRITERIA_NOT_MET -> "This record does not meet the entry criteria of the approval.";
            case ENTRY_CRITERIA_NOT_EVALUABLE -> "The entry criteria of the approval cannot be evaluated for this "
                    + "record.";
            case NO_APPROVER -> "Nobody can be asked to decide the first step of the approval, so it cannot start.";
            case FEATURE_OFF -> "Approvals are not part of this organization's plan.";
            case RECORD_GONE -> "This record does not exist.";
            case RECORD_IN_BIN -> "This record is in the recycle bin.";
            case PROCESS_INACTIVE -> "This approval process is switched off.";
            case PROCESS_MISSING -> "This approval process does not exist.";
            case HOOK_REFUSED -> "This record cannot be submitted for approval now.";
        };
    }

    /** Creates the request, its steps and the tasks of the first step. */
    private InstanceRow begin(UUID submitter, DataRecord record, CompiledApprovalProcess process, String comment,
            BackgroundWrites.Chain chain) {
        ApprovalProcessDefinition definition = process.definition();
        UUID actor = submitter == null ? ActorId.SYSTEM.value() : submitter;
        ApproverResolver.Context context = new ApproverResolver.Context(record, submitter,
                definition.allowSelfApproval(), definition.fallback(), definition.objectApiName(),
                definition.apiName());
        // The first step that has somebody to decide it. A step before it may be skipped, but only when the process
        // says so; a step that must be decided and has nobody refuses the submit, as it always did (ADR-0187).
        // Resolving writes nothing, so a refusal here leaves nothing.
        int firstActive = -1;
        Resolved first = null;
        for (int i = 0; i < definition.steps().size() && first == null; i++) {
            ApprovalProcessDefinition.Step step = definition.steps().get(i);
            Resolved resolved = resolver.resolve(step, context);
            if (!resolved.nobody()) {
                firstActive = i;
                first = resolved;
            } else if (!step.skipWhenNobody()) {
                throw new ApprovalStartException(Reason.NO_APPROVER);
            }
        }
        if (first == null) {
            throw new ApprovalStartException(Reason.NO_APPROVER);
        }
        UUID requestId = Uuids.v7();
        hooks.submitted(new SubmitContext(requestId, definition.objectApiName(), record.id(), definition.apiName(),
                definition.definitionVersion(), submitter,
                definition.steps().get(definition.steps().size() - 1).skipWhenNobody()));
        InstanceRow instance = store.insertInstance(requestId, definition.id(), definition.versionId(),
                definition.apiName(), definition.label(), definition.definitionVersion(),
                definition.objectApiName(), record.id(), record.version(), submitter,
                chain == null ? null : chain.root(), chain == null ? 0 : chain.depth(),
                chain == null ? List.of() : chain.workflows(), actor);
        List<StepRow> steps = new ArrayList<>();
        for (int i = 0; i < definition.steps().size(); i++) {
            ApprovalProcessDefinition.Step step = definition.steps().get(i);
            steps.add(store.insertStep(instance.id(), i + 1, step.name(), step.label(), step.completion().name(),
                    actor));
        }
        store.insertHistory(instance.id(), null, "SUBMITTED", submitter, null, null, null, comment,
                instance.processVersionNumber(), actor);
        for (int i = 0; i < firstActive; i++) {
            skip(instance, i + 1, actor);
        }
        activate(instance, steps.get(firstActive), first, definition, actor);
        audit.submitted(submitter, instance, submitter == null ? "platform" : "person");
        return store.instance(instance.id()).orElseThrow();
    }

    /**
     * Makes a step the active one with the tasks of the people it asks (there may be none: the request then waits for
     * an
     * administrator, ADR-0145 decision 6). Writes what was dropped and why, and tells the people asked.
     */
    private void activate(InstanceRow instance, StepRow step, Resolved resolved, ApprovalProcessDefinition definition,
            UUID actor) {
        if (!store.updateStep(step.id(), step.version(), "ACTIVE", actor)) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        store.insertHistory(instance.id(), step.position(), "STEP_ACTIVATED", null, null, null, null, null,
                instance.processVersionNumber(), actor);
        for (Dropped dropped : resolved.dropped()) {
            store.insertHistory(instance.id(), step.position(), "ASSIGNEE_DROPPED", null, null, dropped.userId(),
                    dropped.reason(), null, instance.processVersionNumber(), actor);
        }
        List<UUID> asked = new ArrayList<>();
        for (Assignee assignee : resolved.assignees()) {
            store.insertAssignment(instance.id(), step.id(), assignee.userId(), assignee.via().name(),
                    assignee.forUser(), actor);
            asked.add(assignee.userId());
        }
        if (resolved.nobody()) {
            InstanceRow now = store.instance(instance.id()).orElseThrow();
            save(now, "PENDING", step.position(), "no_approver", now.outcomeFailure(), false, actor);
            store.insertHistory(instance.id(), step.position(), "ATTENTION_RAISED", null, null, null,
                    "no_approver", null, instance.processVersionNumber(), actor);
            audit.attention(now, step.position(), "no_approver", true);
        } else if (instance.currentStep() == null || instance.currentStep() != step.position()) {
            InstanceRow now = store.instance(instance.id()).orElseThrow();
            save(now, "PENDING", step.position(), null, now.outcomeFailure(), false, actor);
        }
        notifier.tasksCreated(instance, step, asked);
        if (!asked.isEmpty()) {
            startTimer(instance, step, definition, actor);
        }
    }

    /**
     * Starts the timer of a step that has people to decide it, when the process reminds or escalates (ADR-0159). The
     * first look is at the first event that falls due; the timer works out the rest each time it looks.
     */
    private void startTimer(InstanceRow instance, StepRow step, ApprovalProcessDefinition definition, UUID actor) {
        if (!ReminderSchedule.used(definition.remindAfterHours(), definition.escalateAfterHours())) {
            return;
        }
        Instant first = ReminderSchedule.next(clock.instant(), definition.remindAfterHours(),
                definition.escalateAfterHours(), ReminderSchedule.State.FRESH);
        if (first != null) {
            store.startTimer(instance.id(), step.id(), first, actor);
        }
    }

    // ---- deciding ----

    /** A person approves their task. */
    InstanceRow approve(Member member, UUID id, long version, String comment,
            List<ApprovalDecisionRequest.DecisionChoice> choices, ApprovalDecisionRequest.RecordChanges changes) {
        return decide(member, id, version, comment(comment), true, choices, changes);
    }

    /** A person rejects their task; the comment is required. */
    InstanceRow reject(Member member, UUID id, long version, String comment,
            ApprovalDecisionRequest.RecordChanges changes) {
        String note = comment(comment);
        if (note == null) {
            throw ApiException.validation("comment", "Say why you reject it.");
        }
        return decide(member, id, version, note, false, List.of(), changes);
    }

    private InstanceRow decide(Member member, UUID id, long version, String note, boolean approve,
            List<ApprovalDecisionRequest.DecisionChoice> choices, ApprovalDecisionRequest.RecordChanges changes) {
        InstanceRow instance = hold(id);
        List<AssignmentRow> tasks = store.assignmentsOf(id);
        List<AssignmentRow> mine = tasks.stream().filter(task -> task.assigneeId().equals(member.userId())).toList();
        if (mine.isEmpty()) {
            throw ApiException.notFound(NOT_FOUND);
        }
        if (!instance.pending() || instance.version() != version) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        AssignmentRow task = mine.stream().filter(candidate -> "OPEN".equals(candidate.status())).findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.CONCURRENT_MODIFICATION));
        requireStanding(member.userId());
        Loaded loaded = load(instance, tasks);
        ApprovalMachine.Result result = approve ? ApprovalMachine.approve(loaded.model(), member.userId())
                : ApprovalMachine.reject(loaded.model(), member.userId());
        if (result instanceof Refused) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        Done done = (Done) result;
        StepRow step = loaded.stepAt(loaded.activePosition());
        ApprovalProcessDefinition.Step spec = pinned(instance).process().definition().steps().get(step.position() - 1);
        // Save and decide in one transaction (AP4, ADR-0335): a save that is refused leaves no decision.
        if (changes != null && !(changes.fields().isEmpty() && changes.clear().isEmpty())) {
            approverChanges.save(instance.objectApiName(), instance.recordId(), changes.version(), changes.fields(),
                    changes.clear());
        }
        if (approve) {
            requireFilled(member, instance, spec);
            // After the person's standing, task and the machine's answer, before the decision is written (ADR-0187).
            try {
                boolean asks = spec.asksForChoice();
                hooks.beforeApprove(instance, step, member.userId(), asks, choices,
                        done.effect() == Effect.REQUEST_APPROVED);
            } catch (ApprovalHookRefusal refusal) {
                throw new ApiException(ErrorCode.CONFLICT, refusal.words());
            }
        }
        persist(loaded, done.model(), member.userId());
        audit.decision(approve ? "approve" : "reject", member.userId(), instance, step.position(),
                "DELEGATED".equals(task.via()));
        UUID onBehalfOf = "DELEGATED".equals(task.via()) ? task.forUserId() : null;
        if (!approve) {
            store.insertHistory(id, step.position(), "REJECTED", member.userId(), onBehalfOf, null, null, note,
                    instance.processVersionNumber(), member.userId());
            audit.stepFinished(step, clock.instant());
            return end(instance, "REJECTED", Outcome.REJECTED, member.userId());
        }
        store.insertHistory(id, step.position(), "TASK_APPROVED", member.userId(), onBehalfOf, null, null, note,
                instance.processVersionNumber(), member.userId());
        if (done.effect() == Effect.TASK_APPROVED) {
            return store.instance(id).orElseThrow();
        }
        store.insertHistory(id, step.position(), "STEP_APPROVED", null, null, null, null, null,
                instance.processVersionNumber(), member.userId());
        audit.stepFinished(step, clock.instant());
        if (done.effect() == Effect.REQUEST_APPROVED) {
            store.insertHistory(id, null, "APPROVED", null, null, null, null, null,
                    instance.processVersionNumber(), member.userId());
            return end(instance, "APPROVED", Outcome.APPROVED, member.userId());
        }
        return advance(instance, done.next(), member.userId());
    }

    /** The open fields a step needs before it is approved hold a value (AP4, ADR-0335). */
    private void requireFilled(Member member, InstanceRow instance, ApprovalProcessDefinition.Step spec) {
        if (spec.openFields().stream().noneMatch(ApprovalProcessDefinition.OpenField::requiredToApprove)) {
            return;
        }
        DataRecord record = records.find(instance.objectApiName(), instance.recordId()).orElse(null);
        ObjectDefinition object = metadata.object(instance.objectApiName()).orElse(null);
        if (record == null || object == null) {
            return;
        }
        Set<String> readable = decisions.accessTo(member.membershipId(), object.apiName()).readableFields();
        Map<String, List<String>> missing = new LinkedHashMap<>();
        for (ApprovalProcessDefinition.OpenField open : spec.openFields()) {
            // A field that was removed since the request started can no longer be asked for.
            FieldDefinition field = object.field(open.field()).filter(found -> !found.retired()).orElse(null);
            Object value = record.fields().get(open.field());
            if (open.requiredToApprove() && field != null && (value == null || value.toString().isBlank()
                    || value instanceof List<?> list && list.isEmpty())) {
                missing.put(open.field(), List.of(readable.contains(open.field())
                        ? "Fill in \"" + field.label() + "\" before you approve."
                        : "A field this step needs is empty."));
            }
        }
        if (!missing.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "Fill in the fields this step needs before you "
                    + "approve.", missing);
        }
    }

    /**
     * Resolves the people of the next step and makes it the active one. A step nobody can be asked to decide, and that
     * the process lets be skipped, is skipped, and so is the next one in the same case; when the steps are used up the
     * request is approved, through the same end as a last approval (ADR-0187).
     */
    private InstanceRow advance(InstanceRow instance, int position, UUID actor) {
        PinnedApprovalProcess pinned = pinned(instance);
        ApprovalProcessDefinition definition = pinned.process().definition();
        DataRecord record = records.find(instance.objectApiName(), instance.recordId()).orElse(null);
        ApproverResolver.Context context = new ApproverResolver.Context(record, instance.submittedBy(),
                definition.allowSelfApproval(), definition.fallback(), definition.objectApiName(),
                definition.apiName());
        int at = position;
        while (true) {
            ApprovalProcessDefinition.Step spec = definition.steps().get(at - 1);
            Resolved resolved = resolver.resolve(spec, context);
            if (resolved.nobody() && spec.skipWhenNobody()) {
                Done skipped = skip(instance, at, actor);
                if (skipped.effect() == Effect.REQUEST_APPROVED) {
                    store.insertHistory(instance.id(), null, "APPROVED", null, null, null, null, null,
                            instance.processVersionNumber(), actor);
                    return end(instance, "APPROVED", Outcome.APPROVED, actor);
                }
                at = skipped.next();
                continue;
            }
            int target = at;
            StepRow next = store.steps(instance.id()).stream().filter(step -> step.position() == target)
                    .findFirst().orElseThrow();
            InstanceRow current = store.instance(instance.id()).orElseThrow();
            activate(current, next, resolved, definition, actor);
            return store.instance(instance.id()).orElseThrow();
        }
    }

    /**
     * Skips a waiting step nobody can decide: the machine says what the request looks like after it, the step is
     * written as skipped, and the history and the audit say so (a stable reason, no names). A skipped step has no
     * task, no timer and no notice.
     */
    private Done skip(InstanceRow instance, int position, UUID actor) {
        Loaded loaded = load(store.instance(instance.id()).orElseThrow(), store.assignmentsOf(instance.id()));
        ApprovalMachine.Result result = ApprovalMachine.skip(loaded.model(), position);
        if (result instanceof Refused) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        Done done = (Done) result;
        persist(loaded, done.model(), actor);
        store.insertHistory(instance.id(), position, "STEP_SKIPPED", null, null, null, "nobody", null,
                instance.processVersionNumber(), actor);
        audit.stepSkipped(instance, position);
        return done;
    }

    // ---- the timer (Sprint 25, ADR-0159) ----

    /**
     * The timer looks at a step whose time has come: reminds the people who still have an open task, asks the fallback
     * approver as well, marks the request overdue. Everything happens under the lock of the record and the request, the
     * same as a decision, so the two cannot interleave; a step that was decided while the timer waited for the lock is
     * left alone. Each thing happens once (the unique rows of {@code approval_reminder}); what was done and when to
     * look next are written to the timer row at the end, in the same transaction.
     */
    void onTimer(UUID stepId) {
        ApprovalStore.TimerRow timer = store.timerOf(stepId).orElse(null);
        StepRow seen = store.step(stepId).orElse(null);
        UUID system = ActorId.SYSTEM.value();
        if (timer == null || seen == null) {
            return;
        }
        InstanceRow instance = hold(seen.instanceId());
        StepRow step = store.step(stepId).orElseThrow();
        if (!instance.pending() || !"ACTIVE".equals(step.status()) || step.activatedAt() == null) {
            store.stopTimer(stepId, system);
            return;
        }
        ApprovalProcessDefinition definition = pinned(instance).process().definition();
        ReminderSchedule.State done = new ReminderSchedule.State(timer.remindersSent(), timer.escalatedAt() != null,
                timer.overdueAt() != null);
        Instant now = clock.instant();
        List<ReminderSchedule.Event> due = ReminderSchedule.due(now, step.activatedAt(), definition.remindAfterHours(),
                definition.escalateAfterHours(), done);
        Instant escalatedAt = timer.escalatedAt();
        Instant overdueAt = timer.overdueAt();
        ReminderSchedule.Event reminder = ReminderSchedule.reminderToSend(due);
        if (reminder != null && store.insertReminder(instance.id(), step.id(), "REMINDER", reminder.sequence(),
                system)) {
            remind(instance, step, reminder.sequence());
        }
        for (ReminderSchedule.Event event : due) {
            if (event.kind() == ReminderSchedule.Kind.ESCALATION
                    && store.insertReminder(instance.id(), step.id(), "ESCALATION", 1, system)) {
                escalate(instance, step, definition);
            } else if (event.kind() == ReminderSchedule.Kind.OVERDUE
                    && store.insertReminder(instance.id(), step.id(), "OVERDUE", 1, system)) {
                markOverdue(instance, step);
            }
            if (event.kind() == ReminderSchedule.Kind.ESCALATION) {
                escalatedAt = now;
            } else if (event.kind() == ReminderSchedule.Kind.OVERDUE) {
                overdueAt = now;
            }
        }
        ReminderSchedule.State after = ReminderSchedule.after(done, due);
        Instant next = ReminderSchedule.next(step.activatedAt(), definition.remindAfterHours(),
                definition.escalateAfterHours(), after);
        if (!store.updateTimer(timer.id(), timer.version(), next, after.remindersSent(), escalatedAt, overdueAt,
                system)) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
    }

    private void remind(InstanceRow instance, StepRow step, int sequence) {
        List<UUID> open = store.assignmentsOf(instance.id()).stream()
                .filter(task -> task.stepId().equals(step.id()) && "OPEN".equals(task.status()))
                .map(AssignmentRow::assigneeId).distinct().toList();
        store.insertHistory(instance.id(), step.position(), "REMINDER_SENT", null, null, null, null, null,
                instance.processVersionNumber(), ActorId.SYSTEM.value());
        notifier.reminded(instance, step, open, sequence);
        audit.timer("reminded", instance, step.position(), open.size());
    }

    /** Asks the fallback approver as well, once; the person becomes one more task of the step (like an assign). */
    private void escalate(InstanceRow instance, StepRow step, ApprovalProcessDefinition definition) {
        UUID system = ActorId.SYSTEM.value();
        List<UUID> added = new ArrayList<>();
        if (definition.fallback() != null) {
            DataRecord record = records.find(instance.objectApiName(), instance.recordId()).orElse(null);
            Resolved fallback = resolver.resolve(new ApprovalProcessDefinition.Step(step.name(), step.label(),
                    ApprovalProcessDefinition.Completion.ANY, List.of(definition.fallback())),
                    new ApproverResolver.Context(record, instance.submittedBy(), definition.allowSelfApproval(), null,
                            definition.objectApiName(), definition.apiName()));
            for (Assignee person : fallback.assignees()) {
                List<AssignmentRow> tasks = store.assignmentsOf(instance.id());
                if (tasks.stream().anyMatch(task -> task.stepId().equals(step.id())
                        && task.assigneeId().equals(person.userId()))) {
                    continue;
                }
                Loaded loaded = load(instance, tasks);
                if (ApprovalMachine.assign(loaded.model(), person.userId(), UUID.randomUUID()) instanceof Done done) {
                    persist(loaded, done.model(), system);
                    store.insertAssignment(instance.id(), step.id(), person.userId(), "FALLBACK", null, system);
                    added.add(person.userId());
                }
            }
        }
        store.insertHistory(instance.id(), step.position(), "ESCALATED", null, null, null,
                added.isEmpty() ? "nobody_to_ask" : null, null, instance.processVersionNumber(), system);
        notifier.tasksCreated(instance, step, added);
        audit.timer("escalated", instance, step.position(), added.size());
    }

    /** Marks the request overdue, unless something else already needs an administrator's attention. */
    private void markOverdue(InstanceRow instance, StepRow step) {
        UUID system = ActorId.SYSTEM.value();
        InstanceRow current = store.instance(instance.id()).orElseThrow();
        store.insertHistory(instance.id(), step.position(), "OVERDUE_MARKED", null, null, null, null, null,
                instance.processVersionNumber(), system);
        if (current.attention() == null) {
            save(current, "PENDING", current.currentStep(), "overdue", current.outcomeFailure(), false, system);
            store.insertHistory(instance.id(), step.position(), "ATTENTION_RAISED", null, null, null, "overdue",
                    null, instance.processVersionNumber(), system);
            audit.attention(current, step.position(), "overdue", true);
        }
        audit.timer("overdue", instance, step.position(), 1);
    }

    // ---- recall, cancel ----

    /** The submitter, or a member who may override the lock, withdraws the request. */
    InstanceRow recall(Member member, UUID id, long version, String comment) {
        InstanceRow instance = hold(id);
        boolean override = callers.has(member, Ability.APPROVALS_OVERRIDE_LOCK);
        if (!member.userId().equals(instance.submittedBy()) && !override) {
            throw ApiException.notFound(NOT_FOUND);
        }
        requirePending(instance, version);
        return stop(instance, ApprovalMachine.recall(load(instance, store.assignmentsOf(id)).model()), member,
                "RECALLED", Outcome.RECALLED, comment(comment));
    }

    /** A member who may override the lock ends the request. */
    InstanceRow cancel(Member member, UUID id, long version, String comment) {
        InstanceRow instance = hold(id);
        callers.require(member, Ability.APPROVALS_OVERRIDE_LOCK);
        requirePending(instance, version);
        return stop(instance, ApprovalMachine.cancel(load(instance, store.assignmentsOf(id)).model()), member,
                "CANCELLED", null, comment(comment));
    }

    private InstanceRow stop(InstanceRow instance, ApprovalMachine.Result result, Member member, String kind,
            Outcome outcome, String note) {
        if (result instanceof Refused) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        Loaded loaded = load(instance, store.assignmentsOf(instance.id()));
        StepRow active = loaded.activeStep();
        persist(loaded, ((Done) result).model(), member.userId());
        store.insertHistory(instance.id(), active == null ? null : active.position(), kind, member.userId(), null,
                null, null, note, instance.processVersionNumber(), member.userId());
        if (active != null) {
            audit.stepFinished(active, clock.instant());
        }
        return end(instance, kind, outcome, member.userId());
    }

    // ---- reassigning, assigning ----

    /** A person hands their own task to one other person. */
    InstanceRow reassign(Member member, UUID id, UUID to, long version, String comment) {
        InstanceRow instance = hold(id);
        List<AssignmentRow> tasks = store.assignmentsOf(id);
        if (tasks.stream().noneMatch(task -> task.assigneeId().equals(member.userId()))) {
            throw ApiException.notFound(NOT_FOUND);
        }
        requirePending(instance, version);
        requireStanding(member.userId());
        ApprovalProcessDefinition definition = pinned(instance).process().definition();
        requireEligible(to, instance, definition, "toUserId");
        Loaded loaded = load(instance, tasks);
        ApprovalMachine.Result result = ApprovalMachine.reassign(loaded.model(), member.userId(), to,
                UUID.randomUUID());
        if (result instanceof Refused refused) {
            throw refusal(refused, "toUserId");
        }
        StepRow step = loaded.stepAt(loaded.activePosition());
        persist(loaded, ((Done) result).model(), member.userId());
        store.insertAssignment(id, step.id(), to, "REASSIGNED", member.userId(), member.userId());
        store.insertHistory(id, step.position(), "REASSIGNED", member.userId(), null, to, null, comment(comment),
                instance.processVersionNumber(), member.userId());
        audit.reassigned(member.userId(), instance, step.position(), false);
        notifier.tasksCreated(instance, loaded.stepAt(loaded.activePosition()), List.of(to));
        return store.instance(id).orElseThrow();
    }

    // ---- the chosen reviewers changed (2026-11-17, a note on ADR-0260) ----

    @Override
    public int refreshChosenApprovers(String objectApiName, Collection<UUID> recordIds, UUID actor) {
        int changed = 0;
        for (UUID recordId : recordIds) {
            if (refreshOne(objectApiName, recordId, actor)) {
                changed++;
            }
        }
        return changed;
    }

    /**
     * One record: the record's row, then the request's (ADR-0148), then the active step asked again with the same rules
     * as when it became active (active member, licence, not the submitter, delegations, the fallback).
     */
    private boolean refreshOne(String objectApiName, UUID recordId, UUID actor) {
        Optional<InstanceRow> pending = store.pendingFor(objectApiName, recordId);
        if (pending.isEmpty()) {
            return false;
        }
        InstanceRow instance = hold(pending.get().id());
        if (!instance.pending()) {
            return false;
        }
        ApprovalProcessDefinition definition = pinned(instance).process().definition();
        Loaded loaded = load(instance, store.assignmentsOf(instance.id()));
        StepRow step = loaded.activeStep();
        if (step == null || step.position() > definition.steps().size()) {
            return false;
        }
        ApprovalProcessDefinition.Step spec = definition.steps().get(step.position() - 1);
        if (spec.approvers().stream().noneMatch(rule -> rule.kind() == ApproverKind.PUBLICATION_REVIEWERS)) {
            return false;
        }
        DataRecord record = records.find(objectApiName, recordId).orElse(null);
        if (record == null) {
            return false;
        }
        Resolved resolved = resolver.resolve(spec, new ApproverResolver.Context(record, instance.submittedBy(),
                definition.allowSelfApproval(), definition.fallback(), objectApiName, definition.apiName()));
        List<UUID> wanted = resolved.assignees().stream().map(Assignee::userId).toList();
        List<AssignmentRow> mine = loaded.tasks().stream().filter(task -> task.stepId().equals(step.id())).toList();
        List<UUID> withdrawn = mine.stream().filter(task -> "OPEN".equals(task.status())
                && RESOLVED_VIA.contains(task.via()) && !wanted.contains(task.assigneeId()))
                .map(AssignmentRow::assigneeId).toList();
        // Placeholders for the machine: the store gives a new task its own identifier when it is written.
        List<UUID> fresh = new ArrayList<>();
        for (int i = 0; i < wanted.size(); i++) {
            fresh.add(UUID.randomUUID());
        }
        ApprovalMachine.Result result = ApprovalMachine.changeAsked(loaded.model(), withdrawn, wanted, fresh);
        if (!(result instanceof Done done)) {
            return false;
        }
        boolean openBefore = mine.stream().anyMatch(task -> "OPEN".equals(task.status()));
        persist(loaded, done.model(), actor);
        List<UUID> told = new ArrayList<>();
        for (Assignee assignee : resolved.assignees()) {
            AssignmentRow held = mine.stream().filter(task -> task.assigneeId().equals(assignee.userId()))
                    .findFirst().orElse(null);
            if (held == null) {
                store.insertAssignment(instance.id(), step.id(), assignee.userId(), assignee.via().name(),
                        assignee.forUser(), actor);
            } else if (!"CLOSED".equals(held.status())) {
                continue;
            }
            told.add(assignee.userId());
            store.insertHistory(instance.id(), step.position(), "ASSIGNED", actor, null, assignee.userId(),
                    REVIEWERS_CHANGED, null, instance.processVersionNumber(), actor);
        }
        for (UUID person : withdrawn) {
            store.insertHistory(instance.id(), step.position(), "ASSIGNEE_DROPPED", actor, null, person,
                    REVIEWERS_CHANGED, null, instance.processVersionNumber(), actor);
        }
        boolean openAfter = done.model().active().map(active -> active.open() > 0).orElse(false);
        InstanceRow current = store.instance(instance.id()).orElseThrow();
        if (!openAfter && current.attention() == null) {
            save(current, "PENDING", step.position(), "no_approver", current.outcomeFailure(), false, actor);
            store.insertHistory(instance.id(), step.position(), "ATTENTION_RAISED", null, null, null, "no_approver",
                    null, instance.processVersionNumber(), actor);
            audit.attention(current, step.position(), "no_approver", true);
        } else if (openAfter && "no_approver".equals(current.attention())) {
            save(current, "PENDING", step.position(), null, current.outcomeFailure(), false, actor);
            store.insertHistory(instance.id(), step.position(), "ATTENTION_CLEARED", actor, null, null,
                    "no_approver", null, instance.processVersionNumber(), actor);
            audit.attention(current, step.position(), "no_approver", false);
        }
        audit.askedChanged(actor, instance, step.position(), told.size(), withdrawn.size());
        notifier.tasksCreated(instance, step, told);
        if (!openBefore && openAfter) {
            startTimer(instance, step, definition, actor);
        }
        return true;
    }

    /** A member who manages approvals asks one more person to decide the active step. */
    InstanceRow assign(Member member, UUID id, UUID to, long version, String comment) {
        InstanceRow instance = hold(id);
        callers.require(member, Ability.APPROVALS_MANAGE);
        requirePending(instance, version);
        ApprovalProcessDefinition definition = pinned(instance).process().definition();
        requireEligible(to, instance, definition, "toUserId");
        Loaded loaded = load(instance, store.assignmentsOf(id));
        ApprovalMachine.Result result = ApprovalMachine.assign(loaded.model(), to, UUID.randomUUID());
        if (result instanceof Refused refused) {
            throw refusal(refused, "toUserId");
        }
        StepRow step = loaded.stepAt(loaded.activePosition());
        persist(loaded, ((Done) result).model(), member.userId());
        store.insertAssignment(id, step.id(), to, "ADDED", null, member.userId());
        store.insertHistory(id, step.position(), "ASSIGNED", member.userId(), null, to, null, comment(comment),
                instance.processVersionNumber(), member.userId());
        audit.reassigned(member.userId(), instance, step.position(), true);
        InstanceRow current = store.instance(id).orElseThrow();
        if (current.attention() != null) {
            save(current, "PENDING", current.currentStep(), null, current.outcomeFailure(), false, member.userId());
            store.insertHistory(id, step.position(), "ATTENTION_CLEARED", member.userId(), null, null,
                    current.attention(), null, instance.processVersionNumber(), member.userId());
            audit.attention(current, step.position(), current.attention(), false);
        }
        notifier.tasksCreated(instance, loaded.stepAt(loaded.activePosition()), List.of(to));
        return store.instance(id).orElseThrow();
    }

    // ---- applying an outcome again ----

    /** A member who manages approvals writes the outcome updates again after they were refused (ADR-0149). */
    InstanceRow reapply(Member member, UUID id, long recordVersion, long version) {
        InstanceRow instance = hold(id);
        callers.require(member, Ability.APPROVALS_MANAGE);
        if (instance.pending() || instance.outcomeFailure() == null || instance.version() != version) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        if (store.pendingFor(instance.objectApiName(), instance.recordId()).isPresent()) {
            throw new ApiException(ErrorCode.CONFLICT, "A newer approval of this record is under way, so the outcome "
                    + "of this one is not applied again.");
        }
        DataRecord record = records.find(instance.objectApiName(), instance.recordId()).orElseThrow(
                () -> ApiException.notFound("This record does not exist."));
        if (record.deleted() || record.version() != recordVersion) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        Outcome outcome = Outcome.valueOf(instance.status());
        String failure = applyOutcome(instance, pinned(instance).process().definition(), outcome);
        if (failure != null) {
            throw new ApiException(ErrorCode.CONFLICT, "The update could not be made again (" + failure + ").");
        }
        save(instance, instance.status(), null, null, null, true, member.userId());
        InstanceRow after = store.instance(id).orElseThrow();
        store.insertHistory(id, null, "OUTCOME_REAPPLIED", member.userId(), null, null, null, null,
                instance.processVersionNumber(), member.userId());
        audit.outcomeReapplied(member.userId(), after);
        return after;
    }

    // ---- ending a request ----

    /**
     * The request has ended: the status, the unlock (the status is the lock), the outcome update and the event, in this
     * transaction. The outcome update comes after the status, so the lock guard no longer sees a pending request.
     */
    private InstanceRow end(InstanceRow instance, String status, Outcome outcome, UUID actor) {
        InstanceRow current = store.instance(instance.id()).orElseThrow();
        save(current, status, null, null, current.outcomeFailure(), true, actor);
        store.stopTimers(instance.id(), actor);
        // Once, for every way a request ends, after the status is saved (the record is no longer locked) and before
        // the outcome updates; a failure undoes the whole decision (ADR-0187).
        hooks.ended(instance, ApprovalOutcome.valueOf(status), actor);
        String failure = outcome == null ? null
                : applyOutcome(store.instance(instance.id()).orElseThrow(), pinned(instance).process().definition(),
                        outcome);
        InstanceRow ended = store.instance(instance.id()).orElseThrow();
        if (failure != null) {
            save(ended, status, null, null, failure, true, actor);
            store.insertHistory(instance.id(), null, "OUTCOME_FAILED", null, null, null, failure, null,
                    instance.processVersionNumber(), actor);
            audit.outcomeFailed(ended, failure);
            ended = store.instance(instance.id()).orElseThrow();
        } else if (outcome != null
                && !pinned(instance).process().definition().outcomes().of(outcome).isEmpty()) {
            store.insertHistory(instance.id(), null, "OUTCOME_APPLIED", null, null, null, null, null,
                    instance.processVersionNumber(), actor);
        }
        notifier.ended(ended, status, actor);
        audit.ended(status.toLowerCase(java.util.Locale.ROOT), actor.equals(ActorId.SYSTEM.value()) ? null : actor,
                ended);
        return ended;
    }

    /**
     * Writes the outcome updates in a savepoint, as the platform. A refusal does not undo the decision: the request
     * keeps
     * the outcome the people chose and the stable reason is returned (ADR-0149 decision 4).
     *
     * @return null when nothing needed doing or it worked, otherwise the stable reason it was refused
     */
    private String applyOutcome(InstanceRow instance, ApprovalProcessDefinition definition, Outcome outcome) {
        List<ApprovalProcessDefinition.Assignment> updates = definition.outcomes().of(outcome);
        if (updates.isEmpty()) {
            return null;
        }
        BackgroundWrites.Chain chain = instance.chainRoot() == null ? null
                : new BackgroundWrites.Chain(instance.chainRoot(), instance.chainDepth(), instance.chainWorkflows());
        BackgroundWrites.Source source = BackgroundWrites.Source.approval(instance.processApiName(), instance.id(),
                chain);
        List<BackgroundWrites.Assignment> assignments = updates.stream().map(update -> new BackgroundWrites.Assignment(
                update.field(), new BackgroundWrites.Value.Literal(update.value()))).toList();
        try {
            savepoint.executeWithoutResult(status -> writes.update(source, instance.objectApiName(),
                    instance.recordId(), assignments));
            return null;
        } catch (BackgroundWriteException refused) {
            return refused.reason().key();
        } catch (RuntimeException unexpected) {
            return "outcome_update_failed";
        }
    }

    // ---- loading, persisting ----

    private record Loaded(InstanceRow instance, List<StepRow> steps, List<AssignmentRow> tasks,
            ApprovalMachine.Model model) {

        int activePosition() {
            return model.active().map(ApprovalMachine.Step::position).orElseThrow();
        }

        StepRow stepAt(int position) {
            return steps.stream().filter(step -> step.position() == position).findFirst().orElseThrow();
        }

        StepRow activeStep() {
            return steps.stream().filter(step -> "ACTIVE".equals(step.status())).findFirst().orElse(null);
        }
    }

    private Loaded load(InstanceRow instance, List<AssignmentRow> tasks) {
        List<StepRow> steps = store.steps(instance.id());
        List<ApprovalMachine.Step> modelled = new ArrayList<>();
        for (StepRow step : steps) {
            List<ApprovalMachine.Task> stepTasks = tasks.stream().filter(task -> task.stepId().equals(step.id()))
                    .map(task -> new ApprovalMachine.Task(task.id(), task.assigneeId(),
                            ApprovalMachine.TaskStatus.valueOf(task.status()))).toList();
            modelled.add(new ApprovalMachine.Step(step.position(),
                    ApprovalMachine.Completion.valueOf(step.completion()),
                    ApprovalMachine.StepStatus.valueOf(step.status()), stepTasks));
        }
        return new Loaded(instance, steps, tasks,
                new ApprovalMachine.Model(ApprovalMachine.Status.valueOf(instance.status()), modelled));
    }

    /** Writes the steps and the tasks whose state differs from the model. The request itself is saved by the caller. */
    private void persist(Loaded loaded, ApprovalMachine.Model after, UUID actor) {
        for (ApprovalMachine.Step step : after.steps()) {
            StepRow row = loaded.stepAt(step.position());
            if (!row.status().equals(step.status().name())
                    && !store.updateStep(row.id(), row.version(), step.status().name(), actor)) {
                throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
            }
            for (ApprovalMachine.Task task : step.tasks()) {
                loaded.tasks().stream().filter(row2 -> row2.id().equals(task.id())).findFirst().ifPresent(old -> {
                    if (!old.status().equals(task.status().name())
                            && !store.updateAssignment(old.id(), old.version(), task.status().name(), actor)) {
                        throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
                    }
                });
            }
        }
    }

    // ---- helpers ----

    /**
     * Locks the record's row and then the request's (ADR-0148), and returns the request as it is under both. A request
     * the caller has no business with is "not found" (the callers check that before they say anything else).
     */
    private InstanceRow hold(UUID id) {
        InstanceRow plain = store.instance(id).orElseThrow(() -> ApiException.notFound(NOT_FOUND));
        records.findAndHold(plain.objectApiName(), plain.recordId());
        return store.instanceForUpdate(id).orElseThrow(() -> ApiException.notFound(NOT_FOUND));
    }

    private static void requirePending(InstanceRow instance, long version) {
        if (!instance.pending() || instance.version() != version) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
    }

    /** Saves the request and returns it again, or refuses when somebody changed it first. */
    private InstanceRow save(InstanceRow current, String status, Integer step, String attention, String failure,
            boolean finished, UUID actor) {
        if (!store.updateInstance(current.id(), current.version(), status, step, attention, failure, finished,
                actor)) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        return store.instance(current.id()).orElseThrow();
    }

    private PinnedApprovalProcess pinned(InstanceRow instance) {
        return definitions.approvalProcessVersion(instance.processVersionId()).orElseThrow(
                () -> new IllegalStateException("The definition of a request is gone"));
    }

    private void requireStanding(UUID userId) {
        ApproverResolution.Person standing = resolver.standingOf(userId);
        if (standing == null || !standing.active() || !standing.licensed()) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
    }

    private void requireEligible(UUID to, InstanceRow instance, ApprovalProcessDefinition definition, String field) {
        ApproverResolution.Person standing = resolver.standingOf(to);
        if (standing == null || !standing.active() || !standing.licensed()) {
            throw ApiException.validation(field, "This person cannot be asked: they are not an active member who "
                    + "holds a licence.");
        }
        if (!definition.allowSelfApproval() && to.equals(instance.submittedBy())) {
            throw ApiException.validation(field, "The person who submitted the request cannot be asked to decide it.");
        }
    }

    private static ApiException refusal(Refused refused, String field) {
        if ("already_asked".equals(refused.reason())) {
            return ApiException.validation(field, "This person has been asked already, in this step.");
        }
        return new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
    }

    /** A comment is bounded and empty when blank; it is text of a person and is never logged. */
    private String comment(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String clean = text.strip();
        if (clean.length() > properties.limits().commentLength()) {
            throw ApiException.validation("comment", "A comment is at most " + properties.limits().commentLength()
                    + " characters.");
        }
        return clean;
    }
}
