package app.platform.inspection.internal;

import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardBody;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardFilter;
import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardTile;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionBody;
import app.platform.inspection.internal.ReportStages.Refusal;
import app.platform.sharedkernel.solution.ShippedDashboardDeclarations;
import app.platform.sharedkernel.solution.ShippedDashboardFile;
import app.platform.sheets.MeasureFormulas;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * The dashboards and reports the shipped solutions bring (R4, ADR-0318), as the report engine sees them.
 *
 * <p><strong>Shipped means read only, computed and never stored.</strong> A shipped dashboard and the reports its tiles
 * run come from the files of the solution; nothing is written to a table of the organization, so there is nothing to
 * keep in step when a release changes a file (the release is what is shown, at once) and nothing an organization
 * could change or remove. They have permanent identifiers made from their keys, so every endpoint that takes a
 * dashboard or a report by identifier takes a shipped one the same way. An organization has them only while it has
 * the plan feature of the solution (the contract answers that, when asked); a copy a person makes is an ordinary
 * dashboard of their own.
 *
 * <p>A shipped report runs like any report: for the person who looks, under that person's own access. Its definition
 * is data and may stand on a system dataset, which a report a person saves never may. Every file is judged once when
 * the application starts, with the very stages a saved report and a saved dashboard pass, so a mistake in a file stops
 * the start with the name of the file and never a typed text.
 */
@Service
// final: the constructor judges every shipped file and refuses to start on a bad one; a class that cannot be
// subclassed closes the finalizer-attack path SpotBugs warns about for a throwing constructor (CT_CONSTRUCTOR_THROW).
final class ShippedDashboards {

    /** The person a shipped report or dashboard names as its maker: nobody, so nobody is its owner. */
    static final UUID MAKER = new UUID(0L, 0L);

    private static final Instant WHEN = Instant.EPOCH;
    private static final Pattern KEY = Pattern.compile("[a-z][a-z0-9-]{0,59}");

    private final JsonMapper json = JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();
    private final ShippedDashboardDeclarations declarations;
    private final Map<String, Parsed> byFile = new LinkedHashMap<>();

    /**
     * One report of a file.
     *
     * @param key the report's permanent key inside its dashboard
     * @param name what people read
     * @param definition the choices
     */
    record ShippedReportFile(String key, String name, ReportDefinitionBody definition) {
    }

    /**
     * One tile of a file: a report by its key, or a text.
     *
     * @param key the tile's key
     * @param kind {@code REPORT} or {@code TEXT}
     * @param report the key of a report of the file, for a {@code REPORT} tile
     * @param text the words of a {@code TEXT} tile
     * @param style {@code HEADING} or {@code NOTE}
     * @param title a title over the tile instead of the report's name
     * @param x the first column
     * @param y the first row
     * @param w the columns
     * @param h the rows
     */
    record ShippedTileFile(String key, String kind, String report, String text, String style, String title, Integer x,
            Integer y, Integer w, Integer h) {
    }

    /** What a file says. */
    record ShippedFile(String application, String key, String name, Boolean home,
            List<ReportDashboardFilter> filters, List<ShippedReportFile> reports, List<ShippedTileFile> tiles) {

        /** Copies the lists. */
        ShippedFile {
            filters = filters == null ? List.of() : List.copyOf(filters);
            reports = reports == null ? List.of() : List.copyOf(reports);
            tiles = tiles == null ? List.of() : List.copyOf(tiles);
        }
    }

    /**
     * A shipped report with its identity.
     *
     * @param id its permanent identifier
     * @param application the application it belongs to
     * @param dashboard the key of the dashboard whose file holds it
     * @param key its key in that file
     * @param name what people read
     * @param definition the choices
     */
    record ShippedReport(UUID id, String application, String dashboard, String key, String name,
            ReportDefinitionBody definition) {
    }

    /**
     * A shipped dashboard with its identity, its tiles already naming the reports by identifier.
     *
     * @param id its permanent identifier
     * @param application the application it belongs to
     * @param key its key
     * @param name what people read
     * @param home whether it is the Home page of its application
     * @param body the tiles and the filters it offers
     * @param reports the reports its tiles run
     */
    record ShippedDashboard(UUID id, String application, String key, String name, boolean home,
            ReportDashboardBody body, List<ShippedReport> reports) {
    }

    private record Parsed(ShippedDashboard dashboard) {
    }

    ShippedDashboards(ShippedDashboardDeclarations declarations, ReportProperties properties,
            DashboardProperties limits, MeasureFormulas formulas) {
        this.declarations = declarations;
        Set<UUID> ids = new HashSet<>();
        for (ShippedDashboardFile file : declarations.declared()) {
            ShippedDashboard dashboard = parse(file, properties, limits, formulas);
            if (!ids.add(dashboard.id())) {
                throw new IllegalStateException(where(file) + ": the identifier is already taken");
            }
            for (ShippedReport report : dashboard.reports()) {
                if (!ids.add(report.id())) {
                    throw new IllegalStateException(where(file) + ": a report identifier is already taken");
                }
            }
            byFile.put(file.application() + "/" + file.key(), new Parsed(dashboard));
        }
    }

    // ---- asking ----

    /** The dashboards of an application the organization of the current context has, Home first, then by name. */
    List<ShippedDashboard> of(String application) {
        List<ShippedDashboard> found = new ArrayList<>();
        for (ShippedDashboardFile file : declarations.available(application)) {
            Parsed parsed = byFile.get(file.application() + "/" + file.key());
            if (parsed != null) {
                found.add(parsed.dashboard());
            }
        }
        found.sort(java.util.Comparator.comparing((ShippedDashboard one) -> !one.home())
                .thenComparing(ShippedDashboard::name).thenComparing(ShippedDashboard::key));
        return found;
    }

