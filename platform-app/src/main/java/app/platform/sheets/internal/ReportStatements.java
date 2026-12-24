package app.platform.sheets.internal;

import app.platform.sharedkernel.reporting.RecordFragment;
import app.platform.sheets.FillValueReports.Dimension;
import app.platform.sheets.FillValueReports.LabelRef;
import app.platform.sheets.FillValueReports.Measure;
import app.platform.sheets.FillValueReports.Order;
import app.platform.sheets.FillValueReports.Part;
import app.platform.sheets.FillValueReports.Rows;
import app.platform.sheets.FillValueReports.Scope;
import app.platform.sheets.FillValueReports.Totals;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The statements of the report engine over the value table (R1, ADR-0307, ADR-0308). Pure: a closed question and the
 * fragment of the fill-ins the person may read come in, the text of one statement and its parameters go out; nothing
 * is run here, so every rule is tested without a database. With {@link FillValueStore} this is the only class that
 * names the table, and the only one that embeds the fragment of the visible fill-ins.
 *
 * <p><strong>Everything is a fixed fragment or a parameter.</strong> The kind of a part, the direction of an order and
 * the names of the columns are chosen from closed enumerations and written as literals (the partial indexes need the
 * part as a literal); the sheet, the labels, every condition and every cursor value are parameters. Nothing typed by a
 * person is ever part of the text.
 *
 * <p><strong>The shape is the one R0 measured and chose</strong> (candidate A): the value rows of the sheet are joined
 * with the few labels asked about and kept only when {@code fill_id in (<visible fill-ins>)}; PostgreSQL evaluates the
 * person's admission before it pairs it with the value rows, and a person who sees nothing scans nothing. Every
 * statement repeats {@code label_id is not null}, the condition of the partial index it relies on.
 */
final class ReportStatements {

    /** The conditions of the partial indexes the statements rely on, held by a test as in {@link FillValueStore}. */
    static final String LABELLED = FillValueStore.LABELLED_ROWS;

    private static final String VALUE_TEXT = "coalesce(cast(v.number_value as text), v.text_value, "
            + "cast(v.date_value as text), cast(v.boolean_value as text))";
    // The year a month belongs to: the calendar year, less one before the first month of the financial year.
    private static final String YEAR = "case when v.period is null or v.period_start_month is null then null else "
            + "cast(extract(year from v.period) as integer) - case when cast(extract(month from v.period) as integer) "
            + "< v.period_start_month then 1 else 0 end end";

    /** Which part of the order of rows a statement reads. */
    enum Phase {
        DATED, UNDATED
    }

    /**
     * A statement ready to run.
     *
     * @param sql the text
     * @param parameters the value of each parameter by name
     * @param columns the name of each column of the answer
     */
    record Built(String sql, Map<String, Object> parameters, List<String> columns) {
    }

    private final Map<String, Object> parameters = new LinkedHashMap<>();

    private ReportStatements() {
    }

    // ---- totals ----

    /** The statement of a page of totals; it asks for {@code fetch} groups (the page and one more). */
    static Built totals(Totals query, RecordFragment visible, UUID tenant, int fetch) {
        ReportStatements sql = new ReportStatements();
        return sql.buildTotals(query, visible, tenant, fetch);
    }

    private Built buildTotals(Totals query, RecordFragment visible, UUID tenant, int fetch) {
        List<String> columns = new ArrayList<>();
        List<String> select = new ArrayList<>();
        for (Dimension dimension : query.dimensions()) {
            select.add("cast(" + key(dimension) + " as text)");
            columns.add(dimension.name());
        }
        List<String> totals = new ArrayList<>();
        for (int index = 0; index < query.measures().size(); index++) {
            totals.add(measure(query.measures().get(index), index));
            select.add("cast(" + totals.get(index) + " as text)");
            columns.add("m" + index);
        }
        StringBuilder text = new StringBuilder("select ").append(String.join(", ", select))
                .append(from(query.scope())).append(where(query.scope(), visible, tenant, null));
        if (!query.dimensions().isEmpty()) {
            text.append(" group by ").append(String.join(", ", query.dimensions().stream()
                    .map(ReportStatements::key).toList()));
        }
        List<Order> keys = query.keys();
        if (query.after() != null) {
            text.append(" having ").append(after(keys, query.after(), totals));
        }
        if (!keys.isEmpty()) {
            text.append(" order by ").append(String.join(", ", keys.stream()
                    .map(key -> expression(key, totals) + (key.descending() ? " desc" : "") + " nulls last")
                    .toList()));
        }
        text.append(" limit ").append(fetch);
        return new Built(text.toString(), parameters, columns);
    }

