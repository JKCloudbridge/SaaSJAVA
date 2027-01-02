package app.platform.auditplan.internal;

import app.platform.security.Ability;
import app.platform.security.Permissions;
import app.platform.sharedkernel.files.RecordFileRefusal;
import app.platform.sharedkernel.files.RecordFileRules;
import java.util.Set;
import org.springframework.stereotype.Component;

/** The files of a monthly check are its auditee's until they submit it (AP6), as the files of an NCR are. */
@Component
class CheckFileRules implements RecordFileRules {

    private static final String REFUSED = "Files of a monthly check are added and removed by its auditee before they "
            + "submit it.";

    private final PlanRecords records;
    private final Permissions permissions;

    CheckFileRules(PlanRecords records, Permissions permissions) {
        this.records = records;
        this.permissions = permissions;
    }

    @Override
    public String object() {
        return PlanNames.CHECK;
    }

    @Override
    public void check(Change change) {
        if (change.byStep() || permissions.has(change.membershipId(), Ability.APPROVALS_OVERRIDE_LOCK)) {
            return;
        }
        boolean answering = records.find(PlanNames.CHECK, change.recordId().toString())
                .filter(check -> change.userId().toString().equals(check.fields().get(PlanNames.AUDITEE))
                        && Set.of(PlanNames.DUE, PlanNames.SENT_BACK)
                                .contains(String.valueOf(check.fields().get(PlanNames.STATUS))))
                .isPresent();
        if (!answering) {
            throw new RecordFileRefusal(RecordFileRefusal.Kind.FORBIDDEN, REFUSED);
        }
    }
}
