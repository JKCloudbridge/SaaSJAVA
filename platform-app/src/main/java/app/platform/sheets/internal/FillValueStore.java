package app.platform.sheets.internal;

import app.platform.sheets.FillContext;
import app.platform.sheets.internal.FillValues.Kind;
import app.platform.sheets.internal.FillValues.Value;
import app.platform.tenant.TenantContexts;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The values of the labels of fill-ins (L1, ADR-0306; the reportable columns of FF2, ADR-0193, before): the only class
 * that names the table. Every
 * statement is made of fixed fragments chosen by the kind of the column and the shape of the condition, with the
 * organization, the sheet, the column and every value as parameters; no text of a person is ever part of a statement.
 * The kind is written into the statement as a literal because the indexes are partial on it, and a parameter would keep
 * the planner from using them.
 *
 * <p>What a person may see is not decided here: a batch is only the fill-ins that hold a value, newest first.
 */
@Repository
class FillValueStore {

    /** How a condition compares, once its type is known. */
    enum Shape {
        EQUALS, ONE_OF, FROM, TO, BOTH
    }

    /**
     * What a statement must repeat of the partial index it relies on. PostgreSQL uses a partial index only when the
     * statement repeats its condition; without it the statement scans the whole table (R0, ADR-0307: about 0.9 s a save
     * at 8.9 million rows).
     */
    static final String LIVE_ROWS = "deleted_at is null";
    static final String LABELLED_ROWS = "label_id is not null";

    // The unique index sheet_fill_value_tab_cell is partial on live rows, so the statement says so.
    static final String DELETE = "delete from sheet_fill_value where tenant_id = :tenant "
            + "and fill_object = :object and fill_id = :fill and " + LIVE_ROWS;

    // One round trip for all the rows of a save: the values travel as parallel arrays and are typed in the database.
    private static final String INSERT = "insert into sheet_fill_value (tenant_id, fill_object, fill_id, "
            + "owner_object, owner_id, version_no, sheet_key, row_id, column_id, kind, text_value, number_value, "
            + "date_value, boolean_value, label_id, part, period, point_name, context_dimension, context_period, "
            + "period_start_month, created_by, updated_by) select :tenant, :object, :fill, :ownerObject, :owner, :no, v.sheet_key, "
            + "v.row_id, v.column_id, v.kind, v.text_value, cast(v.number_value as numeric), "
            + "cast(v.date_value as date), cast(v.boolean_value as boolean), v.label_id, v.part, "
            + "cast(v.period as date), v.point_name, :dimension, :contextPeriod, :startMonth, :actor, :actor "
            + "from unnest(cast(:sheets as text[]), cast(:rows as text[]), cast(:columns as text[]), "
            + "cast(:kinds as text[]), cast(:texts as text[]), cast(:numbers as text[]), cast(:dates as text[]), "
            + "cast(:flags as text[]), cast(:labels as text[]), cast(:parts as text[]), "
            + "cast(:periods as text[]), cast(:points as text[])) as v(sheet_key, row_id, column_id, kind, "
            + "text_value, number_value, date_value, boolean_value, label_id, part, period, point_name)";

    static final String COUNT = "select count(*) from sheet_fill_value where tenant_id = :tenant "
            + "and fill_object = :object and fill_id = :fill and " + LIVE_ROWS;

    private final JdbcClient jdbc;
    private final TenantContexts contexts;

    FillValueStore(JdbcClient jdbc, TenantContexts contexts) {
        this.jdbc = jdbc;
        this.contexts = contexts;
    }

