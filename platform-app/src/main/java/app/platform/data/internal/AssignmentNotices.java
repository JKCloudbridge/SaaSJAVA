package app.platform.data.internal;

import app.platform.data.DataRecord;
import app.platform.metadata.ObjectDefinition;
import app.platform.sharedkernel.notice.NoticeKind;
import app.platform.sharedkernel.notice.NoticeRequest;
import app.platform.sharedkernel.notice.Notices;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Tells a person that a record was assigned to them (ADR-0327), for an object whose file names the field with
 * {@code notifyOnAssign}. Knows no object by name. It is called after a record is stored, in the transaction of the
 * save, so a change that is rolled back tells nobody.
 *
 * <p>Nobody is told about what they assigned to themselves. A save that leaves the field as it was tells nobody.
 *
 * <p><strong>Many at once.</strong> An import and a bulk change {@link #gather gather} on their own thread: instead of
 * one notice for each record, each person gets one notice for the whole job when the job {@link Gathering#send sends}.
 * What is gathered and never sent is dropped, which is what a dry run and a rolled back call want.
 */
@Component
class AssignmentNotices {

    private final Notices notices;
    private final ThreadLocal<Gathering> gathering = new ThreadLocal<>();

    AssignmentNotices(Notices notices) {
        this.notices = notices;
    }

    /**
     * What a save means for the person the record is assigned to.
     *
     * @param object the object that was written
     * @param before the record as it was, or null when it was made
     * @param after the record as it is now
     * @param saver the member who saved, or null when the platform wrote
     */
    void saved(ObjectDefinition object, DataRecord before, DataRecord after, UUID saver) {
        String field = object.behaviour().assigneeField();
        if (field == null) {
            return;
        }
        Object assigned = after.fields().get(field);
        if (assigned == null || (before != null && WritePipeline.sameValue(before.fields().get(field), assigned))) {
            return;
        }
        UUID recipient = UUID.fromString(assigned.toString());
        if (recipient.equals(saver)) {
            return;
        }
        Gathering many = gathering.get();
        if (many != null) {
            many.waiting.add(new Assigned(object.apiName(), recipient));
            return;
        }
        // The version makes the key of one assignment: a repeat of the same save cannot tell the person twice.
        notices.notify(new NoticeRequest(NoticeKind.RECORD_ASSIGNED, recipient, object.apiName(), after.id(),
                Map.of(), "assigned:" + after.id() + ":" + after.version()));
    }

    /**
     * Holds back the notices of this thread until they are sent.
     *
     * @param job what identifies the job, so that a job resumed elsewhere does not tell a person twice
     */
    Gathering gather(String job) {
        Gathering many = new Gathering(job);
        gathering.set(many);
        return many;
    }

    private record Assigned(String object, UUID recipient) {
    }

    /** The notices of one job; closing it ends the holding back. */
    final class Gathering implements AutoCloseable {

        private final String job;
        private final Set<Assigned> waiting = new LinkedHashSet<>();
        private final Set<Assigned> told = new LinkedHashSet<>();

        private Gathering(String job) {
            this.job = job;
        }

        /** Tells everybody gathered since the last call, each once in the life of the job; call in a transaction. */
        void send() {
            for (Assigned one : waiting) {
                if (told.add(one)) {
                    notices.notify(new NoticeRequest(NoticeKind.RECORDS_ASSIGNED, one.recipient(), null, null,
                            Map.of("object", one.object()), "assigned:" + job + ":" + one.object()));
                }
            }
            waiting.clear();
        }

        @Override
        public void close() {
            gathering.remove();
        }
    }
}