    private static String key(Dimension dimension) {
        return switch (dimension) {
            case CONTEXT -> "v.context_dimension";
            case MONTH -> "v.period";
            case FINANCIAL_YEAR -> "(" + YEAR + ")";
            case LABEL -> "m.root";
            case POINT -> "v.point_name";
        };
    }

    private static String type(Order key) {
        if (key.measure() != null) {
            return "numeric";
        }
        return switch (key.dimension()) {
            case MONTH -> "date";
            case FINANCIAL_YEAR -> "integer";
            default -> "text";
        };
    }

    private static String expression(Order key, List<String> totals) {
        return key.measure() != null ? totals.get(key.measure()) : key(key.dimension());
    }

    /**
     * The groups after the one the previous page ended with, in the order of the keys, a missing value last: for each
     * key, "the keys before it are the same and it comes later". A key with no value in the last group of the page has
     * nothing after it, and one with no value is compared as such.
     */
    private String after(List<Order> keys, List<String> last, List<String> totals) {
        List<String> terms = new ArrayList<>();
        for (int index = 0; index < keys.size(); index++) {
            if (last.get(index) == null) {
                continue;
            }
            List<String> parts = new ArrayList<>();
            for (int before = 0; before < index; before++) {
                parts.add(same(keys.get(before), last.get(before), before, totals));
            }
            Order key = keys.get(index);
            String name = cursor(index, last.get(index));
            String expression = expression(key, totals);
            String cast = "cast(:" + name + " as " + type(key) + ")";
            parts.add("(" + expression + (key.descending() ? " < " : " > ") + cast + " or " + expression
                    + " is null)");
            terms.add("(" + String.join(" and ", parts) + ")");
        }
        return terms.isEmpty() ? "false" : "(" + String.join(" or ", terms) + ")";
    }

    private String same(Order key, String value, int index, List<String> totals) {
        String expression = expression(key, totals);
        if (value == null) {
            return expression + " is null";
        }
        return expression + " = cast(:" + cursor(index, value) + " as " + type(key) + ")";
    }

    private String cursor(int index, String value) {
        String name = "c" + index;
        parameters.put(name, value);
        return name;
    }

    private String measure(Measure measure, int index) {
        List<String> conditions = new ArrayList<>();
        conditions.add("v.part = '" + part(measure.part()) + "'");
        if (measure.label() != null) {
            String name = "ml" + index;
            parameters.put(name, measure.label());
            conditions.add("m.root = :" + name);
        }
        String filter = " filter (where " + String.join(" and ", conditions) + ")";
        return switch (measure.aggregate()) {
            case SUM -> "sum(v.number_value)" + filter;
            case AVERAGE -> "round(sum(v.number_value)" + filter + " / nullif(count(v.number_value)" + filter
                    + ", 0), 10)";
            case SMALLEST -> "min(v.number_value)" + filter;
            case LARGEST -> "max(v.number_value)" + filter;
            case COUNT -> "count(v.id)" + filter;
            case COUNT_DISTINCT -> "count(distinct v.fill_id)" + filter;
            case LATEST -> "(array_agg(" + VALUE_TEXT + " order by v.period desc nulls last, v.id desc)" + filter
                    + ")[1]";
        };
    }

    private static String part(Part part) {
        return part == Part.TARGET ? "TARGET" : "VALUE";
    }

    // ---- rows ----

    /** The statement of one phase of a page of rows; it asks for {@code fetch} rows. */
    static Built rows(Rows query, RecordFragment visible, UUID tenant, Phase phase, int fetch) {
        ReportStatements sql = new ReportStatements();
        return sql.buildRows(query, visible, tenant, phase, fetch);
    }

    private Built buildRows(Rows query, RecordFragment visible, UUID tenant, Phase phase, int fetch) {
        List<String> columns = List.of("fill", "context", "month", "label", "point", "part", "value", "revision", "id");
        StringBuilder text = new StringBuilder("select cast(v.fill_id as text), v.context_dimension, "
                + "cast(v.period as text), " + root(query.scope()) + ", v.point_name, v.part, " + VALUE_TEXT
                + ", cast(v.version_no as text), cast(v.id as text)").append(fromOfRows(query.scope()))
                .append(where(query.scope(), visible, tenant, query.part()));
        if (phase == Phase.DATED) {
            text.append(" and v.period is not null");
            if (query.afterPeriod() != null) {
                parameters.put("ap", query.afterPeriod().toString());
                parameters.put("aid", query.afterId().toString());
                text.append(" and (v.period, v.id) > (cast(:ap as date), cast(:aid as uuid))");
            }
            text.append(" order by v.period, v.id");
        } else {
            text.append(" and v.period is null");
            if (query.afterUndated()) {
                parameters.put("aid", query.afterId().toString());
                text.append(" and v.id > cast(:aid as uuid)");
            }
            text.append(" order by v.id");
        }
        text.append(" limit ").append(fetch);
        return new Built(text.toString(), parameters, columns);
    }

