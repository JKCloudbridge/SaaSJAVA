package app.platform.data.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.data.DataRecord;
import app.platform.metadata.ObjectBehaviour;
import app.platform.metadata.ObjectDefinition;
import app.platform.sharedkernel.notice.NoticeKind;
import app.platform.sharedkernel.notice.NoticeRequest;
import app.platform.sharedkernel.notice.Notices;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** Who is told that a record is theirs, how often, and with what (ADR-0327). */
class AssignmentNoticesTest {

    private static final UUID SAVER = UUID.randomUUID();
    private static final UUID FIRST = UUID.randomUUID();
    private static final UUID SECOND = UUID.randomUUID();

    private final List<NoticeRequest> sent = new ArrayList<>();
    private final AssignmentNotices notices = new AssignmentNotices(request -> {
        sent.add(request);
        return Notices.Result.CREATED;
    });
    private final ObjectDefinition task = object("to");

    private static ObjectDefinition object(String assigneeField) {
        ObjectDefinition object = Mockito.mock(ObjectDefinition.class);
        Mockito.when(object.apiName()).thenReturn("Task");
        Mockito.when(object.behaviour()).thenReturn(
                new ObjectBehaviour(List.of(), List.of(), List.of(), List.of(), assigneeField));
        return object;
    }

    private static DataRecord assignedTo(UUID id, long version, UUID person) {
        DataRecord record = Mockito.mock(DataRecord.class);
        Mockito.when(record.id()).thenReturn(id);
        Mockito.when(record.version()).thenReturn(version);
        Mockito.when(record.fields()).thenReturn(person == null ? Map.of()
                : Map.of("to", person.toString(), "subject", "a secret"));
        return record;
    }

    @Test
    void theNewPersonIsToldOnceAndTheNoticeHoldsNoValue() {
        UUID id = UUID.randomUUID();

        notices.saved(task, null, assignedTo(id, 1, FIRST), SAVER);
        notices.saved(task, assignedTo(id, 1, FIRST), assignedTo(id, 2, FIRST), SAVER);

        assertThat(sent).hasSize(1);
        NoticeRequest one = sent.get(0);
        assertThat(one.kind()).isEqualTo(NoticeKind.RECORD_ASSIGNED);
        assertThat(one.recipientId()).isEqualTo(FIRST);
        assertThat(one.recordId()).isEqualTo(id);
        assertThat(one.facts()).isEmpty();
        assertThat(one.dedupeKey()).isEqualTo("assigned:" + id + ":1");
    }

    @Test
    void nobodyIsToldAboutWhatTheyAssignToThemselvesOrWhenTheFieldIsEmptied() {
        UUID id = UUID.randomUUID();

        notices.saved(task, null, assignedTo(id, 1, SAVER), SAVER);
        notices.saved(task, assignedTo(id, 1, FIRST), assignedTo(id, 2, null), SAVER);
        notices.saved(object(null), null, assignedTo(id, 1, FIRST), SAVER);

        assertThat(sent).isEmpty();
    }

    @Test
    void anAutomationThatAssignsTellsThePerson() {
        notices.saved(task, null, assignedTo(UUID.randomUUID(), 1, FIRST), null);

        assertThat(sent).extracting(NoticeRequest::recipientId).containsExactly(FIRST);
    }

    @Test
    void manyRecordsOfOneJobGiveEachPersonOneNotice() {
        try (var job = notices.gather("import:1")) {
            notices.saved(task, null, assignedTo(UUID.randomUUID(), 1, FIRST), SAVER);
            notices.saved(task, null, assignedTo(UUID.randomUUID(), 1, FIRST), SAVER);
            job.send();
            notices.saved(task, null, assignedTo(UUID.randomUUID(), 1, FIRST), SAVER);
            notices.saved(task, null, assignedTo(UUID.randomUUID(), 1, SECOND), SAVER);
            job.send();
        }

        assertThat(sent).extracting(NoticeRequest::recipientId).containsExactly(FIRST, SECOND);
        assertThat(sent).allSatisfy(one -> {
            assertThat(one.kind()).isEqualTo(NoticeKind.RECORDS_ASSIGNED);
            assertThat(one.recordId()).isNull();
            assertThat(one.facts()).containsExactly(Map.entry("object", "Task"));
        });
    }

    @Test
    void whatIsGatheredAndNeverSentTellsNobodyAndTheNextSaveIsToldAsUsual() {
        try (var _ = notices.gather("dry:1")) {
            notices.saved(task, null, assignedTo(UUID.randomUUID(), 1, FIRST), SAVER);
        }
        notices.saved(task, null, assignedTo(UUID.randomUUID(), 1, SECOND), SAVER);

        assertThat(sent).extracting(NoticeRequest::recipientId).containsExactly(SECOND);
    }
}
