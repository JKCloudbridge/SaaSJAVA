package app.platform.data.internal;

import app.platform.data.GroupPlan;
import app.platform.data.QueryPlan;
import app.platform.data.QueryPlan.After;
import app.platform.data.QueryPlan.Column;
import app.platform.data.QueryPlan.Compare;
import app.platform.data.QueryPlan.Group;
import app.platform.data.QueryPlan.LinkedTo;
import app.platform.data.QueryPlan.LinkedWhere;
import app.platform.data.QueryPlan.NoRecords;
import app.platform.data.QueryPlan.Node;
import app.platform.data.QueryPlan.OwnedByAny;
import app.platform.data.QueryPlan.Payload;
import app.platform.data.QueryPlan.SharedWithAny;
import app.platform.data.QueryPlan.Slot;
import app.platform.data.QueryPlan.SortKey;
import app.platform.data.QueryPlan.Source;
import app.platform.data.QueryPlan.Test;
import app.platform.data.QueryPlan.ValueKind;
import app.platform.data.RecordGrouping.Aggregate;
import app.platform.data.RecordGrouping.Grain;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Turns a {@link QueryPlan} into the pieces of a parameterized statement (Sprint 16, ADR-0100). It builds text from
 * fixed fragments only: the kinds of comparison, the slot columns (taken from {@link SlotColumn} by the storage),
 * the system columns and the casts are constants; <strong>every name of a field and every value is a parameter</strong>
 * ({@code cast(:f0 as text)}, {@code cast(:p3 as numeric)}), so nothing a person typed can become SQL. The storage
 * adds the table, the organization and the object around these pieces; this class never writes the name of the table.
 *
 * <p>The rules that keep an indexed path and an unindexed path answering alike (the differential test holds them to
 * it): a value that is not of the kind of its field is no value (it reads as empty, never as an error); a number is
 * compared in the slot (double precision) only as a wider net and always again, exactly, in the values of the record;
 * a text is compared exactly; records without a value come last, in both directions.
 */
final class JsonbQuerySql {

    /**
     * One step of reading a page: records that meet {@code where}, in {@code order}. A page is read in one or two
     * steps: first the records that have a value in the first key, then those that have none (the index holds only
     * records with a value).
     */
    record Phase(String where, String order) {
    }

    /**
     * The pieces of a query.
     *
     * @param filter the condition of the filter, or {@code true}
     * @param sortSelect the extra columns that carry the sort values of each row (for the cursor), with a leading comma
     *        or empty
     * @param phases the steps in the order they are read
     * @param params every parameter by name
     */
    record Built(String filter, String sortSelect, List<Phase> phases, Map<String, Object> params) {
    }

    private final Map<String, Object> params = new LinkedHashMap<>();
    private final Map<String, String> fieldParams = new LinkedHashMap<>();
    private int counter;
    /** The parameter that names the object asked about: the parent's inside a condition on a parent. */
    private String objectParameter = "object";

    private JsonbQuerySql() {
    }

    /**
     * One condition on its own, for the statements that ask about a single record or a set of identifiers (the single
     * read, the lookups, the matcher): the text of the condition and its parameters. The statement around it binds
     * {@code tenant} and {@code object}, which the share condition refers to.
     *
     * @param sql the condition
     * @param params every parameter by name
     */
    record Condition(String sql, Map<String, Object> params) {
    }

    /** The condition of a node alone. */
    static Condition condition(Node node) {
        JsonbQuerySql sql = new JsonbQuerySql();
        String text = sql.node(node);
        return new Condition(text, sql.params);
    }

    /** Builds the pieces for a plan. */
    static Built build(QueryPlan plan) {
        JsonbQuerySql sql = new JsonbQuerySql();
        String filter = plan.where() == null ? "true" : sql.node(plan.where());
        return new Built(filter, sql.sortSelect(plan.order()), sql.phases(plan.order(), plan.after()), sql.params);
    }

    // ---- groups (R1D, ADR-0311) ----

