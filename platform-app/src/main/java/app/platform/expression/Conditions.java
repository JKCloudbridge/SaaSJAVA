package app.platform.expression;

import java.util.List;

/**
 * The simple parts of a condition, each of which must be true for the whole condition to be true: a field equal or not
 * equal to a text, a field empty or not. Read from the text alone, nothing is evaluated. It lets the platform say
 * whether two conditions can hold for one record (AP4, ADR-0336).
 *
 * @param all the simple parts joined by AND at the top of the condition
 * @param complete whether the condition is made of nothing else; false means it says more than {@code all} does
 */
public record Conditions(List<Condition> all, boolean complete) {

    /** No condition: any record. */
    public static final Conditions NONE = new Conditions(List.of(), true);

    /** Copies the list. */
    public Conditions {
        all = List.copyOf(all);
    }

    /** What a simple part asks of its field. */
    public enum Kind {
        /** The field holds the text. */
        EQUALS,
        /** The field holds a value that is not the text. */
        NOT_EQUALS,
        /** The field is empty. */
        BLANK,
        /** The field holds a value. */
        NOT_BLANK
    }

    /**
     * One simple part.
     *
     * @param field the field
     * @param kind what is asked of it
     * @param value the text compared with, or null for the kinds that compare none
     */
    public record Condition(String field, Kind kind, String value) {

        /** Prints the field only: the text is something a person typed. */
        @Override
        public String toString() {
            return "Condition[" + field + " " + kind + "]";
        }
    }
}
