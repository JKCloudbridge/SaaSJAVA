package app.platform.inspection.internal;

import app.platform.data.DataRecord;
import app.platform.data.QueriedRecord;
import app.platform.data.QueryFilter;
import app.platform.data.QueryResult;
import app.platform.data.RecordQuery;
import app.platform.data.Records;
import app.platform.inspection.internal.ManagementHomeViews.MonthAverage;
import app.platform.inspection.internal.ManagementHomeViews.MonthScore;
import app.platform.inspection.internal.ManagementHomeViews.MonthStatus;
import app.platform.inspection.internal.ManagementHomeViews.PlantPlans;
import app.platform.inspection.internal.ManagementHomeViews.PlantScore;
import app.platform.inspection.internal.ManagementHomeViews.PlantSeries;
import app.platform.inspection.internal.ManagementNumbers.Bands;
import app.platform.inspection.internal.ManagementNumbers.Row;
import app.platform.inspection.internal.ReportDefinitionViews.ReportNarrowing;
import app.platform.inspection.internal.ReportViews.DatasetColumnView;
import app.platform.inspection.internal.ReportViews.ReportResultView;
import app.platform.inspection.internal.TemplateAccess.Caller;
import app.platform.metadata.Metadata;
import app.platform.security.Decisions;
import app.platform.security.ObjectAction;
import app.platform.sharedkernel.approval.ApprovalDecisions;
import app.platform.sharedkernel.approval.ApprovalDecisions.PendingStep;
import app.platform.sharedkernel.approval.ApprovalStarter;
import app.platform.sharedkernel.solution.ApplicationSettings;
import app.platformapi.ApiException;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The system dataset behind the plant-comparison dashboard (R4, ADR-0318): the tables of numbers that page always
 * showed, now asked by shipped reports one table at a time. It is the platform's own code that works the numbers out
 * of the fill-in headers the record store lists <em>for the person who asks</em>; it adds no rule about who may see a
 * record, so a plant head sees one plant and a person who may read no fill-in gets no rows, exactly as on the page it
 * replaces. The arithmetic is {@link ManagementNumbers}, which has not changed: which fill-ins count, how a plant's
 * score for a month is made, the bands, the ranks and the gaps.
 *
 * <p>A table gives <em>no row</em> where the page gave no number (a section the person cannot read, a waiting count
 * where no approval process applies), never a zero. Months are months in UTC. Bounded by
 * {@code platform.inspection.home.max-scanned}: a table that reached the bound says "at least".
 *
 * <p>Nothing typed, no score, limit, plant, month or filter value reaches a log or a metric; the metric carries the
 * result and the duration only.
 */
@Service
@Transactional(readOnly = true)
class ManagementDataset {

    /** The name a shipped report gives as the object of its {@code SYSTEM} dataset. */
    static final String NAME = "MANAGEMENT";

    static final String PLANTS_SENT = "PLANTS_SENT";
    static final String AVERAGE_SCORE = "AVERAGE_SCORE";
    static final String PLANTS_BELOW_LIMIT = "PLANTS_BELOW_LIMIT";
    static final String WAITING_REVIEW = "WAITING_REVIEW";
    static final String OPEN_ACTION_PLANS = "OPEN_ACTION_PLANS";
    static final String SCORES_BY_PLANT = "SCORES_BY_PLANT";
    static final String PLANTS_OVER_MONTHS = "PLANTS_OVER_MONTHS";
    static final String AVERAGE_BY_MONTH = "AVERAGE_BY_MONTH";
    static final String PLANS_BY_PLANT = "PLANS_BY_PLANT";
    static final String FILLS_BY_MONTH = "FILLS_BY_MONTH";

    /** Every table, in the order the page showed its numbers. */
    static final List<String> TABLES = List.of(PLANTS_SENT, AVERAGE_SCORE, PLANTS_BELOW_LIMIT, WAITING_REVIEW,
            OPEN_ACTION_PLANS, SCORES_BY_PLANT, PLANTS_OVER_MONTHS, AVERAGE_BY_MONTH, PLANS_BY_PLANT, FILLS_BY_MONTH);

