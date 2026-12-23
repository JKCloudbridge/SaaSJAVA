package app.platform.sheets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.platform.sheets.MeasureFormulas.Compiled;
import app.platform.sheets.MeasureFormulas.Limits;
import app.platform.sheets.MeasureFormulas.Refused;
import app.platform.sheets.internal.formula.FormulaWords;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The formulas over the totals of a report group (R1C, ADR-0310) held to the hostile corpus
 * {@code sheets/hostile-measure-formulas.txt}, to the rules of the answer (no value in, no value out; a division by zero
 * is no value, never zero) and to a reference interpreter over random formulas. No database. The pattern of
 * {@code SheetHostileCorpusTest}.
 */
class MeasureFormulasTest {

    private static final String CORPUS = "/sheets/hostile-measure-formulas.txt";
    private static final Limits LIMITS = new Limits(400, 8, 100, 10_000);
    private static final MeasureFormulas FORMULAS = MeasureFormulas.create();

    private record Line(String code, String reason, int totals, String formula) {
    }

    private static String text(String formula) {
        return switch (formula) {
            case "LONG" -> "@{m0}" + "+1".repeat(200);
            case "DEEP" -> "(".repeat(9) + "@{m0}" + ")".repeat(9);
            case "BUSY" -> "@{m0}" + "+1".repeat(60);
            default -> formula;
        };
    }

    private static List<Line> corpus() throws IOException {
        List<Line> lines = new ArrayList<>();
        try (InputStream stream = MeasureFormulasTest.class.getResourceAsStream(CORPUS);
                BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String text;
            while ((text = reader.readLine()) != null) {
                if (text.isBlank() || text.startsWith("#")) {
                    continue;
                }
                String[] parts = text.split(" \\| ", 3);
                String[] spec = parts[2].split(":", 2);
                lines.add(new Line(parts[0].trim(), parts[1].trim(), Integer.parseInt(spec[0].trim()),
                        text(spec.length < 2 ? "" : spec[1])));
            }
        }
        return lines;
    }