    /**
     * The pieces of a grouping statement. The storage writes the table, the organization and the object around them:
     * the inner question selects {@code select}, from the records of the organization and the object that are live
     * and meet {@code filter}, grouped by {@code groupBy}; the outer one reads the inner as {@code g}, adds
     * {@code after}, then {@code order} and the limit. The keys are columns {@code k0...} and the totals
     * {@code t0...} of the inner question, so the cursor and the order never repeat an expression (a repeated
     * parameter would be a different expression to the database).
     *
     * @param select the keys and totals with their names
     * @param filter the condition of the filter and of record security, or {@code true}
     * @param groupBy the keys by position
     * @param after the condition that continues after the last group of the previous page, or empty
     * @param order the order, every term with the missing value last
     * @param params every parameter by name (the organization, the object and the limit are the storage's)
     */
    record GroupBuilt(String select, String filter, String groupBy, String after, String order,
            Map<String, Object> params) {
    }

    /** Builds the pieces of the statement for a plan that groups. */
    static GroupBuilt buildGroup(GroupPlan plan) {
        JsonbQuerySql sql = new JsonbQuerySql();
        return sql.group(plan);
    }

    private GroupBuilt group(GroupPlan plan) {
        String filter = plan.where() == null ? "true" : node(plan.where());
        List<String> select = new ArrayList<>();
        List<String> positions = new ArrayList<>();
        for (int index = 0; index < plan.keys().size(); index++) {
            select.add(groupKey(plan.keys().get(index)) + " as k" + index);
            positions.add(Integer.toString(index + 1));
        }
        for (int index = 0; index < plan.totals().size(); index++) {
            select.add(groupTotal(plan.totals().get(index)) + " as t" + index);
        }
        List<String> terms = plan.order().stream().map(term -> (term.total() ? "t" : "k") + term.index()).toList();
        List<String> order = new ArrayList<>();
        for (int index = 0; index < plan.order().size(); index++) {
            order.add("g." + terms.get(index) + (plan.order().get(index).descending() ? " desc" : "") + " nulls last");
        }
        return new GroupBuilt(String.join(", ", select), filter, String.join(", ", positions),
                plan.after() == null ? "" : groupAfter(plan), String.join(", ", order), params);
    }

    /** The text of a key: a number as a number, every other kind as the text a person reads. */
    private String groupKey(GroupPlan.PlanKey key) {
        Source source = key.source();
        String expression = expression(source);
        Grain grain = key.grain();
        return switch (source.kind()) {
            case TEXT -> expression;
            case NUMBER -> source instanceof Slot ? "cast(" + expression + " as numeric)" : expression;
            case UUID, BOOLEAN -> "cast(" + expression + " as text)";
            case DATE -> "to_char(" + expression + ", '" + dayFormat(grain) + "')";
            case TIMESTAMP -> "to_char(" + expression + " at time zone 'UTC', '"
                    + (grain == null ? "YYYY-MM-DD\"T\"HH24:MI:SS.US\"Z\"" : dayFormat(grain)) + "')";
        };
    }

    private static String dayFormat(Grain grain) {
        if (grain == null) {
            return "YYYY-MM-DD";
        }
        return switch (grain) {
            case DAY -> "YYYY-MM-DD";
            case MONTH -> "YYYY-MM";
            case YEAR -> "YYYY";
        };
    }

    /** The text of a total. A sum, a smallest and a largest are exact (read from the record's values). */
    private String groupTotal(GroupPlan.PlanTotal total) {
        if (total.aggregate() == Aggregate.COUNT) {
            return "count(*)";
        }
        String expression = expression(total.source());
        return switch (total.aggregate()) {
            case SUM -> "sum(" + expression + ")";
            case AVERAGE -> "round(avg(" + expression + "), 10)";
            case SMALLEST -> "min(" + expression + ")";
            case LARGEST -> "max(" + expression + ")";
            case COUNT_DISTINCT -> "count(distinct " + expression + ")";
            case COUNT -> "count(*)";
        };
    }

