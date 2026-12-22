package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * What the server says about each tab of a fill-in, for the strip under the grid (SH7, ADR-0264), with no database: how
 * many required values a tab still lacks, whether a tab has a cell for the filler and whether it has one for the
 * reviewer. Only numbers and yes or no leave: no place and no key of a cell.
 */
class FillTabTagsTest {

    private static final FillValidator VALIDATOR = FillFormatThreeTest.VALIDATOR;

    /** Two tabs that name the same rows (r1 to r3) and the same columns (c1, c2); the second is called "second". */
    private static Map<String, Object> twoTabs() {
        Map<String, Object> document = FormulaDocs.named();
        Map<String, Object> second = GridDocs.map();
        second.putAll(TwoDocs.sheet(FormulaDocs.named()));
        second.put("key", "second");
        TwoDocs.sheets(document).add(second);
        return document;
    }

    private static FillStructures structures(Map<String, Object> document) {
        SheetGridValidator.Result result = FormulaDocs.VALIDATOR.check(TwoDocs.bytes(document));
        assertThat(result.problems()).isEmpty();
        return new FillStructures(result.checked().document());
    }

    private static FillCells cells(String... tabs) {
        return VALIDATOR.read("{\"formatVersion\":3,\"sheets\":[" + String.join(",", tabs) + "]}");
    }

    private static String tab(String key, String... rows) {
        return "{\"key\":\"" + key + "\",\"rows\":[" + String.join(",", rows) + "]}";
    }

    private static String row(String id, String cells) {
        return "{\"id\":\"" + id + "\",\"cells\":{" + cells + "}}";
    }

    private static void require(Map<String, Object> document, int sheet, String... cells) {
        Map<String, Object> inputs = GridDocs.map();
        for (String cell : cells) {
            inputs.put(cell, GridDocs.map("required", true));
        }
        TwoDocs.sheets(document).get(sheet).put("inputs", inputs);
    }

    // ---- how many required values a tab still lacks ----

    @Test
    void aTabCountsTheRequiredValuesItStillLacksAndNothingElse() {
        Map<String, Object> document = twoTabs();
        require(document, 1, "r1:c1", "r2:c1", "r3:c2");
        FillStructures structures = structures(document);

        Map<String, Integer> nothing = VALIDATOR.requiredEmptyCounts(structures, cells(tab("main"), tab("second")));
        Map<String, Integer> some = VALIDATOR.requiredEmptyCounts(structures,
                cells(tab("main"), tab("second", row("r1", "\"c1\":\"3\""), row("r3", "\"c2\":\"1\""))));
        Map<String, Integer> all = VALIDATOR.requiredEmptyCounts(structures, cells(tab("main"),
                tab("second", row("r1", "\"c1\":\"3\""), row("r2", "\"c1\":\"4\""), row("r3", "\"c2\":\"1\""))));

        assertThat(nothing).containsEntry("main", 0).containsEntry("second", 3);
        assertThat(some).containsEntry("second", 1);
        assertThat(all).containsEntry("second", 0);
    }

    @Test
    void theTabsAreCountedInTheOrderOfTheRevisionAndAnInformationTabHasNoCount() {
        Map<String, Object> document = twoTabs();
        TwoDocs.sheets(document).get(0).put("fillable", false);
        require(document, 1, "r1:c1");

        Map<String, Integer> counts = VALIDATOR.requiredEmptyCounts(structures(document),
                cells(tab("second")));

        assertThat(counts.keySet()).containsExactly("second");
        assertThat(counts).containsEntry("second", 1);
    }

    @Test
    void aSheetWhereTheFillerAddsTheRowsAndHasNoRowYetLacksOneThing() {
        Map<String, Object> document = twoTabs();
        Map<String, Object> repeating = GridDocs.map();
        repeating.putAll(TwoDocs.sheet(FormulaDocs.repeating()));
        repeating.put("key", "second");
        TwoDocs.sheets(document).set(1, repeating);
        FillStructures structures = structures(document);

        assertThat(VALIDATOR.requiredEmptyCounts(structures, cells(tab("main"), tab("second"))))
                .containsEntry("second", 1);
        assertThat(VALIDATOR.requiredEmptyCounts(structures,
                cells(tab("main"), tab("second", row("x1", "\"c1\":\"1\"")))))
                        .containsEntry("second", 0);
    }

    @Test
    void theCountIsNotCappedWhereTheSubmitMessageIs() {
        Map<String, Object> document = twoTabs();
        // 3 rows by 2 columns = 6 cells, all required: the count is the whole of it.
        require(document, 0, "r1:c1", "r1:c2", "r2:c1", "r2:c2", "r3:c1", "r3:c2");
        FillStructures structures = structures(document);

        assertThat(VALIDATOR.requiredEmptyCounts(structures, cells(tab("main"), tab("second"))))
                .containsEntry("main", 6);
        assertThat(VALIDATOR.completeness(structures, cells(tab("main"), tab("second")))).hasSize(6);
    }

    // ---- who has something to fill on a tab ----

    @Test
    void aTabHasFillerCellsUnlessEveryCellItTakesIsTheReviewers() {
        Map<String, Object> document = twoTabs();
        Map<String, Object> inputs = GridDocs.map();
        for (String row : new String[] {"r1", "r2", "r3"}) {
            for (String column : new String[] {"c1", "c2"}) {
                inputs.put(row + ":" + column, GridDocs.map("class", "reviewer"));
            }
        }
        TwoDocs.sheets(document).get(1).put("inputs", inputs);
        FillStructures structures = structures(document);

        assertThat(FillClassRules.hasFillerCells(structures.of("main"))).as("states nothing: the filler's").isTrue();
        assertThat(FillClassRules.hasReviewerCells(structures.of("main"))).isFalse();
        assertThat(FillClassRules.hasFillerCells(structures.of("second"))).as("all the reviewer's").isFalse();
        assertThat(FillClassRules.hasReviewerCells(structures.of("second"))).isTrue();
    }

    @Test
    void aTabWithOneCellOfEachClassHasBoth() {
        Map<String, Object> document = twoTabs();
        TwoDocs.sheets(document).get(1).put("inputs", GridDocs.map("r1:c1", GridDocs.map("class", "reviewer")));
        FillStructures structures = structures(document);

        assertThat(FillClassRules.hasFillerCells(structures.of("second"))).isTrue();
        assertThat(FillClassRules.hasReviewerCells(structures.of("second"))).isTrue();
    }

    @Test
    void aSheetWhereTheFillerAddsTheRowsHasFillerCellsInItsColumns() {
        FillStructures structures = structures(FormulaDocs.repeating());

        assertThat(FillClassRules.hasFillerCells(structures.of("main"))).isTrue();
    }
}
