package app.platform.inspection.internal;

import app.platform.inspection.internal.QualityHome.Part;
import app.platform.inspection.internal.QualityHomeViews.Activity;
import app.platform.inspection.internal.QualityHomeViews.DayCount;
import app.platform.inspection.internal.QualityHomeViews.DepartmentCount;
import app.platform.inspection.internal.QualityHomeViews.DepartmentTemplateCount;
import app.platform.inspection.internal.QualityHomeViews.LevelTypeCount;
import app.platform.inspection.internal.QualityHomeViews.MonthCount;
import app.platform.inspection.internal.QualityHomeViews.StatusCount;
import app.platform.inspection.internal.QualityHomeViews.StepDays;
import app.platform.inspection.internal.QualityHomeViews.SummaryRequest;
import app.platform.inspection.internal.QualityHomeViews.SummaryView;
import app.platform.inspection.internal.QualityHomeViews.TemplateCount;
import app.platform.inspection.internal.QualityHomeViews.Tile;
import app.platform.inspection.internal.ReportDefinitionViews.ReportNarrowing;
import app.platform.inspection.internal.ReportViews.DatasetColumnView;
import app.platform.inspection.internal.ReportViews.ReportResultView;
import app.platformapi.ApiException;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.stereotype.Service;

/**
 * The system dataset behind the Quality Management System dashboard (R4, ADR-0318): the numbers and graphs that page
 * always showed, handed out as small tables that a shipped report draws one at a time. It is the page's own code,
 * {@link QualityHome}, that works them out (for a table, only the half of the page it is made of), so a table can
 * differ
 * from the page in nothing: the same records the record store lists for the person who asks, the same history of
 * versions, the same department tables, the same "at least" when a bound was reached. This class adds no rule of who
 * may
 * see a record and no arithmetic; it only names the columns and lays the numbers out.
 *
 * <p>A table the person cannot read has no rows (never a zero). A number the page marks "no value" is a row whose cells
 * are empty. The period, the location and the department come from the dashboard's single picks
 * ({@link DashboardFilters#WINDOW}, {@link DashboardFilters#LOCATION}, {@link DashboardFilters#DEPARTMENT}); none
 * chosen
 * is the page's own default (the last 30 days, every place).
 *
 * <p>Nothing a table holds, and nothing a filter chose, is written to a log or a metric.
 */
@Service
class QualityDataset {

    /** The name a shipped report gives as the object of its dataset. */
    static final String NAME = "QUALITY";

    static final String ACTIVE_TEMPLATES = "ACTIVE_TEMPLATES";
    static final String WAITING_APPROVAL = "WAITING_APPROVAL";
    static final String OPEN_CHANGE_REQUESTS = "OPEN_CHANGE_REQUESTS";
    static final String FILLS_SUBMITTED = "FILLS_SUBMITTED";
    static final String FILLS_WAITING = "FILLS_WAITING";
    static final String TEMPLATES_PUBLISHED = "TEMPLATES_PUBLISHED";
    static final String AVERAGE_APPROVAL_DAYS = "AVERAGE_APPROVAL_DAYS";
    static final String REJECTED_SHARE = "REJECTED_SHARE";
    static final String FILLS_PER_DAY = "FILLS_PER_DAY";
    static final String TEMPLATES_BY_STATUS = "TEMPLATES_BY_STATUS";
    static final String TEMPLATES_BY_LEVEL_TYPE = "TEMPLATES_BY_LEVEL_TYPE";
    static final String FILLS_BY_TEMPLATE = "FILLS_BY_TEMPLATE";
    static final String FILLS_BY_DEPARTMENT = "FILLS_BY_DEPARTMENT";
    static final String FILLS_BY_DEPARTMENT_TEMPLATE = "FILLS_BY_DEPARTMENT_TEMPLATE";
    static final String APPROVAL_STEP_DAYS = "APPROVAL_STEP_DAYS";
    static final String PUBLISHED_PER_MONTH = "PUBLISHED_PER_MONTH";
    static final String RECENT_ACTIVITY = "RECENT_ACTIVITY";

    /** Every table, in the order the page showed them. */
    static final List<String> TABLES = List.of(ACTIVE_TEMPLATES, WAITING_APPROVAL, OPEN_CHANGE_REQUESTS,
            FILLS_SUBMITTED, FILLS_WAITING, TEMPLATES_PUBLISHED, AVERAGE_APPROVAL_DAYS, REJECTED_SHARE, FILLS_PER_DAY,
            TEMPLATES_BY_STATUS, TEMPLATES_BY_LEVEL_TYPE, FILLS_BY_TEMPLATE, FILLS_BY_DEPARTMENT,
            FILLS_BY_DEPARTMENT_TEMPLATE, APPROVAL_STEP_DAYS, PUBLISHED_PER_MONTH, RECENT_ACTIVITY);

    /** The columns of a tile: the number, the same number a period before, and the second figure the tile names. */
    private static final List<DatasetColumnView> TILE = List.of(total("VALUE"), total("PREVIOUS"), total("EXTRA"));