    /**
     * The groups after the one the previous page ended with, in the order of the terms, a missing value last: for each
     * term, "the terms before it are the same and it comes later". A term with no value in the last group has nothing
     * after it, and one with no value is compared as such.
     */
    private String groupAfter(GroupPlan plan) {
        List<String> terms = new ArrayList<>();
        for (int index = 0; index < plan.order().size(); index++) {
            if (plan.after().get(index) == null) {
                continue;
            }
            List<String> parts = new ArrayList<>();
            for (int before = 0; before < index; before++) {
                parts.add(groupSame(plan, before));
            }
            GroupPlan.PlanOrder term = plan.order().get(index);
            String column = "g." + (term.total() ? "t" : "k") + term.index();
            params.put("c" + index, plan.after().get(index));
            parts.add("(" + column + (term.descending() ? " < " : " > ") + "cast(:c" + index + " as "
                    + groupType(plan, term) + ") or " + column + " is null)");
            terms.add("(" + String.join(" and ", parts) + ")");
        }
        return "where " + (terms.isEmpty() ? "false" : "(" + String.join(" or ", terms) + ")");
    }

    private String groupSame(GroupPlan plan, int index) {
        GroupPlan.PlanOrder term = plan.order().get(index);
        String column = "g." + (term.total() ? "t" : "k") + term.index();
        String value = plan.after().get(index);
        if (value == null) {
            return column + " is null";
        }
        params.put("c" + index, value);
        return column + " = cast(:c" + index + " as " + groupType(plan, term) + ")";
    }

    /** What a term holds: a number for a total and for a number key, text for every other key. */
    private static String groupType(GroupPlan plan, GroupPlan.PlanOrder term) {
        if (term.total()) {
            return "numeric";
        }
        return plan.keys().get(term.index()).source().kind() == ValueKind.NUMBER ? "numeric" : "text";
    }

    // ---- the filter ----

    private String node(Node node) {
        return switch (node) {
            case Group group -> group.items().stream().map(this::node)
                    .collect(Collectors.joining(group.all() ? " and " : " or ", "(", ")"));
            case Test test -> test(test);
            case OwnedByAny owned -> "owner_id = any(" + identifiers(owned.owners()) + ")";
            case SharedWithAny shared -> shared(shared);
            case LinkedTo linked -> linked(linked);
            case LinkedWhere parent -> linkedWhere(parent);
            case NoRecords none -> "false";
        };
    }

    /**
     * The identifiers of the shared records are read once per statement and compared with the index on the identifier,
     * so this condition can be combined with the owner condition as two index scans. A share matches on its kind and
     * its identifier together (ADR-0185): one branch for each kind the member has, each with its identifiers. The
     * first test on the identifier alone repeats the branches in a form the index on the identifier can serve; the
     * identifiers of users, groups and roles never collide, so it removes no row the branches would keep.
     */
    private String shared(SharedWithAny shared) {
        Map<String, List<UUID>> byType = new LinkedHashMap<>();
        for (QueryPlan.ShareGrantee grantee : shared.grantees()) {
            byType.computeIfAbsent(grantee.type(), type -> new ArrayList<>()).add(grantee.id());
        }
        List<UUID> everyone = shared.grantees().stream().map(QueryPlan.ShareGrantee::id).distinct().toList();
        StringBuilder branches = new StringBuilder();
        byType.forEach((type, ids) -> {
            if (branches.length() > 0) {
                branches.append(" or ");
            }
            branches.append("(s.grantee_type = :").append(bindValue(type)).append(" and s.grantee_id = any(")
                    .append(identifiers(ids)).append("))");
        });
        return "id = any(array(select s.record_id from record_share s "
                + "where s.tenant_id = :tenant and s.object_api_name = :" + objectParameter
                + " and s.deleted_at is null "
                + "and s.grantee_id = any(" + identifiers(everyone) + ") and (" + branches + ") "
                + "and s.access_level >= :" + bindValue(shared.level()) + "))";
    }

