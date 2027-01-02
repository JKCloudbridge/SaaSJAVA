package app.platform.inspection.internal;

import app.platform.data.GroupResult;
import app.platform.data.ObjectDescriptions;
import app.platform.data.QueryFilter;
import app.platform.data.QueryFilterNodes;
import app.platform.data.RecordGrouping;
import app.platform.data.RecordGrouping.Aggregate;
import app.platform.data.RecordGrouping.Grain;
import app.platform.data.RecordTitles;
import app.platform.data.Records;
import app.platform.inspection.internal.ObjectReportViews.ObjectReportColumnView;
import app.platform.inspection.internal.ObjectReportViews.ObjectReportDatasetView;
import app.platform.inspection.internal.ObjectReportViews.ObjectReportFieldView;
import app.platform.inspection.internal.ObjectReportViews.ObjectReportKeyRequest;
import app.platform.inspection.internal.ObjectReportViews.ObjectReportLimitsView;
import app.platform.inspection.internal.ObjectReportViews.ObjectReportOrderRequest;
import app.platform.inspection.internal.ObjectReportViews.ObjectReportRequest;
import app.platform.inspection.internal.ObjectReportViews.ObjectReportResultView;
import app.platform.inspection.internal.ObjectReportViews.ObjectReportTotalRequest;
import app.platform.sharedkernel.directory.ReferenceLabels;
import app.platformapi.QueryFilterNode;
import app.platformapi.ApiException;
import app.platformapi.FormFieldView;
import app.platformapi.ObjectFormView;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The object datasets of the report engine (R1D, ADR-0312): every object the record store holds is a dataset, asked
 * through {@link Records#group} for the signed-in member. There is no rule of this class about who may see a record or
 * a field: the object, the fields and the records are exactly what the member's lists show, because the question goes
 * through the same stages (ADR-0311). An unknown object, one the member may not read and one a platform module owns all
 * answer {@code NOT_FOUND} in the same words.
 *
 * <p><strong>The application.</strong> The objects several applications share (templates, fill-ins, change requests)
 * are narrowed to the application asked, by {@link RecordSet#narrow}, the very rule of every list of these objects, so
 * a record of another application is never counted. Another object is not narrowed.
 *
 * <p><strong>An application without templates</strong> (TM1, ADR-0329) has reports over its own objects alone, and its
 * groups are named as people read them: a picklist value by its label, a link by the name of the record or person it
 * points to, never by an identifier.
 *
 * <p>Nothing typed (a field, a filter value, a cursor, a number) reaches a log, an audit record or a metric: the
 * counter and the timer carry the result only.
 */
@Service
@Transactional(readOnly = true)
class ReportObjects {

    private static final String NOT_FOUND = "This object does not exist.";
    private static final int MAX_ORDER = 3;
    private static final Set<String> NUMBERS = Set.of("NUMBER", "DECIMAL", "CURRENCY", "PERCENT");
    private static final Set<String> DAYS = Set.of("DATE", "DATETIME");

    /** What a group reads as when the record its link points to cannot be named for this person. */
    private static final String UNNAMED = "Unknown";

    private final Records records;
    private final RecordTitles titles;
    private final Map<String, ReferenceLabels> directories = new HashMap<>();
    private final ObjectDescriptions descriptions;
    private final ReportProperties properties;
    private final MeterRegistry meters;

    ReportObjects(Records records, ObjectDescriptions descriptions, ReportProperties properties,
            MeterRegistry meters, RecordTitles titles, List<ReferenceLabels> directories) {
        this.titles = titles;
        directories.forEach(directory -> this.directories.put(directory.object(), directory));
        this.records = records;
        this.descriptions = descriptions;
        this.properties = properties;
        this.meters = meters;
    }

    /** What the object offers a report, for the member: its fields with their roles. */
    ObjectReportDatasetView describe(RecordSet set, String object) {
        open();
        own(set, object);
        ObjectFormView form = descriptions.describe(object);
        List<ObjectReportFieldView> fields = new ArrayList<>();
        for (FormFieldView field : form.fields()) {
            fields.add(field(field));
        }
        return new ObjectReportDatasetView(form.objectApiName(), form.label(), form.pluralLabel(),
                narrows(set, object), fields,
                new ObjectReportLimitsView(properties.maxDimensions(), properties.maxMeasures(), MAX_ORDER));
    }

    private static ObjectReportFieldView field(FormFieldView field) {
        String effective = "FORMULA".equals(field.type()) && field.resultType() != null ? field.resultType()
                : field.type();
        boolean usable = !field.filterOperators().isEmpty();
        String role = !usable ? "NONE" : NUMBERS.contains(effective) ? "MEASURE" : "DIMENSION";
        List<String> totals = !usable ? List.of() : "MEASURE".equals(role)
                ? List.of("SUM", "AVERAGE", "SMALLEST", "LARGEST", "COUNT_DISTINCT") : List.of("COUNT_DISTINCT");
        List<String> grains = usable && DAYS.contains(effective) ? List.of("DAY", "MONTH", "YEAR") : List.of();
        return new ObjectReportFieldView(field.apiName(), field.label(), field.type(), role,
                comparisons(field), grains, totals);
    }

    /** The values of the picklists among these fields of the object, by field. */
    Map<String, Set<String>> choices(String object, Set<String> fields) {
        Map<String, Set<String>> choices = new HashMap<>();
        descriptions.describe(object).fields().stream()
                .filter(field -> fields.contains(field.apiName()) && field.values() != null)
                .forEach(field -> choices.put(field.apiName(), field.values().stream().map(value -> value.value())
                        .collect(Collectors.toSet())));
        return choices;
    }

    /** The comparisons a condition may make, "me" and "today" among them where the field has them (ADR-0328). */
    private static List<String> comparisons(FormFieldView field) {
        if (field.relativeOperators() == null || field.filterOperators().isEmpty()) {
            return field.filterOperators();
        }
        List<String> all = new ArrayList<>(field.filterOperators());
        all.addAll(field.relativeOperators());
        return List.copyOf(all);
    }

    /** An application without templates answers for its own objects alone. */
    private static void own(RecordSet set, String object) {
        if (set.plain() && !set.own().contains(object)) {
            throw ApiException.notFound(NOT_FOUND);
        }
    }

    /** Counts and totals the records of the object the member may read, narrowed to the application when shared. */
    ObjectReportResultView run(RecordSet set, String object, ObjectReportRequest request) {
        long started = System.nanoTime();
        String result = "refused";
        try {
            open();
            own(set, object);
            ObjectReportResultView view = work(set, object, request == null
                    ? new ObjectReportRequest(null, null, null, null, null, null) : request);
            result = "ok";
            return view;
        } finally {
            meters.counter("platform.reports.objects", "result", result).increment();
            meters.timer("platform.reports.objects.duration").record(Duration.ofNanos(System.nanoTime() - started));
        }
    }

    private ObjectReportResultView work(RecordSet set, String object, ObjectReportRequest request) {
        List<RecordGrouping.Key> keys = new ArrayList<>();
        Map<String, List<String>> problems = new LinkedHashMap<>();
        List<String> codes = new ArrayList<>();
        List<ObjectReportKeyRequest> askedKeys = request.keys() == null ? List.of() : request.keys();
        for (int index = 0; index < askedKeys.size(); index++) {
            ObjectReportKeyRequest key = askedKeys.get(index);
            Grain grain = null;
            if (key == null) {
                problems.put("keys[" + index + "]", List.of("Name a field."));
                codes.add("blank_field");
                continue;
            }
            if (key.grain() != null) {
                grain = grainOf(key.grain());
                if (grain == null) {
                    problems.put("keys[" + index + "].grain", List.of("Choose day, month or year."));
                    codes.add("unknown_grain");
                }
            }
            keys.add(new RecordGrouping.Key(key.field(), grain));
        }
        List<RecordGrouping.Total> totals = new ArrayList<>();
        List<ObjectReportTotalRequest> askedTotals = request.totals() == null ? List.of() : request.totals();
        for (int index = 0; index < askedTotals.size(); index++) {
            ObjectReportTotalRequest total = askedTotals.get(index);
            Aggregate aggregate = total == null ? null : aggregateOf(total.aggregate());
            if (aggregate == null) {
                problems.put("totals[" + index + "].aggregate", List.of("Choose how to total."));
                codes.add("unknown_aggregate");
                continue;
            }
            totals.add(new RecordGrouping.Total(total.field(), aggregate));
        }
        List<RecordGrouping.Order> order = new ArrayList<>();
        List<ObjectReportOrderRequest> askedOrder = request.order() == null ? List.of() : request.order();
        for (ObjectReportOrderRequest term : askedOrder) {
            order.add(new RecordGrouping.Order(term != null && Boolean.TRUE.equals(term.total()),
                    term == null || term.index() == null ? -1 : term.index(),
                    term != null && Boolean.TRUE.equals(term.descending())));
        }
        if (!problems.isEmpty()) {
            problems.put("code", List.copyOf(new java.util.LinkedHashSet<>(codes)));
            throw ApiException.validation(problems);
        }
        QueryFilter filter = request.filter() == null ? null : QueryFilterNodes.toFilter(request.filter(), "filter");
        if (narrows(set, object)) {
            filter = set.narrow(filter);
        }
        GroupResult answer = records.group(object, new RecordGrouping(filter, keys, totals, order,
                request.limit() == null ? 0 : request.limit(), request.cursor()));

        List<List<String>> rows = new ArrayList<>();
        answer.groups().forEach(group -> {
            List<String> row = new ArrayList<>(group.keys());
            row.addAll(group.totals());
            rows.add(row);
        });
        List<QueryFilterNode> opens = null;
        if (set.plain()) {
            // Before the stored values are replaced by words.
            opens = opens(request.filter(), keys, rows);
            name(object, keys, rows);
        }
        return new ObjectReportResultView(columns(keys, totals), rows, answer.nextCursor() != null,
                answer.nextCursor(), answer.atLeast(), opens);
    }

    /**
     * The filter of the object's list that shows the records of each row: the question's own filter and the row's
     * value of the key. Only for a question with no key or one key; null otherwise. The same conditions the number was
     * counted with, so the list holds exactly as many records as the person may read.
     */
    private static List<QueryFilterNode> opens(QueryFilterNode asked, List<RecordGrouping.Key> keys,
            List<List<String>> rows) {
        if (keys.size() > 1) {
            return null;
        }
        List<QueryFilterNode> opens = new ArrayList<>();
        for (List<String> row : rows) {
            opens.add(keys.isEmpty() ? asked : and(asked, of(keys.get(0), row.get(0))));
        }
        return opens;
    }

    private static QueryFilterNode and(QueryFilterNode first, QueryFilterNode second) {
        return first == null ? second : new QueryFilterNode("AND", List.of(first, second), null, null);
    }

    /** The condition of one group: the value, no value, or the days of a month or a year. */
    private static QueryFilterNode of(RecordGrouping.Key key, String value) {
        if (value == null) {
            return new QueryFilterNode("IS_EMPTY", null, key.field(), null);
        }
        if (key.grain() == Grain.MONTH && value.length() >= 7) {
            YearMonth month = YearMonth.parse(value.substring(0, 7));
            return new QueryFilterNode("BETWEEN", null, key.field(),
                    List.of(month.atDay(1).toString(), month.atEndOfMonth().toString()));
        }
        if (key.grain() == Grain.YEAR && value.length() >= 4) {
            String year = value.substring(0, 4);
            return new QueryFilterNode("BETWEEN", null, key.field(), List.of(year + "-01-01", year + "-12-31"));
        }
        return new QueryFilterNode("EQ", null, key.field(), List.of(value));
    }

    /**
     * Replaces the stored values of the picklist and link keys by what people read. The groups and their numbers are
     * the record store's; only the words change, and a name is asked under the member's own access.
     */
    private void name(String object, List<RecordGrouping.Key> keys, List<List<String>> rows) {
        ObjectFormView form = descriptions.describe(object);
        for (int index = 0; index < keys.size(); index++) {
            String asked = keys.get(index).field();
            FormFieldView field = form.fields().stream().filter(one -> one.apiName().equals(asked)).findFirst()
                    .orElse(null);
            if (field == null) {
                continue;
            }
            Map<String, String> words = new HashMap<>();
            if (field.values() != null) {
                field.values().forEach(option -> words.put(option.value(), option.label()));
            }
            List<String> targets = new ArrayList<>();
            if (field.targetObject() != null) {
                targets.add(field.targetObject());
            } else if (field.targets() != null) {
                field.targets().forEach(target -> targets.add(target.object()));
            }
            if (!targets.isEmpty()) {
                words.putAll(names(targets, column(rows, index)));
            }
            for (List<String> row : rows) {
                String value = row.get(index);
                if (value != null) {
                    row.set(index, words.getOrDefault(value, targets.isEmpty() ? value : UNNAMED));
                }
            }
        }
    }

    private static Set<UUID> column(List<List<String>> rows, int index) {
        Set<UUID> ids = new LinkedHashSet<>();
        for (List<String> row : rows) {
            if (row.get(index) != null) {
                ids.add(UUID.fromString(row.get(index)));
            }
        }
        return ids;
    }

    private Map<String, String> names(List<String> targets, Set<UUID> ids) {
        Map<String, String> names = new HashMap<>();
        for (String target : targets) {
            ReferenceLabels directory = directories.get(target);
            Map<UUID, String> found = directory != null ? directory.labels(ids) : titles.titlesOf(target, ids);
            found.forEach((id, name) -> {
                if (!name.isEmpty()) {
                    names.put(id.toString(), name);
                }
            });
        }
        return names;
    }

    private List<ObjectReportColumnView> columns(List<RecordGrouping.Key> keys, List<RecordGrouping.Total> totals) {
        List<ObjectReportColumnView> columns = new ArrayList<>();
        for (int index = 0; index < keys.size(); index++) {
            RecordGrouping.Key key = keys.get(index);
            columns.add(new ObjectReportColumnView("k" + index, "KEY", key.field(), "TEXT",
                    key.grain() == null ? null : key.grain().name(), null));
        }
        for (int index = 0; index < totals.size(); index++) {
            RecordGrouping.Total total = totals.get(index);
            columns.add(new ObjectReportColumnView("t" + index, "TOTAL", total.field(), "NUMBER", null,
                    total.aggregate().name()));
        }
        return columns;
    }

    /** Whether the object is one of the three several applications share, so its records are narrowed. */
    private static boolean narrows(RecordSet set, String object) {
        return set.application() != null && (object.equals(set.template()) || object.equals(set.fill())
                || object.equals(set.request()));
    }

    private void open() {
        if (!properties.enabled()) {
            throw ApiException.notFound(NOT_FOUND);
        }
    }

    private static Grain grainOf(String text) {
        try {
            return Grain.valueOf(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Aggregate aggregateOf(String text) {
        try {
            return text == null ? null : Aggregate.valueOf(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
