package app.platform.metadata;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The settings that belong to one field type (ADR-0060). One field type has exactly one configuration shape, and the
 * shapes are a closed set, so code that handles a field switches over them and the compiler says when a type was
 * forgotten. This is the cleaner alternative to one table with fifty optional columns.
 */
public sealed interface FieldConfiguration {

    /** Text, long text, e-mail, phone and URL: the most characters a value may have. */
    record TextConfiguration(int maxLength) implements FieldConfiguration {
    }

    /** A whole number: the most digits. */
    record NumberConfiguration(int digits) implements FieldConfiguration {
    }

    /** Decimal, currency and percent: digits in all and digits after the point. */
    record DecimalConfiguration(int precision, int scale) implements FieldConfiguration {
    }

    /** Types that take no setting: checkbox, date, date and time, time. */
    record NoConfiguration() implements FieldConfiguration {
    }

    /**
     * The choices of a picklist or multi-picklist, in the order they are offered, and, for a single-value picklist, the
     * dependency on another picklist of the same object (FA2A, ADR-0177).
     *
     * @param dependency which values go with which value of the controlling field, or null when the picklist depends
     *        on nothing
     */
    record PicklistConfiguration(List<PicklistValue> values, Dependency dependency) implements FieldConfiguration {

        /** Copies what is given. */
        public PicklistConfiguration {
            values = List.copyOf(values);
        }

        /** A picklist that depends on no other field. */
        public PicklistConfiguration(List<PicklistValue> values) {
            this(values, null);
        }
    }

    /**
     * A dependent picklist's rule: the values it allows for each value of the controlling field, by stored value. A
     * controlling value with an empty list allows nothing. Depth one: the controlling field is a single-value picklist
     * of the same object and depends on nothing itself.
     *
     * @param controllingField the API name of the controlling field
     * @param allowed for each stored value of the controlling field, the stored values of this field that go with it
     */
    record Dependency(String controllingField, Map<String, List<String>> allowed) {

        /** Copies what is given, keeping the order. */
        public Dependency {
            Map<String, List<String>> copy = new LinkedHashMap<>();
            allowed.forEach((key, list) -> copy.put(key, List.copyOf(list)));
            allowed = Collections.unmodifiableMap(copy);
        }

        /** How many pairs (controlling value, dependent value) the rule lists. */
        public int pairs() {
            return allowed.values().stream().mapToInt(List::size).sum();
        }

        /** Prints the field only: the values are text the organization chose (ADR-0012). */
        @Override
        public String toString() {
            return "Dependency[" + controllingField + "]";
        }
    }

    /**
     * A lookup or master-detail: the objects it may point to and how the relationship behaves (ADR-0063). Almost every
     * field has one object; a lookup may have several (ADR-0326), and one value still holds one record of one of them.
     *
     * @param targets the API names of the objects the field may point to, at least one; a master-detail has exactly
     *        one. The first never changes and objects are only ever added
     * @param onDelete what happens to a record that points at a removed one: {@code CLEAR} or {@code REFUSE} for a
     *        lookup, always {@code CASCADE} for a master-detail
     * @param reparentable whether a detail may be moved to another master (a master-detail only)
     * @param listLabel the label of the list of these records on the parent, or empty for the plural label of the
     *        child object
     */
    record ReferenceConfiguration(List<String> targets, DeleteBehaviour onDelete, boolean reparentable,
            String listLabel) implements FieldConfiguration {

        /** Copies what is given. */
        public ReferenceConfiguration {
            targets = List.copyOf(targets);
            if (targets.isEmpty()) {
                throw new IllegalArgumentException("A link points to at least one object.");
            }
        }

        /** A reference to one object with the given behaviour. */
        public ReferenceConfiguration(String targetObject, DeleteBehaviour onDelete, boolean reparentable,
                String listLabel) {
            this(List.of(targetObject), onDelete, reparentable, listLabel);
        }

        /** A reference with the behaviour of a lookup that was given no setting. */
        public ReferenceConfiguration(String targetObject) {
            this(targetObject, DeleteBehaviour.CLEAR, false, "");
        }

        /** A reference with the behaviour a field of the type has when nobody chose one. */
        public static ReferenceConfiguration defaultsFor(FieldType type, String targetObject) {
            return new ReferenceConfiguration(targetObject,
                    type == FieldType.MASTER_DETAIL ? DeleteBehaviour.CASCADE : DeleteBehaviour.CLEAR, false, "");
        }

        /** The first object, which is the only one of almost every field. */
        public String firstTarget() {
            return targets.get(0);
        }

        /** Whether a value may be a record of the object. */
        public boolean pointsTo(String objectApiName) {
            return targets.contains(objectApiName);
        }

        /** Whether the field may point to more than one object, so that a value alone does not say which. */
        public boolean several() {
            return targets.size() > 1;
        }

        /** Whether the field points to this object and to no other. */
        public boolean pointsOnlyTo(String objectApiName) {
            return !several() && pointsTo(objectApiName);
        }
    }

    /**
     * A formula: its text and the type of its result. Since Sprint 13 the text is in the expression language and is
     * checked every time the field is saved (ADR-0077); the type of the result cannot change once the field exists.
     *
     * @param expression the formula text
     * @param resultType what the formula gives
     * @param verified whether the formula was saved under the checks of Sprint 13. A formula stored before that was
     *        never parsed: it keeps working as stored text, is reported when it does not pass, and is checked for good
     *        the next time it is saved
     */
    record FormulaConfiguration(String expression, FieldType resultType, boolean verified)
            implements FieldConfiguration {

        /** A formula that was not saved under the checks of Sprint 13 (a stored one, or one in a test). */
        public FormulaConfiguration(String expression, FieldType resultType) {
            this(expression, resultType, false);
        }

        /** Prints the result type only: the expression is text a person typed (ADR-0012). */
        @Override
        public String toString() {
            return "FormulaConfiguration[" + resultType + "]";
        }
    }

    /** An auto-number: fixed text in front, the first number and the width it is padded to. */
    record AutoNumberConfiguration(String prefix, long startAt, int width) implements FieldConfiguration {
    }
}