    /** The same shape as the share condition: the pointing records are read once, by the index on the target. */
    private String linked(LinkedTo linked) {
        return "id = any(array(select l.source_record from record_link l "
                + "where l.tenant_id = :tenant and l.target_record = any(" + identifiers(linked.targets()) + ") "
                + "and l.source_object = :" + objectParameter + " and l.field_api_name = :" + bindValue(linked.field())
                + " and l.deleted_at is null))";
    }

    /**
     * The records whose link points at a record that meets a condition: the pointed records are read once by their own
     * condition, then the pointers at them by the index on the target. Inside the inner question an unqualified column
     * is the pointed record's.
     */
    private String linkedWhere(LinkedWhere parent) {
        String child = objectParameter;
        String pointed = bindValue(parent.objectApiName());
        objectParameter = pointed;
        String condition = node(parent.where());
        objectParameter = child;
        return "id = any(array(select l.source_record from record_link l "
                + "where l.tenant_id = :tenant and l.source_object = :" + child + " and l.field_api_name = :"
                + bindValue(parent.field()) + " and l.deleted_at is null and l.target_record = any(array("
                + "select id from object_record where tenant_id = :tenant and object_api_name = :" + pointed
                + " and deleted_at is null and " + condition + "))))";
    }

    private String test(Test test) {
        Source source = test.source();
        if (source instanceof Slot slot && slot.kind() == ValueKind.NUMBER) {
            return numberInSlot(slot, test);
        }
        String expression = expression(source);
        List<String> values = test.values().stream().map(value -> cast(source, bind(value))).toList();
        return switch (test.compare()) {
            case EQ -> expression + " = " + values.get(0);
            case NE -> expression + " <> " + values.get(0);
            case GT -> expression + " > " + values.get(0);
            case GTE -> expression + " >= " + values.get(0);
            case LT -> expression + " < " + values.get(0);
            case LTE -> expression + " <= " + values.get(0);
            case BETWEEN -> expression + " between " + values.get(0) + " and " + values.get(1);
            case IN -> expression + " in (" + String.join(", ", values) + ")";
            case IS_EMPTY -> expression + " is null";
            case IS_NOT_EMPTY -> expression + " is not null";
            case STARTS_WITH -> "starts_with(" + expression + ", " + values.get(0) + ")";
            case CONTAINS -> "position(" + values.get(0) + " in " + expression + ") > 0";
        };
    }

    /**
     * A number held in a slot: the slot (double precision) narrows with the index, using the wider comparison that no
     * rounding can make miss a record (conversion to double precision never reverses the order of two numbers), and
     * the exact value in the record has the last word.
     */
    private String numberInSlot(Slot slot, Test test) {
        String column = slot.column();
        // The slot alone answers these, so no parameter for the payload is registered (nothing would use it).
        if (test.compare() == Compare.IS_EMPTY) {
            return column + " is null";
        }
        if (test.compare() == Compare.IS_NOT_EMPTY) {
            return column + " is not null";
        }
        String exact = expression(new Payload(slot.field(), ValueKind.NUMBER));
        List<String> names = test.values().stream().map(this::bind).toList();
        List<String> doubles = names.stream().map(name -> "cast(cast(:" + name + " as numeric) as double precision)")
                .toList();
        List<String> numerics = names.stream().map(name -> "cast(:" + name + " as numeric)").toList();
        return switch (test.compare()) {
            case EQ -> "(" + column + " = " + doubles.get(0) + " and " + exact + " = " + numerics.get(0) + ")";
            case NE -> exact + " <> " + numerics.get(0);
            // Rounding to double precision never reverses the order of two numbers, so a copy strictly beyond the
            // double of a bound is certainly beyond the bound itself; only a copy equal to it needs the exact value.
            case GT -> "(" + column + " >= " + doubles.get(0) + " and (" + column + " > " + doubles.get(0) + " or "
                    + exact + " > " + numerics.get(0) + "))";
            case GTE -> "(" + column + " >= " + doubles.get(0) + " and (" + column + " > " + doubles.get(0) + " or "
                    + exact + " >= " + numerics.get(0) + "))";
            case LT -> "(" + column + " <= " + doubles.get(0) + " and (" + column + " < " + doubles.get(0) + " or "
                    + exact + " < " + numerics.get(0) + "))";
            case LTE -> "(" + column + " <= " + doubles.get(0) + " and (" + column + " < " + doubles.get(0) + " or "
                    + exact + " <= " + numerics.get(0) + "))";
            case BETWEEN -> "(" + column + " between " + doubles.get(0) + " and " + doubles.get(1) + " and ("
                    + column + " > " + doubles.get(0) + " and " + column + " < " + doubles.get(1) + " or " + exact
                    + " between " + numerics.get(0) + " and " + numerics.get(1) + "))";
            case IN -> "(" + column + " in (" + String.join(", ", doubles) + ") and " + exact + " in ("
                    + String.join(", ", numerics) + "))";
            case IS_EMPTY -> column + " is null";
            case IS_NOT_EMPTY -> column + " is not null";
            case STARTS_WITH, CONTAINS -> throw new IllegalStateException("a number is not searched as text");
        };
    }