    /**
     * The columns of every table, named once: a shipped report's chart names these columns, and the answer has exactly
     * these. A dimension is first, then the totals. A table that is one number has no dimension.
     */
    private static final Map<String, List<DatasetColumnView>> COLUMNS = Map.of(
            PLANTS_SENT, List.of(total("SENT"), total("PREVIOUS"), total("PLANTS")),
            AVERAGE_SCORE, List.of(total("AVERAGE"), total("PREVIOUS")),
            PLANTS_BELOW_LIMIT, List.of(total("PLANTS"), total("PREVIOUS"), total("WITHOUT_PLAN")),
            WAITING_REVIEW, List.of(total("WAITING")),
            OPEN_ACTION_PLANS, List.of(total("OPEN")),
            SCORES_BY_PLANT, List.of(dimension("PLANT_LABEL", "TEXT"), dimension("BAND", "TEXT"), total("SCORE"),
                    total("FORMS"), total("RANK"), total("NEEDS_PLAN"), total("BELOW_LIMIT")),
            PLANTS_OVER_MONTHS, List.of(dimension("MONTH", "MONTH"), dimension("PLANT_LABEL", "TEXT"),
                    total("SCORE")),
            AVERAGE_BY_MONTH, List.of(dimension("MONTH", "MONTH"), total("AVERAGE"), total("PLANTS")),
            PLANS_BY_PLANT, List.of(dimension("PLANT_LABEL", "TEXT"), total("OPEN"), total("SENT"),
                    total("APPROVED"), total("OWED")),
            FILLS_BY_MONTH, List.of(dimension("MONTH", "MONTH"), total("DRAFT"), total("SUBMITTED"),
                    total("RETURNED"), total("APPROVED")));

    private static final Logger LOG = LoggerFactory.getLogger(ManagementDataset.class);
    private static final int DEFAULT_SPAN = 6;
    private static final int MONTHS_BACK = 60;
    private static final int PAGE = 200;
    private static final int CHUNK = 500;
    private static final String NOT_FOUND = "This report does not exist.";
    private static final String NOT_RECORDED = "Not recorded";
    private static final String LIMIT = "scoreLimit";
    private static final String EXCELLENT = "excellentAbove";
    private static final String GOOD = "goodAbove";
    private static final String DUE_DAYS = "actionPlanDueDays";
    private static final List<String> BOARD_FIELDS = List.of(Fills.TEMPLATE_ID, Fills.NAME, Fills.PLANT, Fills.PERIOD,
            Fills.SCORE, Fills.RESULT, Fills.STATUS, Fills.PARENT_FILL, Fills.SCORED_ON, Fills.PLAN_SENT_ON);
    private static final List<String> HEADER_FIELDS = List.of(Fills.TEMPLATE_ID, Fills.NAME, Fills.PLANT,
            Fills.PERIOD, Fills.SCORE, Fills.RESULT, Fills.STATUS, Fills.PARENT_FILL);

    private final TemplateAccess access;
    private final Metadata metadata;
    private final Decisions decisions;
    private final Records records;
    private final DepartmentAudiences departments;
    private final PlantPublicationStore plants;
    private final ApprovalStarter starter;
    private final ApprovalDecisions approvals;
    private final ApplicationSettings settings;
    private final MeterRegistry meters;
    private final QualityHomeProperties properties;
    private final Clock clock;
    private final TransactionTemplate savepoint;

    ManagementDataset(TemplateAccess access, Metadata metadata, Decisions decisions, Records records,
            DepartmentAudiences departments, PlantPublicationStore plants, ApprovalStarter starter,
            ApprovalDecisions approvals, ApplicationSettings settings, MeterRegistry meters,
            QualityHomeProperties properties, Clock clock, PlatformTransactionManager transactions) {
        this.savepoint = new TransactionTemplate(transactions);
        // A section that fails is rolled back to here and the others go on: a refusal that passes through the record
        // store must not leave the whole request rollback-only.
        this.savepoint.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
        this.access = access;
        this.metadata = metadata;
        this.decisions = decisions;
        this.records = records;
        this.departments = departments;
        this.plants = plants;
        this.starter = starter;
        this.approvals = approvals;
        this.settings = settings;
        this.meters = meters;
        this.properties = properties;
        this.clock = clock;
    }

