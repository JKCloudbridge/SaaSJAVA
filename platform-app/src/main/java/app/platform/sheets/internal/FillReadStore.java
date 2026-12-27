package app.platform.sheets.internal;

import app.platform.tenant.TenantContexts;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The values a fill-in kept from a cell of another template (X1, ADR-0322, V111): the only class that names the table.
 * Every statement is a constant with parameters, the organization is a parameter in addition to the forced row level
 * security, and nothing here decides what a person may see or write: {@link FillReads} does, and the database refuses
 * a write outside the window of a save (the guard of V111). Nothing here is logged: a value is the organization's.
 */
@Repository
class FillReadStore {

    /** What became of a reference. */
    enum State {
        /** A value is kept. */
        KEPT,
        /** The source was found and its cell holds nothing. */
        EMPTY,
        /** No fill-in could be read: there is none yet, or the person may not read it. One state, one sentence. */
        CANNOT_READ,
        /** The cell is no longer in the Revision in use of its template. */
        GONE,
        /** The two templates keep their financial years from different months. */
        YEAR_MISMATCH
    }

    /** The kind of a kept value, which is the column of the table that holds it. */
    enum Kind {
        TEXT, NUMBER, BOOLEAN, ERROR
    }

    /**
     * One kept reference. Everything in it is the organization's, so it prints as a marker.
     *
     * @param sheetKey the sheet whose formula holds the reference
     * @param node the formula
     * @param ordinal the position of the reference in the formula
     * @param sourceOwner the owner the reference names
     * @param state what became of it
     * @param sourceFillObject the object of the fill-in it was read from, or null
     * @param sourceFillId the fill-in it was read from, or null
     * @param sourceVersionNo the version that fill-in is pinned to, or null
     * @param sourceStatus its status when read, or null
     * @param sourcePeriod its period when read, or null
     * @param sourceCount for a year total, how many months had a value, else null
     * @param kind the kind of the value, or null when there is none
     * @param text the value of TEXT
     * @param number the value of NUMBER
     * @param flag the value of BOOLEAN
     * @param error the code of ERROR
     * @param readAt when it was read
     */
    record Kept(String sheetKey, String node, int ordinal, UUID sourceOwner, State state, String sourceFillObject,
            UUID sourceFillId, Integer sourceVersionNo, String sourceStatus, String sourcePeriod,
            Integer sourceCount, Kind kind, String text, BigDecimal number, Boolean flag, String error,
            Instant readAt) {

        /** The same reference with no value and this state. */
        static Kept without(String sheetKey, String node, int ordinal, UUID sourceOwner, State state) {
            return new Kept(sheetKey, node, ordinal, sourceOwner, state, null, null, null, null, null, null, null,
                    null, null, null, null, null);
        }

        /** The name the calculator knows this value by, in its sheet. */
        String calculatorKey() {
            return SheetCalculator.externalKey(node, ordinal);
        }

        @Override
        public String toString() {
            return "Kept[redacted]";
        }
    }

    private static final String COLUMNS = "sheet_key, node, ordinal, source_owner_id, state, source_fill_object, "
            + "source_fill_id, source_version_no, source_status, source_period, source_count, kind, text_value, "
            + "number_value, boolean_value, error_code, read_at";

    static final String LIVE_ROWS = "deleted_at is null";

    static final String FIND = "select " + COLUMNS + " from sheet_fill_read where tenant_id = :tenant "
            + "and fill_object = :object and fill_id = :fill and " + LIVE_ROWS + " order by sheet_key, node, ordinal";