    /**
     * The columns of every table, named once: a shipped report's chart names these and the answer has exactly these.
     */
    private static final Map<String, List<DatasetColumnView>> COLUMNS = Map.ofEntries(
            Map.entry(ACTIVE_TEMPLATES, TILE), Map.entry(WAITING_APPROVAL, TILE),
            Map.entry(OPEN_CHANGE_REQUESTS, TILE), Map.entry(FILLS_SUBMITTED, TILE), Map.entry(FILLS_WAITING, TILE),
            Map.entry(TEMPLATES_PUBLISHED, TILE), Map.entry(AVERAGE_APPROVAL_DAYS, TILE),
            Map.entry(REJECTED_SHARE, TILE),
            Map.entry(FILLS_PER_DAY, List.of(dimension("DAY", "TEXT"), total("COUNT"))),
            Map.entry(TEMPLATES_BY_STATUS, List.of(dimension("STATUS_LABEL", "TEXT"), total("COUNT"))),
            Map.entry(TEMPLATES_BY_LEVEL_TYPE, List.of(dimension("LEVEL_LABEL", "TEXT"),
                    dimension("TYPE_LABEL", "TEXT"), total("COUNT"))),
            Map.entry(FILLS_BY_TEMPLATE, List.of(dimension("NAME", "TEXT"), total("COUNT"))),
            Map.entry(FILLS_BY_DEPARTMENT, List.of(dimension("DEPARTMENT_LABEL", "TEXT"), total("COUNT"))),
            Map.entry(FILLS_BY_DEPARTMENT_TEMPLATE, List.of(dimension("DEPARTMENT_LABEL", "TEXT"),
                    dimension("TEMPLATE_NAME", "TEXT"), total("COUNT"))),
            Map.entry(APPROVAL_STEP_DAYS, List.of(dimension("STEP", "TEXT"), dimension("STEP_NAME", "TEXT"),
                    total("AVERAGE_DAYS"), total("SAMPLES"))),
            Map.entry(PUBLISHED_PER_MONTH, List.of(dimension("MONTH", "MONTH"), total("COUNT"))),
            Map.entry(RECENT_ACTIVITY, List.of(dimension("KIND", "TEXT"), dimension("AT", "TEXT"),
                    dimension("WHO", "TEXT"), dimension("ABOUT", "TEXT"), dimension("NAME", "TEXT"))));

    /** The half of the page a table is made of. */
    private static final Map<String, Part> PARTS = Map.ofEntries(
            Map.entry(ACTIVE_TEMPLATES, Part.TEMPLATES), Map.entry(WAITING_APPROVAL, Part.TEMPLATES),
            Map.entry(OPEN_CHANGE_REQUESTS, Part.TEMPLATES), Map.entry(FILLS_SUBMITTED, Part.FILLS),
            Map.entry(FILLS_WAITING, Part.FILLS), Map.entry(TEMPLATES_PUBLISHED, Part.TEMPLATES),
            Map.entry(AVERAGE_APPROVAL_DAYS, Part.TEMPLATES), Map.entry(REJECTED_SHARE, Part.TEMPLATES),
            Map.entry(FILLS_PER_DAY, Part.FILLS), Map.entry(TEMPLATES_BY_STATUS, Part.TEMPLATES),
            Map.entry(TEMPLATES_BY_LEVEL_TYPE, Part.TEMPLATES), Map.entry(FILLS_BY_TEMPLATE, Part.FILLS),
            Map.entry(FILLS_BY_DEPARTMENT, Part.FILLS), Map.entry(FILLS_BY_DEPARTMENT_TEMPLATE, Part.FILLS),
            Map.entry(APPROVAL_STEP_DAYS, Part.TEMPLATES), Map.entry(PUBLISHED_PER_MONTH, Part.TEMPLATES),
            Map.entry(RECENT_ACTIVITY, Part.BOTH));

    private static final String NOT_FOUND = "This report does not exist.";

    private final QualityHome home;
    private final MeterRegistry meters;

    QualityDataset(QualityHome home, MeterRegistry meters) {
        this.home = home;
        this.meters = meters;
    }

    /** Whether the application of the set has this dataset: its template object exists. */
    boolean appliesTo(RecordSet set) {
        return home.appliesTo(set);
    }

    /** Whether the table is one this dataset has. */
    static boolean has(String table) {
        return table != null && COLUMNS.containsKey(table);
    }

    /** The columns the answer of a table has. */
    static List<DatasetColumnView> columnsOf(String table) {
        return COLUMNS.get(table);
    }

    /**
     * Works one table out for the caller.
     *
     * @throws ApiException {@code NOT_FOUND} for a table that is not one and for an application that has no such page,
     *         {@code VALIDATION_ERROR} for a location or a department that is not offered
     */
    ReportResultView run(RecordSet set, String table, ReportNarrowing narrowing) {
        if (!has(table)) {
            throw ApiException.notFound(NOT_FOUND);
        }
        long started = System.nanoTime();
        String result = "refused";
        try {
            SummaryRequest request = new SummaryRequest(narrowing == null ? null : narrowing.choice(
                    DashboardFilters.WINDOW), narrowing == null ? null : narrowing.choice(DashboardFilters.LOCATION),
                    narrowing == null ? null : narrowing.choice(DashboardFilters.DEPARTMENT));
            SummaryView view = home.summary(set, request, PARTS.get(table));
            ReportResultView answer = lay(table, view);
            result = "ok";
            return answer;
        } finally {
            meters.timer("platform.reports.system", "result", result)
                    .record(Duration.ofNanos(System.nanoTime() - started));
        }
    }