    /** What a scan of header facts found, and whether more existed than one request may read. */
    private record Scan(List<Row> rows, boolean more) {
    }

    /** What the filters chose, once checked against what the caller may see. */
    private record Chosen(Set<String> plants, Set<String> forms) {

        boolean plantAllows(Row row) {
            return plants.isEmpty() || plants.contains(row.plant());
        }

        boolean allows(Row row) {
            return plantAllows(row) && (forms.isEmpty() || forms.contains(row.templateId()));
        }
    }

    /** One value worked out at most once for a request, null included. */
    private static final class Memo<T> implements Supplier<T> {

        private final Supplier<T> work;
        private boolean done;
        private T value;

        Memo(Supplier<T> work) {
            this.work = work;
        }

        @Override
        public T get() {
            if (!done) {
                value = work.get();
                done = true;
            }
            return value;
        }
    }

    // ---- one request ----

    /**
     * Works one table out for the caller. The window of months and the filters come from what the dashboard adds
     * ({@link ReportNarrowing}); with no period the window is the six months ending with this month.
     *
     * @throws ApiException {@code NOT_FOUND} for an application that has no such dataset and for a table that is not
     *         one, {@code VALIDATION_ERROR} for a period, plant or document that is not offered
     */
    ReportResultView run(RecordSet set, String table, ReportNarrowing narrowing) {
        long started = System.nanoTime();
        String result = "refused";
        try {
            ReportResultView view = work(set, table, narrowing);
            result = "ok";
            return view;
        } finally {
            meters.timer("platform.reports.system", "result", result)
                    .record(Duration.ofNanos(System.nanoTime() - started));
        }
    }

    /** Whether the application of the set has this dataset: it compares the plants and its fill-in object exists. */
    boolean appliesTo(RecordSet set) {
        return set.managementDashboard() && metadata.object(set.fill()).isPresent();
    }

    /** Every table of the dataset, the plant board's after the comparison's. */
    static List<String> allTables() {
        List<String> all = new ArrayList<>(TABLES);
        all.addAll(BoardTables.COLUMNS.keySet().stream().sorted().toList());
        return List.copyOf(all);
    }

    /** Whether the table is one this dataset has. */
    static boolean has(String table) {
        return table != null && (COLUMNS.containsKey(table) || BoardTables.COLUMNS.containsKey(table));
    }

    /** The columns the answer of a table has; {@code table} must be one of {@link #TABLES}. */
    static List<DatasetColumnView> columnsOf(String table) {
        return COLUMNS.containsKey(table) ? COLUMNS.get(table) : BoardTables.COLUMNS.get(table);
    }

    private ReportResultView work(RecordSet set, String table, ReportNarrowing narrowing) {
        if (!set.managementDashboard() || metadata.object(set.fill()).isEmpty() || !has(table)) {
            throw ApiException.notFound(NOT_FOUND);
        }
        Caller caller = access.member();
        YearMonth current = YearMonth.from(clock.instant().atZone(ZoneOffset.UTC));
        List<String> months = window(narrowing, current);
        YearMonth focus = YearMonth.parse(months.get(months.size() - 1));
        ReportNarrowing asked = narrowing == null ? new ReportNarrowing(null, null, null, null) : narrowing;
        if (BoardTables.COLUMNS.containsKey(table)) {
            return board(new Request(set, caller, months, focus, asked, true), table, current);
        }
        Request request = new Request(set, caller, months, focus, asked, false);
        return switch (table) {
            case PLANTS_SENT -> plantsSent(request);
            case AVERAGE_SCORE -> averageScore(request);
            case PLANTS_BELOW_LIMIT -> plantsBelowLimit(request);
            case WAITING_REVIEW -> waitingForReview(request);
            case OPEN_ACTION_PLANS -> openActionPlans(request);
            case SCORES_BY_PLANT -> scoresByPlant(request);
            case PLANTS_OVER_MONTHS -> plantsOverMonths(request);
            case AVERAGE_BY_MONTH -> averageByMonth(request);
            case PLANS_BY_PLANT -> plansByPlant(request);
            default -> fillsByMonth(request);
        };
    }

