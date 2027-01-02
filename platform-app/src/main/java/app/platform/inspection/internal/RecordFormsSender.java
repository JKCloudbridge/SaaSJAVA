package app.platform.inspection.internal;

import app.platform.data.BackgroundRecords;
import app.platform.data.BackgroundWriteException;
import app.platform.data.DataRecord;
import app.platform.metadata.ObjectDefinition;
import app.platform.metadata.RecordScreens.FillTab;
import app.platform.sharedkernel.audit.AuditOutcome;
import app.platform.sharedkernel.audit.AuditRecord;
import app.platform.sharedkernel.audit.AuditRecorder;
import app.platform.sharedkernel.solution.RecordForms;
import app.platform.sheets.FillLifecycle;
import app.platform.sheets.FillRefusal;
import app.platform.sheets.FillStatus;
import app.platform.tenant.TenantContexts;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Sends the forms of a record's tabs for the module that owns the record (AP6, ADR-0338), with the checks of every
 * submit and no review: nothing asks whether an approval process applies, so no process of another application catches
 * them. The audit trail keeps who pressed the button beside who filled the form.
 */
@Component
class RecordFormsSender implements RecordForms {

    private final RecordFillLinks links;
    private final BackgroundRecords records;
    private final FillLifecycle fills;
    private final FillHeaders headers;
    private final RecordFillTallies tallies;
    private final AuditRecorder audit;
    private final TenantContexts contexts;

    RecordFormsSender(RecordFillLinks links, BackgroundRecords records, FillLifecycle fills, FillHeaders headers,
            RecordFillTallies tallies, AuditRecorder audit, TenantContexts contexts) {
        this.links = links;
        this.records = records;
        this.fills = fills;
        this.headers = headers;
        this.tallies = tallies;
        this.audit = audit;
        this.contexts = contexts;
    }

    /** A tab of a record with its form. */
    private record Held(ObjectDefinition object, FillTab tab, String fillObject, UUID fillId) {
    }

    @Override
    public List<Unsent> send(String object, UUID recordId, List<String> tabKeys, UUID pressedBy) {
        List<Unsent> unsent = new ArrayList<>();
        for (String key : tabKeys) {
            Held held = held(object, recordId, key).orElse(null);
            FillLifecycle.Summary summary = held == null ? null
                    : fills.summaries(held.fillObject(), List.of(held.fillId())).get(held.fillId());
            if (summary == null || !summary.status().fillerMayChange()) {
                continue;
            }
            try {
                fills.submit(held.fillObject(), held.fillId(), null, summary.startedBy());
                headers.status(held.fillObject(), held.fillId(), FillStatus.SUBMITTED);
            } catch (FillRefusal refused) {
                unsent.add(new Unsent(key, held.tab().label(), refused.getMessage(), refused.place()));
                continue;
            } catch (BackgroundWriteException refused) {
                unsent.add(new Unsent(key, held.tab().label(), "The form could not be sent right now.", null));
                continue;
            }
            audit.record(AuditRecord.of("inspection.fill.sent.for.record", AuditOutcome.SUCCESS).forUser(pressedBy)
                    .inTenant(contexts.require().tenantId()).onObject(held.fillObject(), held.fillId().toString())
                    .with("filled_by", summary.startedBy().toString()).with("record", recordId.toString()));
        }
        return unsent;
    }

    @Override
    public Optional<String> warning(String object, UUID recordId, String tabKey) {
        return held(object, recordId, tabKey).flatMap(held -> held.tab().tally()
                .map(tally -> tallies.compare(tally, recordId, held.fillObject(), held.fillId()).warning()));
    }

    private Optional<Held> held(String object, UUID recordId, String key) {
        ObjectDefinition definition = links.object(object).orElse(null);
        FillTab tab = definition == null ? null : definition.behaviour().screens().fillTab(key).orElse(null);
        DataRecord record = tab == null || tab.rows().isPresent() ? null
                : records.find(object, recordId).orElse(null);
        return record == null ? Optional.empty() : RecordFillLinks.id(record.fields().get(tab.fillField()))
                .map(fillId -> new Held(definition, tab, links.fillObject(definition, tab), fillId));
    }
}
