package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sheets.SheetPages.PrintSettings;
import app.platform.sheets.internal.SheetDocument.Print;
import app.platform.sheets.internal.SheetDocument.Tab;
import app.platform.sheets.internal.SheetGrid.RowsMode;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Every tab of a template is set up for paper by what it states itself (SH7): the file, the register's print view and
 * the version's description of its pages are made from the one {@link PrintRules}, a tab at a time. No database.
 */
class PrintRulesTabsTest {

    private static Tab tab(String key, Print print) {
        return new Tab(key, key, true, null, print, Map.of(), BlankGrids.of(2, RowsMode.FIXED), Map.of(), Map.of());
    }

    private static JsonNode stored(Tab... tabs) {
        return GridDocs.JSON.readTree(SheetDocumentWriter.write(new SheetDocument(List.of(tabs)))
                .getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void eachTabIsDescribedByWhatItStatesAndInTheOrderOfTheTabs() {
        JsonNode document = stored(tab("main", new Print("A3", "LANDSCAPE", true, true)),
                tab("t2", new Print("LETTER", "PORTRAIT", false, false)), tab("t3", null));

        Map<String, PrintSettings> pages = PrintRules.settingsOfAll(document);

        assertThat(pages.keySet()).containsExactly("main", "t2", "t3");
        assertThat(pages.get("main").paper()).isEqualTo("A3");
        assertThat(pages.get("main").orientation()).isEqualTo("landscape");
        assertThat(pages.get("main").pageWidthMm()).isEqualTo(420);
        assertThat(pages.get("t2").paper()).isEqualTo("LETTER");
        assertThat(pages.get("t2").orientation()).isEqualTo("portrait");
        assertThat(pages.get("t2").pageWidthMm()).isEqualTo(216);
        assertThat(pages.get("t3").paper()).as("a tab that states nothing is A4").isEqualTo("A4");
    }

    @Test
    void theDescriptionOfTheFirstTabIsWhatAOneTabTemplateAlwaysHad() {
        JsonNode document = stored(tab("main", new Print("A3", "LANDSCAPE", true, true)), tab("t2", null));

        assertThat(PrintRules.settings(document)).isEqualTo(PrintRules.settingsOfAll(document).get("main"));
    }
}
