package app.platform.data.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.data.DataRecord;
import app.platform.metadata.DefinitionKind;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.ObjectBehaviour;
import app.platform.metadata.ObjectDefinition;
import app.platform.metadata.RecordScreens;
import app.platform.security.Ability;
import app.platform.security.Permissions;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** Which fields of a record with parts are closed, to whom and in which status (ADR-0337). */
class RecordPartsTest {

    private static final UUID AUDITOR = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID AUDITEE = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID MEMBERSHIP = UUID.fromString("00000000-0000-0000-0000-00000000000c");

    private final Permissions permissions = Mockito.mock(Permissions.class);
    private final RecordParts parts = new RecordParts(permissions);

    private final ObjectDefinition ncr = new ObjectDefinition("Thing", "Thing", "Things", "",
            DefinitionKind.STANDARD, null, true, 0, List.of(), null, false, null, List.of(), null, List.of(),
            new ObjectBehaviour(List.of(new ObjectBehaviour.PlatformValue("status", ObjectBehaviour.Writes.VALUE,
                    null, "Draft")), List.of("auditorId"), List.of(), List.of(), null, List.of(), List.of(),
                    Optional.empty(), Map.of(), null, null, List.of(), null, RecordScreens.none(), List.of(
                            new ObjectBehaviour.Part(List.of("statement"), "auditorId", "status", List.of("Draft")),
                            new ObjectBehaviour.Part(List.of("rootCause"), "auditeeId", "status",
                                    List.of("Sent", "SentBack")),
                            new ObjectBehaviour.Part(List.of("verification"), "auditorId", "status",
                                    List.of("Answered"))), Optional.of(
                            new ObjectBehaviour.FixedWhile("status", List.of("Closed"), "Closed.", true))));

    private static DataRecord in(String status) {
        DataRecord record = Mockito.mock(DataRecord.class);
        Mockito.when(record.fields()).thenReturn(Map.of("status", status, "auditorId", AUDITOR.toString(),
                "auditeeId", AUDITEE.toString()));
        return record;
    }

    private java.util.Set<String> closed(String status, UUID user) {
        return parts.closed(ncr, in(status), Map.of(), user, MEMBERSHIP).keySet();
    }

    @Test
    void eachStatusOpensOnePartToOnePerson() {
        assertThat(closed("Draft", AUDITOR)).containsExactlyInAnyOrder("rootCause", "verification");
        assertThat(closed("Draft", AUDITEE)).containsExactlyInAnyOrder("statement", "rootCause", "verification");
        for (String status : List.of("Sent", "SentBack")) {
            assertThat(closed(status, AUDITEE)).containsExactlyInAnyOrder("statement", "verification");
            assertThat(closed(status, AUDITOR)).containsExactlyInAnyOrder("statement", "rootCause", "verification");
        }
        assertThat(closed("Answered", AUDITOR)).containsExactlyInAnyOrder("statement", "rootCause");
    }

    @Test
    void aFixedRecordIsClosedAsAWholeToEverybody() {
        // Every field of the object, not only those of a part (ADR-0338).
        FieldDefinition custom = Mockito.mock(FieldDefinition.class);
        Mockito.when(custom.apiName()).thenReturn("anything__c");
        ObjectDefinition object = Mockito.mock(ObjectDefinition.class);
        Mockito.when(object.behaviour()).thenReturn(ncr.behaviour());
        Mockito.when(object.fields()).thenReturn(List.of(custom));

        assertThat(parts.closed(object, in("Closed"), Map.of(), AUDITOR, MEMBERSHIP))
                .containsExactly(Map.entry("anything__c", "Closed."));
    }

    @Test
    void aNewRecordIsJudgedByThePersonItWillNameAndTheStatusItStartsWith() {
        assertThat(parts.closed(ncr, null, Map.of(), AUDITOR, MEMBERSHIP).keySet())
                .containsExactlyInAnyOrder("rootCause", "verification");
        assertThat(parts.closed(ncr, null, Map.of("auditorId", AUDITEE.toString()), AUDITOR, MEMBERSHIP).keySet())
                .contains("statement");
    }

    @Test
    void whoMayOverrideTheLockMayWriteEveryPart() {
        Mockito.when(permissions.has(MEMBERSHIP, Ability.APPROVALS_OVERRIDE_LOCK)).thenReturn(true);

        assertThat(closed("Closed", AUDITEE)).isEmpty();
    }
}