    /** The months of the window: those the period names, else the six months ending with this month. */
    private static List<String> window(ReportNarrowing narrowing, YearMonth current) {
        if (narrowing == null || narrowing.fromMonth() == null || narrowing.toMonth() == null) {
            return ManagementNumbers.monthsEnding(current, DEFAULT_SPAN);
        }
        YearMonth first;
        YearMonth last;
        try {
            first = YearMonth.parse(narrowing.fromMonth());
            last = YearMonth.parse(narrowing.toMonth());
        } catch (DateTimeException notAMonth) {
            throw ApiException.validation("month", "Choose a month as year-month.");
        }
        if (last.isAfter(current) || last.isBefore(current.minusMonths(MONTHS_BACK)) || first.isAfter(last)) {
            throw ApiException.validation("month", "Choose a month that is not in the future.");
        }
        List<String> months = new ArrayList<>();
        for (YearMonth at = first; !at.isAfter(last); at = at.plusMonths(1)) {
            months.add(at.toString());
        }
        return months;
    }

    /** Everything one table may need, each part worked out when it is first asked for and then kept. */
    private final class Request {

        final RecordSet set;
        final Caller caller;
        final List<String> months;
        final YearMonth focus;
        final ReportNarrowing narrowing;
        final boolean readsFills;
        final boolean[] plantsMore = new boolean[1];
        final Memo<Scan> monthScan;
        final Memo<Scan> planScan;
        final Memo<Scan> waited;
        final Memo<Map<UUID, PendingStep>> steps;
        final Memo<Scan> waitScan;
        final Memo<Set<String>> visible;
        final Memo<Map<String, String>> labels;
        final Memo<Map<String, String>> plantLabels;
        final Memo<Chosen> chosen;

        Request(RecordSet set, Caller caller, List<String> months, YearMonth focus, ReportNarrowing narrowing,
                boolean board) {
            this.set = set;
            this.caller = caller;
            this.months = months;
            this.focus = focus;
            this.narrowing = narrowing;
            this.readsFills = reads(caller, set.fill());
            // The plant board also reads the two days the platform stamps (ADR-0266); the other tables do not ask for
            // them, so a profile that lists neither field is not refused there.
            List<String> fields = board ? BOARD_FIELDS : HEADER_FIELDS;
            this.monthScan = new Memo<>(() -> readsFills ? attempt("fill-ins", () -> scan(set,
                    QueryFilter.on(Fills.PERIOD, QueryFilter.Op.IN, months.toArray()), fields)) : null);
            this.planScan = new Memo<>(() -> readsFills ? attempt("action-plans", () -> scan(set,
                    QueryFilter.on(Fills.PARENT_FILL, QueryFilter.Op.IS_NOT_EMPTY), fields)) : null);
            this.waited = new Memo<>(() -> readsFills && starter.available(set.fill()) ? attempt("waiting",
                    () -> scan(set, QueryFilter.on(Fills.STATUS, QueryFilter.Op.EQ, "SUBMITTED"))) : null);
            this.steps = new Memo<>(() -> waited.get() == null ? null : attempt("waiting",
                    () -> pendingSteps(set, waited.get().rows())));
            // Without the pending request of each fill-in the waiting count cannot be made, so there is none.
            this.waitScan = new Memo<>(() -> steps.get() == null ? null : waited.get());
            this.visible = new Memo<>(() -> {
                Set<String> seen = new HashSet<>();
                // The board has no waiting scan: the plants it knows are those of the other two.
                for (Memo<Scan> memo : board ? List.of(monthScan, planScan) : List.of(monthScan, planScan, waitScan)) {
                    Scan scan = memo.get();
                    if (scan != null) {
                        scan.rows().stream().filter(row -> row.plant() != null).forEach(row -> seen.add(row.plant()));
                    }
                }
                Set<String> found = readsFills ? attempt("plants", () -> visiblePlants(set, caller, seen,
                        plantsMore)) : null;
                return found == null ? seen : found;
            });
            this.labels = new Memo<>(() -> departments.labels(Templates.LOCATION));
            this.plantLabels = new Memo<>(() -> {
                Map<String, String> sorted = new LinkedHashMap<>();
                visible.get().stream().sorted(Comparator.comparing((String code) -> labels.get().getOrDefault(code,
                        code))).forEach(code -> sorted.put(code, labels.get().getOrDefault(code, code)));
                return sorted;
            });
            this.chosen = new Memo<>(this::choose);
        }

