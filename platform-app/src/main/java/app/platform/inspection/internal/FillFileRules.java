package app.platform.inspection.internal;

import app.platform.security.Ability;
import app.platform.security.Permissions;
import app.platform.sharedkernel.audit.AuditOutcome;
import app.platform.sharedkernel.audit.AuditRecord;
import app.platform.sharedkernel.audit.AuditRecorder;
import app.platform.sharedkernel.files.RecordFileRefusal;
import app.platform.sharedkernel.files.RecordFileRules;
import app.platform.sharedkernel.solution.FillGate;
import app.platform.sheets.FillLifecycle;
import app.platform.sheets.FillStatus;
import app.platform.tenant.TenantContexts;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Who may attach a file to a fill-in or take one off (FF2, ADR-0193). The record store already decides that the member
 * may change the header record and, while a review is pending, that the record is not locked against them; a file
 * inherits the visibility of the fill-in. This adds the rule of the lifecycle, so a file follows the cells:
 * <ul>
 *   <li>a draft or a returned fill-in takes and gives up files only for the person who started it (as with the
 *   cells);</li>
 *   <li>a fill-in that was sent for review or approved takes and gives up files only for a person who may correct it:
 *   the ability to override the lock of an approval, besides the right to change the header that the platform has
 *   already checked. That act is audited by the fill-in, the act and the person, never a file name, and counted.
 *   The person a waiting step asks may <em>add</em> one when the step says so (AP4, ADR-0335);</li>
 *   <li>an archived fill-in is kept as it is: no file is added to it or taken off it.</li>
 * </ul>
 * The rule can only refuse. A fill-in that has no row in the sheets module is refused too: nothing attaches to a header
 * that is not a fill-in.
 */
@Component
class FillFileRules implements RecordFileRules {

    private static final String NOT_FILLER = "Only the person who started a fill-in can add or remove its files.";
    private static final String SENT = "A fill-in that was sent for review can have its files changed only by the "
            + "people who may correct it.";
    private static final String ARCHIVED = "This fill-in is archived, so its files can no longer be changed.";
    private static final String NO_FILL = "This fill-in does not exist.";
    private static final String REQUIRED_FILE = "A file that a required attachment cell needs cannot be removed from "
            + "a fill-in that was sent.";

    private final FillLifecycle fills;
    private final Permissions permissions;
    private final AuditRecorder audit;
    private final TenantContexts contexts;
    private final MeterRegistry meters;
    private final RecordSets sets;
    private final List<FillGate> gates;

    FillFileRules(FillLifecycle fills, Permissions permissions, AuditRecorder audit, TenantContexts contexts,
            MeterRegistry meters, RecordSets sets, List<FillGate> gates) {
        this.gates = List.copyOf(gates);
        this.sets = sets;
        this.fills = fills;
        this.permissions = permissions;
        this.audit = audit;
        this.contexts = contexts;
        this.meters = meters;
    }

    /** The fill-in object of the first set; the rule serves the fill-in object of every set ({@link #objects()}). */
    @Override
    public String object() {
        return sets.fills().get(0);
    }

    @Override
    public java.util.Collection<String> objects() {
        return sets.fills();
    }

    @Override
    public void check(Change change) {
        String act = change.act().name().toLowerCase(Locale.ROOT);
        if (change.object() == null || sets.ofFill(change.object()).isEmpty()) {
            refuse(act, "no_fill");
            throw new RecordFileRefusal(RecordFileRefusal.Kind.CONFLICT, NO_FILL);
        }
        FillLifecycle.Summary summary = fills.summaries(change.object(), List.of(change.recordId()))
                .get(change.recordId());
        if (summary == null) {
            refuse(act, "no_fill");
            throw new RecordFileRefusal(RecordFileRefusal.Kind.CONFLICT, NO_FILL);
        }
        if (summary.archivedAt() != null) {
            refuse(act, "archived");
            throw new RecordFileRefusal(RecordFileRefusal.Kind.CONFLICT, ARCHIVED);
        }
        gates.stream().flatMap(gate -> gate.closed(change.object(), change.recordId()).stream()).findFirst()
                .ifPresent(words -> {
                    refuse(act, "closed");
                    throw new RecordFileRefusal(RecordFileRefusal.Kind.CONFLICT, words);
                });
        FillStatus status = summary.status();
        if (status.fillerMayChange()) {
            if (!change.userId().equals(summary.startedBy())) {
                refuse(act, "not_the_filler");
                throw new RecordFileRefusal(RecordFileRefusal.Kind.FORBIDDEN, NOT_FILLER);
            }
            return;
        }
        if (change.byStep() && change.act() == Act.ADD) {
            meters.counter("platform.inspection.fill.file", "act", act, "result", "approver").increment();
            return;
        }
        if (!permissions.has(change.membershipId(), Ability.APPROVALS_OVERRIDE_LOCK)) {
            refuse(act, "sent");
            throw new RecordFileRefusal(RecordFileRefusal.Kind.FORBIDDEN, SENT);
        }
        if (change.act() == Act.REMOVE && change.fileId() != null
                && fills.emptiesRequiredAttachment(change.object(), change.recordId(), change.fileId())) {
            // A fill-in that was sent stays complete: a correction cannot take the last file from a required cell.
            refuse(act, "required_attachment");
            throw new RecordFileRefusal(RecordFileRefusal.Kind.CONFLICT, REQUIRED_FILE);
        }
        corrected(change, act, status);
    }

    /** The file is gone: no cell of the fill-in may go on naming it (SH5, ADR-0254). */
    @Override
    public void removed(Change change) {
        if (change.fileId() != null && !sets.ofFill(change.object()).isEmpty()) {
            fills.forgetFile(change.object(), change.recordId(), change.fileId(), change.userId());
        }
    }

    /** A person who may correct changed the files of a fill-in that was sent: counted, and audited without a name. */
    private void corrected(Change change, String act, FillStatus status) {
        audit.record(AuditRecord.of("inspection.fill.file.corrected", AuditOutcome.SUCCESS).forUser(change.userId())
                .inTenant(contexts.require().tenantId()).onObject(change.object(), change.recordId().toString())
                .with("act", act).with("status", status.name()));
        meters.counter("platform.inspection.fill.file", "act", act, "result", "corrected").increment();
    }

    private void refuse(String act, String reason) {
        meters.counter("platform.inspection.fill.file", "act", act, "result", reason).increment();
    }
}