    // ---- sources and values ----

    /** The SQL value of a source: a slot column, a system column, or the value computed from the record's values. */
    private String expression(Source source) {
        return switch (source) {
            case Slot slot -> slot.column();
            case Column column -> switch (column.column()) {
                case ID -> "id";
                case OWNER -> "owner_id";
                case CREATED_AT -> "created_at";
                case CREATED_BY -> "created_by";
                case UPDATED_AT -> "updated_at";
                case UPDATED_BY -> "updated_by";
            };
            case Payload payload -> fromPayload(payload.field(), payload.kind());
        };
    }

    /** A field's value out of the record's values: null when there is none or it is not of the field's kind. */
    private String fromPayload(String field, ValueKind kind) {
        String name = fieldParams.computeIfAbsent(field, key -> {
            String parameter = "f" + fieldParams.size();
            params.put(parameter, key);
            return parameter;
        });
        String text = "(payload ->> cast(:" + name + " as text))";
        return switch (kind) {
            case TEXT -> text;
            case NUMBER -> guarded(text, "numeric", "numeric");
            case DATE -> guarded(text, "date", "date");
            case TIMESTAMP -> guarded(text, "timestamptz", "timestamptz");
            case UUID -> guarded(text, "uuid", "uuid");
            case BOOLEAN -> guarded(text, "boolean", "boolean");
        };
    }

    private static String guarded(String text, String type, String cast) {
        return "case when pg_input_is_valid(" + text + ", '" + type + "') then cast(" + text + " as " + cast + ") end";
    }

    /** A value parameter converted to the type the source holds. */
    private static String cast(Source source, String parameter) {
        return switch (source.kind()) {
            case TEXT -> "cast(:" + parameter + " as text)";
            case NUMBER -> source instanceof Slot
                    ? "cast(cast(:" + parameter + " as numeric) as double precision)"
                    : "cast(:" + parameter + " as numeric)";
            case DATE -> "cast(:" + parameter + " as date)";
            case TIMESTAMP -> "cast(:" + parameter + " as timestamptz)";
            case UUID -> "cast(:" + parameter + " as uuid)";
            case BOOLEAN -> "cast(:" + parameter + " as boolean)";
        };
    }

    private String bind(String value) {
        return bindValue(value);
    }

    private String bindValue(Object value) {
        String name = "p" + counter++;
        params.put(name, value);
        return name;
    }

    /**
     * A set of identifiers as one parameter: the text of the identifiers, converted to an array in the statement. A
     * placeholder for each would stop at the protocol's limit of parameters and give every size its own plan.
     */
    private String identifiers(java.util.List<UUID> ids) {
        String joined = ids.stream().map(UUID::toString).collect(Collectors.joining(","));
        return "cast(string_to_array(:" + bindValue(joined) + ", ',') as uuid[])";
    }