        private Chosen choose() {
            Set<String> chosenPlants = new LinkedHashSet<>();
            for (String plant : narrowing.plants()) {
                String code = plant == null ? "" : plant.trim();
                if (!visible.get().contains(code)) {
                    throw ApiException.validation("plant", "Choose a plant from the list.");
                }
                chosenPlants.add(code);
            }
            Set<String> chosenForms = new LinkedHashSet<>();
            for (String form : narrowing.forms()) {
                Scan scan = monthScan.get();
                if (scan == null || scan.rows().stream().noneMatch(row -> !row.isPlan() && form.equals(
                        row.templateId()))) {
                    throw ApiException.validation("form", "Choose a form from the list.");
                }
                chosenForms.add(form);
            }
            return new Chosen(chosenPlants, chosenForms);
        }

        List<Row> monthRows() {
            Scan scan = monthScan.get();
            return scan == null ? List.of() : scan.rows().stream().filter(chosen.get()::allows).toList();
        }

        List<Row> planRows() {
            Scan scan = planScan.get();
            return scan == null ? List.of() : scan.rows().stream().filter(chosen.get()::plantAllows).toList();
        }

        /** The plants a number is "of": all the plants the caller may see, or those the filter chose. */
        Map<String, String> plantsOf() {
            Chosen one = chosen.get();
            if (one.plants().isEmpty()) {
                return plantLabels.get();
            }
            Map<String, String> some = new LinkedHashMap<>();
            for (String code : one.plants()) {
                some.put(code, plantLabels.get().getOrDefault(code, code));
            }
            return some;
        }

        boolean monthMore() {
            Scan scan = monthScan.get();
            return scan != null && scan.more();
        }
    }

    // ---- the plant board ----

    /**
     * One table of the plant board (ADR-0266, ADR-0318): the very inputs the board always had (the months that have
     * ended without the empty ones at the start, the month in progress once a plant has an approved score in it, the
     * fill-ins and the Action plans the person may see, the due days, today), handed to {@link PlantBoardNumbers}.
     * No table when the fill-ins cannot be read.
     */
    private ReportResultView board(Request request, String table, YearMonth current) {
        List<DatasetColumnView> columns = BoardTables.COLUMNS.get(table);
        Scan monthScan = request.monthScan.get();
        Scan planScan = request.planScan.get();
        if (monthScan == null || planScan == null) {
            return table(columns, List.of(), false);
        }
        java.time.LocalDate today = clock.instant().atZone(ZoneOffset.UTC).toLocalDate();
        Chosen chosen = request.chosen.get();
        Map<String, String> shown = request.plantsOf();
        // A plant keeps its place in the colours whatever the filter, so the place is counted over all of them.
        Map<String, Integer> colours = new LinkedHashMap<>();
        request.plantLabels.get().keySet().forEach(code -> colours.put(code, colours.size() + 1));
        List<Row> fills = monthScan.rows().stream().filter(row -> !row.isPlan() && chosen.allows(row)).toList();
        List<Row> plans = planScan.rows().stream().filter(chosen::plantAllows).toList();
        String now0 = current.toString();
        List<String> ended = request.months.stream().filter(month -> month.compareTo(now0) < 0).toList();
        List<String> months = new ArrayList<>(PlantBoardNumbers.trimmed(ended, fills));
        if (request.months.contains(now0)
                && fills.stream().anyMatch(row -> row.scored() && now0.equals(row.period()))) {
            months.add(now0);
        }
        String currentMonth = request.months.contains(now0) ? now0 : null;
        PlantBoardNumbers.Board board = PlantBoardNumbers.build(new PlantBoardNumbers.Inputs(months, currentMonth,
                shown, colours, fills, plans, setting(request.set, DUE_DAYS), today));
        List<Row> waiting = new ArrayList<>(fills);
        waiting.addAll(plans);
        BoardTables.Shown view = new BoardTables.Shown(months, board,
                PlantBoardNumbers.pending(waiting, shown, colours, today));
        boolean more = monthScan.more() || planScan.more() || request.plantsMore[0];
        return table(columns, BoardTables.rows(table, view), more);
    }

