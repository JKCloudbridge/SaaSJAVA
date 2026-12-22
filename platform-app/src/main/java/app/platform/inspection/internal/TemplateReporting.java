package app.platform.inspection.internal;

import app.platform.data.BackgroundRecords;
import app.platform.data.DataRecord;
import app.platform.data.RecordTitles;
import app.platform.inspection.internal.TemplateAccess.Caller;
import app.platform.inspection.internal.TemplateReportingViews.ActionPlanRuleView;
import app.platform.inspection.internal.TemplateReportingViews.ChangeActionPlanRuleRequest;
import app.platform.inspection.internal.TemplateReportingViews.ChangeLabelDetailRequest;
import app.platform.inspection.internal.TemplateReportingViews.LabelDetailView;
import app.platform.inspection.internal.TemplateReportingViews.TemplateReportingView;
import app.platform.security.Decisions;
import app.platform.security.ObjectAction;
import app.platform.security.RecordRef;
import app.platform.sharedkernel.audit.AuditOutcome;
import app.platform.sharedkernel.audit.AuditRecord;
import app.platform.sharedkernel.audit.AuditRecorder;
import app.platform.sharedkernel.solution.ApplicationSettings;
import app.platform.sheets.SheetLifecycle;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What a template says about its labels for a report, and its Action plan rule (L1, ADR-0306). Both live outside the
 * Revision, so they change without a new approval, by the people who may change the template (the decision API says
 * so; no new ability). A label is one the template had in a Revision that was in use, so a detail never speaks of a
 * label that never existed, and a rule's score is a cell label of the Revision in use.
 *
 * <p><strong>The rule.</strong> A template that never chose keeps what it always had: the sheet's score marker and the
 * application's limit ({@link FillScores} reads no row). A template that chose a label and a limit is judged by them;
 * one that switched the rule off writes no score and no result. The Action plan form is kept where it always was (the
 * link of {@link ActionPlanLinkStore}); naming it here writes that same link, for a document the caller can read in
 * the same application.
 *
 * <p>Audit and metrics carry the template's and the label's identifiers and counts, never a unit, a limit or a number.
 */
@Service
@Transactional
class TemplateReporting {

    private static final String NOT_ALLOWED = "Only the people who may change this template can change this.";
    private static final String NO_LABEL = "This template has no such label.";
    private static final String SAME_DOCUMENT = "A document cannot be its own Action plan form.";
    private static final String NOT_OFFERED = "Choose a document of this application that you can read.";

    private final TemplateAccess access;
    private final Decisions decisions;
    private final SheetLifecycle sheets;
    private final LabelDetailStore details;
    private final ActionPlanRuleStore rules;
    private final ActionPlanLinkStore forms;
    private final ApplicationSettings settings;
    private final BackgroundRecords background;
    private final RecordTitles titles;
    private final AuditRecorder audit;
    private final TenantContexts contexts;
    private final MeterRegistry meters;

    TemplateReporting(TemplateAccess access, Decisions decisions, SheetLifecycle sheets, LabelDetailStore details,
            ActionPlanRuleStore rules, ActionPlanLinkStore forms, ApplicationSettings settings,
            BackgroundRecords background, RecordTitles titles, AuditRecorder audit, TenantContexts contexts,
            MeterRegistry meters) {
        this.access = access;
        this.decisions = decisions;
        this.sheets = sheets;
        this.details = details;
        this.rules = rules;
        this.forms = forms;
        this.settings = settings;
        this.background = background;
        this.titles = titles;
        this.audit = audit;
        this.contexts = contexts;
        this.meters = meters;
    }

    /** The labels of the Revision in use with their details, and the rule, for a template the caller can see. */
    @Transactional(readOnly = true)
    TemplateReportingView view(RecordSet set, UUID templateId) {
        Caller caller = access.visible(set, templateId);
        int active = activeVersion(set, templateId);
        Map<String, LabelDetailStore.Detail> byLabel = new HashMap<>();
        details.of(templateId).forEach(one -> byLabel.put(one.labelId(), one));
        List<LabelDetailView> labels = active == 0 ? List.of() : sheets.labelsOf(set.template(), templateId, active)
                .stream().map(label -> labelView(label, byLabel.get(label.id()))).toList();
        return new TemplateReportingView(active, labels, ruleView(set, templateId), mayChange(set, caller, templateId));
    }

    /**
     * Sets the details of one label, replacing what it had.
     *
     * @throws ApiException {@code NOT_FOUND} (a template the caller cannot see), {@code FORBIDDEN} (they may not change
     *         it), a validation error in fixed words for a label the template never had, a target that is not another
     *         label of it, a unit that is not plain text or thresholds in the wrong order
     */
    TemplateReportingView changeDetail(RecordSet set, UUID templateId, String labelId,
            ChangeLabelDetailRequest request) {
        Caller caller = access.visible(set, templateId);
        requireMay(set, caller, templateId);
        Set<String> known = sheets.labelIdsEverUsed(set.template(), templateId);
        if (!known.contains(labelId)) {
            throw ApiException.notFound(NO_LABEL);
        }
        String target = request.targetLabelId();
        if (target != null && (target.equals(labelId) || !known.contains(target))) {
            throw ApiException.validation("targetLabelId", "Choose another label of this template.");
        }
        String unit = unit(request.unit());
        BigDecimal low = number("thresholdLow", request.thresholdLow());
        BigDecimal high = number("thresholdHigh", request.thresholdHigh());
        if (low != null && high != null && low.compareTo(high) > 0) {
            throw ApiException.validation("thresholdLow", "The lower threshold is not above the upper one.");
        }
        LabelDetailStore.Detail detail = new LabelDetailStore.Detail(labelId, unit, request.totalBy(),
                request.better(), target, low, high);
        details.set(templateId, detail, caller.userId());
        audit.record(base("inspection.template.label.detail.changed", set, caller, templateId)
                .with("label", labelId).with("parts", Integer.toString(detail.parts())));
        meters.counter("platform.inspection.template", "act", "label_detail", "result", "ok").increment();
        return view(set, templateId);
    }

