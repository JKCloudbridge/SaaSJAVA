package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sheets.internal.FillReadStore.Kept;
import app.platform.sheets.internal.FillReadStore.Kind;
import app.platform.sheets.internal.FillReadStore.State;
import app.platform.sheets.internal.formula.FormulaLimits;
import app.platform.sheets.internal.formula.XlError;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The references to a cell of another template that a stored sheet holds, with no database (X1, ADR-0322): which are
 * listed and in what order, what the calculator does with the values a fill-in kept for them, and that a reference with
 * no kept value is never zero.
 */
class ExternalReadsTest {

    private static final String OWNER = "00000000-0000-4000-8000-000000000001";
    private static final FormulaLimits LIMITS = FormulaLimits.DEFAULTS;

    private static SheetDocument documentWith(String formula) {
        SheetGridValidator.Result result = FormulaDocs.VALIDATOR.check(TwoDocs.bytes(
                FormulaDocs.withCell(FormulaDocs.named(), "r3:c2", formula)));
        assertThat(result.problems()).isEmpty();
        return result.checked().document();
    }

    @Test
    void aSheetThatReadsNothingFromOtherTemplatesListsNothing() {
        SheetDocument document = documentWith("@{c1,r1}+@{c1,r2}");

        assertThat(ExternalReads.any(document)).isFalse();
        assertThat(ExternalReads.of(document, LIMITS)).isEmpty();
    }

    @Test
    void theReferencesAreListedInTheOrderTheyAreWrittenWithTheNameOfTheirKeptValue() {
        SheetDocument document = documentWith("@{c1,r1,,main," + OWNER + "}+@{c2,r2,cr,main," + OWNER + ",am4}");

        List<ExternalReads.Read> reads = ExternalReads.of(document, LIMITS);

        assertThat(ExternalReads.any(document)).isTrue();
        assertThat(reads).hasSize(2);
        assertThat(reads.get(0).ordinal()).isZero();
        assertThat(reads.get(0).key()).isEqualTo("main|c:r3:c2|0");
        assertThat(reads.get(0).ref().owner()).isEqualTo(OWNER);
        assertThat(reads.get(1).ordinal()).isEqualTo(1);
        assertThat(reads.get(1).options().approvedOnly()).isTrue();
        assertThat(reads.get(1).options().month()).isEqualTo(4);
        assertThat(reads.get(1).options().spelling()).isEqualTo("am4");
        assertThat(reads.get(1).toString()).doesNotContain(OWNER);
    }

    @Test
    void aReferenceInsideTheTemplateIsNotListed() {
        SheetDocument document = documentWith("@{c1,r1}+@{c1,r1,,main}");

        assertThat(ExternalReads.of(document, LIMITS)).isEmpty();
    }

    @Test
    void aCellWithoutAPeriodAxisHasNoMonth() {
        SheetDocument document = documentWith("@{c1,r1,,main," + OWNER + ",c}");

        assertThat(ExternalReads.of(document, LIMITS).get(0).monthPosition()).isZero();
    }

    private static SheetCalculator.Answer answerOf(SheetDocument document, Map<String, Object> kept) {
        SheetCalculator.Inputs inputs = SheetCalculator.Inputs.none().withExternals(kept);
        return SheetCalculator.calculateAll(document.sheets(), Map.of("main", inputs), LIMITS).get("main").cells()
                .get("r3:c2");
    }

    @Test
    void theCalculatorUsesTheKeptValueOfAReference() {
        SheetDocument document = documentWith("@{c1,r1,,main," + OWNER + "}+1");

        SheetCalculator.Answer answer = answerOf(document, Map.of("c:r3:c2|0", 5.0));

        assertThat(answer.kind()).isEqualTo(SheetCalculator.Kind.NUMBER);
        assertThat(answer.value()).isEqualTo("6");
    }

    @Test
    void aReferenceWithNoKeptValueIsNotAvailableAndNeverZero() {
        SheetDocument document = documentWith("@{c1,r1,,main," + OWNER + "}*2");

        SheetCalculator.Answer answer = answerOf(document, Map.of());

        assertThat(answer.kind()).isEqualTo(SheetCalculator.Kind.ERROR);
        assertThat(answer.value()).isEqualTo("#N/A");
    }

    @Test
    void aKeptErrorStaysThatError() {
        SheetDocument document = documentWith("@{c1,r1,,main," + OWNER + "}");

        assertThat(answerOf(document, Map.of("c:r3:c2|0", XlError.REF)).value()).isEqualTo("#REF!");
    }

    @Test
    void theKeptValuesAreGivenToTheCalculatorBySheetAndName() {
        Kept number = new Kept("main", "c:r3:c2", 0, UUID.fromString(OWNER), State.KEPT, "Fill", UUID.randomUUID(), 1,
                "APPROVED", "2026-04", null, Kind.NUMBER, null, new BigDecimal("12.50"), null, null, null);
        Kept gone = Kept.without("main", "c:r3:c2", 1, UUID.fromString(OWNER), State.GONE);
        Kept nothing = Kept.without("main", "c:r3:c2", 2, UUID.fromString(OWNER), State.CANNOT_READ);
        Kept error = new Kept("t2", "k:c1", 0, UUID.fromString(OWNER), State.KEPT, "Fill", UUID.randomUUID(), 1,
                "DRAFT", null, null, Kind.ERROR, null, null, null, "#DIV/0!", null);

        Map<String, Map<String, Object>> byKey = FillReadValues.byKey(List.of(number, gone, nothing, error));

        assertThat(byKey.get("main")).containsEntry("c:r3:c2|0", 12.5).containsEntry("c:r3:c2|1", XlError.REF)
                .doesNotContainKey("c:r3:c2|2");
        assertThat(byKey.get("t2")).containsEntry("k:c1|0", new XlError("#DIV/0!"));
        assertThat(number.toString()).doesNotContain("12.5").doesNotContain("Fill");
    }
}
