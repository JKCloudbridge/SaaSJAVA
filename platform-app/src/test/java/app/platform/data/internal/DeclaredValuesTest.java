package app.platform.data.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.data.DataRecord;
import app.platform.data.RecordWriteRule;
import app.platform.metadata.DefinitionKind;
import app.platform.metadata.ObjectBehaviour;
import app.platform.metadata.ObjectDefinition;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** The values the platform writes because an object's file says so (ADR-0327). */
class DeclaredValuesTest {

    private static final UUID SAVER = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final DeclaredValues values = new DeclaredValues(new Today(
            Clock.fixed(Instant.parse("2026-03-01T22:00:00Z"), ZoneOffset.UTC), ZoneId.of("Asia/Tokyo")));

    private final ObjectDefinition object = new ObjectDefinition("Thing", "Thing", "Things", "",
            DefinitionKind.STANDARD, null, true, 0, List.of(), null, false, null, List.of(), null, List.of(),
            new ObjectBehaviour(List.of(
                    new ObjectBehaviour.PlatformValue("by", ObjectBehaviour.Writes.SAVER, "to", null),
                    new ObjectBehaviour.PlatformValue("on", ObjectBehaviour.Writes.TODAY, "status", "Done")),
                    List.of(), List.of(), List.of(), null));

    private static DataRecord holding(Map<String, Object> fields) {
        DataRecord record = Mockito.mock(DataRecord.class);
        Mockito.when(record.fields()).thenReturn(fields);
        return record;
    }

    @Test
    void aNewValueNamesTheSaverAndTodayOfTheDeploymentsZone() {
        RecordWriteRule.Changes changes = values.apply(object, null, Map.of("to", "someone", "status", "Done"), SAVER);

        assertThat(changes.set()).containsOnly(Map.entry("by", SAVER.toString()), Map.entry("on", "2026-03-02"));
        assertThat(changes.clear()).isEmpty();
    }

    @Test
    void nothingIsWrittenWhileTheWatchedFieldStays() {
        RecordWriteRule.Changes changes = values.apply(object, holding(Map.of("to", "someone", "status", "Done")),
                Map.of("to", "someone", "status", "Done"), SAVER);

        assertThat(changes.set()).isEmpty();
        assertThat(changes.clear()).isEmpty();
    }

    @Test
    void leavingTheValueOrEmptyingTheFieldEmptiesWhatWasWritten() {
        DataRecord held = holding(Map.of("to", "someone", "by", "old", "status", "Done", "on", "2026-01-01"));

        RecordWriteRule.Changes changes = values.apply(object, held, Map.of("status", "Open"), SAVER);

        assertThat(changes.clear()).containsExactlyInAnyOrder("by", "on");
    }

    @Test
    void thePlatformsOwnChangeNamesNobody() {
        RecordWriteRule.Changes changes = values.apply(object, holding(Map.of("to", "a", "by", "old")),
                Map.of("to", "b", "by", "old"), null);

        assertThat(changes.set()).isEmpty();
        assertThat(changes.clear()).containsExactly("by");
    }
}
