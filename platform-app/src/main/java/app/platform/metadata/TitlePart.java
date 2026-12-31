package app.platform.metadata;

/**
 * One part of the name of a record where one field does not tell two records apart (ADR-0326): a contact is named by
 * first and last name, a fill-in by its name, plant and month. An object file declares the parts in order; a link and
 * its picker show the parts the person may read.
 *
 * @param field the API name of a field of the object
 * @param labelsFrom {@code Object.field} of a picklist whose label stands for the stored code, or null
 * @param month whether the value is a year and month ({@code 2026-05}) to be written as a month
 */
public record TitlePart(String field, String labelsFrom, boolean month) {

    /** A part that is written as it is stored. */
    public TitlePart(String field) {
        this(field, null, false);
    }

    /** Whether the value is written as it is stored. */
    public boolean plain() {
        return labelsFrom == null && !month;
    }
}
