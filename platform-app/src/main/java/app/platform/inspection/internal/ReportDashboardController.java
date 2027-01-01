package app.platform.inspection.internal;

import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardFiltersView;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardHomeRequest;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardHomeView;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardListView;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardOpenView;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardRequest;
import app.platformapi.ApiPageResponse;
import app.platformapi.ApiPaths;
import app.platformapi.ApiResponse;
import app.platformapi.PageRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The saved dashboards of the report engine (R3, ADR-0316). Thin: the rules are in {@link ReportDashboards}. Answered
 * only on an organization host, for a signed-in member. A dashboard only names saved reports and keeps their places;
 * what a tile shows is the ordinary run of that report (with the dashboard's filters added) for the person who looks.
 */
@RestController
@Tag(name = "Reports")
class ReportDashboardController {

    private static final String PATH = ApiPaths.V1 + "/reports/dashboards";
    private static final String APPLICATION = "The application whose dashboards are meant (its API name). It chooses "
            + "among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application "
            + "that does not exist or that the organization does not have.";
    private static final String UNKNOWN = "NOT_FOUND for a dashboard that does not exist, one of another application "
            + "and another person's personal dashboard (all answer alike), and for the platform host. ";

    private final ReportDashboards dashboards;
    private final ApplicationHomes homes;
    private final RecordSets sets;

    ReportDashboardController(ReportDashboards dashboards, ApplicationHomes homes, RecordSets sets) {
        this.dashboards = dashboards;
        this.homes = homes;
        this.sets = sets;
    }

    @GetMapping(PATH + "/filters")
    @Operation(
            operationId = "reportDashboardFilters",
            summary = "The filters a dashboard may offer, with the values the caller can choose",
            description = "The plant filter (the plants of the fill-ins the caller may read, counted under their own "
                    + "access, so a plant they have nothing to look at in is not offered), the period filter (a first "
                    + "and a last month) and the bounds of a dashboard (the most months of a period, the most tiles, "
                    + "the columns of the grid and the most rows of a tile). A screen holds no list of its own. Needs "
                    + "no ability. NOT_FOUND for the platform host and an application the organization does not "
                    + "have.")
    ApiResponse<ReportDashboardFiltersView> filters(@RequestParam @Parameter(description = APPLICATION)
            String application) {
        return ApiResponse.of(dashboards.filters(sets.reporting(application)));
    }

    @GetMapping(PATH)
    @Operation(
            operationId = "listReportDashboards",
            summary = "The dashboards of an application that the caller sees",
            description = "The shared dashboards, then the caller's own personal ones, a page at a time. Each says "
                    + "whether the caller made it, whether they may change it and how many tiles it holds. Needs no "
                    + "ability. " + UNKNOWN)
    ApiPageResponse<ReportDashboardListView> list(
            @RequestParam @Parameter(description = APPLICATION) String application, PageRequest page) {
        sets.reporting(application);
        return dashboards.list(application, page);
    }

    @GetMapping(PATH + "/home")
    @Operation(
            operationId = "reportDashboardHome",
            summary = "The dashboard that is the Home page of an application, if there is one",
            description = "The dashboard an administrator chose, else the shipped dashboard whose file flags it as "
                    + "Home, else none (the application keeps the page it always had). A choice that no longer "
                    + "stands (the dashboard was removed or made personal) is ignored. Says whether the caller may "
                    + "choose the Home and the version of the choice. It grants nothing: the dashboard is opened, "
                    + "and every tile run, for the person who looks. Needs no ability. NOT_FOUND for the platform "
                    + "host and an application the organization does not have.")
    ApiResponse<ReportDashboardHomeView> home(@RequestParam @Parameter(description = APPLICATION)
            String application) {
        sets.reporting(application);
        return ApiResponse.of(homes.current(application));
    }

    @PutMapping(PATH + "/home")
    @Operation(
            operationId = "chooseReportDashboardHome",
            summary = "Choose the Home page of an application, or go back to the default",
            description = "Needs the ability to manage application settings (FORBIDDEN without it). Only a shipped "
                    + "dashboard of the application or a shared one can be chosen: NOT_FOUND for any other, in the "
                    + "same words. Naming no dashboard goes back to the default. The request carries the version "
                    + "read when a choice exists: CONFLICT when it changed since, and nothing is changed. Audited by "
                    + "application and dashboard identifier.")
    ApiResponse<ReportDashboardHomeView> chooseHome(@RequestParam @Parameter(description = APPLICATION)
            String application, @RequestBody(required = false) ReportDashboardHomeRequest body) {
        sets.reporting(application);
        return ApiResponse.of(homes.choose(application, body));
    }

    @GetMapping(PATH + "/{dashboardId}")
    @Operation(
            operationId = "readReportDashboard",
            summary = "One dashboard, as the caller sees it",
            description = "The tiles in the order they were saved, each judged for the caller: a text, or a saved "
                    + "report the caller can open with its name, chart and status (a report that no longer passes is "
                    + "BROKEN with its reasons). A tile whose report was removed or that the caller cannot open is "
                    + "left out, in the same way for both, unless the caller may change the dashboard: they get it as "
                    + "UNAVAILABLE so that saving never drops it. The filters the dashboard offers and their starting "
                    + "values, and the version a change must carry. Nothing is run: a tile is run by the report "
                    + "endpoint, with the dashboard's filters in its body. Needs no ability. " + UNKNOWN)
    ApiResponse<ReportDashboardOpenView> read(@PathVariable UUID dashboardId,
            @RequestParam @Parameter(description = APPLICATION) String application) {
        return ApiResponse.of(dashboards.read(sets.reporting(application), application, dashboardId));
    }

    @PostMapping(PATH)
    @Operation(
            operationId = "createReportDashboard",
            summary = "Save a dashboard",
            description = "PERSONAL is for the caller only and needs the ability to build dashboards; SHARED is for "
                    + "everyone in the application and needs the ability to share dashboards as well (FORBIDDEN "
                    + "without them). The dashboard passes its own closed shape (a grid of 12 columns, tiles that "
                    + "do not cover one another, bounded texts, filters from the server's list, each once): "
                    + "VALIDATION_ERROR names each problem by place under definition, with the stable codes under "
                    + "fields.code, and repeats nothing typed. A report tile must name a saved report the caller can "
                    + "open, and a shared dashboard holds shared reports only. CONFLICT for a name already used among "
                    + "the dashboards the caller sees and at the most dashboards allowed. Nothing is run. Audited "
                    + "by identifier, scope and counts. " + UNKNOWN)
    ResponseEntity<ApiResponse<ReportDashboardOpenView>> create(
            @RequestParam @Parameter(description = APPLICATION) String application,
            @RequestBody ReportDashboardRequest body) {
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(ApiResponse.of(dashboards.create(sets.reporting(application), application, body)));
    }

    @PutMapping(PATH + "/{dashboardId}")
    @Operation(
            operationId = "updateReportDashboard",
            summary = "Change a dashboard",
            description = "The request carries the version that was read: CONCURRENT_MODIFICATION (409) when the "
                    + "dashboard has changed since, and nothing is changed. Needs the ability to build dashboards; "
                    + "a shared dashboard (or a change to shared) needs the ability to share them, whoever made it, "
                    + "and only its maker can make it personal again. A report already on the dashboard is not "
                    + "asked about again, so a person who cannot open it can still save the rest. The same checks "
                    + "as making one. " + UNKNOWN)
    ApiResponse<ReportDashboardOpenView> update(@PathVariable UUID dashboardId,
            @RequestParam @Parameter(description = APPLICATION) String application,
            @RequestBody ReportDashboardRequest body) {
        return ApiResponse.of(dashboards.update(sets.reporting(application), application, dashboardId, body));
    }

    @DeleteMapping(PATH + "/{dashboardId}")
    @Operation(
            operationId = "deleteReportDashboard",
            summary = "Remove a dashboard",
            description = "The version that was read must be given: CONCURRENT_MODIFICATION (409) when the dashboard "
                    + "has changed since. The same rights as changing it. The reports on it are not touched. "
                    + UNKNOWN)
    ResponseEntity<Void> delete(@PathVariable UUID dashboardId,
            @RequestParam @Parameter(description = APPLICATION) String application, @RequestParam long version) {
        sets.reporting(application);
        dashboards.delete(application, dashboardId, version);
        return ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL, "no-store").build();
    }
}
