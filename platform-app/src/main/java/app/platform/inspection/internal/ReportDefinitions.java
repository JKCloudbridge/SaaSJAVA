package app.platform.inspection.internal;

import app.platform.data.ObjectDescriptions;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionBody;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionJoin;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionPreviewRequest;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionProblem;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionRun;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionRunView;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionRequest;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionView;
import app.platform.inspection.internal.ReportDefinitionViews.ReportNarrowing;
import app.platform.inspection.internal.ReportEngine.Ran;
import app.platform.inspection.internal.ReportQuery.ReportFilters;
import app.platform.inspection.internal.ReportQuery.ReportMeasure;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * The saved reports of the report engine (R1C, ADR-0309; R2, ADR-0315): a person's choices over one dataset, kept under
 * a name so every report on it starts from the same ones. A report stands on the values the labels of one template
 * keep, on the records of one object or on the approval requests of one object, and may carry the description of a
 * chart (ADR-0314).
 *
 * <p><strong>A definition is data, and it grants nothing.</strong> Running it is an ordinary question for whoever runs
 * it ({@link ReportEngine}, {@link ReportDatasetRuns}), so the template's own access, the rights on the fields and
 * record level security of the person looking decide what the numbers count, exactly as for a question nobody saved. A
 * definition cannot show a person a record, a field or a request they could not reach another way, so a shared one run
 * by a second person gives that person's numbers and not the maker's.
 *
 * <p>Who may do what:
 * <ul>
 * <li>Everyone who may read the dataset may list, open, run and <em>preview</em> (run what is not saved) the
 * definitions they can see: the shared ones and their own. A personal definition of someone else, one of another
 * application and one on a template or an object the person may not read answer as a definition that does not
 * exist.</li>
 * <li>Making, changing and removing needs {@link Ability#REPORTS_BUILD}. A <em>shared</em> definition also needs
 * {@link Ability#REPORTS_SHARE}, whoever made it. Only the person who made a shared definition can turn it back into a
 * personal one, because it would otherwise vanish from everyone but them.</li>
 * </ul>
 *
 * <p>At save the definition passes its own shape (including the chart) and then the stages of its dataset against what
 * the saver may read. A definition that no longer passes is shown {@code BROKEN} with the reasons and never run. For an
 * object or approval report the single read judges it by asking the question for one group; a list does not (it would
 * ask for each row), so a list shows such a report as OK and the run is the judge.
 *
 * <p>The name, the titles, the labels and the conditions are the organization's text: the audit records carry the
 * definition's identifier, scope, kind of dataset and counts only, and nothing typed reaches a log, a metric or an
 * error.
 */
@Service
@Transactional
class ReportDefinitions {

    static final String PERSONAL = "PERSONAL";
    static final String SHARED = "SHARED";
    static final String TEMPLATE = "TEMPLATE";
    static final String OBJECT = "OBJECT";
    static final String APPROVAL = "APPROVAL";
    static final String SYSTEM = "SYSTEM";

    private static final String NO_DEFINITION = "This report definition does not exist.";

    private final JsonMapper json = JsonMapper.builder().build();

    private final TemplateAccess access;
    private final ReportEngine engine;
    private final ReportDatasetRuns runs;
    private final ObjectDescriptions descriptions;
    private final ReportDefinitionStore store;
    private final ReportProperties properties;
    private final AuditRecorder audit;
    private final TenantContexts contexts;
    private final MeterRegistry meters;
    private final MeasureFormulas formulas;
    private final DashboardProperties dashboards;
    private final ShippedDashboards shipped;
    private final PlanStates planStates;

    ReportDefinitions(TemplateAccess access, ReportEngine engine, ReportDatasetRuns runs,
            ObjectDescriptions descriptions, ReportDefinitionStore store, ReportProperties properties,
            AuditRecorder audit, TenantContexts contexts, MeterRegistry meters, MeasureFormulas formulas,
            DashboardProperties dashboards, ShippedDashboards shipped, PlanStates planStates) {
        this.planStates = planStates;
        this.shipped = shipped;
        this.dashboards = dashboards;
        this.formulas = formulas;
        this.access = access;
        this.engine = engine;
        this.runs = runs;
        this.descriptions = descriptions;
        this.store = store;
        this.properties = properties;
        this.audit = audit;
        this.contexts = contexts;
        this.meters = meters;
    }

    /** What a definition stands on: a template, or an object whose records or approval requests are counted. */
    private record Dataset(String kind, UUID templateId, String object) {

        boolean template() {
            return TEMPLATE.equals(kind);
        }
    }

    // ---- reading ----

    /**
     * The definitions of an application this person sees, a page at a time: of one template when it is named and of
     * every dataset when not. The shared ones come first, then the person's own.
     */
    @Transactional(readOnly = true)
    ApiPageResponse<ReportDefinitionView> list(RecordSet set, String application, UUID templateId, PageRequest page) {
        TemplateAccess.Caller caller = templateId == null ? access.member() : access.visible(set, templateId);
        List<ReportDefinitionStore.Row> all = store.visibleTo(application, templateId, caller.userId());
        if (templateId == null) {
            all = reachable(set, all);
        }
        int from = position(page.cursor());
        int to = Math.min(all.size(), from + page.limit());
        List<ReportDefinitionView> views = new ArrayList<>();
        for (ReportDefinitionStore.Row row : all.subList(Math.min(from, all.size()), to)) {
            views.add(view(set, row, caller.userId(), false));
        }
        Pagination pagination = to < all.size() ? Pagination.more(page.limit(), Cursors.encode(Integer.toString(to)))
                : Pagination.last(page.limit());
        return ApiPageResponse.of(views, pagination);
    }

    @Transactional(readOnly = true)
    ReportDefinitionView read(RecordSet set, String application, UUID id) {
        Reached reached = reach(set, application, id);
        return view(set, reached.row(), reached.caller().userId(), true);
    }

    /** The rows whose template or object the person can reach; the others are as if they did not exist. */
    private List<ReportDefinitionStore.Row> reachable(RecordSet set, List<ReportDefinitionStore.Row> rows) {
        Map<UUID, Boolean> templates = new HashMap<>();
        Set<String> objects = null;
        List<ReportDefinitionStore.Row> kept = new ArrayList<>();
        for (ReportDefinitionStore.Row row : rows) {
            boolean reachable;
            if (TEMPLATE.equals(row.datasetKind())) {
                reachable = templates.computeIfAbsent(row.templateId(), id -> {
                    try {
                        access.visible(set, id);
                        return true;
                    } catch (ApiException e) {
                        return false;
                    }
                });
            } else if (OBJECT.equals(row.datasetKind())) {
                if (objects == null) {
                    objects = readableObjects();
                    if (set.plain()) {
                        objects.retainAll(set.own());
                    }
                }
                reachable = objects.contains(row.datasetKey());
            } else if (SYSTEM.equals(row.datasetKind())) {
                reachable = runs.applies(set, row.datasetKey());
            } else {
                reachable = !set.plain();
            }
            if (reachable) {
                kept.add(row);
            }
        }
        return kept;
    }

    private Set<String> readableObjects() {
        Set<String> names = new HashSet<>();
        descriptions.readable().forEach(object -> names.add(object.apiName()));
        return names;
    }

    // ---- writing ----

    ReportDefinitionView create(RecordSet set, String application, UUID templateId, ReportDefinitionRequest body) {
        Dataset dataset = datasetOf(templateId, body.definition());
        TemplateAccess.Caller caller = dataset.template() ? access.require(set, templateId, Ability.REPORTS_BUILD)
                : access.require(Ability.REPORTS_BUILD);
        String scope = body.scope();
        if (SHARED.equals(scope)) {
            requireShareRight(caller);
        }
        String name = checked(set, dataset, body);
        requireRoom(application, dataset, scope, caller);
        ReportDefinitionStore.Row row;
        try {
            row = store.insert(application, dataset.kind(), dataset.templateId(), dataset.object(), name, scope,
                    json.writeValueAsString(body.definition()), caller.userId());
        } catch (DuplicateKeyException e) {
            throw taken();
        }
        record(set, "created", caller, row, body.definition().measures().size());
        return view(set, row, caller.userId(), false);
    }

    ReportDefinitionView update(RecordSet set, String application, UUID id, ReportDefinitionRequest body) {
        Reached reached = reach(set, application, id);
        TemplateAccess.Caller caller = reached.caller();
        ReportDefinitionStore.Row current = reached.row();
        refuseShipped(current);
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
        String name = checked(set, datasetOf(current), body);
        if (!scope.equals(current.scope())) {
            requireRoom(application, datasetOf(current), scope, caller);
        }
        ReportDefinitionStore.Row changed;
        try {
            changed = store.update(id, body.version(), name, scope, json.writeValueAsString(body.definition()),
                    caller.userId()).orElseThrow(() -> new ApiException(ErrorCode.CONCURRENT_MODIFICATION));
        } catch (DuplicateKeyException e) {
            throw taken();
        }
        record(set, "changed", caller, changed, body.definition().measures().size());
        return view(set, changed, caller.userId(), false);
    }

    void delete(RecordSet set, String application, UUID id, long version) {
        Reached reached = reach(set, application, id);
        refuseShipped(reached.row());
        requireBuildRight(reached.caller());
        ReportDefinitionStore.Row current = reached.row();
        if (SHARED.equals(current.scope())) {
            requireShareRight(reached.caller());
        }
        if (!store.delete(id, version, reached.caller().userId())) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        audit.record(base("deleted", set, reached.caller(), current).with("definition_id", id.toString())
                .with("scope", current.scope()).with("dataset", current.datasetKind()));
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
        List<Refusal> own = ownShape(reached.row(), body);
        if (!own.isEmpty()) {
            throw ReportEngine.refusal(own);
        }
        ReportDefinitionRunView answer = execute(set, datasetOf(reached.row()), body, run);
        meters.counter("platform.reports.definitions", "act", "run", "result", "ok").increment();
        return answer;
    }

    /**
     * Answers choices that are not saved (R2), by the very code that runs a saved definition and for the person who
     * asks: anyone who may read the dataset may explore without saving. Nothing is stored.
     */
    @Transactional(readOnly = true)
    ReportDefinitionRunView preview(RecordSet set, ReportDefinitionPreviewRequest request) {
        ReportDefinitionBody body = request == null ? null : request.definition();
        if (body == null) {
            throw ReportEngine.refusal(List.of(new Refusal("definition_missing", "definition",
                    "Send the choices of the definition.")));
        }
        Dataset dataset = datasetOf(request.templateId(), body);
        if (dataset.template()) {
            access.visible(set, dataset.templateId());
        } else {
            access.member();
        }
        List<Refusal> own = ReportDefinitionStages.shape("preview", PERSONAL, body, properties, formulas);
        if (!own.isEmpty()) {
            throw ReportEngine.refusal(own);
        }
        ReportDefinitionRunView answer = execute(set, dataset, body, request.run());
        meters.counter("platform.reports.definitions", "act", "preview", "result", "ok").increment();
        return answer;
    }

    private ReportDefinitionRunView execute(RecordSet set, Dataset dataset, ReportDefinitionBody body,
            ReportDefinitionRun run) {
        // What a dashboard adds (R3, ADR-0316): judged for shape here, combined with the report's own conditions by the
        // dataset's own code, and said back in the answer.
        ReportNarrowing narrowing = run == null ? null : run.narrowing();
        List<Refusal> asked = DashboardFilters.check(narrowing, dashboards.maxMonthSpan());
        if (!asked.isEmpty()) {
            throw ReportEngine.refusal(asked);
        }
        if (!dataset.template()) {
            ReportDatasetRuns.Narrowed ran = runs.runNarrowed(set, body, run);
            return new ReportDefinitionRunView(ran.view(), List.of(), ran.narrowed(), ran.opens());
        }
        Ran ran = engine.execute(set, dataset.templateId(), ReportDefinitionStages.query(body, run),
                ReportDefinitionStages::place, narrowing);
        ReportResultView table = ReportCalculations.add(ran.view(), ReportCalculations.compile(body.calculated(),
                body.measures().size(), properties, formulas));
        List<String> missing = ran.missing();
        if (body.join() != null) {
            JoinedTable joined = join(set, dataset.templateId(), body, run, narrowing, table);
            table = joined.table();
            missing = new ArrayList<>(missing);
            missing.addAll(joined.missing());
        }
        return new ReportDefinitionRunView(table, missing, ran.narrowed());
    }

    private record JoinedTable(ReportResultView table, List<String> missing) {
    }

    /**
     * Adds the totals of the added template to the table (Data Structuring). The added template is asked the question
     * of its own totals by plant and month with the plants, months and statuses of the report's conditions and the
     * same dashboard filters, for the person who runs the report, by the engine's own stages: a label it no longer
     * has is named in {@code missing} as {@code j0}.., a template this person cannot read gives empty columns, and a
     * refusal of the added question is a refusal of the report in the words of {@code definition.join}.
     */
    private JoinedTable join(RecordSet set, UUID firstTemplate, ReportDefinitionBody body, ReportDefinitionRun run,
            ReportNarrowing narrowing, ReportResultView table) {
        ReportDefinitionJoin join = body.join();
        UUID added = UUID.fromString(join.templateId());
        if (added.equals(firstTemplate)) {
            throw ReportEngine.refusal(List.of(new Refusal("join_same", "definition.join.templateId",
                    "Add a different template from the one the report is on.")));
        }
        ReportFilters merged = run == null ? body.conditions()
                : ReportDefinitionStages.merge(body.conditions(), run.conditions());
        ReportFilters filters = new ReportFilters(merged.plants(), merged.fromMonth(), merged.toMonth(), null, null,
                null, null, merged.statuses(), null, null);
        List<ReportMeasure> measures = join.measures().stream().map(measure -> new ReportMeasure(measure.label(),
                measure.part(), measure.aggregate(), measure.scale())).toList();
        List<List<String>> rows = new ArrayList<>();
        ReportResultView first = null;
        List<String> missing = new ArrayList<>();
        String cursor = null;
        try {
            for (int page = 0; page <= properties.maxGroups() / properties.maxPageSize() + 1; page++) {
                ReportQuery question = new ReportQuery("TOTALS", List.of("PLANT", "MONTH"), measures, filters,
                        List.of(), properties.maxPageSize(), cursor);
                Ran ran = engine.execute(set, added, question, place -> "definition.join." + place, narrowing);
                if (first == null) {
                    first = ran.view();
                    ran.missing().forEach(key -> missing.add("j" + key.substring(1)));
                }
                rows.addAll(ran.view().rows());
                if (!ran.view().more() || ran.view().next() == null) {
                    break;
                }
                cursor = ran.view().next();
            }
        } catch (ApiException e) {
            if (e.code() != ErrorCode.NOT_FOUND) {
                throw e;
            }
            Map<String, String> words = words(set, firstTemplate, added, filters, join);
            return new JoinedTable(ReportJoins.merge(table, join, null, words), List.of());
        }
        ReportResultView all = new ReportResultView(first.columns(), rows, false, null, first.atLeast());
        return new JoinedTable(ReportJoins.merge(table, join, all,
                words(set, firstTemplate, added, filters, join)), List.copyOf(missing));
    }

    private Map<String, String> words(RecordSet set, UUID scored, UUID plans, ReportFilters filters,
            ReportDefinitionJoin join) {
        return join.wordsAsked() ? planStates.words(set, scored, plans, filters) : null;
    }

    /**
     * The saved report of this application, as this person sees it, or nothing: one they cannot open, one that was
     * removed, one of another application and one that never existed are all the same answer (D7: a dashboard never
     * tells a person that a report exists when they cannot open it). Used to judge the tiles of a dashboard.
     */
    @Transactional(readOnly = true)
    Optional<ReportDefinitionView> openable(RecordSet set, String application, UUID id) {
        try {
            Reached reached = reach(set, application, id);
            return Optional.of(view(set, reached.row(), reached.caller().userId(), false));
        } catch (ApiException e) {
            return Optional.empty();
        }
    }

    /** The scope of a report this person can open, for the rule that a shared dashboard holds shared reports only. */
    @Transactional(readOnly = true)
    Optional<String> scopeOfOpenable(RecordSet set, String application, UUID id) {
        try {
            return Optional.of(reach(set, application, id).row().scope());
        } catch (ApiException e) {
            return Optional.empty();
        }
    }

    // ---- rules ----

    private record Reached(TemplateAccess.Caller caller, ReportDefinitionStore.Row row) {
    }

    /**
     * The definition, when this person may see it: the application is the one asked for, the template or the object is
     * one they can reach, and a personal definition is their own. Everything else is a definition that does not exist.
     */
    private Reached reach(RecordSet set, String application, UUID id) {
        Optional<ShippedDashboards.ShippedReport> given = shipped.report(application, id);
        if (given.isPresent()) {
            // A shipped report belongs to the organization that has its solution, is read only, and is run for the
            // person who looks like any report: nothing but the member is asked here, and the dataset judges the rest.
            return new Reached(access.member(), shipped.row(given.get()));
        }
        ReportDefinitionStore.Row row = store.find(id).filter(found -> found.application().equals(application))
                .orElseThrow(() -> ApiException.notFound(NO_DEFINITION));
        TemplateAccess.Caller caller;
        try {
            caller = TEMPLATE.equals(row.datasetKind()) ? access.visible(set, row.templateId()) : access.member();
        } catch (ApiException e) {
            throw ApiException.notFound(NO_DEFINITION);
        }
        if (OBJECT.equals(row.datasetKind()) && !readableObjects().contains(row.datasetKey())) {
            throw ApiException.notFound(NO_DEFINITION);
        }
        if (SYSTEM.equals(row.datasetKind()) && !runs.applies(set, row.datasetKey())) {
            throw ApiException.notFound(NO_DEFINITION);
        }
        if (PERSONAL.equals(row.scope()) && !row.createdBy().equals(caller.userId())) {
            throw ApiException.notFound(NO_DEFINITION);
        }
        return new Reached(caller, row);
    }

    /**
     * What the request says the definition stands on, and that the address agrees: a template report names its
     * template, the other kinds name none (their object is in the definition).
     */
    private static Dataset datasetOf(UUID templateId, ReportDefinitionBody body) {
        String kind = body == null ? TEMPLATE : body.dataset().kind();
        if (!TEMPLATE.equals(kind) && !OBJECT.equals(kind) && !APPROVAL.equals(kind) && !SYSTEM.equals(kind)) {
            throw ReportEngine.refusal(List.of(new Refusal("dataset_kind", "definition.dataset.kind",
                    "Choose TEMPLATE, OBJECT, APPROVAL or SYSTEM.")));
        }
        if (TEMPLATE.equals(kind) && templateId == null) {
            throw ApiException.validation("templateId", "Name the template.");
        }
        if (!TEMPLATE.equals(kind) && templateId != null) {
            throw ApiException.validation("templateId", "This kind of report names no template.");
        }
        return new Dataset(kind, templateId, TEMPLATE.equals(kind) ? null : body.dataset().object());
    }

    private static Dataset datasetOf(ReportDefinitionStore.Row row) {
        return new Dataset(row.datasetKind(), row.templateId(), row.datasetKey());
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

    private void requireRoom(String application, Dataset dataset, String scope, TemplateAccess.Caller caller) {
        long held = store.count(application, dataset.kind(), dataset.templateId(), dataset.object(), scope,
                caller.userId());
        int most = SHARED.equals(scope) ? properties.maxSharedDefinitions() : properties.maxPersonalDefinitions();
        if (held >= most) {
            String where = dataset.template() ? "template" : "object";
            throw new ApiException(ErrorCode.CONFLICT, SHARED.equals(scope)
                    ? "This " + where + " has the most shared report definitions it can have. Remove one first."
                    : "You have the most personal report definitions you can have for this " + where
                            + ". Remove one first.");
        }
    }

    /**
     * The name to store, after the definition's own shape (the chart included) and the stages of its dataset accepted
     * it for what the saver may read, and after it proved to stand on the dataset it was made for. Problems are
     * reported at {@code definition.<place>} with their stable codes under {@code code}.
     */
    private String checked(RecordSet set, Dataset dataset, ReportDefinitionRequest body) {
        List<Refusal> problems = ReportDefinitionStages.shape(body.name(), body.scope(), body.definition(),
                properties, formulas);
        if (problems.isEmpty() && !sameDataset(dataset, body.definition())) {
            problems = List.of(new Refusal("dataset_changed", "definition.dataset",
                    "A report stays on the dataset it was made for."));
        }
        if (problems.isEmpty()) {
            problems = dataset.template() ? ReportDefinitionStages.inDefinitionWords(engine.verdict(set,
                    dataset.templateId(), ReportDefinitionStages.query(body.definition())).problems())
                    : runs.check(set, body.definition());
        }
        if (!problems.isEmpty()) {
            throw ReportEngine.refusal(problems);
        }
        return body.name().strip();
    }

    private static boolean sameDataset(Dataset dataset, ReportDefinitionBody body) {
        return dataset.kind().equals(body.dataset().kind())
                && java.util.Objects.equals(dataset.object(), dataset.template() ? null : body.dataset().object());
    }

    private ReportDefinitionView view(RecordSet set, ReportDefinitionStore.Row row, UUID user, boolean ask) {
        ReportDefinitionBody body = parse(row);
        // Its own parts first, as at save: the first stage that finds problems answers alone.
        List<Refusal> own = ownShape(row, body);
        List<String> missing = List.of();
        List<Refusal> found = own;
        if (own.isEmpty()) {
            if (TEMPLATE.equals(row.datasetKind())) {
                Verdict verdict = engine.verdict(set, row.templateId(), ReportDefinitionStages.query(body));
                found = ReportDefinitionStages.inDefinitionWords(verdict.problems());
                missing = verdict.missing();
            } else if (ask) {
                found = runs.check(set, body);
            }
        }
        List<ReportDefinitionProblem> problems = found.stream()
                .map(problem -> new ReportDefinitionProblem(problem.code(), problem.place(), problem.words())).toList();
        return new ReportDefinitionView(row.id().toString(), row.templateId() == null ? null
                : row.templateId().toString(), row.name(), row.scope(), row.createdBy().equals(user), body,
                problems.isEmpty() ? "OK" : "BROKEN", problems, missing, row.version(), row.updatedAt(),
                ShippedDashboards.shipped(row));
    }

    /** The shape stages of the row: one set for a shipped report and a saved one, a system table included. */
    private List<Refusal> ownShape(ReportDefinitionStore.Row row, ReportDefinitionBody body) {
        return ReportDefinitionStages.shape(row.name(), row.scope(), body, properties, formulas);
    }

    /** A shipped report is the solution's: nobody changes or removes it, whatever they may build. */
    private static void refuseShipped(ReportDefinitionStore.Row row) {
        if (ShippedDashboards.shipped(row)) {
            throw new ApiException(ErrorCode.CONFLICT, "A shipped report cannot be changed or removed.");
        }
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

    private void record(RecordSet set, String act, TemplateAccess.Caller caller, ReportDefinitionStore.Row row,
            int measures) {
        audit.record(base(act, set, caller, row).with("definition_id", row.id().toString())
                .with("scope", row.scope()).with("dataset", row.datasetKind())
                .with("measures", Integer.toString(measures)).with("version", Long.toString(row.version())));
        meters.counter("platform.reports.definitions", "act", act, "result", "ok").increment();
    }

    /** The audit record's start: a template report is on its template, another on its object and its own identifier. */
    private AuditRecord base(String act, RecordSet set, TemplateAccess.Caller caller, ReportDefinitionStore.Row row) {
        AuditRecord record = AuditRecord.of("inspection.report.definition." + act, AuditOutcome.SUCCESS)
                .forUser(caller.userId()).inTenant(contexts.require().tenantId());
        return TEMPLATE.equals(row.datasetKind()) ? record.onObject(set.template(), row.templateId().toString())
                : record.onObject(row.datasetKey(), row.id().toString());
    }
}