    // ---- order and keyset ----

    private String sortSelect(List<SortKey> keys) {
        StringBuilder select = new StringBuilder();
        for (int index = 0; index < keys.size(); index++) {
            select.append(", cast(").append(expression(keys.get(index).source())).append(" as text) as sort_")
                    .append(index);
        }
        return select.toString();
    }

    private List<Phase> phases(List<SortKey> keys, After after) {
        if (keys.isEmpty()) {
            if (after == null) {
                return List.of(new Phase("true", "id"));
            }
            params.put("aid", after.id());
            return List.of(new Phase("id > :aid", "id"));
        }
        boolean descending = keys.get(keys.size() - 1).descending();
        String direction = descending ? " desc" : "";
        List<String> expressions = keys.stream().map(key -> expression(key.source())).toList();
        if (after != null) {
            params.put("aid", after.id());
            for (int index = 0; index < keys.size(); index++) {
                String value = after.values().get(index);
                if (value != null) {
                    String name = "a" + index;
                    params.put(name, value);
                }
            }
        }
        List<Phase> phases = new ArrayList<>();
        boolean inValues = after == null || after.values().get(0) != null;
        if (inValues) {
            String where = expressions.get(0) + " is not null";
            if (after != null) {
                where += " and (" + afterFirst(keys, expressions, after, descending) + ")";
            }
            phases.add(new Phase(where, order(keys, expressions, 0, direction, false)));
        }
        String where = expressions.get(0) + " is null";
        if (after != null && after.values().get(0) == null) {
            where += " and (" + rest(keys, expressions, after, 1, descending) + ")";
        }
        phases.add(new Phase(where, order(keys, expressions, 1, direction, true)));
        return phases;
    }

    /** The order from key {@code from}: records without a value come last, then the identifier. */
    private static String order(List<SortKey> keys, List<String> expressions, int from, String idDirection,
            boolean nullsLastOnFirst) {
        List<String> parts = new ArrayList<>();
        for (int index = from; index < keys.size(); index++) {
            boolean first = index == from;
            parts.add(expressions.get(index) + (keys.get(index).descending() ? " desc" : "")
                    + (first && !nullsLastOnFirst && from == 0 ? "" : " nulls last"));
        }
        parts.add("id" + idDirection);
        return String.join(", ", parts);
    }

    /** After the cursor, among records that have a value in the first key. */
    private String afterFirst(List<SortKey> keys, List<String> expressions, After after, boolean idDescending) {
        String first = expressions.get(0);
        String op = keys.get(0).descending() ? "<" : ">";
        String value = cast(keys.get(0).source(), "a0");
        if (keys.size() == 1) {
            // One key: a comparison of the pair (value, identifier) is the same condition, and unlike the long form
            // the database can use it to start the index scan at the cursor instead of reading up to it.
            return "(" + first + ", id) " + op + " (" + value + ", :aid)";
        }
        return first + " " + op + " " + value + " or (" + first + " = " + value + " and "
                + rest(keys, expressions, after, 1, idDescending) + ")";
    }

    /** After the cursor from key {@code index} on: the later keys, then the identifier. */
    private String rest(List<SortKey> keys, List<String> expressions, After after, int index,
            boolean idDescending) {
        if (index == keys.size()) {
            return "id " + (idDescending ? "<" : ">") + " :aid";
        }
        String expression = expressions.get(index);
        String value = after.values().get(index);
        String later;
        String same;
        if (value == null) {
            later = "false";
            same = expression + " is null";
        } else {
            String cast = cast(keys.get(index).source(), "a" + index);
            later = "(" + expression + (keys.get(index).descending() ? " < " : " > ") + cast + " or " + expression
                    + " is null)";
            same = expression + " = " + cast;
        }
        return "(" + later + " or (" + same + " and " + rest(keys, expressions, after, index + 1, idDescending) + "))";
    }
}
