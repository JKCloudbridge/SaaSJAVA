package app.platform.inspection.internal;

import app.platform.tenant.TenantContexts;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The context rows of the templates (L1, ADR-0306): one row for each template that has a context of its own. Only this
 * class names {@code inspection_template_context} (a test scans the sources). Every statement is a constant with
 * parameters. The database refuses a write that does not raise the transaction setting, which only the two writes here
 * do, and a row that is locked (the first fill-in was started) never changes again, so who may ask for a change is
 * decided by {@link TemplateContexts}, and what is fixed is fixed here whatever the caller believed.
 */
@Repository
class TemplateContextStore {

    /**
     * What the table holds for one template.
     *
     * @param context the dimension and the grain
     * @param locked whether the first fill-in was started, so the row never changes
     */
    record Row(TemplateContext context, boolean locked) {
    }

    private static final String COLUMNS = "dimension, grain, locked_at is not null as locked";

    private final JdbcClient jdbc;
    private final TenantContexts contexts;

    TemplateContextStore(JdbcClient jdbc, TenantContexts contexts) {
        this.jdbc = jdbc;
        this.contexts = contexts;
    }

    /** The row of the template, or empty when it has none (it then has the default of its application). */
    Optional<Row> find(UUID templateId) {
        return jdbc.sql("select " + COLUMNS + " from inspection_template_context where tenant_id = :tenant "
                        + "and template_id = :template and deleted_at is null")
                .param("tenant", tenant()).param("template", templateId).query(TemplateContextStore::map).optional();
    }

    /**
     * Writes the author's choice. The statement changes nothing when the row is locked: it answers false, so a choice
     * made while a first fill-in is being started is refused, never half applied.
     *
     * @return whether the choice was written
     */
    boolean set(UUID templateId, TemplateContext context, UUID actor) {
        return jdbc.sql("with allowed as (select set_config('platform.template_context_write', 'on', true)) "
                        + "insert into inspection_template_context (tenant_id, template_id, dimension, grain, "
                        + "created_by, updated_by) select :tenant, :template, :dimension, :grain, :actor, :actor "
                        + "from allowed on conflict (tenant_id, template_id) where deleted_at is null "
                        + "do update set dimension = excluded.dimension, grain = excluded.grain, "
                        + "version = inspection_template_context.version + 1, updated_by = :actor "
                        + "where inspection_template_context.locked_at is null")
                .param("tenant", tenant()).param("template", templateId)
                .param("dimension", context.dimension().name()).param("grain", context.grain().name())
                .param("actor", actor).update() > 0;
    }

    /**
     * Fixes the context of the template, in the transaction that starts its first fill-in, and answers what is fixed:
     * the row when there is one (an author's choice that arrived a moment ago wins over the default the caller
     * computed), else the default the caller computed. A row that is locked already is read, not written.
     */
    TemplateContext lock(UUID templateId, TemplateContext fallback, UUID actor) {
        Optional<TemplateContext> locked = jdbc.sql("with allowed as (select set_config("
                        + "'platform.template_context_write', 'on', true)) "
                        + "insert into inspection_template_context (tenant_id, template_id, dimension, grain, "
                        + "locked_at, created_by, updated_by) select :tenant, :template, :dimension, :grain, now(), "
                        + ":actor, :actor from allowed on conflict (tenant_id, template_id) where deleted_at is null "
                        + "do update set locked_at = now(), version = inspection_template_context.version + 1, "
                        + "updated_by = :actor where inspection_template_context.locked_at is null "
                        + "returning " + COLUMNS)
                .param("tenant", tenant()).param("template", templateId)
                .param("dimension", fallback.dimension().name()).param("grain", fallback.grain().name())
                .param("actor", actor).query(TemplateContextStore::map).optional().map(Row::context);
        return locked.orElseGet(() -> find(templateId).map(Row::context).orElse(fallback));
    }

    private static Row map(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        TemplateContext context = TemplateContext.of(rs.getString("dimension"), rs.getString("grain"))
                .orElse(TemplateContext.NONE);
        return new Row(context, rs.getBoolean("locked"));
    }

    private UUID tenant() {
        return contexts.require().tenantId().value();
    }
}
