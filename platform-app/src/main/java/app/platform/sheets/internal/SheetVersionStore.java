package app.platform.sheets.internal;

import app.platform.tenant.TenantContexts;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The versions of sheets (FA3, ADR-0186): one row per version. Every statement is a constant with parameters; the
 * organization is a parameter taken from the tenant context in addition to the forced row level security of the table.
 * What a person may see or change is decided by {@link SheetVersions}, not here: this class does what it is told, and
 * the database refuses what the lifecycle does not allow (V064).
 *
 * <p><strong>A list never selects the grid.</strong> {@link #COLUMNS} holds the facts about a version and not the grid;
 * only {@link #findGrid} reads it, for one version (ADR-0173 section 5).
 */
@Repository
class SheetVersionStore {

    /**
     * A version without its grid.
     *
     * @param versionNo its number inside the sheet
     * @param status the status name
     * @param dimension 1 or 2
     * @param rowsMode the rows mode name
     * @param gridBytes the stored size of the canonical grid
     * @param gridHash the SHA-256 of the canonical grid as lower case hex
     * @param version the row version, to send back when changing it
     * @param createdAt when it was made
     * @param updatedAt when it last changed
     * @param submittedAt when it was sent for approval, or null
     * @param decidedAt when its review ended, or null
     * @param reviewEdits how many times an approver changed the grid while it was in review
     * @param approvalRequestId the approval request that reviews it or reviewed it, or null
     * @param updatedBy who last changed it (the base column), or null
     * @param revisionNo the revision number people read, set by the database when the version first became the one
     *        in use (FA8, ADR-0202), or null for a version that never was, or that became so before numbers were stored
     */
    record Row(int versionNo, String status, int dimension, String rowsMode, long gridBytes, String gridHash,
            long version, Instant createdAt, Instant updatedAt, Instant submittedAt, Instant decidedAt,
            int reviewEdits, UUID approvalRequestId, UUID updatedBy, Integer revisionNo) {
    }

    /**
     * A version with its grid as the JSON text the database holds. The grid is the organization's text.
     *
     * @param format the format number the database read from the stored grid, or null when it states none
     * @param object the object the sheet belongs to, for the log line of a grid in a retired format
     * @param owner the record the sheet belongs to, for the same
     */
    record WithGrid(Row row, String grid, String format, String object, UUID owner) {

        /**
         * The grid text. A grid stored in a retired format is refused here, when it is taken, and not when the row is
         * found, so the rule of who may see a version is asked first (a version one may not see is never said to be
         * in a retired format); no reader of a grid can forget the check (RV1, ADR-0304).
         */
        @Override
        public String grid() {
            SheetFormats.requireStoredSheet(format, object, owner, row.versionNo());
            return grid;
        }

        @Override
        public String toString() {
            return "WithGrid[" + row.versionNo() + "]";
        }
    }

    /** What the versions of a sheet add up to: how many there are, the highest number, and the draft if any. */
    record State(int count, int highest, Integer draft) {
    }

    /** What the versions of one owner add up to; a number is 0 when no version has that status. */
    record Summary(UUID owner, int active, int approved, int inReview, int draft, int retired, int highest,
            int total) {
    }

    /** A version in review, or decided since a day: dates only, no grid. */
    private static final String DATES = "select owner_id, version_no, status, submitted_at, decided_at, "
            + "approval_request_id from sheet_version where tenant_id = :tenant and owner_object = :object "
            + "and owner_id in (:owners) and deleted_at is null "
            + "and (status = 'IN_REVIEW' or decided_at >= :since) order by owner_id, version_no";

    /** The dates of one version. */
    record Dates(UUID owner, int versionNo, String status, Instant submittedAt, Instant decidedAt,
            UUID approvalRequestId) {
    }

    private static final String COLUMNS = "version_no, status, dimension, rows_mode, grid_bytes, "
            + "encode(grid_hash, 'hex') as grid_hash, version, created_at, updated_at, submitted_at, decided_at, "
            + "review_edits, approval_request_id, updated_by, revision_no";

    private static final String WHERE_OWNER = "tenant_id = :tenant and owner_object = :object and owner_id = :owner "
            + "and deleted_at is null";

    private static final String INSERT = "insert into sheet_version (tenant_id, owner_object, owner_id, version_no, "
            + "dimension, rows_mode, grid, grid_hash, grid_bytes, created_by, updated_by) values (:tenant, :object, "
            + ":owner, :no, :dimension, :mode, cast(:grid as jsonb), :hash, :bytes, :actor, :actor) returning "
            + COLUMNS;

    // The copy never leaves the database: the grid of the version being copied is read and written by one statement.
    private static final String INSERT_COPY = "insert into sheet_version (tenant_id, owner_object, owner_id, "
            + "version_no, dimension, rows_mode, grid, grid_hash, grid_bytes, created_by, updated_by) select "
            + "tenant_id, owner_object, owner_id, :no, dimension, rows_mode, grid, grid_hash, grid_bytes, :actor, "
            + ":actor from sheet_version where " + WHERE_OWNER + " and version_no = :base returning " + COLUMNS;

    // The copy of a draft that belongs to an approval request from the day it is made (FA8, ADR-0202): the request id
    // is
    // on the row while it is a draft, so the people asked to decide that request can be told apart from everybody else.
    private static final String INSERT_COPY_HELD = "insert into sheet_version (tenant_id, owner_object, owner_id, "
            + "version_no, dimension, rows_mode, grid, grid_hash, grid_bytes, approval_request_id, created_by, "
            + "updated_by) select tenant_id, owner_object, owner_id, :no, dimension, rows_mode, grid, grid_hash, "
            + "grid_bytes, :request, :actor, :actor from sheet_version where " + WHERE_OWNER
            + " and version_no = :base returning " + COLUMNS;

    // The version in the where clause is the optimistic check: nothing changes when it is stale. The status in it
    // keeps a version that has left draft from being written, whatever the caller believed.
    private static final String UPDATE_GRID = "update sheet_version set dimension = :dimension, rows_mode = :mode, "
            + "grid = cast(:grid as jsonb), grid_hash = :hash, grid_bytes = :bytes, version = version + 1, "
            + "updated_by = :actor where " + WHERE_OWNER + " and version_no = :no and status = 'DRAFT' "
            + "and version = :version returning " + COLUMNS;

    private static final String UPDATE_GRID_IN_REVIEW = "update sheet_version set dimension = :dimension, "
            + "rows_mode = :mode, grid = cast(:grid as jsonb), grid_hash = :hash, grid_bytes = :bytes, "
            + "review_edits = review_edits + 1, version = version + 1, updated_by = :actor where " + WHERE_OWNER
            + " and version_no = :no and status = 'IN_REVIEW' and version = :version returning " + COLUMNS;

    // The one draft of the sheet (the unique index says there is at most one) goes to review under the request.
    private static final String SUBMIT = "update sheet_version set status = 'IN_REVIEW', submitted_at = now(), "
            + "approval_request_id = :request, version = version + 1, updated_by = :actor where " + WHERE_OWNER
            + " and status = 'DRAFT' returning " + COLUMNS;

    private static final String END = "update sheet_version set status = :status, decided_at = now(), "
            + "version = version + 1, updated_by = :actor where " + WHERE_OWNER + " and status = 'IN_REVIEW' "
            + "and approval_request_id = :request returning " + COLUMNS;

    // Both leave the version in use: unpublishing makes it approved again, a newer one replaces it, retiring ends it.
    private static final String LEAVE_ACTIVE = "update sheet_version set status = :status, version = version + 1, "
            + "updated_by = :actor where " + WHERE_OWNER + " and status = 'ACTIVE' returning version_no";

    private static final String ACTIVATE = "update sheet_version set status = 'ACTIVE', version = version + 1, "
            + "updated_by = :actor where " + WHERE_OWNER + " and version_no = :no and status = 'APPROVED' "
            + "returning " + COLUMNS;

    private static final String SUMMARIES = "select owner_id, "
            + "coalesce(max(version_no) filter (where status = 'ACTIVE'), 0) as active, "
            + "coalesce(max(version_no) filter (where status = 'APPROVED'), 0) as approved, "
            + "coalesce(max(version_no) filter (where status = 'IN_REVIEW'), 0) as in_review, "
            + "coalesce(max(version_no) filter (where status = 'DRAFT'), 0) as draft, "
            + "coalesce(max(version_no) filter (where status = 'RETIRED'), 0) as retired, "
            + "max(version_no) as highest, count(*) as total from sheet_version "
            + "where tenant_id = :tenant and owner_object = :object and owner_id in (:owners) "
            + "and deleted_at is null group by owner_id";

    // The tabs of a version (SH7, V100): a copy of facts of the grid, written in the transaction of the version.
    private static final String INSERT_TAB = "insert into sheet_version_tab (tenant_id, owner_object, owner_id, "
            + "version_no, sheet_key, tab_no, dimension, rows_mode, created_by, updated_by) values (:tenant, :object, "
            + ":owner, :no, :key, :place, :dimension, :mode, :actor, :actor)";

    private static final String COPY_TABS = "insert into sheet_version_tab (tenant_id, owner_object, owner_id, "
            + "version_no, sheet_key, tab_no, dimension, rows_mode, created_by, updated_by) select tenant_id, "
            + "owner_object, owner_id, :no, sheet_key, tab_no, dimension, rows_mode, :actor, :actor from "
            + "sheet_version_tab where " + WHERE_OWNER + " and version_no = :base";

    private static final String DELETE_TABS = "delete from sheet_version_tab where " + WHERE_OWNER
            + " and version_no = :no";

    private static final String SELECT_TABS = "select sheet_key, tab_no, dimension, rows_mode from sheet_version_tab "
            + "where " + WHERE_OWNER + " and version_no = :no order by tab_no";

    // Every key a version of the sheet ever stored (ED1): what the author's editor must not hand out again.
    private static final String SELECT_USED_KEYS = "select distinct sheet_key from sheet_version_tab where "
            + WHERE_OWNER + " order by sheet_key";

    // The identifiers of every label a revision that was in use had (L1, ADR-0306): what a new label may continue. A
    // draft, a rejected or a withdrawn version has no revision number and takes no part. Only identifiers are read.
    private static final String SELECT_LABEL_IDS = "select distinct l.value->>'id' as label_id from sheet_version v "
            + "cross join lateral jsonb_array_elements(case when jsonb_typeof(v.grid->'labels') = 'array' "
            + "then v.grid->'labels' else '[]'::jsonb end) as l(value) where v.tenant_id = :tenant "
            + "and v.owner_object = :object and v.owner_id = :owner and v.deleted_at is null "
            + "and v.revision_no is not null";

    // The same labels with the one each continues (R1, ADR-0308): what a report follows to keep one series across
    // Revisions. Only identifiers are read, in the database, never a grid.
    private static final String SELECT_LABEL_CHAINS = "select distinct l.value->>'id' as label_id, "
            + "l.value->>'continues' as continues from sheet_version v "
            + "cross join lateral jsonb_array_elements(case when jsonb_typeof(v.grid->'labels') = 'array' "
            + "then v.grid->'labels' else '[]'::jsonb end) as l(value) where v.tenant_id = :tenant "
            + "and v.owner_object = :object and v.owner_id = :owner and v.deleted_at is null "
            + "and v.revision_no is not null";

    // The keys of a revision that was in use and that the latest revision in use no longer has (ED1, ADR-0305). A
    // draft, a rejected or a withdrawn version has no revision number and takes no part.
    private static final String SELECT_LEFT_OUT_KEYS = "select distinct t.sheet_key from sheet_version_tab t "
            + "join sheet_version v on v.tenant_id = t.tenant_id and v.owner_object = t.owner_object "
            + "and v.owner_id = t.owner_id and v.version_no = t.version_no and v.deleted_at is null "
            + "where t.tenant_id = :tenant and t.owner_object = :object and t.owner_id = :owner "
            + "and t.deleted_at is null and v.revision_no is not null and t.sheet_key not in ("
            + "select l.sheet_key from sheet_version_tab l join sheet_version lv on lv.tenant_id = l.tenant_id "
            + "and lv.owner_object = l.owner_object and lv.owner_id = l.owner_id and lv.version_no = l.version_no "
            + "and lv.deleted_at is null where l.tenant_id = :tenant and l.owner_object = :object "
            + "and l.owner_id = :owner and l.deleted_at is null and lv.revision_no = ("
            + "select max(m.revision_no) from sheet_version m where m.tenant_id = :tenant "
            + "and m.owner_object = :object and m.owner_id = :owner and m.deleted_at is null))";

    /**
     * The shape of one tab of a version, as the database keeps it.
     *
     * @param key the permanent key of the tab
     * @param place the position in the list, from 1
     * @param dimension 1 or 2
     * @param rowsMode the rows mode name
     */
    record Tab(String key, int place, int dimension, String rowsMode) {

        /** The tab as the validated document states it. */
        static Tab of(int place, SheetDocument.Tab tab) {
            return new Tab(tab.key(), place, tab.body().dimension(), tab.body().rowsMode().name());
        }

        /** The same key and the same shape (the place is the order of the list and is judged on its own). */
        boolean sameShape(Tab other) {
            return key.equals(other.key) && dimension == other.dimension && rowsMode.equals(other.rowsMode);
        }
    }

    private final JdbcClient jdbc;
    private final TenantContexts contexts;

    SheetVersionStore(JdbcClient jdbc, TenantContexts contexts) {
        this.jdbc = jdbc;
        this.contexts = contexts;
    }

    /**
     * Takes the lock that serializes the changes of the versions of one sheet, so that two requests for "a new version"
     * arriving together get one draft and one answer. Held until the transaction ends.
     */
    void lock(String object, UUID owner) {
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:key, 0))")
                .param("key", "sheet:" + tenant() + ":" + object + ":" + owner).query().listOfRows();
    }

    /**
     * The versions, highest number first, without their grids: all of them, the ones that are or were in use (for the
     * people who keep the history), or only the one in use and the one that ended with the owner (what a reader sees).
     */
    List<Row> list(String object, UUID owner, boolean all, boolean history) {
        return jdbc.sql("select " + COLUMNS + " from sheet_version where " + WHERE_OWNER
                        + " and (cast(:all as boolean) or status in ('ACTIVE', 'RETIRED') "
                        + "or (cast(:history as boolean) and status = 'SUPERSEDED')) "
                        + "order by version_no desc")
                .param("tenant", tenant()).param("object", object).param("owner", owner).param("all", all)
                .param("history", history).query(SheetVersionStore::map).list();
    }

    /** The draft that belongs to an approval request, or empty when the draft (if any) is nobody's in particular. */
    Optional<Row> heldDraft(String object, UUID owner) {
        return jdbc.sql("select " + COLUMNS + " from sheet_version where " + WHERE_OWNER
                        + " and status = 'DRAFT' and approval_request_id is not null")
                .param("tenant", tenant()).param("object", object).param("owner", owner)
                .query(SheetVersionStore::map).optional();
    }

    /** The draft held for a request is pointed at another approval request. */
    boolean retargetHeld(String object, UUID owner, UUID requestId, UUID actor) {
        return jdbc.sql("update sheet_version set approval_request_id = :request, version = version + 1, "
                        + "updated_by = :actor where " + WHERE_OWNER + " and status = 'DRAFT' "
                        + "and approval_request_id is not null")
                .param("request", requestId).param("actor", actor).param("tenant", tenant())
                .param("object", object).param("owner", owner).update() == 1;
    }

    /** Whether a version of the sheet ever was the one in use. */
    boolean everPublished(String object, UUID owner) {
        return jdbc.sql("select exists (select 1 from sheet_version where " + WHERE_OWNER
                        + " and (revision_no is not null or status in ('ACTIVE', 'SUPERSEDED', 'RETIRED')))")
                .param("tenant", tenant()).param("object", object).param("owner", owner).query(Boolean.class)
                .single();
    }

    Optional<Row> find(String object, UUID owner, int versionNo) {
        return jdbc.sql("select " + COLUMNS + " from sheet_version where " + WHERE_OWNER + " and version_no = :no")
                .param("tenant", tenant()).param("object", object).param("owner", owner).param("no", versionNo)
                .query(SheetVersionStore::map).optional();
    }

    /**
     * One version with its grid: the only statement that reads a grid. A grid stored in a retired format is refused
     * when its text is taken ({@link WithGrid#grid()}), so no reader ever meets one (RV1, ADR-0304).
     */
    Optional<WithGrid> findGrid(String object, UUID owner, int versionNo) {
        return jdbc.sql("select " + COLUMNS + ", grid::text as grid_text, grid->>'formatVersion' as grid_format "
                        + "from sheet_version where " + WHERE_OWNER + " and version_no = :no")
                .param("tenant", tenant()).param("object", object).param("owner", owner).param("no", versionNo)
                .query((rs, row) -> new WithGrid(map(rs, row), rs.getString("grid_text"), rs.getString("grid_format"),
                        object, owner)).optional();
    }

    /**
     * The format number a stored version states, read by the database without the grid: what a copy is asked before
     * the database copies a grid it never hands to the application (RV1, ADR-0304). Empty when there is no such
     * version.
     */
    Optional<String> formatOf(String object, UUID owner, int versionNo) {
        return jdbc.sql("select coalesce(grid->>'formatVersion', '') from sheet_version where " + WHERE_OWNER
                        + " and version_no = :no")
                .param("tenant", tenant()).param("object", object).param("owner", owner).param("no", versionNo)
                .query(String.class).optional();
    }

    State state(String object, UUID owner) {
        return jdbc.sql("select count(*) as total, coalesce(max(version_no), 0) as highest, "
                        + "max(version_no) filter (where status = 'DRAFT') as draft from sheet_version where "
                        + WHERE_OWNER)
                .param("tenant", tenant()).param("object", object).param("owner", owner)
                .query((rs, row) -> new State(rs.getInt("total"), rs.getInt("highest"),
                        rs.getObject("draft") == null ? null : rs.getInt("draft"))).single();
    }

    /** The number of the version in use of a sheet, or empty when none is (X1: a reference reads that one). */
    Optional<Integer> activeNo(String object, UUID owner) {
        return jdbc.sql("select version_no from sheet_version where " + WHERE_OWNER
                        + " and status = 'ACTIVE' order by version_no desc limit 1")
                .param("tenant", tenant()).param("object", object).param("owner", owner).query(Integer.class)
                .optional();
    }

    /** The version a new draft is copied from when none is named: the active one, else the latest. */
    Optional<Integer> defaultBase(String object, UUID owner) {
        return jdbc.sql("select version_no from sheet_version where " + WHERE_OWNER
                        + " order by (status = 'ACTIVE') desc, version_no desc limit 1")
                .param("tenant", tenant()).param("object", object).param("owner", owner).query(Integer.class)
                .optional();
    }

    /** The approval request of each version that was sent for review, by version number. Reads no grid. */
    Map<Integer, UUID> reviewRequests(String object, UUID owner) {
        Map<Integer, UUID> found = new TreeMap<>();
        jdbc.sql("select version_no, approval_request_id from sheet_version where " + WHERE_OWNER
                        + " and approval_request_id is not null order by version_no")
                .param("tenant", tenant()).param("object", object).param("owner", owner)
                .query((rs, row) -> {
                    found.put(rs.getInt("version_no"), rs.getObject("approval_request_id", UUID.class));
                    return 0;
                }).list();
        return found;
    }

    /** The shape the first version gave the sheet, or empty when there is no version yet. */
    Optional<Row> first(String object, UUID owner) {
        return jdbc.sql("select " + COLUMNS + " from sheet_version where " + WHERE_OWNER
                        + " order by version_no limit 1")
                .param("tenant", tenant()).param("object", object).param("owner", owner)
                .query(SheetVersionStore::map).optional();
    }

    Row insert(String object, UUID owner, int versionNo, SheetGridValidator.Checked checked, UUID actor) {
        Row row = jdbc.sql(INSERT).param("tenant", tenant()).param("object", object).param("owner", owner)
                .param("no", versionNo).param("dimension", checked.grid().dimension())
                .param("mode", checked.grid().rowsMode().name()).param("grid", checked.canonical())
                .param("hash", checked.hash()).param("bytes", checked.bytes()).param("actor", actor)
                .query(SheetVersionStore::map).single();
        writeTabs(object, owner, versionNo, checked, actor);
        return row;
    }

    /** The new draft made as a copy of another version, or empty when that version does not exist. */
    Optional<Row> insertCopy(String object, UUID owner, int versionNo, int base, UUID actor) {
        Optional<Row> row = jdbc.sql(INSERT_COPY).param("tenant", tenant()).param("object", object)
                .param("owner", owner).param("no", versionNo).param("base", base).param("actor", actor)
                .query(SheetVersionStore::map).optional();
        row.ifPresent(made -> copyTabs(object, owner, versionNo, base, actor));
        return row;
    }

    /** The new draft made as a copy of another version and held for an approval request. */
    Optional<Row> insertHeldCopy(String object, UUID owner, int versionNo, int base, UUID requestId, UUID actor) {
        Optional<Row> row = jdbc.sql(INSERT_COPY_HELD).param("tenant", tenant()).param("object", object)
                .param("owner", owner).param("no", versionNo).param("base", base).param("request", requestId)
                .param("actor", actor).query(SheetVersionStore::map).optional();
        row.ifPresent(made -> copyTabs(object, owner, versionNo, base, actor));
        return row;
    }

    /** The draft after the change, or empty when the version is not a draft or was changed since it was read. */
    Optional<Row> updateGrid(String object, UUID owner, int versionNo, long version,
            SheetGridValidator.Checked checked, UUID actor) {
        Optional<Row> row = jdbc.sql(UPDATE_GRID).param("tenant", tenant()).param("object", object)
                .param("owner", owner).param("no", versionNo).param("version", version)
                .param("dimension", checked.grid().dimension()).param("mode", checked.grid().rowsMode().name())
                .param("grid", checked.canonical()).param("hash", checked.hash()).param("bytes", checked.bytes())
                .param("actor", actor).query(SheetVersionStore::map).optional();
        if (row.isPresent()) {
            // The tabs are replaced as a whole with the grid, in the same transaction (the database allows it only
            // while the version is a draft).
            jdbc.sql(DELETE_TABS).param("tenant", tenant()).param("object", object).param("owner", owner)
                    .param("no", versionNo).update();
            writeTabs(object, owner, versionNo, checked, actor);
        }
        return row;
    }

    /** The tabs of a version in the order of the list; empty for a version that has none stored. */
    List<Tab> tabsOf(String object, UUID owner, int versionNo) {
        return jdbc.sql(SELECT_TABS).param("tenant", tenant()).param("object", object).param("owner", owner)
                .param("no", versionNo)
                .query((rs, row) -> new Tab(rs.getString("sheet_key"), rs.getInt("tab_no"), rs.getInt("dimension"),
                        rs.getString("rows_mode")))
                .list();
    }

    /** Every tab key any version of the sheet has stored, in order: the author's editor never hands one out again. */
    List<String> usedKeys(String object, UUID owner) {
        return jdbc.sql(SELECT_USED_KEYS).param("tenant", tenant()).param("object", object).param("owner", owner)
                .query((rs, row) -> rs.getString("sheet_key")).list();
    }

    /**
     * The keys of tabs that a revision in use had and the latest revision in use no longer has (ED1, ADR-0305). A key
     * is the identity of a tab in the report and in every fill-in pinned to an older revision, so it may not come back
     * for a different tab.
     */
    List<String> leftOutKeys(String object, UUID owner) {
        return jdbc.sql(SELECT_LEFT_OUT_KEYS).param("tenant", tenant()).param("object", object).param("owner", owner)
                .query((rs, row) -> rs.getString("sheet_key")).list();
    }

    /** The identifiers of the labels any revision that was in use had; a draft takes no part. */
    java.util.Set<String> labelIdsInUse(String object, UUID owner) {
        return new java.util.HashSet<>(jdbc.sql(SELECT_LABEL_IDS).param("tenant", tenant()).param("object", object)
                .param("owner", owner).query((rs, row) -> rs.getString("label_id")).list());
    }

    /** Every label any revision that was in use had, with the label it continues (null for none). */
    java.util.Map<String, String> labelChains(String object, UUID owner) {
        java.util.Map<String, String> chains = new java.util.HashMap<>();
        jdbc.sql(SELECT_LABEL_CHAINS).param("tenant", tenant()).param("object", object).param("owner", owner)
                .query((rs, row) -> {
                    // The same label may continue nothing in one revision and something in another: keep the link.
                    String id = rs.getString("label_id");
                    String continues = rs.getString("continues");
                    if (continues != null || !chains.containsKey(id)) {
                        chains.put(id, continues);
                    }
                    return id;
                }).list();
        return chains;
    }

    private void writeTabs(String object, UUID owner, int versionNo, SheetGridValidator.Checked checked, UUID actor) {
        List<SheetDocument.Tab> sheets = checked.document().sheets();
        for (int i = 0; i < sheets.size(); i++) {
            Tab tab = Tab.of(i + 1, sheets.get(i));
            jdbc.sql(INSERT_TAB).param("tenant", tenant()).param("object", object).param("owner", owner)
                    .param("no", versionNo).param("key", tab.key()).param("place", tab.place())
                    .param("dimension", tab.dimension()).param("mode", tab.rowsMode()).param("actor", actor).update();
        }
    }

    private void copyTabs(String object, UUID owner, int versionNo, int base, UUID actor) {
        jdbc.sql(COPY_TABS).param("tenant", tenant()).param("object", object).param("owner", owner)
                .param("no", versionNo).param("base", base).param("actor", actor).update();
    }

    /**
     * The counted edit of an approver while the version is in review (FA4, ADR-0189). The database lets the grid of an
     * {@code IN_REVIEW} version change only in a transaction that sets {@code platform.review_edit} to {@code on} and
     * raises {@code review_edits} by exactly one; the setting is switched on for this one statement and off again, so
     * nothing else in the transaction can use the window.
     */
    Optional<Row> updateGridInReview(String object, UUID owner, int versionNo, long version,
            SheetGridValidator.Checked checked, UUID actor) {
        jdbc.sql("select set_config('platform.review_edit', 'on', true)").query().listOfRows();
        Optional<Row> changed = jdbc.sql(UPDATE_GRID_IN_REVIEW).param("tenant", tenant()).param("object", object)
                .param("owner", owner).param("no", versionNo).param("version", version)
                .param("dimension", checked.grid().dimension()).param("mode", checked.grid().rowsMode().name())
                .param("grid", checked.canonical()).param("hash", checked.hash()).param("bytes", checked.bytes())
                .param("actor", actor).query(SheetVersionStore::map).optional();
        // Switched off again at once. Not in a finally: if the statement failed, the transaction is already aborted and
        // the setting, which lasts only as long as the transaction, goes with it.
        jdbc.sql("select set_config('platform.review_edit', 'off', true)").query().listOfRows();
        return changed;
    }

    /** The draft sent for approval: it becomes {@code IN_REVIEW} under the request; empty when there is no draft. */
    Optional<Row> submit(String object, UUID owner, UUID requestId, UUID actor) {
        return jdbc.sql(SUBMIT).param("tenant", tenant()).param("object", object).param("owner", owner)
                .param("request", requestId).param("actor", actor).query(SheetVersionStore::map).optional();
    }

    /** The version a request reviewed, moved to the status the review ended with; empty when none is in review. */
    Optional<Row> end(String object, UUID owner, UUID requestId, String status, UUID actor) {
        return jdbc.sql(END).param("tenant", tenant()).param("object", object).param("owner", owner)
                .param("request", requestId).param("status", status).param("actor", actor)
                .query(SheetVersionStore::map).optional();
    }

    /** The version that was in use stops being so: the number it had, or empty when none was in use. */
    Optional<Integer> supersedeActive(String object, UUID owner, String status, UUID actor) {
        return jdbc.sql(LEAVE_ACTIVE).param("tenant", tenant()).param("object", object).param("owner", owner)
                .param("status", status).param("actor", actor).query(Integer.class).optional();
    }

    /** An approved version becomes the one in use; empty when that version is not approved. */
    Optional<Row> activate(String object, UUID owner, int versionNo, UUID actor) {
        return jdbc.sql(ACTIVATE).param("tenant", tenant()).param("object", object).param("owner", owner)
                .param("no", versionNo).param("actor", actor).query(SheetVersionStore::map).optional();
    }

    /**
     * What the versions of these owners add up to, one row each, without a grid: the numbers of the version in use,
     * the latest approved one, the one in review, the draft, and the highest.
     */
    List<Summary> summaries(String object, java.util.Collection<UUID> owners) {
        if (owners.isEmpty()) {
            return List.of();
        }
        return jdbc.sql(SUMMARIES).param("tenant", tenant()).param("object", object)
                .param("owners", List.copyOf(owners)).query((rs, n) -> new Summary(
                        rs.getObject("owner_id", UUID.class), rs.getInt("active"), rs.getInt("approved"),
                        rs.getInt("in_review"), rs.getInt("draft"), rs.getInt("retired"), rs.getInt("highest"),
                        rs.getInt("total"))).list();
    }

    /** The versions of these owners that are in review or were decided since a day: dates only. */
    List<Dates> dates(String object, java.util.Collection<UUID> owners, Instant since) {
        if (owners.isEmpty()) {
            return List.of();
        }
        return jdbc.sql(DATES).param("tenant", tenant()).param("object", object).param("owners", List.copyOf(owners))
                .param("since", java.sql.Timestamp.from(since)).query((rs, n) -> new Dates(
                        rs.getObject("owner_id", UUID.class), rs.getInt("version_no"), rs.getString("status"),
                        instant(rs, "submitted_at"), instant(rs, "decided_at"),
                        rs.getObject("approval_request_id", UUID.class))).list();
    }

    private UUID tenant() {
        return contexts.require().tenantId().value();
    }

    private static Row map(ResultSet rs, int row) throws SQLException {
        return new Row(rs.getInt("version_no"), rs.getString("status"), rs.getInt("dimension"),
                rs.getString("rows_mode"), rs.getLong("grid_bytes"), rs.getString("grid_hash"), rs.getLong("version"),
                instant(rs, "created_at"), instant(rs, "updated_at"), instant(rs, "submitted_at"),
                instant(rs, "decided_at"), rs.getInt("review_edits"),
                rs.getObject("approval_request_id", UUID.class), rs.getObject("updated_by", UUID.class),
                rs.getObject("revision_no", Integer.class));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime at = rs.getObject(column, OffsetDateTime.class);
        return at == null ? null : at.toInstant();
    }
}
