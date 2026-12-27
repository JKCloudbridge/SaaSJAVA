package app.platform.sheets;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The moves of a version through its lifecycle (FA4, ADR-0188, ADR-0174 section 2), for the module that owns the thing
 * a sheet belongs to. The sheets module knows no business word: it moves versions of the sheet of an owner (an object
 * and a record) and the module that decides when it is allowed (an approval engine hook, a person with the ability to
 * publish) calls it. The database refuses every move the lifecycle lacks, whatever is asked here.
 *
 * <p><strong>No member is behind these calls.</strong> They do not ask who may read or change the owner record
 * ({@code SheetOwners} does that for the endpoints of the sheets): the caller has already decided, and it calls them in
 * its own transaction for the organization of the thread's tenant context. They are reachable from the cluster
 * module only (an architecture test names it). Every move audits by the owner, the version number and sizes, never a
 * cell.
 *
 * <p>One sheet at a time is changed: each call takes the same lock as starting a version does, so two moves of one
 * sheet are decided one after the other. The moves of different sheets never wait for each other.
 */
public interface SheetLifecycle {

    /**
     * The draft goes to review: it becomes {@code IN_REVIEW} under the request and its grid is fixed (except for the
     * counted edit of an approver).
     *
     * @param ownerObject the owner's object
     * @param ownerId the owner record
     * @param requestId the approval request that will review it
     * @param actor the person who sent it
     * @return the number of the version
     * @throws SheetMoveRefusal when there is no draft, it is empty or not valid, or another version is in review
     */
    int submit(String ownerObject, UUID ownerId, UUID requestId, UUID actor);

    /**
     * The review of a request ended: the version it reviewed becomes {@code APPROVED}, {@code REJECTED} or
     * {@code WITHDRAWN}. Nothing happens when the request reviewed no version of this owner (it began before the
     * sheet).
     *
     * @param result {@link SheetStatus#APPROVED}, {@link SheetStatus#REJECTED} or {@link SheetStatus#WITHDRAWN}
     * @param actor the person whose act ended it, or null when the platform did
     * @return whether a version was moved
     */
    boolean reviewed(String ownerObject, UUID ownerId, UUID requestId, SheetStatus result, UUID actor);

    /**
     * An approved version becomes the one in use; the version that was in use becomes {@code SUPERSEDED}, in the same
     * transaction.
     *
     * @return the number of the version that was replaced, or 0 when none was in use
     * @throws SheetMoveRefusal {@code NOT_APPROVED} when that version is not an approved one
     */
    int publish(String ownerObject, UUID ownerId, int versionNo, UUID actor);

    /**
     * The version in use stops being so and is {@code APPROVED} again.
     *
     * @return the number of the version
     * @throws SheetMoveRefusal {@code NOTHING_ACTIVE} when none is in use
     */
    int unpublish(String ownerObject, UUID ownerId, UUID actor);

    /**
     * The version in use ends as {@code RETIRED}. Nothing is deleted.
     *
     * @return the number of the version, or 0 when none was in use
     */
    int retire(String ownerObject, UUID ownerId, UUID actor);

    /**
     * Starts the draft of the sheet as a copy of a version (FA5, ADR-0191), for a module that has decided it may: the
     * copy never leaves the database. Only one draft exists at a time, so when there already is one nothing is made and
     * the existing draft is reported.
     *
     * @param basedOn the number of the version to copy
     * @param actor the person on whose behalf the module acts
     * @return the draft and whether this call made it
     * @throws SheetMoveRefusal {@code NO_VERSION} when that version does not exist, {@code TOO_MANY_VERSIONS}
     */
    Started startDraft(String ownerObject, UUID ownerId, int basedOn, UUID actor);

    /**
     * Starts the draft of the sheet as a copy of a version and holds it for an approval request (FA8, ADR-0202): the
     * request is on the row from the start, so the people asked to decide it can be told apart from everybody else.
     * Unlike {@link #startDraft} it never joins a draft that exists.
     *
     * @param basedOn the number of the version to copy
     * @param requestId the approval request the draft is held for
     * @param actor the person on whose behalf the module acts
     * @return the draft
     * @throws SheetMoveRefusal {@code DRAFT_EXISTS}, {@code NO_VERSION}, {@code TOO_MANY_VERSIONS}
     */
    Started startHeldDraft(String ownerObject, UUID ownerId, int basedOn, UUID requestId, UUID actor);

    /** The draft that is held for an approval request, if there is one. Reads no grid. */
    Optional<HeldDraft> heldDraft(String ownerObject, UUID ownerId);

    /**
     * A draft held for an approval request.
     *
     * @param versionNo its number
     * @param requestId the approval request it is held for
     */
    record HeldDraft(int versionNo, UUID requestId) {
    }

