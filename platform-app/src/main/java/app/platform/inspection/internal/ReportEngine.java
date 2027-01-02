package app.platform.inspection.internal;

import app.platform.inspection.internal.ReportDefinitionViews.ReportNarrowed;
import app.platform.inspection.internal.ReportDefinitionViews.ReportNarrowing;
import app.platform.inspection.internal.ReportStages.Checked;
import app.platform.inspection.internal.ReportStages.Facts;
import app.platform.inspection.internal.ReportStages.Family;
import app.platform.inspection.internal.ReportStages.Outcome;
import app.platform.inspection.internal.ReportStages.Refusal;
import app.platform.inspection.internal.ReportViews.DatasetColumnView;
import app.platform.inspection.internal.ReportViews.ReportDatasetView;
import app.platform.inspection.internal.ReportViews.ReportFieldView;
import app.platform.inspection.internal.ReportViews.ReportLabelView;
import app.platform.inspection.internal.ReportViews.ReportResultView;
import app.platform.security.Decisions;
import app.platform.sharedkernel.reporting.HeaderCondition;
import app.platform.sharedkernel.reporting.RecordFragment;
import app.platform.sharedkernel.reporting.VisibleRecords;
import app.platform.sheets.FillValueReports;
import app.platform.sheets.FillValueReports.Aggregate;
import app.platform.sheets.FillValueReports.Dimension;
import app.platform.sheets.FillValueReports.LabelRef;
import app.platform.sheets.FillValueReports.Measure;
import app.platform.sheets.FillValueReports.Order;
import app.platform.sheets.FillValueReports.Rows;
import app.platform.sheets.FillValueReports.Scope;
import app.platform.sheets.FillValueReports.Totals;
import app.platform.sheets.SheetLifecycle;
import app.platformapi.ApiException;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The report engine over the values of the labels of the fill-ins of one template (R1, ADR-0307, ADR-0308): what the
 * template offers, and the totals or rows of a closed question, counted <strong>only over the fill-ins the person may
 * read</strong>.
 *
 * <p>The order is the one of the record query engine: the template is found for the person (an unknown template, one
 * of another application and one they may not read answer alike); the question passes {@link ReportStages} (shape,
 * fields with the person's rights, operators and values); the fill-ins the person may read come from the record store
 * as a fragment of a statement ({@link VisibleRecords}, built by the very code the lists use); the module that owns the
 * values embeds it and runs one statement ({@link FillValueReports}). This class writes no rule about who may see a
 * record and no SQL.
 *
 * <p>Nothing is ever logged or audited by value: not a label, a plant, a month, a filter, a cursor or a number. A
 * counter and a timer carry the kind and the result.
 */
@Service
@Transactional(readOnly = true)
class ReportEngine {

    private static final String NOT_FOUND = "No such template.";
    private static final String TOTALS = "TOTALS";
    private static final List<String> STATUSES = List.of("DRAFT", "SUBMITTED", "RETURNED", "APPROVED");
    private static final String APPROVED = "APPROVED";
    private static final String NEVER_REVIEWED = "This form is also filled in inside records, where nobody approves "
            + "it. Only approved fill-ins are counted unless you choose states, so drafts must be chosen too.";

    private final RecordFillLinks recordForms;
    private final TemplateAccess access;
    private final SheetLifecycle sheets;
    private final LabelDetailStore details;
    private final Decisions decisions;
    private final VisibleRecords visible;
    private final FillValueReports values;
    private final ReportProperties properties;
    private final MeterRegistry meters;

    ReportEngine(TemplateAccess access, SheetLifecycle sheets, LabelDetailStore details, Decisions decisions,
            VisibleRecords visible, FillValueReports values, ReportProperties properties, MeterRegistry meters,
            RecordFillLinks recordForms) {
        this.recordForms = recordForms;
        this.access = access;
        this.sheets = sheets;
        this.details = details;
        this.decisions = decisions;
        this.visible = visible;
        this.values = values;
        this.properties = properties;
        this.meters = meters;
    }

    // ---- what the template offers ----

    /** What a template offers a report: fields, comparisons, labels with their details, the standard conditions. */
    ReportDatasetView describe(RecordSet set, UUID templateId) {
        TemplateAccess.Caller caller = open(set, templateId);
        Facts facts = facts(set, templateId, caller);
        SheetLifecycle.Summary summary = sheets.summaries(set.template(), List.of(templateId)).get(templateId);
        Map<String, LabelDetailStore.Detail> byLabel = detailsById(templateId);
        List<ReportLabelView> labels = new ArrayList<>();
        for (Family family : facts.families().values()) {
            LabelDetailStore.Detail detail = detailOf(family, byLabel);
            String target = detail == null || detail.targetLabelId() == null ? null
                    : rootOf(facts, detail.targetLabelId());
            labels.add(new ReportLabelView(family.root(), family.name(), family.display(), family.kind(),
                    !family.current(), detail == null ? null : detail.unit(), name(family.ownTotal()),
                    detail == null ? null : detail.better(), target));
        }
        return new ReportDatasetView(summary == null ? 0 : summary.active(), fields(facts), labels,
                Arrays.stream(Aggregate.values()).map(Aggregate::name).toList(), STATUSES, List.of(APPROVED),
                properties.maxGroups(), properties.maxPageSize(),
                recordForms.neverReviewed(set.template(), templateId) ? NEVER_REVIEWED : null);
    }

    private static List<ReportFieldView> fields(Facts facts) {
        Set<String> readable = facts.readableHeaderFields();
        List<ReportFieldView> fields = new ArrayList<>();
        if (readable.contains(Fills.PLANT)) {
            fields.add(new ReportFieldView("PLANT", "DIMENSION", "TEXT", List.of("IN")));
        }
        if (readable.contains(Fills.PERIOD)) {
            fields.add(new ReportFieldView("MONTH", "DIMENSION", "MONTH", List.of("BETWEEN")));
            fields.add(new ReportFieldView("FINANCIAL_YEAR", "DIMENSION", "FINANCIAL_YEAR", List.of("IN")));
        }
        fields.add(new ReportFieldView("LABEL", "DIMENSION", "LABEL", List.of("IN")));
        fields.add(new ReportFieldView("POINT", "DIMENSION", "TEXT", List.of("IN")));
        fields.add(new ReportFieldView("VALUE", "TOTAL", "NUMBER", List.of("BETWEEN")));
        fields.add(new ReportFieldView("REVISION", "CONDITION", "NUMBER", List.of("IN")));
        if (readable.contains(Fills.STATUS)) {
            fields.add(new ReportFieldView("STATUS", "CONDITION", "STATUS", List.of("IN")));
        }
        return fields;
    }

    // ---- running a question ----

    /**
     * Answers a question.
     *
     * @throws ApiException {@code NOT_FOUND} (a template the person cannot see, a fill-in object they cannot read, the
     *         switch off), {@code VALIDATION_ERROR} whose fields name each problem by place and its stable code
     */
    ReportResultView run(RecordSet set, UUID templateId, ReportQuery query) {
        return execute(set, templateId, query).view();
    }

    /**
     * What a question gave and which of its totals read a label that the Revision in use no longer has (R1C): the
     * values are still there and are counted, and a screen can say "label missing" instead of showing a silent zero.
     *
     * @param view the table
     * @param missing the keys ({@code m0}, {@code m1}...) of the totals whose label is gone from the Revision in use
     * @param narrowed what the filters of a dashboard did to the question (R3), nothing when none was asked
     */
    record Ran(ReportResultView view, List<String> missing, ReportNarrowed narrowed) {

        /** An answer no dashboard filter touched. */
        Ran(ReportResultView view, List<String> missing) {
            this(view, missing, ReportNarrowed.NONE);
        }
    }

    /**
     * What the stages say of a question, without running it (R1C): the problems of the first stage that found any,
     * and the totals that read a label the Revision in use no longer has. Used to judge a saved definition against the
     * template as it is now.
     *
     * @param problems the problems, empty when the question would pass
     * @param missing the keys of the totals whose label is gone from the Revision in use
     */
    record Verdict(List<Refusal> problems, List<String> missing) {
    }

    /** Judges a question against the template as it is now and against the person's rights; nothing is run. */
    Verdict verdict(RecordSet set, UUID templateId, ReportQuery query) {
        TemplateAccess.Caller caller = open(set, templateId);
        Facts facts = facts(set, templateId, caller);
        return new Verdict(ReportStages.check(query, facts, properties).problems(), missing(query, facts));
    }

    /** Answers a question and says which totals read a label that is gone from the Revision in use. */
    Ran execute(RecordSet set, UUID templateId, ReportQuery query) {
        return execute(set, templateId, query, place -> place);
    }

    /**
     * Answers a question; a refusal names its places through {@code places}, so a saved definition can say
     * {@code definition.measures[0].label} where the plain question says {@code measures[0].label}.
     */
    Ran execute(RecordSet set, UUID templateId, ReportQuery query, java.util.function.UnaryOperator<String> places) {
        return execute(set, templateId, query, places, null);
    }

    /**
     * Answers a question with the filters of a dashboard added to its conditions (R3, ADR-0316). The filters were
     * checked for shape by {@link DashboardFilters#check} already. A filter whose dimension the person cannot read on
     * this template is not applied and is named in the answer; a filter that leaves nothing in common with the
     * question's own conditions gives an empty table with the columns of the question, never every plant.
     */
    Ran execute(RecordSet set, UUID templateId, ReportQuery query, java.util.function.UnaryOperator<String> places,
            ReportNarrowing narrowing) {
        String kind = "ROWS".equals(query.kind()) ? "ROWS" : TOTALS;
        long started = System.nanoTime();
        String result = "refused";
        try {
            TemplateAccess.Caller caller = open(set, templateId);
            Facts facts = facts(set, templateId, caller);
            ReportNarrowed narrowed = ReportNarrowed.NONE;
            ReportQuery effective = query;
            if (DashboardFilters.asked(narrowing)) {
                DashboardFilters.ForTemplate combined = DashboardFilters.forTemplate(query.filters(), narrowing,
                        facts.readableHeaderFields().contains(Fills.PLANT),
                        facts.readableHeaderFields().contains(Fills.PERIOD));
                narrowed = combined.narrowed();
                effective = new ReportQuery(query.kind(), query.dimensions(), query.measures(), combined.filters(),
                        query.sort(), query.pageSize(), query.cursor());
            }
            Outcome outcome = ReportStages.check(effective, facts, properties);
            if (!outcome.problems().isEmpty()) {
                throw refusal(outcome.problems().stream()
                        .map(problem -> new Refusal(problem.code(), places.apply(problem.place()), problem.words()))
                        .toList());
            }
            ReportResultView view = narrowed.noData()
                    ? new ReportResultView(columns(outcome.checked()), List.of(), false, null, false)
                    : answer(set, templateId, outcome.checked());
            result = "ok";
            return new Ran(view, missing(query, facts), narrowed);
        } finally {
            meters.counter("platform.reports.queries", "kind", kind, "result", result).increment();
            meters.timer("platform.reports.query.duration", "kind", kind)
                    .record(System.nanoTime() - started, java.util.concurrent.TimeUnit.NANOSECONDS);
        }
    }

    private static List<String> missing(ReportQuery query, Facts facts) {
        List<String> keys = new ArrayList<>();
        for (int index = 0; index < query.measures().size(); index++) {
            String label = query.measures().get(index).label();
            Family family = label == null ? null : facts.familyOf(label);
            if (family != null && !family.current()) {
                keys.add("m" + index);
            }
        }
        return List.copyOf(keys);
    }

    private ReportResultView answer(RecordSet set, UUID templateId, Checked checked) {
        List<HeaderCondition> platform = checked.statuses().isEmpty()
                ? List.of(new HeaderCondition(Fills.STATUS, List.of(APPROVED))) : List.of();
        List<HeaderCondition> viewer = checked.statuses().isEmpty() ? List.of()
                : List.of(new HeaderCondition(Fills.STATUS, checked.statuses()));
        RecordFragment fragment = visible.visibleIds(set.fill(), platform, viewer)
                .orElseThrow(() -> ApiException.notFound(NOT_FOUND));
        List<LabelRef> refs = new ArrayList<>();
        for (Family family : checked.families()) {
            family.members().forEach(member -> refs.add(new LabelRef(member, family.root())));
        }
        Scope scope = new Scope(set.fill(), set.template(), templateId, refs, checked.contexts(), checked.from(),
                checked.before(), checked.years(), checked.revisions(), checked.points(), checked.least(),
                checked.most(), checked.everyLabel());
        int returned = checked.cursor() == null ? 0 : checked.cursor().returned();
        int remaining = properties.maxGroups() - returned;
        if (remaining <= 0) {
            return new ReportResultView(columns(checked), List.of(), false, null, true);
        }
        int limit = Math.min(checked.pageSize(), remaining);
        return checked.rows() ? rows(scope, checked, fragment, limit, returned)
                : totals(scope, checked, fragment, limit, returned);
    }

    private ReportResultView totals(Scope scope, Checked checked, RecordFragment fragment, int limit, int returned) {
        List<Measure> measures = checked.totals().stream()
                .map(total -> new Measure(total.label(), total.part(), total.aggregate())).toList();
        Totals asked;
        try {
            asked = new Totals(scope, checked.dimensions(), measures, checked.order(), limit,
                    checked.cursor() == null ? null : checked.cursor().values());
        } catch (IllegalArgumentException e) {
            throw refusal(List.of(new Refusal("bad_cursor", "cursor",
                    "This place to continue from is not one this server gave.")));
        }
        FillValueReports.Result result = values.totals(asked, fragment);
        List<String> last = result.rows().isEmpty() ? List.of() : result.rows().get(result.rows().size() - 1);
        boolean bound = result.more() && returned + result.rows().size() >= properties.maxGroups();
        String next = null;
        if (result.more() && !bound) {
            List<String> keys = new ArrayList<>();
            for (Order key : asked.keys()) {
                keys.add(last.get(key.dimension() != null ? checked.dimensions().indexOf(key.dimension())
                        : checked.dimensions().size() + key.measure()));
            }
            next = new ReportCursor(checked.signature(), returned + result.rows().size(), keys).encode();
        }
        List<List<String>> rows = new ArrayList<>();
        for (List<String> row : result.rows()) {
            List<String> shown = new ArrayList<>(row);
            for (int index = 0; index < checked.dimensions().size(); index++) {
                shown.set(index, shownDimension(checked.dimensions().get(index), row.get(index)));
            }
            for (int index = 0; index < checked.totals().size(); index++) {
                int at = checked.dimensions().size() + index;
                shown.set(at, scaled(shown.get(at), checked.totals().get(index).scale()));
            }
            rows.add(shown);
        }
        return new ReportResultView(columns(checked), rows, result.more() && !bound, next, bound);
    }

    private ReportResultView rows(Scope scope, Checked checked, RecordFragment fragment, int limit, int returned) {
        ReportCursor cursor = checked.cursor();
        LocalDate afterPeriod = null;
        UUID afterId = null;
        boolean undated = false;
        if (cursor != null) {
            try {
                if (cursor.values().size() != 2) {
                    throw new IllegalArgumentException("shape");
                }
                afterId = UUID.fromString(cursor.values().get(1));
                afterPeriod = cursor.values().get(0) == null ? null : LocalDate.parse(cursor.values().get(0));
                undated = afterPeriod == null;
            } catch (RuntimeException e) {
                throw refusal(List.of(new Refusal("bad_cursor", "cursor",
                        "This place to continue from is not one this server gave.")));
            }
        }
        FillValueReports.Result result = values.rows(new Rows(scope, FillValueReports.Part.VALUE, limit, afterPeriod,
                afterId, undated), fragment);
        boolean bound = result.more() && returned + result.rows().size() >= properties.maxGroups();
        String next = null;
        if (result.more() && !bound) {
            List<String> last = result.rows().get(result.rows().size() - 1);
            next = new ReportCursor(checked.signature(), returned + result.rows().size(),
                    Arrays.asList(last.get(2), last.get(8))).encode();
        }
        List<List<String>> rows = new ArrayList<>();
        for (List<String> row : result.rows()) {
            List<String> shown = new ArrayList<>(row);
            shown.set(2, shownDimension(Dimension.MONTH, row.get(2)));
            rows.add(shown);
        }
        return new ReportResultView(columns(checked), rows, result.more() && !bound, next, bound);
    }

    /** What a column holds, in the words of the API. */
    private static List<DatasetColumnView> columns(Checked checked) {
        List<DatasetColumnView> columns = new ArrayList<>();
        if (checked.rows()) {
            for (String name : List.of("fill", "plant", "month", "label", "point", "part", "value", "revision",
                    "id")) {
                columns.add(new DatasetColumnView(name, "ROW", name.equals("month") ? "MONTH" : "TEXT", null, null,
                        null));
            }
            return columns;
        }
        for (Dimension dimension : checked.dimensions()) {
            columns.add(new DatasetColumnView(ReportStages.name(dimension), "DIMENSION", switch (dimension) {
                case MONTH -> "MONTH";
                case FINANCIAL_YEAR -> "FINANCIAL_YEAR";
                case LABEL -> "LABEL";
                default -> "TEXT";
            }, null, null, null));
        }
        for (int index = 0; index < checked.totals().size(); index++) {
            ReportStages.Total total = checked.totals().get(index);
            columns.add(new DatasetColumnView("m" + index, "TOTAL",
                    total.aggregate() == Aggregate.LATEST ? "TEXT" : "NUMBER",
                    total.label(), total.part().name(), total.aggregate().name()));
        }
        return columns;
    }

    /**
     * A total multiplied by its scale, as the digits of a plain number without trailing zeros. A scale of 1, a gap (no
     * value) and a text that is not a number (the latest value of a label may be one) are left as they are. The
     * cursor is made from the rows as the statement gave them, never from these, so paging is exact.
     */
    static String scaled(String digits, int scale) {
        if (scale == 1 || digits == null) {
            return digits;
        }
        try {
            return new java.math.BigDecimal(digits).multiply(java.math.BigDecimal.valueOf(scale)).stripTrailingZeros()
                    .toPlainString();
        } catch (NumberFormatException e) {
            return digits;
        }
    }

    private static String shownDimension(Dimension dimension, String raw) {
        if (raw == null) {
            return null;
        }
        return switch (dimension) {
            case MONTH -> raw.length() >= 7 ? raw.substring(0, 7) : raw;
            case FINANCIAL_YEAR -> "FY" + raw;
            default -> raw;
        };
    }

    // ---- what the engine knows of the template ----

    private TemplateAccess.Caller open(RecordSet set, UUID templateId) {
        if (!properties.enabled()) {
            throw ApiException.notFound(NOT_FOUND);
        }
        return access.visible(set, templateId);
    }

    private Facts facts(RecordSet set, UUID templateId, TemplateAccess.Caller caller) {
        SheetLifecycle.Summary summary = sheets.summaries(set.template(), List.of(templateId)).get(templateId);
        Map<String, SheetLifecycle.LabelInfo> current = new HashMap<>();
        if (summary != null && summary.active() != 0) {
            sheets.labelsOf(set.template(), templateId, summary.active()).forEach(one -> current.put(one.id(), one));
        }
        Map<String, String> chains = new HashMap<>(sheets.labelChains(set.template(), templateId));
        current.keySet().forEach(id -> chains.putIfAbsent(id, null));
        Map<String, LabelDetailStore.Detail> byLabel = detailsById(templateId);

        Map<String, List<String>> membersByRoot = new LinkedHashMap<>();
        chains.keySet().stream().sorted().forEach(id -> membersByRoot
                .computeIfAbsent(root(id, chains), key -> new ArrayList<>()).add(id));
        Map<String, Family> families = new LinkedHashMap<>();
        membersByRoot.forEach((root, members) -> {
            String newest = members.stream().filter(current::containsKey).findFirst().orElse(null);
            SheetLifecycle.LabelInfo info = newest == null ? null : current.get(newest);
            Aggregate own = null;
            for (String member : members.stream().sorted((a, b) -> Boolean.compare(current.containsKey(b),
                    current.containsKey(a))).toList()) {
                LabelDetailStore.Detail detail = byLabel.get(member);
                if (detail != null && detail.totalBy() != null) {
                    own = aggregateOf(detail.totalBy());
                    break;
                }
            }
            families.put(root, new Family(root, List.copyOf(members), info == null ? null : info.name(),
                    info == null ? null : info.display(), info == null ? null : info.kind(), info != null, own));
        });
        Set<String> readable = decisions.accessTo(caller.membershipId(), set.fill()).readableFields();
        return new Facts(families, readable);
    }

    private Map<String, LabelDetailStore.Detail> detailsById(UUID templateId) {
        Map<String, LabelDetailStore.Detail> byLabel = new HashMap<>();
        details.of(templateId).forEach(one -> byLabel.put(one.labelId(), one));
        return byLabel;
    }

    private static LabelDetailStore.Detail detailOf(Family family, Map<String, LabelDetailStore.Detail> byLabel) {
        LabelDetailStore.Detail found = null;
        for (String member : family.members()) {
            LabelDetailStore.Detail detail = byLabel.get(member);
            // The details that say how to total win, so the answer and the description speak of the same ones.
            if (detail != null && (found == null || (found.totalBy() == null && detail.totalBy() != null))) {
                found = detail;
            }
        }
        return found;
    }

    private static String rootOf(Facts facts, String id) {
        Family family = facts.familyOf(id);
        return family == null ? null : family.root();
    }

    /** The first label of the chain that the label continues (itself when it continues nothing). */
    static String root(String id, Map<String, String> chains) {
        String at = id;
        Set<String> seen = new HashSet<>();
        while (chains.get(at) != null && seen.add(at)) {
            at = chains.get(at);
        }
        return at;
    }

    private static Aggregate aggregateOf(String totalBy) {
        return switch (totalBy) {
            case "SUM" -> Aggregate.SUM;
            case "AVERAGE" -> Aggregate.AVERAGE;
            case "MIN" -> Aggregate.SMALLEST;
            case "MAX" -> Aggregate.LARGEST;
            case "LATEST" -> Aggregate.LATEST;
            default -> null;
        };
    }

    private static String name(Aggregate aggregate) {
        return aggregate == null ? null : aggregate.name();
    }

    /** The refusal: each problem under its place, and the stable codes under {@code code}, in the same order. */
    static ApiException refusal(List<Refusal> problems) {
        Map<String, List<String>> fields = new LinkedHashMap<>();
        List<String> codes = new ArrayList<>();
        for (Refusal problem : problems) {
            fields.computeIfAbsent(problem.place(), place -> new ArrayList<>()).add(problem.words());
            codes.add(problem.code());
        }
        fields.put("code", codes);
        return ApiException.validation(fields);
    }
}
