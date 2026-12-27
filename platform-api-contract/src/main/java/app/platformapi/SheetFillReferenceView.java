package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;

/**
 * What a fill-in holds for one reference to a cell of another template (X1, ADR-0322): the value it kept, where it came
 * from, and whether the source has changed since. The words are the server's and fixed; the screen shows them and
 * decides nothing.
 *
 * @param sheetKey the sheet whose formula holds the reference
 * @param cell the formula: {@code row:column} of a cell, or {@code column:<id>} for a calculated column
 * @param ordinal the position of the reference in the formula, from 0
 * @param state {@code NOT_READ}, {@code KEPT}, {@code EMPTY}, {@code CANNOT_READ}, {@code GONE} or
 *        {@code YEAR_MISMATCH}
 * @param words the fixed sentence for the state
 * @param kind the kind of the kept value ({@code TEXT}, {@code NUMBER}, {@code BOOLEAN}, {@code ERROR}), or absent
 * @param value the kept value as text (the digits of a number), or absent
 * @param sourceStatus the status of the source fill-in when it was read; shown only to a person who may read the
 *        source fill-in, absent for everyone else
 * @param sourcePeriod its period when it was read; shown under the same rule
 * @param sourceCount for a year total, how many months had a value; under the same rule
 * @param readAt when it was read
 * @param sourceFillObject the object of the source fill-in, only for a person who may read it
 * @param sourceFillId the source fill-in, only for a person who may read it
 * @param changed whether a fresh read, by the person asking, differs from what is kept; only ever true for the person
 *        who fills the fill-in while it can still change
 */
public record SheetFillReferenceView(@NotNull String sheetKey, @NotNull String cell, @NotNull Integer ordinal,
        @NotNull String state, @NotNull String words, String kind, String value, String sourceStatus,
        String sourcePeriod, Integer sourceCount, Instant readAt, String sourceFillObject, UUID sourceFillId,
        @NotNull Boolean changed) {

    /** Prints a marker: a kept value is the organization's. */
    @Override
    public String toString() {
        return "SheetFillReferenceView[redacted]";
    }
}