    private static ReportResultView lay(String table, SummaryView view) {
        return switch (table) {
            case ACTIVE_TEMPLATES -> tile(view.tiles().activeTemplates());
            case WAITING_APPROVAL -> tile(view.tiles().waitingApproval());
            case OPEN_CHANGE_REQUESTS -> tile(view.tiles().openChangeRequests());
            case FILLS_SUBMITTED -> tile(view.tiles().fillsSubmitted());
            case FILLS_WAITING -> tile(view.tiles().fillsWaiting());
            case TEMPLATES_PUBLISHED -> tile(view.tiles().templatesPublished());
            case AVERAGE_APPROVAL_DAYS -> tile(view.tiles().averageApprovalDays());
            case REJECTED_SHARE -> tile(view.tiles().rejectedShare());
            case FILLS_PER_DAY -> perDay(view);
            case TEMPLATES_BY_STATUS -> rows(table, view.charts().templatesByStatus(),
                    (StatusCount one) -> row(one.label(), String.valueOf(one.count())));
            case TEMPLATES_BY_LEVEL_TYPE -> rows(table, view.charts().templatesByLevelAndType(),
                    (LevelTypeCount one) -> row(one.levelLabel(), one.typeLabel(), String.valueOf(one.count())));
            case FILLS_BY_TEMPLATE -> rows(table, view.charts().fillsByTemplate(),
                    (TemplateCount one) -> row(one.name(), String.valueOf(one.count())));
            case FILLS_BY_DEPARTMENT -> rows(table, view.charts().fillsByDepartment(),
                    (DepartmentCount one) -> row(one.label(), String.valueOf(one.count())));
            case FILLS_BY_DEPARTMENT_TEMPLATE -> rows(table, view.charts().fillsByDepartmentAndTemplate(),
                    (DepartmentTemplateCount one) -> row(one.label(), one.templateName(),
                            String.valueOf(one.count())));
            case APPROVAL_STEP_DAYS -> rows(table, view.charts().approvalStepDays(),
                    (StepDays one) -> row(String.valueOf(one.position()), one.name(),
                            ManagementDataset.number(one.averageDays()), String.valueOf(one.samples())));
            case PUBLISHED_PER_MONTH -> rows(table, view.charts().publishedPerMonth(),
                    (MonthCount one) -> row(one.month(), String.valueOf(one.count())));
            default -> rows(table, view.charts().recentActivity(),
                    (Activity one) -> row(one.kind(), one.at().toString(), one.who(), one.about(), one.name()));
        };
    }

    /** One row for a number that is shown, none for a number that is not (never a zero). */
    private static ReportResultView tile(Tile tile) {
        if (tile == null) {
            return table(TILE, List.of(), false);
        }
        List<List<String>> rows = List.of(row(ManagementDataset.number(tile.value()),
                ManagementDataset.number(tile.previous()), ManagementDataset.number(tile.extra())));
        return table(TILE, rows, Boolean.TRUE.equals(tile.atLeast()));
    }

    private static ReportResultView perDay(SummaryView view) {
        if (view.charts().fillsPerDay() == null) {
            return table(COLUMNS.get(FILLS_PER_DAY), List.of(), false);
        }
        List<List<String>> rows = new ArrayList<>();
        for (DayCount day : view.charts().fillsPerDay().days()) {
            rows.add(row(day.day(), String.valueOf(day.count())));
        }
        return table(COLUMNS.get(FILLS_PER_DAY), rows, Boolean.TRUE.equals(view.charts().fillsPerDay().atLeast()));
    }

    private static <T> ReportResultView rows(String table, List<T> found, Function<T, List<String>> layout) {
        List<List<String>> rows = new ArrayList<>();
        if (found != null) {
            for (T one : found) {
                rows.add(layout.apply(one));
            }
        }
        return table(COLUMNS.get(table), rows, false);
    }

    private static ReportResultView table(List<DatasetColumnView> columns, List<List<String>> rows, boolean atLeast) {
        return new ReportResultView(columns, rows, false, null, atLeast);
    }

    private static DatasetColumnView dimension(String name, String type) {
        return new DatasetColumnView(name, "DIMENSION", type, null, null, null);
    }

    private static DatasetColumnView total(String name) {
        return new DatasetColumnView(name, "TOTAL", "NUMBER", null, null, null);
    }

    /** A row; a cell may be null, which a screen reads as "no value". */
    private static List<String> row(String... cells) {
        List<String> row = new ArrayList<>();
        for (String cell : cells) {
            row.add(cell);
        }
        return row;
    }
}