    /** The shipped dashboard with this identifier, when the organization has it. */
    Optional<ShippedDashboard> dashboard(String application, UUID id) {
        return of(application).stream().filter(one -> one.id().equals(id)).findFirst();
    }

    /** The shipped report with this identifier, when the organization has the dashboard that holds it. */
    Optional<ShippedReport> report(String application, UUID id) {
        return of(application).stream().flatMap(one -> one.reports().stream()).filter(one -> one.id().equals(id))
                .findFirst();
    }

    /** Whether this is the row of a shipped report (the row has no maker). */
    static boolean shipped(ReportDefinitionStore.Row row) {
        return MAKER.equals(row.createdBy());
    }

    /** A shipped report as the row the saved-report code reads: the same shape, no table behind it. */
    ReportDefinitionStore.Row row(ShippedReport report) {
        return new ReportDefinitionStore.Row(report.id(), report.application(), report.definition().dataset().kind(),
                null, report.definition().dataset().object(), report.name(), ReportDefinitions.SHARED,
                json.writeValueAsString(report.definition()), 0L, WHEN, MAKER);
    }

    /**
     * The filters a shipped dashboard starts with. A period that names no months starts as the six months that end with
     * this month, which only the server's clock can say.
     */
    static List<ReportDashboardFilter> startingFilters(List<ReportDashboardFilter> filters, YearMonth current) {
        List<ReportDashboardFilter> started = new ArrayList<>();
        for (ReportDashboardFilter filter : filters) {
            if (DashboardFilters.PERIOD.equals(filter.dimension()) && filter.fromMonth() == null
                    && filter.toMonth() == null) {
                started.add(new ReportDashboardFilter(filter.dimension(), List.of(), current.minusMonths(5).toString(),
                        current.toString(), filter.width()));
            } else {
                started.add(filter);
            }
        }
        return started;
    }

    // ---- reading a file ----

    private ShippedDashboard parse(ShippedDashboardFile file, ReportProperties properties, DashboardProperties limits,
            MeasureFormulas formulas) {
        ShippedFile shipped;
        try {
            shipped = json.readValue(file.json(), ShippedFile.class);
        } catch (RuntimeException e) {
            // The parser's message quotes the text it stopped at: it is not repeated.
            throw new IllegalStateException(where(file) + ": the file is not a dashboard of the known shape");
        }
        if (!file.application().equals(shipped.application()) || !file.key().equals(shipped.key())
                || shipped.key() == null || !KEY.matcher(shipped.key()).matches()) {
            throw new IllegalStateException(where(file) + ": the application and key do not match the file");
        }
        List<ShippedReport> reports = new ArrayList<>();
        Map<String, UUID> reportIds = new LinkedHashMap<>();
        for (ShippedReportFile one : shipped.reports()) {
            if (one == null || one.key() == null || !KEY.matcher(one.key()).matches()
                    || reportIds.containsKey(one.key())) {
                throw new IllegalStateException(where(file) + ": a report has no key or repeats one");
            }
            List<Refusal> problems = one.definition() == null ? List.of(new Refusal("definition_missing",
                    "definition", "")) : ReportDefinitionStages.shape(one.name(), ReportDefinitions.SHARED,
                    one.definition(), properties, formulas);
            if (!problems.isEmpty()) {
                throw new IllegalStateException(where(file) + ": the report '" + one.key() + "' is refused ("
                        + problems.get(0).code() + " at " + problems.get(0).place() + ")");
            }
            UUID id = id("report", file.application(), file.key() + ":" + one.key());
            reportIds.put(one.key(), id);
            reports.add(new ShippedReport(id, file.application(), file.key(), one.key(), one.name(),
                    one.definition()));
        }
        List<ReportDashboardTile> tiles = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (ShippedTileFile tile : shipped.tiles()) {
            String reportId = null;
            if (DashboardStages.REPORT.equals(tile.kind())) {
                UUID found = reportIds.get(tile.report());
                if (found == null) {
                    throw new IllegalStateException(where(file) + ": the tile '" + tile.key()
                            + "' names a report the file does not have");
                }
                used.add(tile.report());
                reportId = found.toString();
            }
            tiles.add(new ReportDashboardTile(tile.key(), tile.kind(), reportId, tile.text(), tile.style(),
                    tile.title(), tile.x(), tile.y(), tile.w(), tile.h()));
        }
        if (!used.containsAll(reportIds.keySet())) {
            throw new IllegalStateException(where(file) + ": a report of the file is on no tile");
        }
        ReportDashboardBody body = new ReportDashboardBody(DashboardStages.FORMAT, tiles, shipped.filters());
        List<Refusal> problems = DashboardStages.check(shipped.name(), ReportDefinitions.SHARED, body, limits);
        if (!problems.isEmpty()) {
            throw new IllegalStateException(where(file) + ": the dashboard is refused (" + problems.get(0).code()
                    + " at " + problems.get(0).place() + ")");
        }
        return new ShippedDashboard(id("dashboard", file.application(), file.key()), file.application(), file.key(),
                shipped.name(), Boolean.TRUE.equals(shipped.home()), body, List.copyOf(reports));
    }

    private static UUID id(String kind, String application, String key) {
        return UUID.nameUUIDFromBytes(("shipped-" + kind + ":" + application + ":" + key)
                .getBytes(StandardCharsets.UTF_8));
    }

    private static String where(ShippedDashboardFile file) {
        return "solution '" + file.solution() + "' dashboard '" + file.key() + "'";
    }
}
