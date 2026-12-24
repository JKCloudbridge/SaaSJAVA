package app.platform.inspection.internal;

import app.platform.data.ObjectDescriptions;
import app.platform.inspection.internal.ObjectReportViews.ObjectReportKeyRequest;
import app.platform.inspection.internal.ObjectReportViews.ObjectReportRequest;
import app.platform.inspection.internal.ObjectReportViews.ObjectReportResultView;
import app.platform.inspection.internal.ObjectReportViews.ObjectReportTotalRequest;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardBody;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardFilterView;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardFiltersView;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardListView;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardOpenView;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardOption;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardRequest;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardTile;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardTileView;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionView;
import app.platform.inspection.internal.ReportStages.Refusal;
import app.platform.security.Ability;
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
import java.util.Comparator;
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
 * The saved dashboards of the report engine (R3, ADR-0316): a grid of tiles that name saved reports by identifier, text
 * tiles, and the plant and period filters the dashboard offers.
 *
 * <p><strong>A dashboard is data, and it grants nothing.</strong> A tile is a reference to a saved report, never a copy:
 * one edit of the report shows on every dashboard that holds it. Opening a dashboard judges each tile for the person who
 * opens it, by the very rule that decides whether they can open the report on its own ({@link ReportDefinitions}); the
 * numbers are made when a tile is run, by the same code and for the same person. So a shared dashboard opened by a
 * second person shows that person's numbers and leaves out the tiles they cannot open.
 *
 * <p>A removed report and a report the person cannot open are the same answer: the tile is left out for people who only
 * look, and shown as {@code UNAVAILABLE} (in the same words for both) to people who may change the dashboard, so that
 * saving never drops a tile they could not see. A tile therefore never tells anyone that a report exists when they
 * cannot open it.
 *
 * <p>Who may do what:
 * <ul>
 * <li>Everyone in the application may list and open the shared dashboards and their own. Another person's personal
 * dashboard, one of another application and one that does not exist answer alike.</li>
 * <li>Making, changing and removing needs {@link Ability#DASHBOARDS_BUILD}. A <em>shared</em> dashboard also needs
 * {@link Ability#DASHBOARDS_SHARE}, whoever made it. Only the maker can make a shared dashboard personal again, because
 * it would otherwise vanish from everyone but them.</li>
 * <li>A shared dashboard holds shared reports only: a personal report would be invisible to everyone but its maker.</li>
 * </ul>
 *
 * <p>The name, the titles, the texts and the starting values of filters are the organization's text: the audit records
 * carry the dashboard's identifier, scope and counts only, and nothing typed reaches a log, a metric or an error.
 */
@Service
@Transactional
class ReportDashboards {

    private static final String PERSONAL = ReportDefinitions.PERSONAL;
    private static final String SHARED = ReportDefinitions.SHARED;
    private static final String NO_DASHBOARD = "This dashboard does not exist.";
    private static final String READY = "READY";
    private static final String UNAVAILABLE = "UNAVAILABLE";

    private final JsonMapper json = JsonMapper.builder().build();

    private final TemplateAccess access;
    private final ReportDefinitions definitions;
    private final ReportObjects objects;
    private final ObjectDescriptions descriptions;
    private final DepartmentAudiences departments;
    private final DashboardStore store;
    private final DashboardProperties limits;
    private final ReportProperties properties;
    private final AuditRecorder audit;
    private final TenantContexts contexts;
    private final MeterRegistry meters;

    ReportDashboards(TemplateAccess access, ReportDefinitions definitions, ReportObjects objects,
            ObjectDescriptions descriptions,
            DepartmentAudiences departments, DashboardStore store, DashboardProperties limits,
            ReportProperties properties, AuditRecorder audit, TenantContexts contexts, MeterRegistry meters) {
        this.access = access;
        this.definitions = definitions;
        this.objects = objects;
        this.descriptions = descriptions;
        this.departments = departments;
        this.store = store;
        this.limits = limits;
        this.properties = properties;
        this.audit = audit;
        this.contexts = contexts;
        this.meters = meters;
    }

    // ---- reading ----

    /** The dashboards of the application this person sees, a page at a time: the shared ones first, then their own. */
    @Transactional(readOnly = true)
    ApiPageResponse<ReportDashboardListView> list(String application, PageRequest page) {
        TemplateAccess.Caller caller = open();
        List<DashboardStore.Row> all = store.visibleTo(application, caller.userId());
        int from = position(page.cursor());
        int to = Math.min(all.size(), from + page.limit());
        boolean build = access.has(caller, Ability.DASHBOARDS_BUILD);
        boolean share = access.has(caller, Ability.DASHBOARDS_SHARE);
        List<ReportDashboardListView> views = new ArrayList<>();
        for (DashboardStore.Row row : all.subList(Math.min(from, all.size()), to)) {
            views.add(new ReportDashboardListView(row.id().toString(), row.name(), row.scope(),
                    row.createdBy().equals(caller.userId()), editable(row, caller, build, share),
                    parse(row).tiles().size(), row.version(), row.updatedAt()));
        }
        Pagination pagination = to < all.size() ? Pagination.more(page.limit(), Cursors.encode(Integer.toString(to)))
                : Pagination.last(page.limit());
        return ApiPageResponse.of(views, pagination);
    }

    /**
     * One dashboard as this person sees it: each report tile judged for them. A tile whose report they cannot open is
     * left out, unless they may change the dashboard, who get it as {@code UNAVAILABLE}.
     */
    @Transactional(readOnly = true)
    ReportDashboardOpenView read(RecordSet set, String application, UUID id) {
        Reached reached = reach(application, id);
        DashboardStore.Row row = reached.row();
        TemplateAccess.Caller caller = reached.caller();
        boolean editable = editable(row, caller, access.has(caller, Ability.DASHBOARDS_BUILD),
                access.has(caller, Ability.DASHBOARDS_SHARE));
        ReportDashboardBody body = parse(row);
        List<ReportDashboardTileView> tiles = new ArrayList<>();
        for (ReportDashboardTile tile : body.tiles()) {
            if (DashboardStages.TEXT.equals(tile.kind())) {
                tiles.add(new ReportDashboardTileView(tile, READY, null));
                continue;
            }
            Optional<ReportDefinitionView> report = definitions.openable(set, application,
                    UUID.fromString(tile.reportId()));
            if (report.isPresent()) {
                tiles.add(new ReportDashboardTileView(tile, READY, report.get()));
            } else if (editable) {
                tiles.add(new ReportDashboardTileView(tile, UNAVAILABLE, null));
            }
        }
        return new ReportDashboardOpenView(row.id().toString(), row.name(), row.scope(),
                row.createdBy().equals(caller.userId()), editable, DashboardStages.FORMAT, tiles, body.filters(),
                row.version(), row.updatedAt());
    }

    /**
     * The filters a dashboard may offer and the values this person can choose: the plants of the fill-ins they may read
     * (counted by the record store under their own access, so a plant they have nothing to look at in is not offered),
     * and a range of months. The same list for every dashboard.
     */
    @Transactional(readOnly = true)
    ReportDashboardFiltersView filters(RecordSet set) {
        open();
        List<ReportDashboardOption> plants = new ArrayList<>();
        // Asked only when the person can read the plants of fill-ins here: an ApiException thrown through the record
        // store would mark this transaction rollback-only, so it is never used as control flow.
        if (plantsReadable(set)) {
            ObjectReportResultView grouped = objects.run(set, set.fill(), new ObjectReportRequest(null,
                    List.of(new ObjectReportKeyRequest(Fills.PLANT, null)),
                    List.of(new ObjectReportTotalRequest(null, "COUNT")), null, DashboardFilters.MAX_PLANTS, null));
            Map<String, String> labels = departments.labels(Templates.LOCATION);
            Set<String> seen = new HashSet<>();
            for (List<String> row : grouped.rows()) {
                String code = row.isEmpty() ? null : row.get(0);
                if (code != null && !code.isBlank() && seen.add(code)) {
                    plants.add(new ReportDashboardOption(code, labels.getOrDefault(code, code)));
                }
            }
            plants.sort(Comparator.comparing((ReportDashboardOption option) -> option.label().toLowerCase())
                    .thenComparing(ReportDashboardOption::code));
        }
        return new ReportDashboardFiltersView(List.of(
                new ReportDashboardFilterView(DashboardFilters.PLANT, "Plant", "CHOICE", plants),
                new ReportDashboardFilterView(DashboardFilters.PERIOD, "Period", "MONTH_RANGE", List.of())),
                limits.maxMonthSpan(), limits.maxTiles(), DashboardStages.COLUMNS, DashboardStages.MAX_TILE_ROWS);
    }

    private boolean plantsReadable(RecordSet set) {
        return descriptions.readable().stream().anyMatch(object -> object.apiName().equals(set.fill()))
                && objects.describe(set, set.fill()).fields().stream()
                        .anyMatch(field -> Fills.PLANT.equals(field.name()) && !"NONE".equals(field.role()));
    }

    // ---- writing ----

    ReportDashboardOpenView create(RecordSet set, String application, ReportDashboardRequest body) {
        TemplateAccess.Caller caller = access.require(Ability.DASHBOARDS_BUILD);
        String scope = body.scope();
        if (SHARED.equals(scope)) {
            requireShareRight(caller);
        }
        String name = checked(set, application, scope, body, null, true);
        requireRoom(application, scope, caller);
        DashboardStore.Row row;
        try {
            row = store.insert(application, name, scope, json.writeValueAsString(body.definition()),
                    caller.userId());
        } catch (DuplicateKeyException e) {
            throw taken();
        }
        record("created", caller, row, body.definition().tiles().size());
        return read(set, application, row.id());
    }

    ReportDashboardOpenView update(RecordSet set, String application, UUID id, ReportDashboardRequest body) {
        Reached reached = reach(application, id);
        TemplateAccess.Caller caller = reached.caller();
        DashboardStore.Row current = reached.row();
        requireBuildRight(caller);
        String scope = body.scope() == null ? "" : body.scope();
        boolean mine = current.createdBy().equals(caller.userId());
        if (SHARED.equals(current.scope()) || SHARED.equals(scope)) {
            requireShareRight(caller);
        }
        if (SHARED.equals(current.scope()) && PERSONAL.equals(scope) && !mine) {
            throw ApiException.validation("scope", "Only the person who made a dashboard can make it personal.");
        }
        if (body.version() == null) {
            throw ApiException.validation("version", "Send the version you read.");
        }
        boolean becomesShared = SHARED.equals(scope) && !SHARED.equals(current.scope());
        String name = checked(set, application, scope, body, parse(current), becomesShared);
        if (!scope.equals(current.scope())) {
            requireRoom(application, scope, caller);
        }
        DashboardStore.Row changed;
        try {
            changed = store.update(id, body.version(), name, scope, json.writeValueAsString(body.definition()),
                    caller.userId()).orElseThrow(() -> new ApiException(ErrorCode.CONCURRENT_MODIFICATION));
        } catch (DuplicateKeyException e) {
            throw taken();
        }
        record("changed", caller, changed, body.definition().tiles().size());
        return read(set, application, changed.id());
    }

    void delete(String application, UUID id, long version) {
        Reached reached = reach(application, id);
        requireBuildRight(reached.caller());
        DashboardStore.Row current = reached.row();
        if (SHARED.equals(current.scope())) {
            requireShareRight(reached.caller());
        }
        if (!store.delete(id, version, reached.caller().userId())) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        audit.record(base("deleted", reached.caller(), current).with("scope", current.scope()));
        meters.counter("platform.reports.dashboards", "act", "deleted", "result", "ok").increment();
    }

    // ---- rules ----

    private record Reached(TemplateAccess.Caller caller, DashboardStore.Row row) {
    }

    /** The member behind the request, when the switch of the report engine is on. */
    private TemplateAccess.Caller open() {
        if (!properties.enabled()) {
            throw ApiException.notFound(NO_DASHBOARD);
        }
        return access.member();
    }

    /**
     * The dashboard, when this person may see it: it is of the application asked for and, when personal, their own.
     * Everything else is a dashboard that does not exist.
     */
    private Reached reach(String application, UUID id) {
        TemplateAccess.Caller caller = open();
        DashboardStore.Row row = store.find(id).filter(found -> found.application().equals(application))
                .orElseThrow(() -> ApiException.notFound(NO_DASHBOARD));
        if (PERSONAL.equals(row.scope()) && !row.createdBy().equals(caller.userId())) {
            throw ApiException.notFound(NO_DASHBOARD);
        }
        return new Reached(caller, row);
    }

    /** Whether this person may change or remove the dashboard: the abilities, and for a personal one, being its maker. */
    private static boolean editable(DashboardStore.Row row, TemplateAccess.Caller caller, boolean build,
            boolean share) {
        if (!build) {
            return false;
        }
        return SHARED.equals(row.scope()) ? share : row.createdBy().equals(caller.userId());
    }

    private void requireBuildRight(TemplateAccess.Caller caller) {
        if (!access.has(caller, Ability.DASHBOARDS_BUILD)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
    }

    private void requireShareRight(TemplateAccess.Caller caller) {
        if (!access.has(caller, Ability.DASHBOARDS_SHARE)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
    }

    private void requireRoom(String application, String scope, TemplateAccess.Caller caller) {
        long held = store.count(application, scope, caller.userId());
        int most = SHARED.equals(scope) ? limits.maxShared() : limits.maxPersonal();
        if (held >= most) {
            throw new ApiException(ErrorCode.CONFLICT, SHARED.equals(scope)
                    ? "This application has the most shared dashboards it can have. Remove one first."
                    : "You have the most personal dashboards you can have in this application. Remove one first.");
        }
    }

    /**
     * The name to store, after the dashboard's own shape and after the reports it names proved to be ones the saver may
     * open (and, for a shared dashboard, shared). A report already on the dashboard is not asked again unless every tile
     * must be checked (the dashboard is becoming shared or is new): a person who cannot open a report must still be able
     * to save the rest, because the tile was never theirs to lose. Problems are reported at {@code definition.<place>}
     * with their stable codes under {@code code}.
     */
    private String checked(RecordSet set, String application, String scope, ReportDashboardRequest body,
            ReportDashboardBody before, boolean everyTile) {
        List<Refusal> problems = DashboardStages.check(body.name(), scope, body.definition(), limits);
        if (problems.isEmpty()) {
            Set<UUID> kept = before == null ? Set.of() : new HashSet<>(DashboardStages.reportsOf(before));
            List<ReportDashboardTile> tiles = body.definition().tiles();
            for (int index = 0; index < tiles.size(); index++) {
                ReportDashboardTile tile = tiles.get(index);
                if (!DashboardStages.REPORT.equals(tile.kind())) {
                    continue;
                }
                UUID report = UUID.fromString(tile.reportId());
                if (!everyTile && kept.contains(report)) {
                    continue;
                }
                Optional<String> reportScope = definitions.scopeOfOpenable(set, application, report);
                String place = "definition.tiles[" + index + "].reportId";
                if (reportScope.isEmpty()) {
                    problems.add(new Refusal("dash_report_unreachable", place, "Choose a report you can open."));
                } else if (SHARED.equals(scope) && PERSONAL.equals(reportScope.get())) {
                    problems.add(new Refusal("dash_report_personal", place,
                            "A shared dashboard holds shared reports only."));
                }
            }
        }
        if (!problems.isEmpty()) {
            throw ReportEngine.refusal(problems);
        }
        return body.name().strip();
    }

    private ReportDashboardBody parse(DashboardStore.Row row) {
        return json.readValue(row.definition(), ReportDashboardBody.class);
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
        return new ApiException(ErrorCode.CONFLICT, "A dashboard with this name already exists.");
    }

    private void record(String act, TemplateAccess.Caller caller, DashboardStore.Row row, int tiles) {
        audit.record(base(act, caller, row).with("scope", row.scope()).with("tiles", Integer.toString(tiles))
                .with("version", Long.toString(row.version())));
        meters.counter("platform.reports.dashboards", "act", act, "result", "ok").increment();
    }

    private AuditRecord base(String act, TemplateAccess.Caller caller, DashboardStore.Row row) {
        return AuditRecord.of("inspection.report.dashboard." + act, AuditOutcome.SUCCESS).forUser(caller.userId())
                .inTenant(contexts.require().tenantId()).onObject("ReportDashboard", row.id().toString());
    }
}
