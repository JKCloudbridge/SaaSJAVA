package app.platform.sheets;

import app.platform.sheets.internal.DefaultMeasureFormulas;
import java.util.List;

/**
 * A formula over the totals of one group of a report (R1C, ADR-0310): "actual minus target", "late orders divided by
 * orders". It is written with the sheet formulas' own text, where a total is named by its position, {@code @{m0}},
 * {@code @{m1}}..., and it is read by the very parser and calculator that calculate the formulas of a sheet, with the
 * same fixed functions and the same bounds: <strong>nothing a person typed is ever run as code</strong>, there is no
 * name, no call of anything that is not on the list, no range, no other sheet and no library that evaluates text.
 *
 * <p>The contract in four sentences:
 * <ul>
 * <li>{@link #compile} accepts a formula or refuses it with a stable code and fixed words that repeat nothing typed;
 * after that it is a tree that only {@link Compiled#calculate} walks.</li>
 * <li>A formula reads only totals, by position, of its own group, and at least one of them.</li>
 * <li>A group that has no value for a total the formula reads has no value for the formula: it is never calculated
 * as zero.</li>
 * <li>An answer that is not a number (a division by zero, a text, a bound that was reached) is no value, never zero and
 * never an error code; a true or false is 1 or 0.</li>
 * </ul>
 *
 * <p>The call is pure: no database, no clock, no module beyond this one. Browser previews are not offered; if one is
 * added it follows the rule "two evaluators, one file of cases" of the sheet formulas.
 */
public interface MeasureFormulas {

    /**
     * The bounds of one formula.
     *
     * @param maxChars the longest text
     * @param maxDepth the deepest nesting of brackets
     * @param maxNodes the most parts
     * @param maxSteps the most steps one calculation may take
     */
    record Limits(int maxChars, int maxDepth, int maxNodes, int maxSteps) {

        /** Checks that every bound is positive. */
        public Limits {
            if (maxChars < 1 || maxDepth < 1 || maxNodes < 1 || maxSteps < 1) {
                throw new IllegalArgumentException("every formula limit must be at least 1");
            }
        }
    }

    /** A formula that passed {@link #compile}; it is the checked tree and nothing else. */
    interface Compiled {

        /**
         * The value of the formula for one group.
         *
         * @param totals the totals of the group by position, as the digits of a number; a missing value is null
         * @return the digits of the number (at most fifteen significant digits, no trailing zeros), or null when the
         *         group has no value for the formula
         */
        String calculate(List<String> totals);
    }

    /**
     * Why a formula is not accepted: a stable code and fixed words. Nothing the person typed is in either.
     */
    final class Refused extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final String code;
        private final String words;

        /**
         * Creates the refusal.
         *
         * @param code the stable code
         * @param words the fixed sentence for the person
         */
        public Refused(String code, String words) {
            super(code, null, false, false);
            this.code = code;
            this.words = words;
        }

        /** The stable code. */
        public String code() {
            return code;
        }

        /** The fixed sentence. */
        public String words() {
            return words;
        }
    }

    /**
     * Checks a formula and prepares it for calculation.
     *
     * @param formula the text, without a leading equals sign
     * @param totals how many totals the group has (the formula may read {@code @{m0}} up to the last)
     * @param limits the bounds
     * @return the checked formula
     * @throws Refused when the formula is not accepted
     */
    Compiled compile(String formula, int totals, Limits limits);

    /** The one implementation, for callers that are not wired by Spring (tests). */
    static MeasureFormulas create() {
        return new DefaultMeasureFormulas();
    }
}
