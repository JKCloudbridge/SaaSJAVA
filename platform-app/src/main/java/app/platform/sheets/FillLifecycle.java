package app.platform.sheets;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The moves of a fill-in through its lifecycle (FF1, ADR-0192), for the module that owns the header record of the
 * fill-in. A fill-in is what a person types into a sheet that was published: its header is a record of an object of the
 * caller's own (the fill object and id), its cells are kept here, and it is pinned for ever to the version of the sheet
 * it was started on. The sheets module knows no business word: the module that decides when a move is allowed (the
 * start of a fill-in, an approval engine hook) calls it. The database refuses every move the lifecycle lacks, whatever
 * is asked here.
 *
 * <p><strong>No member is behind these calls.</strong> They do not ask who may read or change the header record
 * (the endpoints of the sheets do that): the caller has already decided, and calls them in its own transaction for the
 * organization of the thread's tenant context. They are reachable from the cluster module only (an architecture test
 * names it). Every move audits by the header, the version number and sizes, never a cell.
 */
public interface FillLifecycle {

    /**
     * Starts a fill-in: one empty cells document, pinned to a version of the sheet. The database refuses a version that
     * is not in use.
     *
     * @param fillObject the object of the header record
     * @param fillId the header record
     * @param ownerObject the object of the sheet's owner
     * @param ownerId the record the sheet belongs to
     * @param versionNo the version in use that the fill-in is made on
     * @param actor the person who starts it
     * @throws FillRefusal {@code NOT_IN_USE} when that version is not the one in use, {@code ALREADY_STARTED}
     */
    default void start(String fillObject, UUID fillId, String ownerObject, UUID ownerId, int versionNo, UUID actor) {
        start(fillObject, fillId, ownerObject, ownerId, versionNo, FillContext.NONE, actor);
    }

    /**
     * Starts a fill-in with its context (L1, ADR-0306): the value of the one dimension that identifies it and the
     * period it is for. Both are written once and the database never lets them change; every value kept for a report is
     * copied with them.
     *
     * @param context the dimension and the period, or {@link FillContext#NONE}
     * @see #start(String, UUID, String, UUID, int, UUID)
     */
    void start(String fillObject, UUID fillId, String ownerObject, UUID ownerId, int versionNo, FillContext context,
            UUID actor);

    /**
     * The fill-in goes to review under the request: the cells are checked against the version it is pinned to
     * (required values, at least one row for a sheet whose filler adds the rows) and the status becomes
     * {@code SUBMITTED}.
     *
     * @param requestId the approval request that will review it
     * @param actor the person who sent it, or null when the platform did
     * @throws FillRefusal {@code NO_FILL}, {@code NOT_FILLABLE}, {@code NO_ROWS}, {@code INCOMPLETE} (with the place),
     *         {@code INVALID}, {@code VERSION_RETIRED}
     */
    void submit(String fillObject, UUID fillId, UUID requestId, UUID actor);

    /**
     * Gives a draft or returned fill-in to another person, who from then on is the one who may type in it and send it
     * (ADR-0333). Whether that person may is the caller's to decide; nothing of the cells changes.
     *
     * @throws FillRefusal {@code NOT_FILLABLE} when the fill-in is neither a draft nor returned
     */
    default void handOver(String fillObject, UUID fillId, UUID newFiller, UUID actor) {
        throw new UnsupportedOperationException("Not answered here");
    }

    /**
     * Whether taking this file off the header would leave a required attachment cell with no file (SH5, ADR-0254). The
     * cluster's file rule asks it before it lets a person remove a file from a fill-in that was sent.
     *
     * @param fillObject the object of the header record
     * @param fillId the header record
     * @param fileId the file about to be removed
     * @return true when some required attachment cell names only this file
     */
    boolean emptiesRequiredAttachment(String fillObject, UUID fillId, UUID fileId);

    /**
     * Takes the identifier of a removed file out of every cell that names it, in the transaction of the removal
     * (SH5, ADR-0254), so that no cell names a file that is gone. In a draft or a returned fill-in it is the filler's
     * own change; in a sent or approved one it is the counted correction of the person who removed the file. Nothing
     * happens when no cell names the file.
     *
     * @param actor the person who removed the file
     */
    void forgetFile(String fillObject, UUID fillId, UUID fileId, UUID actor);

    /**
     * The review of a request ended: the fill-in it reviewed becomes {@code APPROVED}, {@code RETURNED} (a rejection)
     * or {@code DRAFT} (the filler took it back). Nothing happens when the request reviewed no fill-in of this header.
     *
     * @param result one of those three
     * @param actor the person whose act ended it, or null when the platform did
     * @return whether a fill-in was moved
     */
    boolean ended(String fillObject, UUID fillId, UUID requestId, FillStatus result, UUID actor);

    /** What a fill-in is pinned to, or empty when the header has no fill-in row. Reads no cells. */
    Optional<Pin> pinOf(String fillObject, UUID fillId);

    /**
     * The score of a fill-in (MC2B, ADR-0261): the percent the sheet calculated in the one cell its pinned version
     * marks as the score, from the cells as they are now. Computed on every call and never stored by the sheets
     * module; the module that owns the header writes the answer on its own record. A sheet with no marker, an answer
     * that is not a number between 0 and 100, and a fill-in that cannot be found never give a value.
     *
     * @param fillObject the object of the header record
     * @param fillId the header record
     */
    Score scoreOf(String fillObject, UUID fillId);

