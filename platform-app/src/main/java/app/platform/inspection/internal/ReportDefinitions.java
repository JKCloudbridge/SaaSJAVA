package app.platform.inspection.internal;

import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionBody;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionProblem;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionRun;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionRunView;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionRequest;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionView;
import app.platform.inspection.internal.ReportEngine.Ran;
import app.platform.inspection.internal.ReportEngine.Verdict;
import app.platform.inspection.internal.ReportViews.ReportResultView;
import app.platform.inspection.internal.ReportStages.Refusal;
import app.platform.security.Ability;
import app.platform.sheets.MeasureFormulas;
import app.platform.sharedkernel.audit.AuditOutcome;
import app.platform.sharedkernel.audit.AuditRecord;
import app.platform.sharedkernel.audit.AuditRecorder;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import app.platformapi.ApiPageResponse;
import app.platformapi.Cursors;
import app.platformapi.ErrorCode;
import app.platformapi.PageRequest;
import app.platformapi.Pagination;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * The saved dataset definitions of the report engine (R1C, ADR-0309): a person's choices over the dataset of
 * one template, kept under a name so every report on it starts from the same ones.
 *
 * <p><strong>A definition is data, and it grants nothing.</strong> Running it is an ordinary report question for
 * whoever runs it ({@link ReportEngine}), so the template's own access, the rights on the header fields and record
 * level security of the person looking decide what the numbers count, exactly as for a question nobody saved. A
 * definition cannot show a person a fill-in or a field they could not reach another way.
 *
 * <p>Who may do what:
 * <ul>
 * <li>Everyone who may read the template may list and run the definitions of it that they can see: the shared ones and
 * their own. A personal definition of someone else, one of another application, and one of a template the person may
 * not read answer as a definition that does not exist.</li>
 * <li>Making, changing and removing needs {@link Ability#REPORTS_BUILD}. A <em>shared</em> definition also needs
 * {@link Ability#REPORTS_SHARE}, whoever made it. Only the person who made a shared definition can turn it back into a
 * personal one, because it would otherwise vanish from everyone but them.</li>
 * </ul>
 *
 * <p>At save the definition passes its own shape and then the first three stages of a question (shape, fields with the
 * saver's rights, operators and values) against the template as it is now. A definition that no longer passes, because
 * a label went or a field right changed, is shown {@code BROKEN} with the reasons and is never run. A label that a
 * later Revision removed is not broken: the values kept are still counted and the measure is listed as missing.
 *
 * <p>The name, the titles, the labels and the conditions are the organization's text: the audit records carry the
 * definition's identifier, scope and counts only, and nothing typed reaches a log, a metric or an error.
 */
@Service
@Transactional
class ReportDefinitions {

    static final String PERSONAL = "PERSONAL";
    static final String SHARED = "SHARED";

    private static final String NO_DEFINITION = "This report definition does not exist.";

    private final JsonMapper json = JsonMapper.builder().build();

    private final TemplateAccess access;
    private final ReportEngine engine;
    private final ReportDefinitionStore store;
    private final ReportProperties properties;
    private final AuditRecorder audit;
    private final TenantContexts contexts;
    private final MeterRegistry meters;
    private final MeasureFormulas formulas;

    ReportDefinitions(TemplateAccess access, ReportEngine engine, ReportDefinitionStore store,
            ReportProperties properties, AuditRecorder audit, TenantContexts contexts, MeterRegistry meters,
            MeasureFormulas formulas) {
        this.formulas = formulas;
        this.access = access;
        this.engine = engine;
        this.store = store;
        this.properties = properties;
        this.audit = audit;
        this.contexts = contexts;
        this.meters = meters;
    }

    // ---- reading ----

    /** The definitions of a template this person sees: the shared ones, then their own, a page at a time. */
    @Transactional(readOnly = true)
    ApiPageResponse<ReportDefinitionView> list(RecordSet set, String application, UUID templateId, PageRequest page) {
        TemplateAccess.Caller caller = access.visible(set, templateId);
        List<ReportDefinitionStore.Row> all = store.visibleTo(application, templateId, caller.userId());
        int from = position(page.cursor());
        int to = Math.min(all.size(), from + page.limit());
        List<ReportDefinitionView> views = new ArrayList<>();
        for (ReportDefinitionStore.Row row : all.subList(Math.min(from, all.size()), to)) {
            views.add(view(set, row, caller.userId()));
        }
        Pagination pagination = to < all.size() ? Pagination.more(page.limit(), Cursors.encode(Integer.toString(to)))
                : Pagination.last(page.limit());
        return ApiPageResponse.of(views, pagination);
    }

    @Transactional(readOnly = true)
    ReportDefinitionView read(RecordSet set, String application, UUID id) {
        Reached reached = reach(set, application, id);
        return view(set, reached.row(), reached.caller().userId());
    }

    // ---- writing ----

    ReportDefinitionView create(RecordSet set, String application, UUID templateId, ReportDefinitionRequest body) {
        TemplateAccess.Caller caller = access.require(set, templateId, Ability.REPORTS_BUILD);
        String scope = body.scope();
        if (SHARED.equals(scope)) {
            requireShareRight(caller);
        }
        String name = checked(set, templateId, body);
        requireRoom(application, templateId, scope, caller);
        ReportDefinitionStore.Row row;
        try {
            row = store.insert(application, templateId, name, scope, json.writeValueAsString(body.definition()),
                    caller.userId());
        } catch (DuplicateKeyException e) {
            throw taken();
        }
        record(set, "created", caller, templateId, row, body.definition().measures().size());
        return view(set, row, caller.userId());
    }

    ReportDefinitionView update(RecordSet set, String application, UUID id, ReportDefinitionRequest body) {
        Reached reached = reach(set, application, id);
        TemplateAccess.Caller caller = reached.caller();
        ReportDefinitionStore.Row current = reached.row();
        requireBuildRight(caller);
        String scope = body.scope() == null ? "" : body.scope();
        boolean mine = current.createdBy().equals(caller.userId());
        if (SHARED.equals(current.scope()) || SHARED.equals(scope)) {
            requireShareRight(caller);
        }
        if (SHARED.equals(current.scope()) && PERSONAL.equals(scope) && !mine) {
            throw ApiException.validation("scope", "Only the person who made a definition can make it personal.");
        }
        if (body.version() == null) {
            throw ApiException.validation("version", "Send the version you read.");
        }
        String name = checked(set, current.templateId(), body);
        if (!scope.equals(current.scope())) {
            requireRoom(application, current.templateId(), scope, caller);
        }
        ReportDefinitionStore.Row changed;
        try {
            changed = store.update(id, body.version(), name, scope, json.writeValueAsString(body.definition()),
                    caller.userId()).orElseThrow(() -> new ApiException(ErrorCode.CONCURRENT_MODIFICATION));
        } catch (DuplicateKeyException e) {
            throw taken();
        }
        record(set, "changed", caller, current.templateId(), changed, body.definition().measures().size());
        return view(set, changed, caller.userId());
    }

    void delete(RecordSet set, String application, UUID id, long version) {
        Reached reached = reach(set, application, id);
        requireBuildRight(reached.caller());
        ReportDefinitionStore.Row current = reached.row();
        if (SHARED.equals(current.scope())) {
            requireShareRight(reached.caller());
        }
        if (!store.delete(id, version, reached.caller().userId())) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        audit.record(base("deleted", set, reached.caller(), current.templateId()).with("definition_id", id.toString())
                .with("scope", current.scope()));
        meters.counter("platform.reports.definitions", "act", "deleted", "result", "ok").increment();
    }

    // ---- running ----

    /**
     * Answers a definition as a question written out would, for the person who runs it. A definition that no longer
     * passes the stages is refused in the words of the definition and never run.
     */
    @Transactional(readOnly = true)
    ReportDefinitionRunView run(RecordSet set, String application, UUID id, ReportDefinitionRun run) {
        Reached reached = reach(set, application, id);
        ReportDefinitionBody body = parse(reached.row());
        List<Refusal> own = ReportDefinitionStages.shape(reached.row().name(), reached.row().scope(), body,
                properties, formulas);
        if (!own.isEmpty()) {
            throw ReportEngine.refusal(own);
        }
        Ran ran = engine.execute(set, reached.row().templateId(),
                ReportDefinitionStages.query(body, run), ReportDefinitionStages::place);
        ReportResultView table = ReportCalculations.add(ran.view(), ReportCalculations.compile(body.calculated(),
                body.measures().size(), properties, formulas));
        meters.counter("platform.reports.definitions", "act", "run", "result", "ok").increment();
        return new ReportDefinitionRunView(table, ran.missing());
    }

    // ---- rules ----

    private record Reached(TemplateAccess.Caller caller, ReportDefinitionStore.Row row) {
    }

    /**
     * The definition, when this person may see it: the template is one they can see, the application is the one
     * asked for, and a personal definition is their own. Everything else is a definition that does not exist.
     */
    private Reached reach(RecordSet set, String application, UUID id) {
        ReportDefinitionStore.Row row = store.find(id).filter(found -> found.application().equals(application))
                .orElseThrow(() -> ApiException.notFound(NO_DEFINITION));
        TemplateAccess.Caller caller;
        try {
            caller = access.visible(set, row.templateId());
        } catch (ApiException e) {
            throw ApiException.notFound(NO_DEFINITION);
        }
        if (PERSONAL.equals(row.scope()) && !row.createdBy().equals(caller.userId())) {
            throw ApiException.notFound(NO_DEFINITION);
        }
        return new Reached(caller, row);
    }

    private void requireBuildRight(TemplateAccess.Caller caller) {
        if (!access.has(caller, Ability.REPORTS_BUILD)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
    }

    private void requireShareRight(TemplateAccess.Caller caller) {
        if (!access.has(caller, Ability.REPORTS_SHARE)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
    }

    private void requireRoom(String application, UUID templateId, String scope, TemplateAccess.Caller caller) {
        long held = store.count(application, templateId, scope, caller.userId());
        int most = SHARED.equals(scope) ? properties.maxSharedDefinitions() : properties.maxPersonalDefinitions();
        if (held >= most) {
            throw new ApiException(ErrorCode.CONFLICT, SHARED.equals(scope)
                    ? "This template has the most shared report definitions it can have. Remove one first."
                    : "You have the most personal report definitions you can have for this template. "
                    + "Remove one first.");
        }
    }

    /**
     * The name to store, after the definition's own shape and the stages of a question accepted it for what the saver
     * may read. Problems are reported at {@code definition.<place>} with their stable codes under {@code code}.
     */
    private String checked(RecordSet set, UUID templateId, ReportDefinitionRequest body) {
        List<Refusal> problems = ReportDefinitionStages.shape(body.name(), body.scope(), body.definition(),
                properties, formulas);
        if (problems.isEmpty()) {
            problems = ReportDefinitionStages.inDefinitionWords(
                    engine.verdict(set, templateId, ReportDefinitionStages.query(body.definition())).problems());
        }
        if (!problems.isEmpty()) {
            throw ReportEngine.refusal(problems);
        }
        return body.name().strip();
    }

    private ReportDefinitionView view(RecordSet set, ReportDefinitionStore.Row row, UUID user) {
        ReportDefinitionBody body = parse(row);
        Verdict verdict = engine.verdict(set, row.templateId(), ReportDefinitionStages.query(body));
        // Its own parts first, as at save: the first stage that finds problems answers alone.
        List<Refusal> own = ReportDefinitionStages.shape(row.name(), row.scope(), body, properties, formulas);
        List<ReportDefinitionProblem> problems = (own.isEmpty()
                ? ReportDefinitionStages.inDefinitionWords(verdict.problems()) : own).stream()
                .map(problem -> new ReportDefinitionProblem(problem.code(), problem.place(), problem.words())).toList();
        return new ReportDefinitionView(row.id().toString(), row.templateId().toString(), row.name(), row.scope(),
                row.createdBy().equals(user), body, problems.isEmpty() ? "OK" : "BROKEN", problems,
                verdict.missing(), row.version(), row.updatedAt());
    }

    private ReportDefinitionBody parse(ReportDefinitionStore.Row row) {
        return json.readValue(row.definition(), ReportDefinitionBody.class);
    }

    private static int position(String cursor) {
        if (cursor == null) {
            return 0;
        }
        try {
            int at = Integer.parseInt(Cursors.decode(cursor).orElseThrow());
            if (at < 0) {
                throw new IllegalArgumentException("negative");
            }
            return at;
        } catch (RuntimeException e) {
            throw ApiException.validation("cursor", "This place to continue from is not one this server gave.");
        }
    }

    private static ApiException taken() {
        return new ApiException(ErrorCode.CONFLICT, "A report definition with this name already exists.");
    }

    private void record(RecordSet set, String act, TemplateAccess.Caller caller, UUID templateId,
            ReportDefinitionStore.Row row, int measures) {
        audit.record(base(act, set, caller, templateId).with("definition_id", row.id().toString())
                .with("scope", row.scope()).with("measures", Integer.toString(measures))
                .with("version", Long.toString(row.version())));
        meters.counter("platform.reports.definitions", "act", act, "result", "ok").increment();
    }

    private AuditRecord base(String act, RecordSet set, TemplateAccess.Caller caller, UUID templateId) {
        return AuditRecord.of("inspection.report.definition." + act, AuditOutcome.SUCCESS).forUser(caller.userId())
                .inTenant(contexts.require().tenantId()).onObject(set.template(), templateId.toString());
    }
}
