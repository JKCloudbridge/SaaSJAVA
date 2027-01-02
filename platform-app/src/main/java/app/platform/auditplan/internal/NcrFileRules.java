package app.platform.auditplan.internal;

import app.platform.security.Ability;
import app.platform.security.Permissions;
import app.platform.sharedkernel.files.RecordFileRefusal;
import app.platform.sharedkernel.files.RecordFileRules;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * The files of an NCR are part of its answer (AP5, ADR-0337): the auditee adds and removes them until they submit.
 * The approver of a step that allows adding files adds them too (AP4), and a person who may override an approval's
 * lock may correct them. It only takes away what the file service would otherwise allow.
 */
@Component
class NcrFileRules implements RecordFileRules {

    private static final String REFUSED = "Files of an NCR are added and removed by its auditee while it is being "
            + "answered.";

    private final PlanRecords records;
    private final Permissions permissions;

    NcrFileRules(PlanRecords records, Permissions permissions) {
        this.records = records;
        this.permissions = permissions;
    }

    @Override
    public String object() {
        return PlanNames.NCR;
    }

    @Override
    public void check(Change change) {
        if (change.byStep() || permissions.has(change.membershipId(), Ability.APPROVALS_OVERRIDE_LOCK)) {
            return;
        }
        boolean answering = records.find(PlanNames.NCR, change.recordId().toString())
                .filter(ncr -> change.userId().toString().equals(ncr.fields().get(PlanNames.AUDITEE))
                        && Set.of(PlanNames.SENT, PlanNames.SENT_BACK)
                                .contains(String.valueOf(ncr.fields().get(PlanNames.STATUS))))
                .isPresent();
        if (!answering) {
            throw new RecordFileRefusal(RecordFileRefusal.Kind.FORBIDDEN, REFUSED);
        }
    }
}