    static final String UPSERT = "insert into sheet_fill_read (tenant_id, fill_object, fill_id, sheet_key, node, "
            + "ordinal, source_owner_id, state, source_fill_object, source_fill_id, source_version_no, source_status, "
            + "source_period, source_count, kind, text_value, number_value, boolean_value, error_code, read_by, "
            + "created_by, updated_by) values (:tenant, :object, :fill, :sheet, :node, :ordinal, :owner, :state, "
            + ":sourceObject, :sourceFill, :sourceVersion, :sourceStatus, :sourcePeriod, :sourceCount, :kind, :text, "
            + ":number, :flag, :error, :actor, :actor, :actor) "
            + "on conflict (tenant_id, fill_object, fill_id, sheet_key, node, ordinal) where deleted_at is null "
            + "do update set state = excluded.state, source_fill_object = excluded.source_fill_object, "
            + "source_fill_id = excluded.source_fill_id, source_version_no = excluded.source_version_no, "
            + "source_status = excluded.source_status, source_period = excluded.source_period, "
            + "source_count = excluded.source_count, kind = excluded.kind, text_value = excluded.text_value, "
            + "number_value = excluded.number_value, boolean_value = excluded.boolean_value, "
            + "error_code = excluded.error_code, read_at = now(), read_by = excluded.read_by, "
            + "updated_by = excluded.updated_by, version = sheet_fill_read.version + 1";

    static final String COUNT = "select count(*) from sheet_fill_read where tenant_id = :tenant "
            + "and fill_object = :object and fill_id = :fill and " + LIVE_ROWS;

    private final JdbcClient jdbc;
    private final TenantContexts contexts;

    FillReadStore(JdbcClient jdbc, TenantContexts contexts) {
        this.jdbc = jdbc;
        this.contexts = contexts;
    }

    /** Every kept value of a fill-in. */
    List<Kept> find(String fillObject, UUID fill) {
        return jdbc.sql(FIND).param("tenant", tenant()).param("object", fillObject).param("fill", fill)
                .query((rs, row) -> new Kept(rs.getString("sheet_key"), rs.getString("node"), rs.getInt("ordinal"),
                        rs.getObject("source_owner_id", UUID.class), State.valueOf(rs.getString("state")),
                        rs.getString("source_fill_object"), rs.getObject("source_fill_id", UUID.class),
                        (Integer) rs.getObject("source_version_no"), rs.getString("source_status"),
                        rs.getString("source_period"), (Integer) rs.getObject("source_count"),
                        rs.getString("kind") == null ? null : Kind.valueOf(rs.getString("kind")),
                        rs.getString("text_value"), rs.getBigDecimal("number_value"),
                        (Boolean) rs.getObject("boolean_value"), rs.getString("error_code"),
                        rs.getObject("read_at", OffsetDateTime.class).toInstant()))
                .list();
    }

    /** How many values a fill-in keeps (a test asks; it reads no value). */
    long count(String fillObject, UUID fill) {
        return jdbc.sql(COUNT).param("tenant", tenant()).param("object", fillObject).param("fill", fill)
                .query(Long.class).single();
    }

    /**
     * Keeps these values for the fill-in, replacing what each reference held, in the caller's transaction. The window
     * of the guard is opened for the statements and closed again, so nothing else in the transaction can write.
     */
    void keep(String fillObject, UUID fill, List<Kept> values, UUID actor) {
        if (values.isEmpty()) {
            return;
        }
        jdbc.sql("select set_config('platform.fill_reads', 'on', true)").query().listOfRows();
        try {
            for (Kept one : values) {
                jdbc.sql(UPSERT).param("tenant", tenant()).param("object", fillObject).param("fill", fill)
                        .param("sheet", one.sheetKey()).param("node", one.node()).param("ordinal", one.ordinal())
                        .param("owner", one.sourceOwner()).param("state", one.state().name())
                        .param("sourceObject", one.sourceFillObject()).param("sourceFill", one.sourceFillId())
                        .param("sourceVersion", one.sourceVersionNo(), java.sql.Types.INTEGER)
                        .param("sourceStatus", one.sourceStatus()).param("sourcePeriod", one.sourcePeriod())
                        .param("sourceCount", one.sourceCount(), java.sql.Types.SMALLINT)
                        .param("kind", one.kind() == null ? null : one.kind().name())
                        .param("text", one.text()).param("number", one.number(), java.sql.Types.NUMERIC)
                        .param("flag", one.flag(), java.sql.Types.BOOLEAN).param("error", one.error())
                        .param("actor", actor).update();
            }
        } finally {
            jdbc.sql("select set_config('platform.fill_reads', 'off', true)").query().listOfRows();
        }
    }

    private UUID tenant() {
        return contexts.require().tenantId().value();
    }
}