    /**
     * Replaces the values of one fill-in by these, in the caller's transaction (none removes them). The old copy is
     * deleted as a whole and the new one inserted, so the copy is never a mixture of two saves. The context of the
     * fill-in is written on every row, so a total by dimension and period needs no join.
     */
    void replace(String fillObject, UUID fill, String ownerObject, UUID owner, int versionNo, List<Value> values,
            FillContext context, UUID actor) {
        jdbc.sql(DELETE).param("tenant", tenant()).param("object", fillObject).param("fill", fill).update();
        if (values.isEmpty()) {
            return;
        }
        List<String> sheets = new ArrayList<>(values.size());
        List<String> rows = new ArrayList<>(values.size());
        List<String> columns = new ArrayList<>(values.size());
        List<String> kinds = new ArrayList<>(values.size());
        List<String> texts = new ArrayList<>(values.size());
        List<String> numbers = new ArrayList<>(values.size());
        List<String> dates = new ArrayList<>(values.size());
        List<String> flags = new ArrayList<>(values.size());
        List<String> labels = new ArrayList<>(values.size());
        List<String> parts = new ArrayList<>(values.size());
        List<String> periods = new ArrayList<>(values.size());
        List<String> points = new ArrayList<>(values.size());
        for (Value value : values) {
            labels.add(value.labelId());
            parts.add(value.part().name());
            periods.add(value.period() == null ? null : value.period().toString());
            points.add(value.point());
            sheets.add(value.sheetKey());
            rows.add(value.rowId());
            columns.add(value.columnId());
            kinds.add(value.kind().name());
            texts.add(value.text());
            numbers.add(value.number() == null ? null : value.number().toPlainString());
            dates.add(value.date() == null ? null : value.date().toString());
            flags.add(value.flag() == null ? null : value.flag().toString());
        }
        jdbc.sql(INSERT).param("tenant", tenant()).param("object", fillObject).param("fill", fill)
                .param("ownerObject", ownerObject).param("owner", owner).param("no", versionNo)
                .param("sheets", array(sheets)).param("rows", array(rows)).param("columns", array(columns))
                .param("kinds", array(kinds)).param("texts", array(texts)).param("numbers", array(numbers))
                .param("dates", array(dates)).param("flags", array(flags)).param("labels", array(labels))
                .param("parts", array(parts)).param("periods", array(periods)).param("points", array(points))
                .param("dimension", context.dimension()).param("contextPeriod", context.period())
                .param("startMonth", context.periodStartMonth(), java.sql.Types.SMALLINT)
                .param("actor", actor).update();
    }

    /** How many values are kept for a fill-in (a test and the archive's check; reads no value). */
    long count(String fillObject, UUID fill) {
        return jdbc.sql(COUNT).param("tenant", tenant()).param("object", fillObject).param("fill", fill)
                .query(Long.class).single();
    }

    /**
     * The fill-ins of one sheet version that hold a value meeting the condition in the column, newest first, each once,
     * after the given one.
     *
     * @param shape how the condition compares
     * @param first the value of EQUALS, the lower bound of FROM or BOTH, or null
     * @param many the values of ONE_OF, or empty
     * @param last the upper bound of TO or BOTH, or null
     * @param after the last header of the previous batch, or null
     */
    List<UUID> find(String fillObject, String ownerObject, UUID owner, int versionNo, String sheetKey,
            String columnId, Kind kind, Shape shape, String first, List<String> many, String last, UUID after,
            int limit) {
        JdbcClient.StatementSpec spec = jdbc.sql(sql(kind, shape, after != null)).param("tenant", tenant())
                .param("object", fillObject).param("ownerObject", ownerObject).param("owner", owner)
                .param("no", versionNo).param("sheet", sheetKey).param("column", columnId).param("limit", limit);
        switch (shape) {
            case EQUALS -> spec = spec.param("v", first);
            case ONE_OF -> spec = spec.param("vs", array(many));
            case FROM -> spec = spec.param("lo", first);
            case TO -> spec = spec.param("hi", last);
            case BOTH -> spec = spec.param("lo", first).param("hi", last);
            default -> throw new IllegalArgumentException("Unknown shape");
        }
        if (after != null) {
            spec = spec.param("after", after);
        }
        return spec.query(UUID.class).list();
    }

