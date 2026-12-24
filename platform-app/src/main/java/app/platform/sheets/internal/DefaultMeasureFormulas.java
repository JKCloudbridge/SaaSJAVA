package app.platform.sheets.internal;

import app.platform.sheets.MeasureFormulas;
import app.platform.sheets.internal.formula.FormulaEvaluator;
import app.platform.sheets.internal.formula.FormulaLimits;
import app.platform.sheets.internal.formula.FormulaParser;
import app.platform.sheets.internal.formula.FormulaRefused;
import app.platform.sheets.internal.formula.FormulaValues;
import app.platform.sheets.internal.formula.FormulaWords;
import app.platform.sheets.internal.formula.Node;
import app.platform.sheets.internal.formula.Node.Binary;
import app.platform.sheets.internal.formula.Node.Bool;
import app.platform.sheets.internal.formula.Node.Call;
import app.platform.sheets.internal.formula.Node.Group;
import app.platform.sheets.internal.formula.Node.Negate;
import app.platform.sheets.internal.formula.Node.Num;
import app.platform.sheets.internal.formula.Node.Percent;
import app.platform.sheets.internal.formula.Node.Range;
import app.platform.sheets.internal.formula.Node.Ref;
import app.platform.sheets.internal.formula.Node.Text;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * The formulas over the totals of a report group (R1C, ADR-0310), over the parser and the calculator of the sheet
 * formulas: the same text, the same fixed functions, the same bounds, and no second language. This class adds the
 * rules of a formula that has no sheet: a reference is a total by position, nothing else may be named, and an answer
 * is a number or no value.
 *
 * <p>The tree is checked once ({@link #compile}); {@link MeasureFormulas.Compiled#calculate} only walks it. No text is
 * ever run as code and none of it, nor a value, is printed: a refusal is a stable code with fixed words.
 */
@Component
public final class DefaultMeasureFormulas implements MeasureFormulas {

    private static final Pattern TOTAL = Pattern.compile("m([0-9]{1,2})");

    /** The functions that need a range, which a group does not have. */
    private static final Set<String> NEEDS_A_RANGE = Set.of("SUMIF", "COUNTIF", "AVERAGEIF", "LARGE", "SMALL");

    private static final String RANGE_WORDS = "A formula over the totals reads single totals; a range of cells is "
            + "not offered.";
    private static final String REFERENCE_WORDS = "A total is named @{m0}, @{m1}... by its position in the "
            + "definition, with nothing after the name.";

    @Override
    public Compiled compile(String formula, int totals, Limits limits) {
        if (formula == null) {
            throw refused("empty_formula");
        }
        FormulaLimits parsing = new FormulaLimits(limits.maxChars(), limits.maxDepth(), limits.maxNodes(),
                limits.maxSteps(), 1_000, 2_000, 1, 1);
        Node tree;
        try {
            tree = FormulaParser.parse(formula.strip(), parsing);
        } catch (FormulaRefused e) {
            throw refused(e.reason());
        }
        Set<Integer> read = new TreeSet<>();
        walk(tree, totals, read);
        if (read.isEmpty()) {
            throw new Refused("reads_no_total", "A formula over the totals reads at least one total.");
        }
        return new Calculation(tree, List.copyOf(read), parsing);
    }

    private static Refused refused(String reason) {
        return new Refused("formula_" + reason, FormulaWords.of(reason));
    }

    // ---- the checks that only a formula over totals has ----

    private static void walk(Node node, int totals, Set<Integer> read) {
        switch (node) {
            case Num n -> { }
            case Text t -> { }
            case Bool b -> { }
            case Ref ref -> read.add(total(ref, totals));
            case Range range -> throw new Refused("range_not_allowed", RANGE_WORDS);
            case Negate negate -> walk(negate.operand(), totals, read);
            case Percent percent -> walk(percent.operand(), totals, read);
            case Group group -> walk(group.inner(), totals, read);
            case Binary binary -> {
                walk(binary.left(), totals, read);
                walk(binary.right(), totals, read);
            }
            case Call call -> {
                if (NEEDS_A_RANGE.contains(call.name())) {
                    throw refused("function_not_allowed");
                }
                call.arguments().forEach(argument -> walk(argument, totals, read));
            }
        }
    }

    private static int total(Ref ref, int totals) {
        if (ref.row() != null || ref.growing() || ref.sheet() != null || ref.absoluteColumn() || ref.absoluteRow()) {
            throw new Refused("reference_not_allowed", REFERENCE_WORDS);
        }
        var matcher = TOTAL.matcher(ref.column());
        if (!matcher.matches()) {
            throw new Refused("reference_not_a_total", REFERENCE_WORDS);
        }
        int position = Integer.parseInt(matcher.group(1));
        if (position >= totals || !String.valueOf(position).equals(matcher.group(1))) {
            throw new Refused("unknown_total", "A formula reads a total that the definition does not have.");
        }
        return position;
    }

    // ---- the calculation ----

    private record Calculation(Node tree, List<Integer> read, FormulaLimits limits) implements Compiled {

        @Override
        public String calculate(List<String> totals) {
            Map<Integer, Double> values = new HashMap<>();
            for (int position : read) {
                String text = position < totals.size() ? totals.get(position) : null;
                if (text == null) {
                    return null;
                }
                try {
                    values.put(position, new BigDecimal(text).doubleValue());
                } catch (NumberFormatException e) {
                    return null;
                }
            }
            Object answer = FormulaEvaluator.evaluate(tree, "r", new OneGroup(values), limits);
            if (answer instanceof Boolean flag) {
                return flag ? "1" : "0";
            }
            if (answer instanceof Double number && !number.isNaN() && !number.isInfinite()) {
                return new BigDecimal(FormulaValues.numberText(number)).toPlainString();
            }
            return null;
        }

        /** Prints nothing of the tree. */
        @Override
        public String toString() {
            return "Calculation[redacted]";
        }
    }

    /** The one row a formula sees: the totals of a group, by position. */
    private static final class OneGroup implements FormulaEvaluator.Grid {

        private final Map<Integer, Double> values;

        OneGroup(Map<Integer, Double> values) {
            this.values = Map.copyOf(values);
        }

        @Override
        public Object cell(String column, String row) {
            var matcher = TOTAL.matcher(column);
            if (!matcher.matches()) {
                return null;
            }
            return values.get(Integer.parseInt(matcher.group(1)));
        }

        @Override
        public List<Object> range(String fromColumn, String fromRow, String toColumn, String toRow) {
            return Collections.emptyList();
        }

        @Override
        public List<String> bodyRows() {
            return List.of();
        }
    }
}