    // ---- the tables ----

    private ReportResultView plantsSent(Request request) {
        if (request.monthScan.get() == null) {
            return table(columnsOf(PLANTS_SENT), List.of(), false);
        }
        List<Row> rows = request.monthRows();
        String month = request.focus.toString();
        String before = request.focus.minusMonths(1).toString();
        Map<String, String> whole = request.plantsOf();
        double now = ManagementNumbers.plantsSubmitted(rows, month).size();
        double previous = ManagementNumbers.plantsSubmitted(rows, before).size();
        return table(columnsOf(PLANTS_SENT), List.of(List.of(number(now),
                number(previous), number(whole.size()))), request.monthMore() || request.plantsMore[0]);
    }

    private ReportResultView averageScore(Request request) {
        List<DatasetColumnView> columns = columnsOf(AVERAGE_SCORE);
        if (request.monthScan.get() == null) {
            return table(columns, List.of(), false);
        }
        List<Row> rows = request.monthRows();
        List<String> row = new ArrayList<>();
        row.add(number(ManagementNumbers.averageOfPlants(rows, request.focus.toString())));
        row.add(number(ManagementNumbers.averageOfPlants(rows, request.focus.minusMonths(1).toString())));
        return table(columns, List.of(row), request.monthMore());
    }

    private ReportResultView plantsBelowLimit(Request request) {
        List<DatasetColumnView> columns = columnsOf(PLANTS_BELOW_LIMIT);
        if (request.monthScan.get() == null) {
            return table(columns, List.of(), false);
        }
        List<Row> rows = request.monthRows();
        Scan plans = request.planScan.get();
        Set<UUID> answered = ManagementNumbers.answered(plans == null ? List.of() : plans.rows());
        List<Row> needing = ManagementNumbers.needingPlan(rows, request.focus.toString());
        double plantCount = needing.stream().map(Row::plant).distinct().count();
        double before = ManagementNumbers.needingPlan(rows, request.focus.minusMonths(1).toString()).stream()
                .map(Row::plant).distinct().count();
        return table(columns, List.of(List.of(number(plantCount), number(before), number(
                ManagementNumbers.withoutPlan(needing, answered)))), request.monthMore());
    }

    private ReportResultView waitingForReview(Request request) {
        List<DatasetColumnView> columns = columnsOf(WAITING_REVIEW);
        Scan waiting = request.waitScan.get();
        if (waiting == null) {
            return table(columns, List.of(), false);
        }
        Map<UUID, PendingStep> steps = request.steps.get();
        long count = waiting.rows().stream().filter(request.chosen.get()::plantAllows)
                .filter(row -> steps.get(row.id()) != null).count();
        return table(columns, List.of(List.of(number(count))), waiting.more());
    }

    private ReportResultView openActionPlans(Request request) {
        List<DatasetColumnView> columns = columnsOf(OPEN_ACTION_PLANS);
        Scan plans = request.planScan.get();
        if (plans == null) {
            return table(columns, List.of(), false);
        }
        return table(columns, List.of(List.of(number(ManagementNumbers.open(request.planRows())))), plans.more());
    }

    private ReportResultView scoresByPlant(Request request) {
        List<DatasetColumnView> columns = columnsOf(SCORES_BY_PLANT);
        if (request.monthScan.get() == null) {
            return table(columns, List.of(), false);
        }
        List<PlantScore> scores = ManagementNumbers.scoresByPlant(request.monthRows(), request.focus.toString(),
                request.plantsOf(), bands(request.set));
        List<List<String>> rows = new ArrayList<>();
        for (PlantScore one : scores) {
            rows.add(row(one.label(), one.bandWord(), number(one.score()), number(one.forms()),
                    number(one.rank()), flag(one.needsActionPlan()), flag(one.belowCurrentLimit())));
        }
        return table(columns, rows, request.monthMore());
    }