    /**
     * Points the draft held for a request at the approval request that now decides it (a request sent again after it
     * was recalled is a new approval request). Nothing happens when no draft is held.
     *
     * @return whether a draft was pointed at the request
     */
    boolean retargetHeldDraft(String ownerObject, UUID ownerId, UUID requestId, UUID actor);

    /**
     * Ends the draft held for a request without it ever being used: it goes to review and straight to the end, so it
     * ends as rejected or withdrawn and a new draft can be started later (a draft is never deleted). The grid is not
     * checked again. Nothing happens when no draft is held for this request.
     *
     * @param result {@link SheetStatus#REJECTED} or {@link SheetStatus#WITHDRAWN}
     * @return the number of the version, or 0 when none was held for the request
     */
    int closeHeldDraft(String ownerObject, UUID ownerId, UUID requestId, SheetStatus result, UUID actor);

    /**
     * The revision number people read for a version: set by the database when the version first became the one in use.
     * Empty when the version never was, when it does not exist, or when it became so before numbers were stored.
     */
    Optional<Integer> revisionOf(String ownerObject, UUID ownerId, int versionNo);

    /** Whether a version of the sheet ever was the one in use. */
    boolean everPublished(String ownerObject, UUID ownerId);

    /** The draft a call of {@link #startDraft} made or found. */
    record Started(int versionNo, boolean created) {
    }

    /**
     * The approval request of every version that was sent for review, by version number, so a screen can say which
     * approval belongs to which version (FA6E, ADR-0199). Reads no grid; empty when none was sent.
     */
    Map<Integer, UUID> reviewRequests(String ownerObject, UUID ownerId);

    /** The status of one version, or empty when the sheet has no such version. Reads no grid. */
    Optional<SheetStatus> statusOf(String ownerObject, UUID ownerId, int versionNo);

    /**
     * The places a version has, for a module that anchors a note to one: the stable identifiers of its columns and rows
     * (header rows included) with the label each had. Reads the grid of that one version and returns identifiers and
     * labels only. Empty when the sheet has no such version.
     */
    default Optional<Layout> layoutOf(String ownerObject, UUID ownerId, int versionNo) {
        return layoutOf(ownerObject, ownerId, versionNo, null);
    }

    /**
     * The places of one tab of a version (SH7, ADR-0264): the same, for the tab with this permanent key.
     *
     * @param sheetKey the key of the tab, or null for the first tab
     * @return the places; empty when the sheet has no such version or the version has no such tab
     */
    Optional<Layout> layoutOf(String ownerObject, UUID ownerId, int versionNo, String sheetKey);

    /**
     * The labels of one version (L1, ADR-0306), in the document's own order. Reads the grid of that one version and
     * returns identifiers, names and kinds only. Empty when the sheet has no such version (and for a stand-in that
     * holds no sheets).
     */
    default List<LabelInfo> labelsOf(String ownerObject, UUID ownerId, int versionNo) {
        return List.of();
    }

    /**
     * The identifier of the cell label that sits on one cell of a version (X1, ADR-0322: a year total of another
     * template's cell is combined by that label's way of totalling). Empty when the version, the tab or a label on that
     * cell is not there. Reads the grid of that one version and returns an identifier only.
     */
    default Optional<String> cellLabelOf(String ownerObject, UUID ownerId, int versionNo, String sheetKey,
            String row, String column) {
        return Optional.empty();
    }

    /**
     * What an author needs to point at a cell of this sheet from another template (X1, ADR-0322): every tab of one
     * version with the permanent identifiers of its columns and rows in order, and the cell labels. Reads the grid of
     * that one version and returns identifiers, titles and labels only. Empty when the sheet has no such version.
     */
    default Optional<VersionLayout> versionLayout(String ownerObject, UUID ownerId, int versionNo) {
        return Optional.empty();
    }

    /**
     * One tab as an author points at it.
     *
     * @param key the permanent key
     * @param title the title (its key when it has none)
     * @param columns the columns in order
     * @param rows the rows that have an identifier in order: the header rows, then the named rows
     * @param growing whether the filler adds all the rows (then the body rows have no identifier and cannot be read)
     */
    record TabLayout(String key, String title, List<Line> columns, List<Line> rows, boolean growing) {

        /** Copies the lists. */
        public TabLayout {
            columns = List.copyOf(columns);
            rows = List.copyOf(rows);
        }

        @Override
        public String toString() {
            return "TabLayout[redacted]";
        }
    }

    /**
     * A column or a row.
     *
     * @param id the permanent identifier
     * @param label the label it carries, possibly empty
     */
    record Line(String id, String label) {
    }

