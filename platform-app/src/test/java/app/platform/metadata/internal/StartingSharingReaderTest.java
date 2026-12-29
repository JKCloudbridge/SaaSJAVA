package app.platform.metadata.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.platform.metadata.ObjectDefinition;
import app.platform.security.StartingSharing;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** The starting sharing settings of a shipped object's file (ADR-0324): what loads and what stops the start. */
class StartingSharingReaderTest {

    private static final String SYSTEM_FIELDS = """
            fields:
              - { apiName: id, label: Record ID, type: TEXT, unique: true, settings: { maxLength: 36 } }
              - { apiName: ownerId, label: Owner, type: LOOKUP, settings: { targetObject: User } }
            """;

    private static final String HEAD = """
            apiName: Thing
            label: Thing
            pluralLabel: Things
            fields:
              - { apiName: who, label: Who, type: LOOKUP, indexed: true, settings: { targetObject: User } }
              - { apiName: status, label: Status, type: TEXT, indexed: true }
              - { apiName: note, label: Note, type: TEXT }
            """;

    private static final String SOUND = """
            startingSharing:
              default: PRIVATE
              policies:
                - key: mine
                  name: Mine
                  access: READ_WRITE
                  criterion: { op: IS_CURRENT_USER, field: who }
            """;

    private static ObjectDefinition load(Path dir, String thing) throws IOException {
        Files.writeString(dir.resolve("_system-fields.yml"), SYSTEM_FIELDS);
        Files.writeString(dir.resolve("User.yml"), "apiName: User\nlabel: User\npluralLabel: Users\n");
        Files.writeString(dir.resolve("Thing.yml"), thing);
        return StandardMetadataLoader.load("file:" + dir.toUri().getPath() + "*.yml")
                .object("Thing").orElseThrow();
    }

    @Test
    void aSoundBlockIsRead(@TempDir Path dir) throws IOException {
        StartingSharing sharing = load(dir, HEAD + SOUND).startingSharing();

        assertThat(sharing.defaultAccess()).isEqualTo("PRIVATE");
        assertThat(sharing.policies()).singleElement().satisfies(policy -> {
            assertThat(policy.key()).isEqualTo("mine");
            assertThat(policy.name()).isEqualTo("Mine");
            assertThat(policy.accessLevel()).isEqualTo("READ_WRITE");
            assertThat(policy.criterion().op()).isEqualTo("IS_CURRENT_USER");
        });
    }

    @Test
    void anObjectWithoutTheBlockStartsWithNothing(@TempDir Path dir) throws IOException {
        assertThat(load(dir, HEAD).startingSharing()).isEqualTo(StartingSharing.none());
    }

    static Stream<Arguments> mistakes() {
        String policy = "startingSharing:\n  policies:\n    - { key: a, name: A, access: %s, criterion: %s }\n";
        return Stream.of(
                Arguments.of("a default that is not one", HEAD + "startingSharing: { default: PUBLIC_READ_WRITE }\n",
                        "'default'"),
                Arguments.of("a fixed default as well", HEAD + "sharingDefault: PRIVATE\n" + SOUND,
                        "does not go with"),
                Arguments.of("an access that is not one",
                        HEAD + policy.formatted("ALL", "{ op: IS_CURRENT_USER, field: who }"), "'access'"),
                Arguments.of("a field that is not indexed",
                        HEAD + policy.formatted("READ", "{ op: EQ, field: note, values: [x] }"), "indexed field"),
                Arguments.of("a field that does not exist",
                        HEAD + policy.formatted("READ", "{ op: EQ, field: nothing, values: [x] }"),
                        "is not a field"),
                Arguments.of("the current user on a text",
                        HEAD + policy.formatted("READ", "{ op: IS_CURRENT_USER, field: status }"),
                        "links to a user"),
                Arguments.of("a value with the current user",
                        HEAD + policy.formatted("READ", "{ op: IS_CURRENT_USER, field: who, values: [x] }"),
                        "number of 'values'"),
                Arguments.of("a condition no index answers",
                        HEAD + policy.formatted("READ", "{ op: NE, field: status, values: [x] }"),
                        "from indexes"),
                Arguments.of("delete on an object that keeps its records", HEAD + "retainRecords: true\n"
                        + policy.formatted("READ_WRITE_DELETE", "{ op: IS_CURRENT_USER, field: who }"), "'access'"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("mistakes")
    void aMistakeStopsTheStart(String name, String file, String expected, @TempDir Path dir) {
        assertThatThrownBy(() -> load(dir, file)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(expected);
    }
}