    private ReportResultView plantsOverMonths(Request request) {
        List<DatasetColumnView> columns = columnsOf(PLANTS_OVER_MONTHS);
        if (request.monthScan.get() == null) {
            return table(columns, List.of(), false);
        }
        List<List<String>> rows = new ArrayList<>();
        for (PlantSeries series : ManagementNumbers.plantsOverMonths(request.monthRows(), request.months,
                request.labels.get())) {
            for (MonthScore point : series.points()) {
                rows.add(row(point.month(), series.label(), number(point.score())));
            }
        }
        return table(columns, rows, request.monthMore());
    }

    private ReportResultView averageByMonth(Request request) {
        List<DatasetColumnView> columns = columnsOf(AVERAGE_BY_MONTH);
        if (request.monthScan.get() == null) {
            return table(columns, List.of(), false);
        }
        List<List<String>> rows = new ArrayList<>();
        for (MonthAverage one : ManagementNumbers.averageByMonth(request.monthRows(), request.months)) {
            rows.add(row(one.month(), number(one.average()), number(one.plants())));
        }
        return table(columns, rows, request.monthMore());
    }

    private ReportResultView plansByPlant(Request request) {
        List<DatasetColumnView> columns = columnsOf(PLANS_BY_PLANT);
        Scan plans = request.planScan.get();
        if (plans == null) {
            return table(columns, List.of(), false);
        }
        List<List<String>> rows = new ArrayList<>();
        for (PlantPlans one : ManagementNumbers.plansByPlant(request.planRows(), request.monthRows(),
                request.labels.get(), NOT_RECORDED)) {
            rows.add(row(one.label(), number(one.open()), number(one.sent()), number(one.approved()),
                    number(one.owed())));
        }
        return table(columns, rows, plans.more());
    }

    private ReportResultView fillsByMonth(Request request) {
        List<DatasetColumnView> columns = columnsOf(FILLS_BY_MONTH);
        if (request.monthScan.get() == null) {
            return table(columns, List.of(), false);
        }
        List<List<String>> rows = new ArrayList<>();
        for (MonthStatus one : ManagementNumbers.fillsByMonth(request.monthRows(), request.months)) {
            rows.add(row(one.month(), number(one.draft()), number(one.submitted()), number(one.returned()),
                    number(one.approved())));
        }
        return table(columns, rows, request.monthMore());
    }

    // ---- reading the headers ----

    private Scan scan(RecordSet set, QueryFilter filter) {
        return scan(set, filter, HEADER_FIELDS);
    }

    private Scan scan(RecordSet set, QueryFilter filter, List<String> fields) {
        List<Row> rows = new ArrayList<>();
        boolean more = false;
        String cursor = null;
        while (true) {
            QueryResult page = records.query(set.fill(), new RecordQuery(set.narrow(filter), List.of(),
                    fields, List.of(), PAGE, cursor));
            for (QueriedRecord one : page.records()) {
                if (rows.size() >= properties.maxScanned()) {
                    more = true;
                    break;
                }
                rows.add(row(one.record()));
            }
            cursor = page.nextCursor();
            if (more || cursor == null) {
                break;
            }
        }
        return new Scan(rows, more);
    }

    private static Row row(DataRecord record) {
        Map<String, Object> fields = record.fields();
        return new Row(record.id(), text(fields.get(Fills.TEMPLATE_ID)), text(fields.get(Fills.NAME)),
                blankToNull(text(fields.get(Fills.PLANT))), blankToNull(text(fields.get(Fills.PERIOD))),
                score(fields.get(Fills.SCORE)), blankToNull(text(fields.get(Fills.RESULT))),
                text(fields.get(Fills.STATUS)), Fills.templateOf(fields.get(Fills.PARENT_FILL)),
                blankToNull(text(fields.get(Fills.SCORED_ON))), blankToNull(text(fields.get(Fills.PLAN_SENT_ON))),
                record.updatedAt());
    }

