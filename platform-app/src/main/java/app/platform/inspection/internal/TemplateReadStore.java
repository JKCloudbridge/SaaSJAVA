package app.platform.inspection.internal;

import app.platform.sheets.SheetLifecycle.CellRead;
import app.platform.tenant.TenantContexts;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The cells of other templates that the Revision in use of a template reads (X1, ADR-0322, V112): the only class that
 * names the table. Every statement is a constant with parameters. The database refuses a write that does not raise the
 * transaction setting, which only the two writing methods do, and never deletes: a read ends, and is kept. Identifiers
 * only; nothing here is a value.
 */
@Repository
class TemplateReadStore {

    /** One template reading another: a reader and a source. */
    record Edge(UUID reader, UUID source) {
    }

    private final JdbcClient jdbc;
    private final TenantContexts contexts;

    TemplateReadStore(JdbcClient jdbc, TenantContexts contexts) {
        this.jdbc = jdbc;
        this.contexts = contexts;
    }

    /**
     * Takes the lock of the whole graph of the organization, held until the transaction ends, so that two publishes
     * cannot each pass the check and together close a loop.
     */
    void lockGraph() {
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended('template-read-graph:' || cast(:tenant as text), 0))")
                .param("tenant", tenant()).query().listOfRows();
    }

    /** Every pair of templates where one reads the other in a Revision in use. */
    List<Edge> live() {
        return jdbc.sql("select distinct reader_id, source_id from inspection_template_read "
                        + "where tenant_id = :tenant and deleted_at is null")
                .param("tenant", tenant())
                .query((rs, row) -> new Edge(rs.getObject("reader_id", UUID.class),
                        rs.getObject("source_id", UUID.class))).list();
    }

    /** How many templates read one of these cells (a publish that removes it says so). */
    int readersOf(UUID source, String sheetKey, String row, String column, UUID except) {
        return jdbc.sql("select count(distinct reader_id) from inspection_template_read where tenant_id = :tenant "
                        + "and source_id = :source and sheet_key = :sheet and row_id = :row and column_id = :column "
                        + "and reader_id <> :except and deleted_at is null")
                .param("tenant", tenant()).param("source", source).param("sheet", sheetKey).param("row", row)
                .param("column", column).param("except", except).query(Integer.class).single();
    }

    /** One cell of this template that another template reads. */
    record ReadCell(UUID reader, String sheetKey, String rowId, String columnId) {
    }

    /** Every cell of the source that a Revision in use of another template reads. */
    List<ReadCell> cellsReadOf(UUID source) {
        return jdbc.sql("select reader_id, sheet_key, row_id, column_id from inspection_template_read "
                        + "where tenant_id = :tenant and source_id = :source and deleted_at is null")
                .param("tenant", tenant()).param("source", source)
                .query((rs, row) -> new ReadCell(rs.getObject("reader_id", UUID.class), rs.getString("sheet_key"),
                        rs.getString("row_id"), rs.getString("column_id"))).list();
    }

    /** Ends what the reader read before and records what this Revision reads. */
    void replace(UUID reader, int versionNo, List<CellRead> reads, UUID actor) {
        open();
        try {
            end(reader, actor);
            for (CellRead read : reads) {
                jdbc.sql("insert into inspection_template_read (tenant_id, reader_id, reader_version_no, source_id, "
                                + "sheet_key, row_id, column_id, created_by, updated_by) values (:tenant, :reader, "
                                + ":no, :source, :sheet, :row, :column, :actor, :actor)")
                        .param("tenant", tenant()).param("reader", reader).param("no", versionNo)
                        .param("source", read.sourceOwner()).param("sheet", read.sheetKey()).param("row", read.row())
                        .param("column", read.column()).param("actor", actor).update();
            }
        } finally {
            close();
        }
    }

    /** Ends everything the reader read (it is no longer in use). */
    void release(UUID reader, UUID actor) {
        open();
        try {
            end(reader, actor);
        } finally {
            close();
        }
    }

    private void end(UUID reader, UUID actor) {
        jdbc.sql("update inspection_template_read set deleted_at = now(), deleted_by = :actor, "
                        + "updated_by = :actor, version = version + 1 where tenant_id = :tenant "
                        + "and reader_id = :reader and deleted_at is null")
                .param("tenant", tenant()).param("reader", reader).param("actor", actor).update();
    }

    private void open() {
        jdbc.sql("select set_config('platform.template_read_write', 'on', true)").query().listOfRows();
    }

    private void close() {
        jdbc.sql("select set_config('platform.template_read_write', 'off', true)").query().listOfRows();
    }

    private UUID tenant() {
        return contexts.require().tenantId().value();
    }
}