    /**
     * The score of a fill-in read from a cell label instead of the marker (L1, ADR-0306): the answer of the cell the
     * label names, from the cells as they are now, with the same units and bounds as {@link #scoreOf}. A label that the
     * pinned version does not have or that is not a cell label is "not marked"; an answer that is not a number a person
     * can rely on is "not calculated".
     *
     * @param labelId the permanent identifier of a cell label
     */
    Score scoreOfLabel(String fillObject, UUID fillId, String labelId);

    /**
     * The number a cell label of the given name holds, from the cells as they are now, whatever the status of the
     * fill-in (AP5, ADR-0337). The module that owns the header compares it with what it counts itself; nothing is
     * stored.
     */
    default LabelNumber numberOfLabel(String fillObject, UUID fillId, String name) {
        throw new UnsupportedOperationException("Not answered here");
    }

    /**
     * What {@link #numberOfLabel} found.
     *
     * @param present whether the pinned version has a cell label of that name
     * @param value the number the cell holds, or null when it holds none
     */
    record LabelNumber(boolean present, java.math.BigDecimal value) {

        /** Prints whether the label is there only: a number is the organization's. */
        @Override
        public String toString() {
            return "LabelNumber[" + present + "]";
        }
    }

    /**
     * What {@link #scoreOf} found.
     *
     * @param state whether the sheet marks a score, and whether it could be calculated
     * @param percent the score in percent points with two decimals (90.00 is ninety percent), or null unless
     *        {@code state} is {@link State#CALCULATED}
     */
    record Score(State state, java.math.BigDecimal percent) {

        /** What the sheet says about a score. */
        public enum State {
            /** The pinned version marks no score cell: the fill-in has no score and is judged as before. */
            NOT_MARKED,
            /** The sheet marks one, and its answer is not a number a person can rely on. */
            NOT_CALCULATED,
            /** The score was calculated. */
            CALCULATED
        }

        /** The sheet marks no score. */
        public static Score notMarked() {
            return new Score(State.NOT_MARKED, null);
        }

        /** The sheet marks a score and it could not be calculated. */
        public static Score notCalculated() {
            return new Score(State.NOT_CALCULATED, null);
        }

        /** Prints the state only: a score is the organization's. */
        @Override
        public String toString() {
            return "Score[" + state + "]";
        }
    }

    /**
     * What a fill-in is pinned to.
     *
     * @param ownerObject the object of the sheet's owner
     * @param ownerId the record the sheet belongs to
     * @param versionNo the version the fill-in was made on
     */
    record Pin(String ownerObject, UUID ownerId, int versionNo) {
    }

    /**
     * The facts of these fill-ins, without reading a cells document: one statement for all of them.
     *
     * @return a summary for each header that has a fill-in, by header; one without is not in the map
     */
    Map<UUID, Summary> summaries(String fillObject, Collection<UUID> fillIds);

    /**
     * The context (dimension, period and the first month of the financial year) each of these fill-ins was started
     * with, in one statement (L1, ADR-0306). A fill-in that has neither a dimension nor a period is not in the map.
     */
    Map<UUID, FillContext> contexts(String fillObject, Collection<UUID> fillIds);

    /**
     * Whether any fill-in was ever started on the sheet of this owner, whatever its status or version. The template
     * cluster uses it to know that a template's context is fixed (L1, ADR-0306).
     */
    boolean anyStarted(String ownerObject, UUID ownerId);

    /**
     * The fill-ins of an object that were last sent in a period, oldest first, without reading a cells document
     * (FA9, ADR-0203). The sheets module knows nothing of who may see a fill-in: the module that owns the header
     * judges the identifiers it gets back with the record store.
     *
     * @param from the start of the period, included
     * @param to the end of the period, excluded
     * @param limit the most rows to return
     */
    List<Submission> submittedBetween(String fillObject, Instant from, Instant to, int limit);

    /** The fill-ins of an object that wait for a review, oldest first, at most the limit (FA9, ADR-0203). */
    List<Submission> awaitingReview(String fillObject, int limit);

    /**
     * One fill-in that was sent.
     *
     * @param fillId the header record
     * @param ownerId the record the sheet it is pinned to belongs to
     * @param status its status
     * @param submittedAt when it was last sent
     * @param approvalRequestId the review it went through, or null when it was sent without one
     * @param startedBy the person who started it, its filler
     */
    record Submission(UUID fillId, UUID ownerId, FillStatus status, Instant submittedAt, UUID approvalRequestId,
            UUID startedBy) {
    }

    /**
     * The facts of one fill-in.
     *
     * @param versionNo the version of the sheet it is pinned to
     * @param status its status
     * @param rowCount how many rows it has
     * @param cellsBytes the stored size of its cells document
     * @param corrections how many times the cells were corrected after submit
     * @param createdAt when it was started
     * @param updatedAt when it last changed
     * @param submittedAt when it was last sent for review, or null
     * @param decidedAt when its last review ended, or null
     * @param startedBy the person who started it, its filler
     * @param archivedAt when its cells were moved to the archive (FF2, ADR-0193), or null
     */
    record Summary(int versionNo, FillStatus status, int rowCount, long cellsBytes, int corrections, Instant createdAt,
            Instant updatedAt, Instant submittedAt, Instant decidedAt, UUID startedBy, Instant archivedAt) {
    }
}