    // ---- the statements ----

    /**
     * A statement of this class that reads or deletes rows, and the conditions of the partial indexes it relies on.
     *
     * @param name what it is
     * @param sql the statement
     * @param repeats the conditions it must repeat to be able to use those indexes
     */
    record Reading(String name, String sql, List<String> repeats) {
    }

    /** Every such statement, for the test that holds each to repeating its index conditions. */
    static List<Reading> readings() {
        List<Reading> all = new ArrayList<>();
        all.add(new Reading("delete the copy of a fill-in", DELETE, List.of(LIVE_ROWS)));
        all.add(new Reading("count the copy of a fill-in", COUNT, List.of(LIVE_ROWS)));
        for (Kind kind : Kind.values()) {
            for (Shape shape : Shape.values()) {
                for (boolean after : new boolean[] {false, true}) {
                    all.add(new Reading("find " + kind + " " + shape + (after ? " after" : ""),
                            sql(kind, shape, after), List.of(LABELLED_ROWS, "kind = '" + kind.name() + "'")));
                }
            }
        }
        return all;
    }

    static String sql(Kind kind, Shape shape, boolean after) {
        return "select fill_id from sheet_fill_value where tenant_id = :tenant and fill_object = :object "
                + "and owner_object = :ownerObject and owner_id = :owner and version_no = :no "
                + "and sheet_key = :sheet and column_id = :column and " + LABELLED_ROWS + " "
                + "and kind = '" + kind.name() + "' and "
                + predicate(kind, shape)
                + (after ? " and fill_id < :after" : "") + " group by fill_id order by fill_id desc limit :limit";
    }

    private static String predicate(Kind kind, Shape shape) {
        String column = column(kind);
        return switch (shape) {
            case EQUALS -> column + " = " + cast(kind, ":v");
            case ONE_OF -> column + " = any(" + castArray(kind, ":vs") + ")";
            case FROM -> column + " >= " + cast(kind, ":lo");
            case TO -> column + " <= " + cast(kind, ":hi");
            case BOTH -> column + " >= " + cast(kind, ":lo") + " and " + column + " <= " + cast(kind, ":hi");
            default -> throw new IllegalArgumentException("Unknown shape");
        };
    }

    private static String column(Kind kind) {
        return switch (kind) {
            case TEXT -> "text_value";
            case NUMBER -> "number_value";
            case DATE -> "date_value";
            case BOOLEAN -> "boolean_value";
            default -> throw new IllegalArgumentException("Unknown kind");
        };
    }

    private static String cast(Kind kind, String parameter) {
        return switch (kind) {
            case TEXT -> parameter;
            case NUMBER -> "cast(" + parameter + " as numeric)";
            case DATE -> "cast(" + parameter + " as date)";
            case BOOLEAN -> "cast(" + parameter + " as boolean)";
            default -> throw new IllegalArgumentException("Unknown kind");
        };
    }

    private static String castArray(Kind kind, String parameter) {
        return switch (kind) {
            case TEXT -> "cast(" + parameter + " as text[])";
            case NUMBER -> "cast(" + parameter + " as numeric[])";
            case DATE -> "cast(" + parameter + " as date[])";
            case BOOLEAN -> "cast(" + parameter + " as boolean[])";
            default -> throw new IllegalArgumentException("Unknown kind");
        };
    }

    /** A list of texts as the text of a text array: the elements are quoted and escaped, and null is NULL. */
    static String array(List<String> values) {
        StringBuilder text = new StringBuilder("{");
        boolean firstOne = true;
        for (String value : values) {
            if (!firstOne) {
                text.append(',');
            }
            firstOne = false;
            if (value == null) {
                text.append("NULL");
            } else {
                text.append('"').append(value.replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
            }
        }
        return text.append('}').toString();
    }

    private UUID tenant() {
        return contexts.require().tenantId().value();
    }
}
