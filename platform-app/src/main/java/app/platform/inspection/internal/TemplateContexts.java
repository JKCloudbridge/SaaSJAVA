package app.platform.inspection.internal;

import app.platform.data.BackgroundRecords;
import app.platform.data.DataRecord;
import app.platform.inspection.internal.TemplateAccess.Caller;
import app.platform.inspection.internal.TemplateContextViews.ChangeContextRequest;
import app.platform.inspection.internal.TemplateContextViews.TemplateContextView;
import app.platform.security.Decisions;
import app.platform.security.ObjectAction;
import app.platform.security.RecordRef;
import app.platform.sharedkernel.audit.AuditOutcome;
import app.platform.sharedkernel.audit.AuditRecord;
import app.platform.sharedkernel.audit.AuditRecorder;
import app.platform.sharedkernel.solution.ApplicationSettings;
import app.platform.sheets.FillLifecycle;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The context of a template: what identifies one fill-in of it besides the template, and how its period is kept (L1,
 * ADR-0306). The author sets it on the template; the application gives the default (an application that asks for a
 * monthly fill-in gives Plant and month, any other gives none, so every template that exists behaves as before); it is
 * fixed once the first fill-in exists. The author is whoever may change the template (the decision API says so, the
 * cluster adds no rule), and nobody needs an ability of their own for it.
 *
 * <p><strong>Fixed.</strong> Two things make it so, one each side of the race: the first fill-in is started through
 * {@link #fix}, which locks the row in the same transaction (a row that is locked never changes, the database says so
 * whatever the application does), and a change is refused when a fill-in exists although no row says so (a fill-in
 * started before the context existed). A choice that arrives while a first fill-in is being started is refused or
 * applied whole, never half.
 *
 * <p><strong>The financial year.</strong> It starts in the month of one organization-wide setting, read when a fill-in
 * is started and copied into it for good ({@link #financialYearStart}).
 *
 * <p>Audit and metrics carry the template's identifier and the two closed words, never a name.
 */
@Service
@Transactional
class TemplateContexts {

    // The reserved name and key of the setting, as the solution module keeps it (the one place a setting is declared).
    private static final String ORGANIZATION = "organization";
    private static final String FINANCIAL_YEAR_START = "financialYearStart";
    private static final int JANUARY = 1;
    private static final String FIXED = "This template has fill-ins, so its context can no longer change.";
    private static final String NOT_ALLOWED = "Only the people who may change this template can set its context.";

    private final TemplateContextStore store;
    private final RecordSets sets;
    private final FillLifecycle fills;
    private final ApplicationSettings settings;
    private final TemplateAccess access;
    private final Decisions decisions;
    private final BackgroundRecords background;
    private final AuditRecorder audit;
    private final TenantContexts contexts;
    private final MeterRegistry meters;

    TemplateContexts(TemplateContextStore store, RecordSets sets, FillLifecycle fills, ApplicationSettings settings,
            TemplateAccess access, Decisions decisions, BackgroundRecords background, AuditRecorder audit,
            TenantContexts contexts, MeterRegistry meters) {
        this.store = store;
        this.sets = sets;
        this.fills = fills;
        this.settings = settings;
        this.access = access;
        this.decisions = decisions;
        this.background = background;
        this.audit = audit;
        this.contexts = contexts;
        this.meters = meters;
    }

    /**
     * What the application of a document gives a template that has chosen nothing: Plant and month for an application
     * that asks for monthly fill-ins ({@code monthlyFillIn}, MC2A), none for any other.
     *
     * @param application the value of the document's {@code application} field, or null
     */
    TemplateContext defaultFor(Object application) {
        return sets.monthlyFillIn(application) ? TemplateContext.PLANT_MONTH : TemplateContext.NONE;
    }

    /** The context in force for a template: its own row, else the default of its application. */
    @Transactional(readOnly = true)
    TemplateContext effective(Object application, UUID templateId) {
        return store.find(templateId).map(TemplateContextStore.Row::context).orElseGet(() -> defaultFor(application));
    }

    /**
     * Fixes the context of the template, in the transaction that starts a fill-in on it, and answers what is fixed.
     * Every start goes through here before it judges the plant or the period, so a fill-in always means what the row
     * says and the author's choice can no longer change.
     */
    TemplateContext fix(Object application, UUID templateId, UUID actor) {
        return store.lock(templateId, defaultFor(application), actor);
    }

    /** The first month of the financial year now, 1 to 12; January until the organization chooses (ADR-0306). */
    @Transactional(readOnly = true)
    int financialYearStart() {
        int month = settings.value(ORGANIZATION, FINANCIAL_YEAR_START).orElse(JANUARY);
        return month >= 1 && month <= 12 ? month : JANUARY;
    }

    /** The context of a template the caller can see, and whether they may change it now. */
    @Transactional(readOnly = true)
    TemplateContextView view(RecordSet set, UUID templateId) {
        Caller caller = access.visible(set, templateId);
        return viewOf(set, caller, templateId, application(set, templateId));
    }

    /**
     * Sets the context of a template.
     *
     * @throws ApiException {@code NOT_FOUND} (a template the caller cannot see), {@code FORBIDDEN} (they may not change
     *         it), {@code CONFLICT} (a fill-in exists, so the context is fixed)
     */
    TemplateContextView change(RecordSet set, UUID templateId, ChangeContextRequest request) {
        Caller caller = access.visible(set, templateId);
        if (!mayChange(set, caller, templateId)) {
            refuse("forbidden");
            throw new ApiException(ErrorCode.FORBIDDEN, NOT_ALLOWED);
        }
        TemplateContext wanted = TemplateContext.of(request.dimension(), request.grain())
                .orElseThrow(() -> ApiException.validation("dimension", "Choose a known context."));
        Object application = application(set, templateId);
        if (isFixed(set, templateId) || !store.set(templateId, wanted, caller.userId())) {
            refuse("fixed");
            throw new ApiException(ErrorCode.CONFLICT, FIXED);
        }
        audit.record(AuditRecord.of("inspection.template.context.changed", AuditOutcome.SUCCESS)
                .forUser(caller.userId()).inTenant(contexts.require().tenantId())
                .onObject(set.template(), templateId.toString()).with("dimension", wanted.dimension().name())
                .with("grain", wanted.grain().name()));
        meters.counter("platform.inspection.template", "act", "context", "result", "ok").increment();
        return viewOf(set, caller, templateId, application);
    }

    private TemplateContextView viewOf(RecordSet set, Caller caller, UUID templateId, Object application) {
        Optional<TemplateContextStore.Row> row = store.find(templateId);
        TemplateContext context = row.map(TemplateContextStore.Row::context).orElseGet(() -> defaultFor(application));
        boolean fixed = row.map(TemplateContextStore.Row::locked).orElse(false) || fills.anyStarted(set.template(),
                templateId);
        boolean may = mayChange(set, caller, templateId);
        String reason = fixed ? FIXED : may ? null : NOT_ALLOWED;
        return new TemplateContextView(context.dimension().name(), context.grain().name(), row.isEmpty(), fixed,
                may && !fixed, reason, financialYearStart());
    }

    private boolean isFixed(RecordSet set, UUID templateId) {
        return store.find(templateId).map(TemplateContextStore.Row::locked).orElse(false)
                || fills.anyStarted(set.template(), templateId);
    }

    private boolean mayChange(RecordSet set, Caller caller, UUID templateId) {
        return decisions.can(caller.membershipId(), set.template(), ObjectAction.UPDATE, new RecordRef(templateId))
                .allowed();
    }

    private Object application(RecordSet set, UUID templateId) {
        return background.find(set.template(), templateId).map(DataRecord::fields)
                .map(fields -> fields.get(Templates.APPLICATION)).orElse(null);
    }

    private void refuse(String reason) {
        meters.counter("platform.inspection.template", "act", "context", "result", reason).increment();
    }
}