    static Stream<Arguments> lines() throws IOException {
        return corpus().stream().map(line -> Arguments.of(line.code() + " | " + line.reason(), line));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("lines")
    void everyHostileFormulaIsRefusedWithItsCodeAndRepeatsNothingTyped(String name, Line line) {
        Refused refused = null;
        try {
            FORMULAS.compile(line.formula(), line.totals(), LIMITS);
        } catch (Refused caught) {
            refused = caught;
        }

        assertThat(refused).as(name).isNotNull();
        assertThat(refused.code()).as(name).isEqualTo(line.code());
        assertThat(refused.words()).as(name).isNotBlank();
        for (String typed : List.of("budget", "SYSTEM", "EXEC", "OPEN", "scorelbl1", "unfinished", "x1")) {
            assertThat(refused.code() + " " + refused.words() + " " + refused.getMessage()).as(name)
                    .doesNotContain(typed);
        }
    }

    @Test
    void everyCodeTheCalculatorCanGiveHasALineInTheCorpusAndEveryParserReasonOfTheCorpusIsAKnownOne()
            throws IOException {
        String source = Files.readString(
                Path.of("src/main/java/app/platform/sheets/internal/DefaultMeasureFormulas.java"));
        Set<String> own = new TreeSet<>();
        Matcher matcher = Pattern.compile("new Refused\\(\"([a-z_]*[a-z])\"").matcher(source);
        while (matcher.find()) {
            own.add(matcher.group(1));
        }
        Set<String> inCorpus = new TreeSet<>(corpus().stream().map(Line::code).toList());

        own.remove("formula");
        own.remove("formula_");
        assertThat(own).isNotEmpty();
        assertThat(inCorpus).containsAll(own);
        for (String code : inCorpus) {
            if (code.startsWith("formula_")) {
                assertThat(FormulaWords.known(code.substring("formula_".length()))).as(code).isTrue();
            } else {
                assertThat(own).as(code).contains(code);
            }
        }
        // The one function the calculator takes away from the list of the sheets is the ones that need a range.
        assertThat(inCorpus).contains("formula_function_not_allowed");
    }

    // ---- the answer ----

    private static String calculate(String formula, String... totals) {
        Compiled compiled = FORMULAS.compile(formula, totals.length, LIMITS);
        return compiled.calculate(Arrays.asList(totals));
    }

    @Test
    void aFormulaGivesTheNumberOfItsGroupAsPlainDigits() {
        assertThat(calculate("@{m0}-@{m1}", "90", "85")).isEqualTo("5");
        assertThat(calculate("@{m0}-85", "70.5")).isEqualTo("-14.5");
        assertThat(calculate("@{m0}/@{m1}", "1", "3")).as("fifteen significant digits").isEqualTo("0.333333333333333");
        assertThat(calculate("ROUND(@{m0}/@{m1},2)", "2", "3")).isEqualTo("0.67");
        assertThat(calculate("@{m0}*100", "0.9000000000")).isEqualTo("90");
        assertThat(calculate("@{m0}*POWER(10,20)", "1")).as("never an exponent")
                .isEqualTo("100000000000000000000");
    }

    @Test
    void precedenceBracketsAndTheFixedFunctionsAreThoseOfTheSheets() {
        assertThat(calculate("@{m0}+@{m1}*2", "1", "3")).isEqualTo("7");
        assertThat(calculate("(@{m0}+@{m1})*2", "1", "3")).isEqualTo("8");
        assertThat(calculate("-@{m0}+50%", "3")).isEqualTo("-2.5");
        assertThat(calculate("MAX(@{m0},@{m1})", "4", "9")).isEqualTo("9");
        assertThat(calculate("IF(@{m0}<85,1,0)", "70")).isEqualTo("1");
        assertThat(calculate("IF(@{m0}<85,1,0)", "90")).isEqualTo("0");
        assertThat(calculate("IFERROR(@{m0}/@{m1},-1)", "1", "0")).as("the sheets' own IFERROR").isEqualTo("-1");
    }

    @Test
    void aGroupThatHasNoValueForATotalTheFormulaReadsHasNoValueAndNeverZero() {
        assertThat(calculate("@{m0}-@{m1}", null, "85")).isNull();
        assertThat(calculate("@{m0}-@{m1}", "90", null)).isNull();
        assertThat(calculate("@{m0}*0", (String) null)).as("not 0 times nothing").isNull();
        assertThat(calculate("@{m0}+1", "90", null)).as("a total the formula does not read may be missing")
                .isEqualTo("91");
        assertThat(calculate("@{m0}", "not a number")).as("a latest value that is text").isNull();
    }

    @Test
    void anAnswerThatIsNotANumberIsNoValueNotAnErrorCodeAndNotZero() {
        assertThat(calculate("@{m0}/@{m1}", "1", "0")).as("division by zero").isNull();
        assertThat(calculate("SQRT(@{m0})", "-1")).isNull();
        assertThat(calculate("IF(@{m0}>1,\"high\",\"low\")", "5")).as("a text").isNull();
        assertThat(calculate("@{m0}>1", "5")).as("true is 1").isEqualTo("1");
        assertThat(calculate("@{m0}>1", "0")).as("false is 0").isEqualTo("0");
        assertThat(calculate("POWER(@{m0},@{m0})", "1000")).as("a number out of range").isNull();
    }

    @Test
    void aSpaceAroundAFormulaDoesNotMatterAndTheLimitsAreTheBoundsOfTheCaller() {
        assertThat(calculate("  @{m0}+1  ", "1")).isEqualTo("2");
        assertThatThrownBy(() -> FORMULAS.compile("@{m0}+1", 1, new Limits(3, 8, 100, 1_000)))
                .isInstanceOf(Refused.class).extracting(thrown -> ((Refused) thrown).code())
                .isEqualTo("formula_too_long");
        assertThatThrownBy(() -> new Limits(0, 1, 1, 1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theCompiledFormulaAndTheRefusalPrintNothingOfTheText() {
        Compiled compiled = FORMULAS.compile("@{m0}+12345", 1, LIMITS);

        assertThat(compiled.toString()).doesNotContain("12345").doesNotContain("m0");
        Refused refused = new Refused("code_x", "Fixed words.");
        assertThat(refused.getMessage()).isEqualTo("code_x");
        assertThat(refused.getCause()).isNull();
    }

    // ---- against a reference interpreter ----

    /** A random formula as text and as the number it must give, worked out with the plain arithmetic of doubles. */
    private interface Reference {

        String text();

        /** The value, or null when the group has no value or the arithmetic has none. */
        Double value(Double[] totals);
    }

    private static Reference random(Random random, int depth, int totals) {
        if (depth == 0 || random.nextInt(4) == 0) {
            if (random.nextBoolean()) {
                int position = random.nextInt(totals);
                return new Reference() {
                    @Override
                    public String text() {
                        return "@{m" + position + "}";
                    }

                    @Override
                    public Double value(Double[] values) {
                        return values[position];
                    }
                };
            }
            double number = random.nextInt(2000) / 8.0 - 100;
            return new Reference() {
                @Override
                public String text() {
                    return new BigDecimal(Double.toString(number)).toPlainString();
                }

                @Override
                public Double value(Double[] values) {
                    return number;
                }
            };
        }
        Reference left = random(random, depth - 1, totals);
        Reference right = random(random, depth - 1, totals);
        char operator = "+-*/".charAt(random.nextInt(4));
        return new Reference() {
            @Override
            public String text() {
                return "(" + left.text() + operator + right.text() + ")";
            }

            @Override
            public Double value(Double[] values) {
                Double a = left.value(values);
                Double b = right.value(values);
                if (a == null || b == null) {
                    return null;
                }
                double result = switch (operator) {
                    case '+' -> a + b;
                    case '-' -> a - b;
                    case '*' -> a * b;
                    default -> b == 0 ? Double.NaN : a / b;
                };
                return Double.isNaN(result) || Double.isInfinite(result) ? null : result;
            }
        };
    }

    @Test
    void aCalculatedMeasureEqualsAReferenceInterpreterOverRandomFormulasAndTotals() {
        Random random = new Random(20261223L);
        int compared = 0;
        int noValue = 0;
        for (int round = 0; round < 600; round++) {
            int totals = 1 + random.nextInt(3);
            Reference reference = random(random, 1 + random.nextInt(4), totals);
            if (!reference.text().contains("@{")) {
                continue;
            }
            Double[] values = new Double[totals];
            List<String> digits = new ArrayList<>();
            for (int index = 0; index < totals; index++) {
                values[index] = random.nextInt(8) == 0 ? null : random.nextInt(2_000_001) / 1000.0 - 1000;
                digits.add(values[index] == null ? null : new BigDecimal(Double.toString(values[index]))
                        .toPlainString());
            }
            Compiled compiled = FORMULAS.compile(reference.text(), totals, LIMITS);
            // The reference reads a total only where its text does: a missing total it never reads is no problem.
            List<Integer> read = new ArrayList<>();
            Matcher matcher = Pattern.compile("@\\{m([0-9])\\}").matcher(reference.text());
            while (matcher.find()) {
                read.add(Integer.parseInt(matcher.group(1)));
            }
            boolean missing = read.stream().anyMatch(position -> values[position] == null);
            Double expected = missing ? null : reference.value(values);

            String answer = compiled.calculate(digits);

            if (expected == null) {
                assertThat(answer).as(reference.text() + " over " + digits).isNull();
                noValue++;
            } else {
                assertThat(answer).as(reference.text() + " over " + digits).isNotNull();
                BigDecimal got = new BigDecimal(answer);
                double tolerance = Math.max(1e-9, Math.abs(expected) * 1e-9);
                assertThat(got.doubleValue()).as(reference.text() + " over " + digits)
                        .isCloseTo(expected, org.assertj.core.data.Offset.offset(tolerance));
                compared++;
            }
        }
        assertThat(compared).as("most formulas had a value to compare").isGreaterThan(200);
        assertThat(noValue).as("and some had none").isGreaterThan(20);
    }
}