    // ---- the parts every statement has ----

    /**
     * The rows of a question that reads every label of the sheet are not restricted by label: the label restriction
     * makes PostgreSQL read all the labelled rows of the sheet and sort them (R1 regression, T5: 2,700 ms against
     * 1.3 ms),
     * where without it the database walks the rows in the order of their month and stops at the page. The name of the
     * chain a value belongs to is then looked up, not joined.
     */
    private String root(Scope scope) {
        return scope.everyLabel() ? "coalesce((select m.root from unnest(cast(:lids as text[]), "
                + "cast(:lroots as text[])) as m(id, root) where m.id = v.label_id), v.label_id)" : "m.root";
    }

    private String fromOfRows(Scope scope) {
        String joined = from(scope);
        return scope.everyLabel() ? " from sheet_fill_value v" : joined;
    }

    private String from(Scope scope) {
        parameters.put("lids", FillValueStore.array(scope.labels().stream().map(LabelRef::id).toList()));
        parameters.put("lroots", FillValueStore.array(scope.labels().stream().map(LabelRef::root).toList()));
        return " from sheet_fill_value v join unnest(cast(:lids as text[]), cast(:lroots as text[])) as m(id, root) "
                + "on m.id = v.label_id";
    }

    private String where(Scope scope, RecordFragment visible, UUID tenant, Part rowsPart) {
        if (!visible.object().equals(scope.fillObject())) {
            throw new IllegalArgumentException("The visible fill-ins are of another object.");
        }
        parameters.put("tenant", tenant);
        parameters.put("ownerObject", scope.ownerObject());
        parameters.put("owner", scope.owner());
        StringBuilder text = new StringBuilder(" where v.tenant_id = :tenant and v.fill_object = :fillObject "
                + "and v.owner_object = :ownerObject and v.owner_id = :owner and " + LABELLED
                + (rowsPart != null && scope.everyLabel() ? "" : " and v.label_id = any(cast(:lids as text[]))"));
        parameters.put("fillObject", scope.fillObject());
        if (rowsPart != null) {
            text.append(" and v.part = '").append(part(rowsPart)).append("'");
        }
        if (!scope.contexts().isEmpty()) {
            parameters.put("contexts", FillValueStore.array(scope.contexts()));
            text.append(" and v.context_dimension = any(cast(:contexts as text[]))");
        }
        if (scope.from() != null) {
            parameters.put("from", scope.from().toString());
            text.append(" and v.period >= cast(:from as date)");
        }
        if (scope.before() != null) {
            parameters.put("before", scope.before().toString());
            text.append(" and v.period < cast(:before as date)");
        }
        if (!scope.years().isEmpty()) {
            parameters.put("years", FillValueStore.array(scope.years().stream().map(String::valueOf).toList()));
            text.append(" and (").append(YEAR).append(") = any(cast(:years as integer[]))");
        }
        if (!scope.revisions().isEmpty()) {
            parameters.put("revisions",
                    FillValueStore.array(scope.revisions().stream().map(String::valueOf).toList()));
            text.append(" and v.version_no = any(cast(:revisions as integer[]))");
        }
        if (!scope.points().isEmpty()) {
            parameters.put("points", FillValueStore.array(scope.points()));
            text.append(" and v.point_name = any(cast(:points as text[]))");
        }
        if (scope.least() != null) {
            parameters.put("least", scope.least().toPlainString());
            text.append(" and v.number_value >= cast(:least as numeric)");
        }
        if (scope.most() != null) {
            parameters.put("most", scope.most().toPlainString());
            text.append(" and v.number_value <= cast(:most as numeric)");
        }
        // The fill-ins the person may read, embedded as they are: this is the only place a fragment is used.
        text.append(" and v.fill_id in (").append(visible.sql()).append(")");
        parameters.putAll(visible.parameters());
        return text.toString();
    }
}
