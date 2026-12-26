package app.platform.inspection.internal;

import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardHomeRequest;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardHomeView;
import app.platform.security.Ability;
import app.platform.sharedkernel.audit.AuditOutcome;
import app.platform.sharedkernel.audit.AuditRecord;
import app.platform.sharedkernel.audit.AuditRecorder;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The dashboard that is the Home page of an application (R4 follow-up, ADR-0318).
 *
 * <p>The Home of an application is, in this order: the dashboard an administrator chose, when it still exists and is
 * shared; else the shipped dashboard whose own file flags it as Home; else nothing, and the screen draws the page the
 * application always had. A choice never grants anything: the page opens the dashboard for the person who looks, and
 * every tile is judged and run for them, exactly as when they open it from the list of dashboards.
 *
 * <p>Choosing needs the ability to manage application settings: it changes what everyone sees first. Only a shipped
 * dashboard of the application or a <em>shared</em> one may be chosen (a personal one would be a blank page for
 * everyone
 * else); a choice that later stops being valid is ignored, not an error. Everything not found answers alike, whatever
 * the cause. The audit has the application and the dashboard's identifier, never a name.
 */
@Service
@Transactional
class ApplicationHomes {

    private static final String NO_DASHBOARD = "This dashboard does not exist.";
    private static final String CHANGED = "The Home page was changed by someone else. Reload and try again.";

    private final TemplateAccess access;
    private final ShippedDashboards shipped;
    private final DashboardStore dashboards;
    private final ApplicationHomeStore store;
    private final ReportProperties properties;
    private final AuditRecorder audit;
    private final TenantContexts contexts;

    ApplicationHomes(TemplateAccess access, ShippedDashboards shipped, DashboardStore dashboards,
            ApplicationHomeStore store, ReportProperties properties, AuditRecorder audit, TenantContexts contexts) {
        this.access = access;
        this.shipped = shipped;
        this.dashboards = dashboards;
        this.store = store;
        this.properties = properties;
        this.audit = audit;
        this.contexts = contexts;
    }

    /** The Home of the application as everyone sees it, and whether this person may choose it. */
    @Transactional(readOnly = true)
    ReportDashboardHomeView current(String application) {
        TemplateAccess.Caller caller = open();
        Optional<ApplicationHomeStore.Row> chosen = store.find(application);
        Optional<UUID> usable = chosen.map(ApplicationHomeStore.Row::dashboardId)
                .filter(id -> chooseable(application, id));
        UUID home = usable.orElseGet(() -> shipped.of(application).stream().filter(
                ShippedDashboards.ShippedDashboard::home).map(ShippedDashboards.ShippedDashboard::id).findFirst()
                .orElse(null));
        return new ReportDashboardHomeView(home == null ? null : home.toString(), usable.isPresent(),
                access.has(caller, Ability.APPLICATION_SETTINGS_MANAGE),
                chosen.map(ApplicationHomeStore.Row::version).orElse(null));
    }

    /** Chooses a dashboard as the Home, or, with none named, goes back to the default. */
    ReportDashboardHomeView choose(String application, ReportDashboardHomeRequest request) {
        TemplateAccess.Caller caller = open();
        if (!access.has(caller, Ability.APPLICATION_SETTINGS_MANAGE)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        Optional<ApplicationHomeStore.Row> existing = store.find(application);
        UUID dashboard = null;
        if (request != null && request.dashboardId() != null) {
            dashboard = parse(request.dashboardId());
            if (!chooseable(application, dashboard)) {
                throw ApiException.notFound(NO_DASHBOARD);
            }
        }
        Long version = request == null ? null : request.version();
        String act;
        if (dashboard == null) {
            if (existing.isPresent()) {
                if (version == null || !store.remove(existing.get().id(), version, caller.userId())) {
                    throw new ApiException(ErrorCode.CONFLICT, CHANGED);
                }
            }
            act = "cleared";
        } else if (existing.isEmpty()) {
            if (version != null) {
                throw new ApiException(ErrorCode.CONFLICT, CHANGED);
            }
            store.insert(application, dashboard, caller.userId());
            act = "chosen";
        } else {
            if (version == null || store.update(existing.get().id(), version, dashboard, caller.userId())
                    .isEmpty()) {
                throw new ApiException(ErrorCode.CONFLICT, CHANGED);
            }
            act = "chosen";
        }
        AuditRecord record = AuditRecord.of("inspection.application.home." + act, AuditOutcome.SUCCESS)
                .forUser(caller.userId()).inTenant(contexts.require().tenantId()).with("application", application);
        audit.record(dashboard == null ? record : record.with("dashboard_id", dashboard.toString()));
        return current(application);
    }

    /** Whether the dashboard may be a Home: one the application ships, or a shared one of the application. */
    private boolean chooseable(String application, UUID id) {
        if (shipped.dashboard(application, id).isPresent()) {
            return true;
        }
        return dashboards.find(id).filter(row -> row.application().equals(application))
                .filter(row -> ReportDefinitions.SHARED.equals(row.scope())).isPresent();
    }

    private static UUID parse(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw ApiException.notFound(NO_DASHBOARD);
        }
    }

    private TemplateAccess.Caller open() {
        if (!properties.enabled()) {
            throw ApiException.notFound(NO_DASHBOARD);
        }
        return access.member();
    }
}
