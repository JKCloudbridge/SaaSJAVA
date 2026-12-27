package app.platform.sharedkernel.solution;

import java.util.List;
import java.util.UUID;

/**
 * What the module that keeps sheets cannot know about the owners of its sheets, asked of the module that does (X1,
 * ADR-0322): a formula may read one cell of a sheet of another owner (to the cluster, another template), and the
 * module that owns the objects says which owner a reference names, which of its fill-ins is meant and whether the
 * person asking may read it. The sheets module knows no business word, so it knows an owner only by its identifier, a
 * sheet by its key and a cell by its row and column identifiers.
 *
 * <p>Both calls answer for the person and the organization of the thread's tenant context and run in the caller's
 * transaction. <strong>Who may read a fill-in is the record store's own rule, never a second one here.</strong>
 * Nothing in a request or an answer is ever logged: they hold identifiers and the organization's own text.
 */
public interface OtherSheetReads {

    /** Whether this implementation answers for fill-ins of this object. */
    boolean serves(String fillObject);

    /** Whether this implementation answers for the sheets of this owner object (it judges their drafts). */
    boolean servesOwner(String ownerObject);

    /**
     * Which fill-in of each source the person may read, one answer for each wish, in the order of the wishes.
     *
     * @param target the fill-in that reads
     * @param wants what it reads
     * @return exactly one {@link Found} for each wish, in the same order
     */
    List<Found> find(Target target, List<Want> wants);

    /**
     * Judges the references a draft holds, when a person saves it: whether each source exists with a number and has a
     * Revision in use that holds the cell, whether the reference is allowed for the two templates, and the bounds.
     *
     * @param ownerObject the owner's object of the sheet being saved
     * @param ownerId the owner record
     * @param references every reference of the draft, in order
     * @return a refusal for each reference that is not accepted; empty when all are right
     */
    List<Refusal> check(String ownerObject, UUID ownerId, List<Checked> references);

    /**
     * The fill-in that reads.
     *
     * @param fillObject the fill-in object
     * @param fillId the fill-in header
     * @param ownerObject the object that owns the sheet it is pinned to
     * @param ownerId the owner of that sheet
     * @param dimension its dimension value (a plant), or null
     * @param period its period (a month as YYYY-MM or a year as FYyyyy), or null
     * @param periodStartMonth the first month of its financial year as it was when it started, or null
     */
    record Target(String fillObject, UUID fillId, String ownerObject, UUID ownerId, String dimension, String period,
            Integer periodStartMonth) {

        @Override
        public String toString() {
            return "Target[redacted]";
        }
    }

    /**
     * One reference to read.
     *
     * @param key a name the answer is given back under
     * @param sourceOwner the owner the reference names
     * @param sheetKey the sheet of that owner the cell is on
     * @param row the row of the cell
     * @param column the column of the cell
     * @param approvedOnly only fill-ins that were approved count
     * @param period which period of the source is meant: DEFAULT, COLUMN, MONTH or YEAR
     * @param month the month of MONTH, 1 to 12, else 0
     * @param monthPosition the month of the period the reading cell stands in, for COLUMN; else 0
     */
    record Want(String key, UUID sourceOwner, String sheetKey, String row, String column, boolean approvedOnly,
            String period, int month, int monthPosition) {

        @Override
        public String toString() {
            return "Want[redacted]";
        }
    }

    /** What was found for a wish. */
    enum Outcome {
        /** One or more fill-ins the person may read. */
        FOUND,
        /** None: there is none yet, the person may not read it, or there is no such owner; the one answer. */
        NONE,
        /** The two templates keep their financial years from different months, so a year cannot be matched. */
        YEAR_MISMATCH
    }

    /**
     * The answer to a wish.
     *
     * @param key the name of the wish
     * @param outcome what was found
     * @param sourceOwnerObject the owner's object of the source, when found
     * @param sources the fill-ins to read, one (or one for each month of a year total), when found
     * @param totalling how the months of a year are combined: SUM, AVERAGE, SMALLEST, LARGEST or LATEST; null when
     *        one fill-in is read
     */
    record Found(String key, Outcome outcome, String sourceOwnerObject, List<Source> sources, String totalling) {

        /** Copies the list. */
        public Found {
            sources = List.copyOf(sources);
        }

        /** No fill-in. */
        public static Found none(String key) {
            return new Found(key, Outcome.NONE, null, List.of(), null);
        }

        @Override
        public String toString() {
            return "Found[redacted]";
        }
    }

    /**
     * One fill-in to read a cell of.
     *
     * @param fillObject the fill-in object
     * @param fillId the header
     * @param status the status of the fill-in now
     * @param period its period, or null
     */
    record Source(String fillObject, UUID fillId, String status, String period) {

        @Override
        public String toString() {
            return "Source[redacted]";
        }
    }

    /**
     * A reference of a draft.
     *
     * @param place where it is, in the words of the validator (schema names and identifiers only)
     * @param sourceOwner the owner it names
     * @param sheetKey the sheet of that owner
     * @param row the row of the cell
     * @param column the column of the cell
     * @param options the canonical spelling of the choices, or empty
     * @param inPeriodSeries whether the reading cell stands on a period axis (what the choice "column" needs)
     */
    record Checked(String place, UUID sourceOwner, String sheetKey, String row, String column, String options,
            boolean inPeriodSeries) {

        @Override
        public String toString() {
            return "Checked[redacted]";
        }
    }

    /**
     * A reference that is not accepted.
     *
     * @param place where, as it was given
     * @param reason a stable key
     * @param words the fixed words, which repeat nothing that was typed
     */
    record Refusal(String place, String reason, String words) {
    }
}
