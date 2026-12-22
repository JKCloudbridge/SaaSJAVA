package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestDatabase;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations.Organization;
import app.platform.testsupport.tenancy.TenantFixtures;
import com.jayway.jsonpath.JsonPath;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Format version 2 on the sheets endpoints and the real database (SH1A, ADR-0251; the only format since RV1, ADR-0304):
 * a document is stored in its one form with the hash of that form; a copy of a version as a new draft is the same
 * document with the same hash; the limits the screen reads state the numbers; a document of the retired format
 * version 1 is refused by the validator and by the database; and a version of that format that is still stored (a
 * laptop from before RV1) is answered in fixed words, never with an error of the server.
 */
@PlatformIntegrationTest
class SheetFormatTwoIT extends SheetSupport {

    /** The smallest document of the retired format version 1. */
    private static final String RETIRED = "{\"formatVersion\":1,\"dimension\":2,\"rowsMode\":\"FIXED\",\"columns\":"
            + "[{\"id\":\"c1\",\"label\":\"A\",\"type\":\"text\"}],\"headerRows\":[],\"rows\":[],\"cells\":{},"
            + "\"merges\":[]}";

    private static String rich() {
        return json(TwoDocs.rich());
    }

    // ---- stored in one form ----

    @Test
    void aDocumentIsStoredInItsOneFormWithTheHashOfThatForm() {
        Setting setting = setting();
        String owner = template(setting.admin());
        firstVersion(setting.admin(), owner, 2);

        Response saved = save(setting.admin(), owner, 1, 0, rich());

        assertThat(saved.status()).as(saved.body()).isEqualTo(200);
        Response read = read(setting.admin(), owner, 1);
        assertThat(JsonPath.<Integer>read(read.body(), "$.data.grid.formatVersion")).isEqualTo(2);
        // The database keeps the keys of its own JSON type in its own order, so the text it gives back is not the text
        // that was hashed. The hash is the hash of the canonical text: write that text again from what was read back.
        SheetGridValidator.Result again = new SheetGridValidator(SheetProperties.Limits.standard(),
                new SheetSchemas()).check(json(JsonPath.<Map<String, Object>>read(read.body(), "$.data.grid"))
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(again.problems()).isEmpty();
        assertThat(JsonPath.<String>read(read.body(), "$.data.version.gridHash"))
                .isEqualTo(SheetGridWriter.hex(again.checked().hash()));
        assertThat(JsonPath.<String>read(read.body(), "$.data.grid.sheets[0].cells['h1:c1'].look.fill"))
                .isEqualTo("#ffeecc");
    }

    @Test
    void theSameMeaningSavedInAnotherOrderOfKeysHasTheSameHash() {
        Setting setting = setting();
        String owner = template(setting.admin());
        firstVersion(setting.admin(), owner, 2);
        Response first = save(setting.admin(), owner, 1, 0, rich());
        String hash = JsonPath.read(first.body(), "$.data.gridHash");

        Response second = save(setting.admin(), owner, 1, JsonPath.<Number>read(first.body(), "$.data.version")
                .longValue(), json(GridDocs.shuffled(TwoDocs.rich(), new java.util.Random(11))));

        assertThat(second.status()).as(second.body()).isEqualTo(200);
        assertThat(JsonPath.<String>read(second.body(), "$.data.gridHash")).isEqualTo(hash);
    }

    @Test
    void aNewDraftCopiedFromAVersionInFormatVersionTwoIsTheSameDocumentWithTheSameHash() {
        Setting setting = setting();
        String owner = template(setting.admin());
        firstVersion(setting.admin(), owner, 2);
        assertThat(save(setting.admin(), owner, 1, 0, rich()).status()).isEqualTo(200);
        walkTo(setting.organization(), owner, 1, "IN_REVIEW", "APPROVED", "ACTIVE");
        Response one = read(setting.admin(), owner, 1);

        Response copy = startFrom(setting.admin(), owner, null);

        assertThat(copy.status()).as(copy.body()).isEqualTo(201);
        assertThat(JsonPath.<String>read(copy.body(), "$.data.gridHash"))
                .isEqualTo(JsonPath.<String>read(one.body(), "$.data.version.gridHash"));
        Response two = read(setting.admin(), owner, 2);
        assertThat(JsonPath.<Map<String, Object>>read(two.body(), "$.data.grid"))
                .as("the look, the link, the panes, the page set-up and the stated cells came with it")
                .isEqualTo(JsonPath.<Map<String, Object>>read(one.body(), "$.data.grid"));
    }

    @Test
    void whatIsRefusedIsRefusedInFixedWordsThatRepeatNothingTyped() {
        Setting setting = setting();
        String owner = template(setting.admin());
        firstVersion(setting.admin(), owner, 2);
        Map<String, Object> document = TwoDocs.rich();
        TwoDocs.sheet(document).put("title", "<b>HOSTILEMARK</b>");

        Response refused = save(setting.admin(), owner, 1, 0, json(document));

        assertThat(refused.status()).as(refused.body()).isEqualTo(400);
        assertThat(refused.body()).contains("grid.sheets[0].title").doesNotContain("HOSTILEMARK");
        assertThat(JsonPath.<Integer>read(read(setting.admin(), owner, 1).body(), "$.data.version.version"))
                .as("nothing was stored").isEqualTo(0);
    }

    // ---- what the screen is told ----

    @Test
    void theLimitsTheScreenReadsStateTheNumbersOfFormatVersionTwo() {
        Setting setting = setting();
        String owner = template(setting.admin());
        firstVersion(setting.admin(), owner, 2);

        Response list = setting.admin().get(versions(owner));

        assertThat(JsonPath.<Integer>read(list.body(), "$.data.limits.maxFixedTextChars")).isEqualTo(5_000);
        assertThat(JsonPath.<Integer>read(list.body(), "$.data.limits.minColumnWidth")).isEqualTo(8);
        assertThat(JsonPath.<Integer>read(list.body(), "$.data.limits.maxColumnWidth")).isEqualTo(1_000);
        assertThat(JsonPath.<Integer>read(list.body(), "$.data.limits.minRowHeight")).isEqualTo(4);
        assertThat(JsonPath.<Integer>read(list.body(), "$.data.limits.maxRowHeight")).isEqualTo(600);
        assertThat(JsonPath.<Integer>read(list.body(), "$.data.limits.maxSheets")).isEqualTo(8);
        assertThat(JsonPath.<Integer>read(list.body(), "$.data.limits.maxFilesPerCell")).isEqualTo(5);
        assertThat(JsonPath.<Integer>read(list.body(), "$.data.limits.maxLinkChars")).isEqualTo(2_000);
        assertThat(list.body()).as("the switch of RV1 is gone").doesNotContain("formatTwoEnabled");
    }

    // ---- the retired format version 1 (RV1) ----

    @Test
    void aDocumentOfTheRetiredFormatIsRefusedWhenSavedAndByTheDatabase() {
        Setting setting = setting();
        String owner = template(setting.admin());
        firstVersion(setting.admin(), owner, 2);

        Response saved = save(setting.admin(), owner, 1, 0, RETIRED);

        assertThat(saved.status()).as(saved.body()).isEqualTo(400);
        assertThat(JsonPath.<String>read(saved.body(), "$.error.code")).isEqualTo("VALIDATION_ERROR");
        assertThat(JsonPath.<List<String>>read(saved.body(), "$.error.fields['grid.formatVersion']"))
                .containsExactly(SheetFormats.SHEET_RETIRED);
        assertThatThrownBy(() -> storeAsTheOwner(setting.organization(), owner, 1, false))
                .as("the database refuses it too (V099)").hasRootCauseInstanceOf(SQLException.class)
                .rootCause().hasMessageContaining("format version 2");
        assertThat(JsonPath.<Integer>read(read(setting.admin(), owner, 1).body(), "$.data.grid.formatVersion"))
                .as("nothing was stored").isEqualTo(2);
    }

    @Test
    void aStoredVersionOfTheRetiredFormatIsAnsweredInFixedWordsAndNeverWithAnErrorOfTheServer() {
        Setting setting = setting();
        String owner = template(setting.admin());
        firstVersion(setting.admin(), owner, 2);
        storeAsTheOwner(setting.organization(), owner, 1, true);

        Response listed = setting.admin().get(versions(owner));
        Response opened = read(setting.admin(), owner, 1);
        Response calculated = setting.admin().get(versions(owner) + "/1/calculation");

        assertThat(listed.status()).as("the list reads no grid").isEqualTo(200);
        for (Response answer : List.of(opened, calculated)) {
            assertThat(answer.status()).as(answer.body()).isEqualTo(409);
            assertThat(JsonPath.<String>read(answer.body(), "$.error.message")).isEqualTo(SheetFormats.SHEET_RETIRED);
        }
    }

    /**
     * Writes the retired format into the draft as the owner role, the way a database from before RV1 holds it. With
     * {@code past} the guard of V099 is set aside for this one statement, which only the owner of the table can do.
     */
    private static void storeAsTheOwner(Organization organization, String owner, int number, boolean past) {
        try (Connection connection = TestDatabase.ownerConnection()) {
            connection.setAutoCommit(false);
            TenantFixtures.setTenant(connection, organization.id());
            try (Statement plain = connection.createStatement()) {
                if (past) {
                    plain.execute("alter table sheet_version disable trigger sheet_version_format_guard");
                }
                try (PreparedStatement update = connection.prepareStatement("update sheet_version set "
                        + "version = version + 1, "
                        + "grid = cast(? as jsonb) where owner_id = ? and version_no = ?")) {
                    update.setString(1, RETIRED);
                    update.setObject(2, UUID.fromString(owner));
                    update.setInt(3, number);
                    assertThat(update.executeUpdate()).isEqualTo(1);
                }
                if (past) {
                    plain.execute("alter table sheet_version enable trigger sheet_version_format_guard");
                }
            }
            connection.commit();
        } catch (SQLException e) {
            throw new IllegalStateException("The database refused the grid", e);
        }
    }
}