    private Map<UUID, PendingStep> pendingSteps(RecordSet set, List<Row> rows) {
        Map<UUID, PendingStep> found = new LinkedHashMap<>();
        List<UUID> ids = rows.stream().map(Row::id).toList();
        for (int at = 0; at < ids.size(); at += CHUNK) {
            found.putAll(approvals.pendingSteps(set.fill(), ids.subList(at, Math.min(ids.size(), at + CHUNK))));
        }
        return found;
    }

    /**
     * The plants this caller may see: the plants of the documents they may read that are published (all of them for a
     * person who may view every fill-in, else those they head), and the plants of the fill-ins they read, whatever.
     */
    private Set<String> visiblePlants(RecordSet set, Caller caller, Set<String> seen, boolean[] more) {
        Set<String> visible = new HashSet<>(seen);
        if (!reads(caller, set.template())) {
            return visible;
        }
        List<UUID> templates = new ArrayList<>();
        String cursor = null;
        while (true) {
            QueryResult page = records.query(set.template(), new RecordQuery(set.narrow(null), List.of(), List.of(),
                    List.of(), PAGE, cursor));
            for (QueriedRecord one : page.records()) {
                if (templates.size() >= properties.maxScanned()) {
                    more[0] = true;
                    break;
                }
                templates.add(one.record().id());
            }
            cursor = page.nextCursor();
            if (more[0] || cursor == null) {
                break;
            }
        }
        Set<String> published = new HashSet<>();
        for (int at = 0; at < templates.size(); at += CHUNK) {
            published.addAll(plants.livePlantCodes(templates.subList(at, Math.min(templates.size(), at + CHUNK))));
        }
        if (decisions.can(caller.membershipId(), set.fill(), ObjectAction.VIEW_ALL).allowed()) {
            visible.addAll(published);
        } else {
            String department = set.placeDepartment();
            departments.placesOf(caller.membershipId()).stream()
                    .filter(place -> place.department().equals(department)).map(QualityHomeStore.Place::location)
                    .filter(published::contains).forEach(visible::add);
        }
        return visible;
    }

    // ---- helpers ----

    private Bands bands(RecordSet set) {
        return new Bands(setting(set, LIMIT), setting(set, EXCELLENT), setting(set, GOOD));
    }

    private Integer setting(RecordSet set, String key) {
        java.util.OptionalInt value = settings.value(set.application(), key);
        return value.isPresent() ? value.getAsInt() : null;
    }

    private boolean reads(Caller caller, String object) {
        return metadata.object(object).isPresent()
                && decisions.can(caller.membershipId(), object, ObjectAction.READ).allowed();
    }

    /**
     * Works one section out; the record store answers "not found" for an object the caller cannot read, and then the
     * section is not drawn. Any other failure is the tile's own failure: it is logged by its type only and passed on.
     */
    private <T> T attempt(String section, Supplier<T> work) {
        try {
            return savepoint.execute(status -> work.get());
        } catch (ApiException refused) {
            LOG.debug("Management dataset section {} refused ({})", section, refused.getClass().getSimpleName());
            return null;
        } catch (RuntimeException failed) {
            LOG.warn("Management dataset section {} could not be worked out ({})", section,
                    failed.getClass().getSimpleName());
            throw failed;
        }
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

    private static List<String> row(String... cells) {
        List<String> row = new ArrayList<>();
        for (String cell : cells) {
            row.add(cell);
        }
        return row;
    }

    private static String flag(boolean value) {
        return value ? "1" : "0";
    }

    /** A number as the digits a screen draws: no exponent, no trailing zeros; null for no value. */
    static String number(Number value) {
        if (value == null) {
            return null;
        }
        BigDecimal exact = value instanceof Double || value instanceof Float ? BigDecimal.valueOf(value.doubleValue())
                : new BigDecimal(value.toString());
        return exact.signum() == 0 ? "0" : exact.stripTrailingZeros().toPlainString();
    }

    private static String text(Object value) {
        return value instanceof String text ? text : "";
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text;
    }

    private static BigDecimal score(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return new BigDecimal(String.valueOf(value));
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }
}