    /**
     * Sets the Action plan rule of a template.
     *
     * @throws ApiException {@code NOT_FOUND}, {@code FORBIDDEN}, or a validation error in fixed words for a label that
     *         is not a cell label of the Revision in use or an Action plan form the caller cannot choose
     */
    TemplateReportingView changeRule(RecordSet set, UUID templateId, ChangeActionPlanRuleRequest request) {
        Caller caller = access.visible(set, templateId);
        requireMay(set, caller, templateId);
        String label = request.labelId();
        if (label != null && !isCellLabelInUse(set, templateId, label)) {
            throw ApiException.validation("labelId", "Choose a cell label of the revision in use.");
        }
        BigDecimal limit = request.limit() == null ? null : new BigDecimal(request.limit());
        if (limit != null && limit.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw ApiException.validation("limit", "The limit is from 0 to 100.");
        }
        UUID form = request.actionTemplateId();
        if (form != null) {
            if (form.equals(templateId)) {
                throw ApiException.validation("actionTemplateId", SAME_DOCUMENT);
            }
            if (!readable(set, form)) {
                throw ApiException.validation("actionTemplateId", NOT_OFFERED);
            }
            forms.set(templateId, form, caller.userId());
        }
        rules.set(templateId, new ActionPlanRuleStore.Row(request.enabled(), label, limit), caller.userId());
        audit.record(base("inspection.template.actionplan.rule.changed", set, caller, templateId)
                .with("enabled", Boolean.toString(request.enabled())).with("label_set", Boolean.toString(label != null))
                .with("own_limit", Boolean.toString(limit != null)).with("form_named", Boolean.toString(form != null)));
        meters.counter("platform.inspection.template", "act", "action_plan_rule", "result", "ok").increment();
        return view(set, templateId);
    }

    // ---- the pieces ----

    private ActionPlanRuleView ruleView(RecordSet set, UUID templateId) {
        Optional<ActionPlanRuleStore.Row> row = rules.find(templateId);
        Object application = background.find(set.template(), templateId).map(DataRecord::fields)
                .map(fields -> fields.get(Templates.APPLICATION)).orElse(null);
        Integer applicationLimit = application instanceof String name && !name.isBlank()
                ? settings.value(name, FillScores.LIMIT).stream().boxed().findFirst().orElse(null) : null;
        UUID form = forms.actionFormOf(templateId).orElse(null);
        return new ActionPlanRuleView(row.isPresent(), row.map(ActionPlanRuleStore.Row::enabled).orElse(true),
                row.map(ActionPlanRuleStore.Row::labelId).orElse(null),
                row.map(ActionPlanRuleStore.Row::limit).map(BigDecimal::toPlainString).orElse(null), applicationLimit,
                form);
    }

    private static LabelDetailView labelView(SheetLifecycle.LabelInfo label, LabelDetailStore.Detail detail) {
        return new LabelDetailView(label.id(), label.name(), label.display(), label.kind(), label.sheetKey(),
                detail == null ? null : detail.unit(), detail == null ? null : detail.totalBy(),
                detail == null ? null : detail.better(), detail == null ? null : detail.targetLabelId(),
                detail == null || detail.thresholdLow() == null ? null : detail.thresholdLow().toPlainString(),
                detail == null || detail.thresholdHigh() == null ? null : detail.thresholdHigh().toPlainString());
    }

    private boolean isCellLabelInUse(RecordSet set, UUID templateId, String labelId) {
        int active = activeVersion(set, templateId);
        return active != 0 && sheets.labelsOf(set.template(), templateId, active).stream()
                .anyMatch(one -> one.id().equals(labelId) && "CELL".equals(one.kind()));
    }

    private int activeVersion(RecordSet set, UUID templateId) {
        SheetLifecycle.Summary summary = sheets.summaries(set.template(), List.of(templateId)).get(templateId);
        return summary == null ? 0 : summary.active();
    }

    private boolean readable(RecordSet set, UUID formId) {
        if (!titles.titlesOf(set.template(), List.of(formId)).containsKey(formId)) {
            return false;
        }
        return background.find(set.template(), formId).map(DataRecord::fields).map(set::admits).orElse(false);
    }

    private static String unit(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        Optional<String> problem = ChangeText.problem("unit", raw, 20, false);
        if (problem.isPresent()) {
            throw ApiException.validation("unit", problem.get());
        }
        return ChangeText.clean(raw);
    }

    private static BigDecimal number(String field, String raw) {
        return raw == null ? null : new BigDecimal(raw);
    }

    private boolean mayChange(RecordSet set, Caller caller, UUID templateId) {
        return decisions.can(caller.membershipId(), set.template(), ObjectAction.UPDATE, new RecordRef(templateId))
                .allowed();
    }

    private void requireMay(RecordSet set, Caller caller, UUID templateId) {
        if (!mayChange(set, caller, templateId)) {
            meters.counter("platform.inspection.template", "act", "reporting", "result", "forbidden").increment();
            throw new ApiException(ErrorCode.FORBIDDEN, NOT_ALLOWED);
        }
    }

    private AuditRecord base(String action, RecordSet set, Caller caller, UUID templateId) {
        return AuditRecord.of(action, AuditOutcome.SUCCESS).forUser(caller.userId())
                .inTenant(contexts.require().tenantId()).onObject(set.template(), templateId.toString());
    }
}
