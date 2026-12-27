package app.platform.inspection.internal;

import app.platform.data.QueriedRecord;
import app.platform.data.QueryFilter;
import app.platform.data.RecordQuery;
import app.platform.data.Records;
import app.platform.inspection.internal.TemplateViews.ReferenceLabelView;
import app.platform.inspection.internal.TemplateViews.ReferenceLayoutView;
import app.platform.inspection.internal.TemplateViews.ReferenceLineView;
import app.platform.inspection.internal.TemplateViews.ReferenceTabView;
import app.platform.security.Decisions;
import app.platform.security.ObjectAccess;
import app.platform.security.ObjectAction;
import app.platform.sheets.SheetLifecycle;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What an author is told about another template while they type a reference to one of its cells (X1, ADR-0322): the
 * tabs of its Revision in use with the permanent identifiers of their columns and rows. The template is found by its
 * number through the record store as the person who asks, so a number that does not exist, one the person may not read
 * and a draft (which has no number) all answer in the same words. The editor translates what was typed with this; the
 * server judges every reference again when the draft is saved, so nothing here grants anything.
 */
@Service
@Transactional(readOnly = true)
class TemplateReferenceLayouts {

    static final String UNKNOWN = TemplateSheetReads.words().get(TemplateSheetReads.UNKNOWN_TEMPLATE);
    private static final String NOT_IN_USE = TemplateSheetReads.words().get(TemplateSheetReads.NOT_IN_USE);

    private final Records records;
    private final Decisions decisions;
    private final SheetLifecycle sheets;
    private final TenantContexts contexts;

    TemplateReferenceLayouts(Records records, Decisions decisions, SheetLifecycle sheets, TenantContexts contexts) {
        this.records = records;
        this.decisions = decisions;
        this.sheets = sheets;
        this.contexts = contexts;
    }

    ReferenceLayoutView of(RecordSet set, String number) {
        ObjectAccess access = decisions.accessTo(contexts.require().membershipId(), set.template());
        if (!access.can(ObjectAction.READ) || !access.readableFields().contains(Templates.NUMBER)) {
            throw ApiException.notFound(UNKNOWN);
        }
        QueryFilter filter = new QueryFilter(QueryFilter.Op.EQ, null, Templates.NUMBER, List.of(number));
        Optional<UUID> found = records.query(set.template(), new RecordQuery(filter, List.of(),
                List.of(Templates.NUMBER), List.of(), 2, null)).records().stream().map(QueriedRecord::record)
                .map(record -> record.id()).findFirst();
        if (found.isEmpty()) {
            throw ApiException.notFound(UNKNOWN);
        }
        UUID id = found.get();
        SheetLifecycle.Summary summary = sheets.summaries(set.template(), Set.of(id)).get(id);
        int active = summary == null ? 0 : summary.active();
        Optional<SheetLifecycle.VersionLayout> layout = active == 0 ? Optional.empty()
                : sheets.versionLayout(set.template(), id, active);
        if (layout.isEmpty()) {
            throw new ApiException(ErrorCode.CONFLICT, NOT_IN_USE);
        }
        return new ReferenceLayoutView(id.toString(), number,
                layout.get().tabs().stream().map(tab -> new ReferenceTabView(tab.key(), tab.title(),
                        tab.columns().stream().map(one -> new ReferenceLineView(one.id(), one.label())).toList(),
                        tab.rows().stream().map(one -> new ReferenceLineView(one.id(), one.label())).toList(),
                        tab.growing())).toList(),
                layout.get().labels().stream().map(one -> new ReferenceLabelView(one.name(), one.sheetKey(),
                        one.row(), one.column())).toList());
    }
}
