package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sheets.FillContext;
import app.platform.sheets.internal.FillValues.Kind;
import app.platform.sheets.internal.FillValues.Part;
import app.platform.sheets.internal.FillValues.Value;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The values of the labels of a fill-in (L1, ADR-0306; FF2, ADR-0193, before), with no database: which cells are
 * copied for a report, in which typed form, for which month and with which name. The copy is derived from the pinned
 * document, the cells, the calculated answers and the context alone, so it can be tested here.
 *
 * <p>The document is {@link LabelDocs#valid()}: a cell label at {@code main r1:c2}, a period series along {@code r2}
 * with its target on {@code r3}, a dimension series along {@code r1} named by the header row, a list on {@code t2 l1}
 * and a cell label at {@code r1:c1}, whose column is text.
 */
class FillValuesTest {

    private static final SheetGridValidator GRID = new SheetGridValidator(SheetProperties.Limits.standard(),
            new SheetSchemas());

    private static FillStructures structures(Map<String, Object> document) {
        SheetGridValidator.Result result = GRID.check(GridDocs.bytes(document));
        assertThat(result.problems()).isEmpty();
        return new FillStructures(result.checked().document());
    }

    private static String rows(String... rows) {
        return String.join(",", rows);
    }

    private static String row(String id, String cells) {
        return "{\"id\":\"" + id + "\",\"cells\":{" + cells + "}}";
    }

    private static FillCells cells(FillStructures structures, String main, String listed) {
        String body = "{\"formatVersion\":3,\"sheets\":[{\"key\":\"main\",\"rows\":[" + main + "]},"
                + "{\"key\":\"t2\",\"rows\":[" + listed + "]}]}";
        FillValidator.Result result = FillFormatThreeTest.VALIDATOR.check(body.getBytes(StandardCharsets.UTF_8),
                structures);
        assertThat(result.problems()).isEmpty();
        return result.checked().cells();
    }

    /** The fill-in this class reads: every label has something, the last target point and a few cells are empty. */
    private static FillCells filled(FillStructures structures) {
        return cells(structures,
                rows(row("r1", "\"c1\":\"7\",\"c2\":\"80.5\",\"c3\":\"10\",\"c4\":\"11\""),
                        row("r2", "\"c2\":\"1\",\"c3\":\"2\",\"c4\":\"3\""),
                        row("r3", "\"c2\":\"90\",\"c3\":\"91\"")),
                rows(row("a1", "\"l1\":\"3\""), row("a2", "\"l1\":\"4\",\"l2\":\"x\"")));
    }

    private static List<Value> valuesOf(List<Value> all, String labelId) {
        return all.stream().filter(value -> value.labelId().equals(labelId)).toList();
    }

    @Test
    void everyLabelGivesTheValuesItHasAndNothingForAnEmptyCell() {
        FillStructures structures = structures(LabelDocs.valid());

        List<Value> values = FillValues.of(structures, filled(structures), null, FillContext.NONE);

        // 1 cell + 3 series points + 2 target points (the third is empty) + 2 dimension points + 2 listed + 1 cell
        assertThat(values).hasSize(11);
        assertThat(valuesOf(values, "lbl00001")).singleElement().satisfies(value -> {
            assertThat(value.kind()).isEqualTo(Kind.NUMBER);
            assertThat(value.number()).isEqualByComparingTo(new BigDecimal("80.5"));
            assertThat(value.rowId()).isEqualTo("r1");
            assertThat(value.columnId()).isEqualTo("c2");
        });
        assertThat(valuesOf(values, "lbl00004")).extracting(Value::rowId).containsExactly("a1", "a2");
        assertThat(valuesOf(values, "lbl00004")).extracting(Value::sheetKey).containsOnly("t2");
    }

    @Test
    void aTargetSeriesIsKeptApartFromTheValuesOfItsLabel() {
        FillStructures structures = structures(LabelDocs.valid());

        List<Value> series = valuesOf(FillValues.of(structures, filled(structures), null, FillContext.NONE),
                "lbl00002");

        assertThat(series).filteredOn(value -> value.part() == Part.VALUE).extracting(Value::columnId)
                .containsExactly("c2", "c3", "c4");
        assertThat(series).filteredOn(value -> value.part() == Part.TARGET).extracting(Value::rowId)
                .containsOnly("r3");
        assertThat(series).filteredOn(value -> value.part() == Part.TARGET).extracting(Value::columnId)
                .containsExactly("c2", "c3");
    }

    @Test
    void theMonthsOfAPeriodSeriesFollowTheFinancialYearOfTheFillIn() {
        FillStructures structures = structures(LabelDocs.valid());
        FillCells cells = filled(structures);

        List<Value> yearly = valuesOf(FillValues.of(structures, cells, null,
                new FillContext("PLANT", "FY2026", 4)), "lbl00002");
        List<Value> januaryStart = valuesOf(FillValues.of(structures, cells, null,
                new FillContext("PLANT", "FY2026", 1)), "lbl00002");

        assertThat(yearly).filteredOn(value -> value.part() == Part.VALUE).extracting(Value::period)
                .containsExactly(LocalDate.of(2026, 4, 1), LocalDate.of(2026, 5, 1), LocalDate.of(2026, 6, 1));
        assertThat(januaryStart).filteredOn(value -> value.part() == Part.VALUE).extracting(Value::period)
                .containsExactly(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 1), LocalDate.of(2026, 3, 1));
    }

    @Test
    void aFinancialYearThatCrossesTheNewYearGivesTheRightCalendarMonths() {
        // month 1 to 3 of a year that starts in November are November, December and January of the next year
        assertThat(FillValues.monthOfPoint(new FillContext("P", "FY2026", 11), 1)).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(FillValues.monthOfPoint(new FillContext("P", "FY2026", 11), 3)).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(FillValues.monthOfPoint(new FillContext("P", "FY2026", 4), 12)).isEqualTo(LocalDate.of(2027, 3, 1));
    }

    @Test
    void aMonthlyFillInGivesItsMonthToEveryValueAndMapsAPeriodSeriesIntoItsOwnYear() {
        FillStructures structures = structures(LabelDocs.valid());
        FillCells cells = filled(structures);

        List<Value> may = FillValues.of(structures, cells, null, new FillContext("PLANT", "2026-05", 4));

        assertThat(valuesOf(may, "lbl00001")).extracting(Value::period).containsExactly(LocalDate.of(2026, 5, 1));
        // May of 2026 is in the year that began in April 2026, so month 1 is April 2026
        assertThat(valuesOf(may, "lbl00002")).filteredOn(value -> value.part() == Part.VALUE)
                .extracting(Value::period)
                .containsExactly(LocalDate.of(2026, 4, 1), LocalDate.of(2026, 5, 1), LocalDate.of(2026, 6, 1));
        // February 2026 is in the year that began in April 2025
        List<Value> february = FillValues.of(structures, cells, null, new FillContext("PLANT", "2026-02", 4));
        assertThat(valuesOf(february, "lbl00002")).filteredOn(value -> value.part() == Part.VALUE)
                .extracting(Value::period).first().isEqualTo(LocalDate.of(2025, 4, 1));
    }

    @Test
    void aFillInWithNoPeriodGivesNoMonthAndADimensionSeriesKeepsTheNamesOfItsPointsFromTheHeader() {
        FillStructures structures = structures(LabelDocs.valid());

        List<Value> values = FillValues.of(structures, filled(structures), null, FillContext.NONE);

        assertThat(values).extracting(Value::period).containsOnlyNulls();
        assertThat(valuesOf(values, "lbl00003")).extracting(Value::point).containsExactly("May", "Jun");
    }

    @Test
    void theNamesOfThePointsOfADimensionSeriesComeFromTheCellsThatNameThem() {
        Map<String, Object> document = LabelDocs.valid();
        // the header row names the points: put a word over each of them
        @SuppressWarnings("unchecked") // built by LabelDocs
        Map<String, Object> cells = (Map<String, Object>) LabelDocs.sheet(document, 0).get("cells");
        cells.put("h1:c3", GridDocs.map("value", "May"));
        cells.put("h1:c4", GridDocs.map("value", "June"));
        FillStructures structures = structures(document);

        List<Value> values = valuesOf(FillValues.of(structures, filled(structures), null, FillContext.NONE),
                "lbl00003");

        assertThat(values).extracting(Value::point).containsExactly("May", "June");
        assertThat(values).extracting(Value::columnId).containsExactly("c3", "c4");
    }

    @Test
    void aPlainNumberTypedIntoATextCellIsANumberForAMeasureButAListColumnKeepsItsType() {
        Map<String, Object> document = LabelDocs.valid();
        // a list label on the text column of the same sheet
        LabelDocs.labels(document).add(LabelDocs.listColumn("lbl00006", "notes", "t2", "l2"));
        FillStructures structures = structures(document);
        FillCells cells = cells(structures, rows(row("r1", "\"c1\":\"7\""), row("r2", ""), row("r3", "")),
                rows(row("a1", "\"l2\":\"12\"")));

        List<Value> values = FillValues.of(structures, cells, null, FillContext.NONE);

        assertThat(valuesOf(values, "lbl00005")).singleElement().satisfies(value -> {
            assertThat(value.kind()).isEqualTo(Kind.NUMBER);
            assertThat(value.number()).isEqualByComparingTo("7");
        });
        // a list column keeps what its column is: "12" in a text column is text, so a report finds it as typed
        assertThat(valuesOf(values, "lbl00006")).singleElement().extracting(Value::kind).isEqualTo(Kind.TEXT);
    }

    @Test
    void aCalculatedCellGivesItsAnswerAndAnErrorAnswerGivesNothing() {
        Map<String, Object> document = FormulaDocs.named();
        FormulaDocs.withCell(document, "r3:c1", "@{c1,r1}+@{c1,r2}");
        FormulaDocs.withCell(document, "r3:c2", "@{c1,r1}/0");
        document.put("labels", LabelDocs.list(LabelDocs.cell("lbl00001", "total", "main", "r3", "c1"),
                LabelDocs.cell("lbl00002", "broken", "main", "r3", "c2")));
        FillStructures structures = structures(document);
        FillCells cells = FillFormatThreeTest.VALIDATOR.check(("{\"formatVersion\":3,\"sheets\":[{\"key\":\"main\","
                + "\"rows\":[" + row("r1", "\"c1\":\"2\"") + "," + row("r2", "\"c1\":\"3\"") + "," + row("r3", "")
                + "]}]}").getBytes(StandardCharsets.UTF_8), structures).checked().cells();

        List<Value> values = FillValues.of(structures, cells, new FillCalculations(
                new FormulaProperties(4000, 32, 1000, 100_000, 100_000, 2000, 10, 500)).calculate(structures, cells),
                FillContext.NONE);

        assertThat(values).hasSize(1);
        assertThat(values.get(0).labelId()).isEqualTo("lbl00001");
        assertThat(values.get(0).number()).isEqualByComparingTo("5");
    }

    @Test
    void aDocumentWithNoLabelHasNothingToKeep() {
        FillStructures structures = structures(LabelDocs.base());

        assertThat(FillValues.hasLabels(structures)).isFalse();
        assertThat(FillValues.hasLabels(structures(LabelDocs.valid()))).isTrue();
    }

    @Test
    void nothingPrintsAValue() {
        FillStructures structures = structures(LabelDocs.valid());
        Value value = FillValues.of(structures, filled(structures), null, FillContext.NONE).get(0);

        assertThat(value.toString()).doesNotContain("80.5");
        assertThat(new FillContext("PLANT-NAME", "FY2026", 4).toString()).doesNotContain("PLANT-NAME");
    }
}
