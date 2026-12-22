package app.platform.inspection.internal;

import app.platform.tenant.TenantContexts;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The reporting details of the labels of a template (L1, ADR-0306): one row for each template and label. Only this
 * class names {@code inspection_label_detail} (a test scans the sources). Every statement is a constant with
 * parameters. The database refuses a write that does not raise the transaction setting, which only {@link #set} does;
 * who may ask is decided by {@link TemplateReporting}. A unit and a threshold are the organization's data: nothing
 * here is printed.
 */
@Repository
class LabelDetailStore {

    /**
     * The details of one label; every part may be empty.
     *
     * @param labelId the label
     * @param unit a short text, or null
     * @param totalBy {@code SUM}, {@code AVERAGE}, {@code MIN}, {@code MAX} or {@code LATEST}, or null
     * @param better {@code UP} or {@code DOWN}, or null
     * @param targetLabelId another label of the template, or null
     * @param thresholdLow the lower threshold of a chart's colours, or null
     * @param thresholdHigh the upper threshold, or null
     */
    record Detail(String labelId, String unit, String totalBy, String better, String targetLabelId,
            BigDecimal thresholdLow, BigDecimal thresholdHigh) {

        /** Prints the label's identifier only. */
        @Override
        public String toString() {
            return "Detail[" + labelId + "]";
        }

        /** How many of the five parts are set, for the audit. */
        int parts() {
            int count = 0;
            for (Object part : new Object[] {unit, totalBy, better, targetLabelId, thresholdLow, thresholdHigh}) {
                if (part != null) {
                    count++;
                }
            }
            return count;
        }
    }

    private final JdbcClient jdbc;
    private final TenantContexts contexts;

    LabelDetailStore(JdbcClient jdbc, TenantContexts contexts) {
        this.jdbc = jdbc;
        this.contexts = contexts;
    }

    /** The details of every label of the template that has any. */
    List<Detail> of(UUID templateId) {
        return jdbc.sql("select label_id, unit, total_by, better, target_label_id, threshold_low, threshold_high "
                        + "from inspection_label_detail where tenant_id = :tenant and template_id = :template "
                        + "and deleted_at is null order by label_id")
                .param("tenant", tenant()).param("template", templateId)
                .query((rs, row) -> new Detail(rs.getString("label_id"), rs.getString("unit"),
                        rs.getString("total_by"), rs.getString("better"), rs.getString("target_label_id"),
                        rs.getBigDecimal("threshold_low"), rs.getBigDecimal("threshold_high"))).list();
    }

    /** Writes the details of a label, replacing what it had. One statement that also raises the setting. */
    void set(UUID templateId, Detail detail, UUID actor) {
        jdbc.sql("with allowed as (select set_config('platform.label_detail_write', 'on', true)) "
                        + "insert into inspection_label_detail (tenant_id, template_id, label_id, unit, total_by, "
                        + "better, target_label_id, threshold_low, threshold_high, created_by, updated_by) "
                        + "select :tenant, :template, :label, :unit, :total, :better, :target, :low, :high, :actor, "
                        + ":actor from allowed on conflict (tenant_id, template_id, label_id) where deleted_at is null "
                        + "do update set unit = excluded.unit, total_by = excluded.total_by, "
                        + "better = excluded.better, target_label_id = excluded.target_label_id, "
                        + "threshold_low = excluded.threshold_low, threshold_high = excluded.threshold_high, "
                        + "version = inspection_label_detail.version + 1, updated_by = :actor")
                .param("tenant", tenant()).param("template", templateId).param("label", detail.labelId())
                .param("unit", detail.unit()).param("total", detail.totalBy()).param("better", detail.better())
                .param("target", detail.targetLabelId()).param("low", detail.thresholdLow())
                .param("high", detail.thresholdHigh()).param("actor", actor).update();
    }

    private UUID tenant() {
        return contexts.require().tenantId().value();
    }
}
