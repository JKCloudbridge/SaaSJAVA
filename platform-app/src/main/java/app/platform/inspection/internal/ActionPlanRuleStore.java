package app.platform.inspection.internal;

import app.platform.tenant.TenantContexts;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The Action plan rule rows of the templates (L1, ADR-0306): one row for each template that chose its rule or switched
 * it off. Only this class names {@code inspection_action_plan_rule} (a test scans the sources). Every statement is a
 * constant with parameters. The database refuses a write that does not raise the transaction setting, which only
 * {@link #set} does; who may ask is decided by {@link TemplateReporting}. The label and the limit are the
 * organization's: nothing here is printed.
 */
@Repository
class ActionPlanRuleStore {

    /**
     * What the table holds for one template.
     *
     * @param enabled whether the rule is on; false is an explicit off
     * @param labelId the cell label that is the score, or null for the sheet's score marker
     * @param limit the limit in percent points, or null for the application's limit
     */
    record Row(boolean enabled, String labelId, BigDecimal limit) {

        /** Prints whether it is on only. */
        @Override
        public String toString() {
            return "Row[" + (enabled ? "on" : "off") + "]";
        }
    }

    private final JdbcClient jdbc;
    private final TenantContexts contexts;

    ActionPlanRuleStore(JdbcClient jdbc, TenantContexts contexts) {
        this.jdbc = jdbc;
        this.contexts = contexts;
    }

    /** The rule row of the template, or empty when it never chose (it then keeps the score marker). */
    Optional<Row> find(UUID templateId) {
        return jdbc.sql("select enabled, label_id, limit_value from inspection_action_plan_rule "
                        + "where tenant_id = :tenant and template_id = :template and deleted_at is null")
                .param("tenant", tenant()).param("template", templateId)
                .query((rs, row) -> new Row(rs.getBoolean("enabled"), rs.getString("label_id"),
                        rs.getBigDecimal("limit_value"))).optional();
    }

    /** Writes the rule, replacing the one the template had. One statement that also raises the setting. */
    void set(UUID templateId, Row rule, UUID actor) {
        jdbc.sql("with allowed as (select set_config('platform.action_plan_rule_write', 'on', true)) "
                        + "insert into inspection_action_plan_rule (tenant_id, template_id, enabled, label_id, "
                        + "limit_value, created_by, updated_by) select :tenant, :template, :enabled, :label, :limit, "
                        + ":actor, :actor from allowed on conflict (tenant_id, template_id) where deleted_at is null "
                        + "do update set enabled = excluded.enabled, label_id = excluded.label_id, "
                        + "limit_value = excluded.limit_value, version = inspection_action_plan_rule.version + 1, "
                        + "updated_by = :actor")
                .param("tenant", tenant()).param("template", templateId).param("enabled", rule.enabled())
                .param("label", rule.labelId()).param("limit", rule.limit()).param("actor", actor).update();
    }

    private UUID tenant() {
        return contexts.require().tenantId().value();
    }
}
