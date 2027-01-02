package app.platform.data.internal;

import app.platform.data.ApproverChanges;
import app.platform.data.Records;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** The approver's change is the screen's change of the record store. */
@Component
class DefaultApproverChanges implements ApproverChanges {

    private final Records records;

    DefaultApproverChanges(Records records) {
        this.records = records;
    }

    @Override
    public void save(String objectApiName, UUID recordId, long expectedVersion, Map<String, Object> set,
            List<String> clear) {
        records.updateFromScreen(objectApiName, recordId, expectedVersion, null, set, clear);
    }
}
