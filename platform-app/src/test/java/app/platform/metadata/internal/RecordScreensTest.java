package app.platform.metadata.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.platform.metadata.RecordScreens;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What an object's file may declare about the screens of its records (AP2, ADR-0333). */
class RecordScreensTest {

    private static final String SYSTEM_FIELDS = """
            fields:
              - { apiName: id, label: Record ID, type: TEXT, unique: true, settings: { maxLength: 36 } }
              - { apiName: ownerId, label: Owner, type: LOOKUP, settings: { targetObject: Form } }
            """;

    private static final String FORM = "apiName: Form\nlabel: Form\npluralLabel: Forms\n";

    private static String plan(String fillIsPlatformWritten) {
        return """
                apiName: Plan
                label: Plan
                pluralLabel: Plans
                fields:
                  - { apiName: formId, label: Form, type: LOOKUP, settings: { targetObject: Form } }
                  - { apiName: fillId, label: Fill, type: LOOKUP, platformWritten: %s,
                      settings: { targetObject: Form } }
                  - { apiName: site, label: Site, type: PICKLIST, settings: { values: [{ value: A, label: A }] } }
                  - { apiName: day, label: Day, type: DATE }
                  - { apiName: state, label: State, type: PICKLIST, settings: { values: [{ value: Done, label: D }] } }
                fillTabs:
                  - { key: plan, label: Plan, template: formId, fill: fillId, filledBy: ownerId, plant: site,
                      period: day, status: state, closedIn: [Done] }
                offers:
                  - { field: formId, rule: published-forms, by: site, choose: Choose., none: None. }
                printView: true
                """.formatted(fillIsPlatformWritten);
    }

    private static String load(Path dir, String plan) throws IOException {
        Files.writeString(dir.resolve("_system-fields.yml"), SYSTEM_FIELDS);
        Files.writeString(dir.resolve("Form.yml"), FORM);
        Files.writeString(dir.resolve("Plan.yml"), plan);
        return "file:" + dir.toUri().getPath() + "*.yml";
    }

    @Test
    void aFillInTabAnOfferAndAViewAreRead(@TempDir Path dir) throws IOException {
        RecordScreens screens = StandardMetadataLoader.load(load(dir, plan("true"))).object("Plan").orElseThrow()
                .behaviour().screens();

        assertThat(screens.fillTab("plan")).hasValueSatisfying(tab -> {
            assertThat(tab.fillField()).isEqualTo("fillId");
            assertThat(tab.closedIn()).containsExactly("Done");
            assertThat(tab.submitByPerson()).isFalse();
        });
        assertThat(screens.offers()).containsKey("formId");
        assertThat(screens.printView()).isTrue();
    }

    @Test
    void theLinkToTheFillInIsOneOnlyThePlatformWrites(@TempDir Path dir) throws IOException {
        String location = load(dir, plan("false"));

        assertThatThrownBy(() -> StandardMetadataLoader.load(location)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("only the platform writes");
    }
}