    /**
     * A cell label as a name an author may type.
     *
     * @param name the label's name
     * @param sheetKey the tab
     * @param row the row
     * @param column the column
     */
    record NamedCell(String name, String sheetKey, String row, String column) {
    }

    /**
     * The tabs and the cell labels of one version.
     *
     * @param tabs the tabs in order
     * @param labels the cell labels
     */
    record VersionLayout(List<TabLayout> tabs, List<NamedCell> labels) {

        /** Copies the lists. */
        public VersionLayout {
            tabs = List.copyOf(tabs);
            labels = List.copyOf(labels);
        }
    }

    /**
     * The cells of other owners' sheets that one version reads through its formulas (X1, ADR-0322), each once and in a
     * fixed order: what a module that keeps the graph of owners that read each other needs when a version is published.
     * Reads the grid of that one version and returns identifiers only. Empty when the version reads nothing, when
     * there is no such version and for a stand-in that holds no sheets.
     */
    default List<CellRead> externalReadsOf(String ownerObject, UUID ownerId, int versionNo) {
        return List.of();
    }

    /**
     * A cell of another owner's sheet that a formula reads.
     *
     * @param sourceOwner the owner whose sheet it is
     * @param sheetKey the sheet of that owner
     * @param row the row of the cell
     * @param column the column of the cell
     */
    record CellRead(UUID sourceOwner, String sheetKey, String row, String column) {

        @Override
        public String toString() {
            return "CellRead[redacted]";
        }
    }

    /**
     * The identifiers of every label a Revision of this sheet that was in use had (a draft takes no part): the labels
     * a template's reporting details may speak of.
     */
    default Set<String> labelIdsEverUsed(String ownerObject, UUID ownerId) {
        return Set.of();
    }

    /**
     * Every label that a Revision of this sheet in use had, with the label it continues, or null for none (R1,
     * ADR-0308): what a report follows so that one series stays one across Revisions. Identifiers only; no grid is
     * handed over.
     */
    default Map<String, String> labelChains(String ownerObject, UUID ownerId) {
        return Map.of();
    }

    /**
     * One label as a screen or a rule needs to name it.
     *
     * @param id the permanent identifier
     * @param name the label's name, unique in the template
     * @param display what people read
     * @param kind {@code CELL}, {@code SERIES} or {@code LIST}
     * @param sheetKey the permanent key of the tab the label points into
     */
    record LabelInfo(String id, String name, String display, String kind, String sheetKey) {

        /** Prints the identifier only: the other parts are the organization's text. */
        @Override
        public String toString() {
            return "LabelInfo[" + id + "]";
        }
    }

    /**
     * The places of a version.
     *
     * @param status the status of the version
     * @param columns the label of each column by its identifier (a label may be empty)
     * @param rows the label of each row by its identifier, header rows included (a label may be empty)
     */
    record Layout(SheetStatus status, Map<String, String> columns, Map<String, String> rows) {

        /** Copies the maps. */
        public Layout {
            columns = Map.copyOf(columns);
            rows = Map.copyOf(rows);
        }

        /** Prints the status only: the labels are the organization's text. */
        @Override
        public String toString() {
            return "Layout[" + status + "]";
        }
    }

    /**
     * The dates of the versions of these owners that are in review or were decided since a day, without reading a grid
     * (FA9, ADR-0203): one statement for all of them. A version still being written, and one decided before the day,
     * is not in the answer.
     *
     * @param decidedSince the earliest day of a decision that matters
     */
    List<VersionDates> dates(String ownerObject, Collection<UUID> ownerIds, Instant decidedSince);

    /**
     * When one version was sent and decided.
     *
     * @param ownerId the record the sheet belongs to
     * @param versionNo the version
     * @param status its status
     * @param submittedAt when it was sent for approval, or null
     * @param decidedAt when its approval ended, or null while it is in review
     * @param approvalRequestId the approval it went through, or null
     */
    record VersionDates(UUID ownerId, int versionNo, SheetStatus status, Instant submittedAt, Instant decidedAt,
            UUID approvalRequestId) {
    }

    /**
     * What the versions of these owners add up to, without reading a grid: one statement for all of them.
     *
     * @return a summary for each owner that has a version, by owner; an owner without one is not in the map
     */
    Map<UUID, Summary> summaries(String ownerObject, Collection<UUID> ownerIds);

    /**
     * The state of one sheet; a number is 0 when no version has that status.
     *
     * @param active the version in use
     * @param approved the latest approved version that is not in use
     * @param inReview the version being reviewed
     * @param draft the draft
     * @param retired the latest retired version
     * @param highest the highest number
     * @param versions how many versions there are
     */
    record Summary(int active, int approved, int inReview, int draft, int retired, int highest, int versions) {
    }
}
