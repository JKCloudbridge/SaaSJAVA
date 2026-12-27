package app.platform.sheets.internal;

import app.platform.sheets.SheetLifecycle;
import app.platform.sheets.SheetMoveRefusal;
import app.platform.sheets.SheetMoveRefusal.Reason;
import app.platform.sheets.SheetStatus;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * The moves of a version, for the module that owns the thing a sheet belongs to (FA4, ADR-0188). It is called inside
 * the caller's transaction: the submit and the end of a review run inside the approval engine's own, so a refusal here
 * undoes the decision that asked.
 *
 * <p>Every move first takes the lock of the sheet that starting a version takes, so two moves of one sheet (an approval
 * and a publish, two instances) are decided one after the other, and then names the row it means by its status: a move
 * that no longer applies finds nothing and says so. The database refuses the moves the lifecycle lacks whatever this
 * class does ({@code SheetVersionGuardIT}).
 */
@Service
@Transactional
class DefaultSheetLifecycle implements SheetLifecycle {

    private static final Set<SheetStatus> ENDINGS = Set.of(SheetStatus.APPROVED, SheetStatus.REJECTED,
            SheetStatus.WITHDRAWN);

    private final SheetVersionStore store;
    private final SheetGridValidator validator;
    private final SheetChanges changes;
    private final SheetProperties properties;
    private final JsonMapper json = JsonMapper.builder().build();

    DefaultSheetLifecycle(SheetVersionStore store, SheetGridValidator validator, SheetChanges changes,
            SheetProperties properties) {
        this.store = store;
        this.validator = validator;
        this.changes = changes;
        this.properties = properties;
    }

    @Override
    public int submit(String ownerObject, UUID ownerId, UUID requestId, UUID actor) {
        store.lock(ownerObject, ownerId);
        SheetVersionStore.State state = store.state(ownerObject, ownerId);
        if (state.draft() == null) {
            throw refused("submit", Reason.NO_DRAFT);
        }
        SheetVersionStore.WithGrid draft = store.findGrid(ownerObject, ownerId, state.draft()).orElseThrow();
        // The stored grid is checked again as it is now: the limits are settings and may have been lowered since it was
        // saved, and a draft must be a sheet the fillers can use.
        SheetGridValidator.Result result = validator.check(draft.grid().getBytes(StandardCharsets.UTF_8));
        if (!result.accepted()) {
            SheetGridValidator.Problem first = result.problems().get(0);
            throw refused("submit", Reason.INVALID, first.message() + " (" + first.place() + ")");
        }
        if (empty(result.checked().grid())) {
            throw refused("submit", Reason.EMPTY);
        }
        SheetVersionStore.Row moved;
        try {
            moved = store.submit(ownerObject, ownerId, requestId, actor).orElseThrow(
                    () -> refused("submit", Reason.NO_DRAFT));
        } catch (DuplicateKeyException e) {
            // The request engine allows one pending request per record, so this is the database's backstop only.
            throw refused("submit", Reason.ALREADY_IN_REVIEW);
        }
        changes.submitted(actor, ownerObject, ownerId, moved.versionNo(), requestId, moved.gridBytes());
        return moved.versionNo();
    }

    @Override
    public boolean reviewed(String ownerObject, UUID ownerId, UUID requestId, SheetStatus result, UUID actor) {
        if (!ENDINGS.contains(result)) {
            throw new IllegalArgumentException("A review ends as approved, rejected or withdrawn");
        }
        store.lock(ownerObject, ownerId);
        Optional<SheetVersionStore.Row> moved = store.end(ownerObject, ownerId, requestId, result.name(), actor);
        moved.ifPresent(row -> changes.reviewed(actor, ownerObject, ownerId, row.versionNo(), result.name()));
        return moved.isPresent();
    }

    @Override
    public int publish(String ownerObject, UUID ownerId, int versionNo, UUID actor) {
        store.lock(ownerObject, ownerId);
        Optional<SheetVersionStore.Row> wanted = store.find(ownerObject, ownerId, versionNo);
        if (wanted.isEmpty() || !SheetStatus.APPROVED.name().equals(wanted.get().status())) {
            throw refused("publish", Reason.NOT_APPROVED);
        }
        // The one that is in use goes first: the database allows one active version and checks it at every statement.
        int replaced = store.supersedeActive(ownerObject, ownerId, SheetStatus.SUPERSEDED.name(), actor).orElse(0);
        store.activate(ownerObject, ownerId, versionNo, actor).orElseThrow(
                () -> refused("publish", Reason.NOT_APPROVED));
        changes.published(actor, ownerObject, ownerId, versionNo, replaced);
        return replaced;
    }

    @Override
    public int unpublish(String ownerObject, UUID ownerId, UUID actor) {
        store.lock(ownerObject, ownerId);
        int version = store.supersedeActive(ownerObject, ownerId, SheetStatus.APPROVED.name(), actor).orElseThrow(
                () -> refused("unpublish", Reason.NOTHING_ACTIVE));
        changes.unpublished(actor, ownerObject, ownerId, version);
        return version;
    }

    @Override
    public int retire(String ownerObject, UUID ownerId, UUID actor) {
        store.lock(ownerObject, ownerId);
        int version = store.supersedeActive(ownerObject, ownerId, SheetStatus.RETIRED.name(), actor).orElse(0);
        if (version != 0) {
            changes.retired(actor, ownerObject, ownerId, version);
        }
        return version;
    }

    @Override
    public Started startDraft(String ownerObject, UUID ownerId, int basedOn, UUID actor) {
        store.lock(ownerObject, ownerId);
        SheetVersionStore.State state = store.state(ownerObject, ownerId);
        if (state.draft() != null) {
            // One draft at a time and none is ever deleted: the caller goes on with the one that exists.
            return new Started(state.draft(), false);
        }
        if (state.count() >= properties.limits().maxVersionsPerOwner()) {
            throw refused("start", Reason.TOO_MANY_VERSIONS);
        }
        if (retired(ownerObject, ownerId, basedOn)) {
            throw refused("start", Reason.RETIRED_FORMAT);
        }
        int versionNo = state.highest() + 1;
        SheetVersionStore.Row row = store.insertCopy(ownerObject, ownerId, versionNo, basedOn, actor)
                .orElseThrow(() -> refused("start", Reason.NO_VERSION));
        changes.created(actor, ownerObject, ownerId, row.versionNo(), basedOn, row.dimension());
        return new Started(row.versionNo(), true);
    }

    @Override
    public Started startHeldDraft(String ownerObject, UUID ownerId, int basedOn, UUID requestId, UUID actor) {
        store.lock(ownerObject, ownerId);
        SheetVersionStore.State state = store.state(ownerObject, ownerId);
        if (state.draft() != null) {
            throw refused("start_held", Reason.DRAFT_EXISTS);
        }
        if (state.count() >= properties.limits().maxVersionsPerOwner()) {
            throw refused("start_held", Reason.TOO_MANY_VERSIONS);
        }
        if (retired(ownerObject, ownerId, basedOn)) {
            throw refused("start_held", Reason.RETIRED_FORMAT);
        }
        SheetVersionStore.Row row = store.insertHeldCopy(ownerObject, ownerId, state.highest() + 1, basedOn, requestId,
                actor).orElseThrow(() -> refused("start_held", Reason.NO_VERSION));
        changes.created(actor, ownerObject, ownerId, row.versionNo(), basedOn, row.dimension());
        return new Started(row.versionNo(), true);
    }

    /**
     * Whether the version a draft would be copied from is stored in a retired format (RV1, ADR-0304). The database
     * copies the grid without handing it to the application, so the format is asked first; the database refuses such a
     * copy too (V099).
     */
    private boolean retired(String ownerObject, UUID ownerId, int basedOn) {
        return store.formatOf(ownerObject, ownerId, basedOn)
                .map(format -> !Integer.toString(SheetFormats.SHEET_FORMAT).equals(format)).orElse(false);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<HeldDraft> heldDraft(String ownerObject, UUID ownerId) {
        return store.heldDraft(ownerObject, ownerId)
                .map(row -> new HeldDraft(row.versionNo(), row.approvalRequestId()));
    }

    @Override
    public boolean retargetHeldDraft(String ownerObject, UUID ownerId, UUID requestId, UUID actor) {
        store.lock(ownerObject, ownerId);
        return store.retargetHeld(ownerObject, ownerId, requestId, actor);
    }

    @Override
    public int closeHeldDraft(String ownerObject, UUID ownerId, UUID requestId, SheetStatus result, UUID actor) {
        if (result != SheetStatus.REJECTED && result != SheetStatus.WITHDRAWN) {
            throw new IllegalArgumentException("A draft that was never used ends as rejected or withdrawn");
        }
        store.lock(ownerObject, ownerId);
        Optional<SheetVersionStore.Row> held = store.heldDraft(ownerObject, ownerId);
        if (held.isEmpty()) {
            return 0;
        }
        store.submit(ownerObject, ownerId, requestId, actor).orElseThrow(() -> refused("close_held", Reason.NO_DRAFT));
        store.end(ownerObject, ownerId, requestId, result.name(), actor).orElseThrow(
                () -> refused("close_held", Reason.NO_DRAFT));
        changes.reviewed(actor, ownerObject, ownerId, held.get().versionNo(), result.name());
        return held.get().versionNo();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Integer> revisionOf(String ownerObject, UUID ownerId, int versionNo) {
        return store.find(ownerObject, ownerId, versionNo).map(SheetVersionStore.Row::revisionNo);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean everPublished(String ownerObject, UUID ownerId) {
        return store.everPublished(ownerObject, ownerId);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Integer, UUID> reviewRequests(String ownerObject, UUID ownerId) {
        return Map.copyOf(store.reviewRequests(ownerObject, ownerId));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SheetStatus> statusOf(String ownerObject, UUID ownerId, int versionNo) {
        return store.find(ownerObject, ownerId, versionNo).map(row -> SheetStatus.valueOf(row.status()));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Layout> layoutOf(String ownerObject, UUID ownerId, int versionNo, String sheetKey) {
        return store.findGrid(ownerObject, ownerId, versionNo).flatMap(found -> {
            // The stored grid passed the schema when it was saved, so the reader may trust its shape.
            List<SheetDocument.Tab> tabs = SheetDocumentReader.read(json.readTree(found.grid())).sheets();
            SheetDocument.Tab tab = sheetKey == null ? tabs.get(0)
                    : tabs.stream().filter(one -> one.key().equals(sheetKey)).findFirst().orElse(null);
            if (tab == null) {
                return Optional.empty();
            }
            SheetGrid grid = tab.body();
            Map<String, String> columns = new LinkedHashMap<>();
            grid.columns().forEach(column -> columns.put(column.id(), label(column.label())));
            Map<String, String> rows = new LinkedHashMap<>();
            grid.headerRows().forEach(line -> rows.put(line.id(), label(line.label())));
            grid.rows().forEach(line -> rows.put(line.id(), label(line.label())));
            return Optional.of(new Layout(SheetStatus.valueOf(found.row().status()), columns, rows));
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<LabelInfo> labelsOf(String ownerObject, UUID ownerId, int versionNo) {
        return store.findGrid(ownerObject, ownerId, versionNo).map(found -> SheetDocumentReader
                .read(json.readTree(found.grid())).labels().labels().stream()
                .map(label -> new LabelInfo(label.id(), label.name(), label.display(), label.kind().name(),
                        label.sheet())).toList()).orElse(List.of());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> cellLabelOf(String ownerObject, UUID ownerId, int versionNo, String sheetKey,
            String row, String column) {
        return store.findGrid(ownerObject, ownerId, versionNo).flatMap(found -> SheetDocumentReader
                .read(json.readTree(found.grid())).labels().labels().stream()
                .filter(label -> label.kind() == SheetLabels.Kind.CELL && label.sheet().equals(sheetKey)
                        && row.equals(label.row()) && column.equals(label.column()))
                .map(SheetLabels.Label::id).findFirst());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<VersionLayout> versionLayout(String ownerObject, UUID ownerId, int versionNo) {
        return store.findGrid(ownerObject, ownerId, versionNo).map(found -> {
            SheetDocument document = SheetDocumentReader.read(json.readTree(found.grid()));
            List<TabLayout> tabs = new java.util.ArrayList<>();
            for (SheetDocument.Tab tab : document.sheets()) {
                SheetGrid grid = tab.body();
                List<Line> columns = grid.columns().stream().map(one -> new Line(one.id(), label(one.label())))
                        .toList();
                List<Line> rows = new java.util.ArrayList<>();
                grid.headerRows().forEach(one -> rows.add(new Line(one.id(), label(one.label()))));
                grid.rows().forEach(one -> rows.add(new Line(one.id(), label(one.label()))));
                tabs.add(new TabLayout(tab.key(), tab.title() == null || tab.title().isBlank() ? tab.key()
                        : tab.title(), columns, rows, grid.dimension() == 1));
            }
            List<NamedCell> labels = document.labels().labels().stream()
                    .filter(one -> one.kind() == SheetLabels.Kind.CELL)
                    .map(one -> new NamedCell(one.name(), one.sheet(), one.row(), one.column())).toList();
            return new VersionLayout(tabs, labels);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<CellRead> externalReadsOf(String ownerObject, UUID ownerId, int versionNo) {
        return store.findGrid(ownerObject, ownerId, versionNo).map(found -> {
            SheetDocument document = SheetDocumentReader.read(json.readTree(found.grid()));
            if (!ExternalReads.any(document)) {
                return List.<CellRead>of();
            }
            java.util.LinkedHashSet<CellRead> distinct = new java.util.LinkedHashSet<>();
            for (ExternalReads.Read read : ExternalReads.of(document, ExternalReads.LISTING)) {
                distinct.add(new CellRead(UUID.fromString(read.ref().owner()), read.ref().sheet(), read.ref().row(),
                        read.ref().column()));
            }
            return List.copyOf(distinct);
        }).orElse(List.of());
    }

    @Override
    @Transactional(readOnly = true)
    public Set<String> labelIdsEverUsed(String ownerObject, UUID ownerId) {
        return store.labelIdsInUse(ownerObject, ownerId);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, String> labelChains(String ownerObject, UUID ownerId) {
        return store.labelChains(ownerObject, ownerId);
    }

    private static String label(String text) {
        return text == null ? "" : text;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, Summary> summaries(String ownerObject, Collection<UUID> ownerIds) {
        Map<UUID, Summary> found = new LinkedHashMap<>();
        for (SheetVersionStore.Summary row : store.summaries(ownerObject, ownerIds)) {
            found.put(row.owner(), new Summary(row.active(), row.approved(), row.inReview(), row.draft(),
                    row.retired(), row.highest(), row.total()));
        }
        return found;
    }

    @Override
    @Transactional(readOnly = true)
    public List<VersionDates> dates(String ownerObject, Collection<UUID> ownerIds, Instant decidedSince) {
        return store.dates(ownerObject, ownerIds, decidedSince).stream()
                .map(row -> new VersionDates(row.owner(), row.versionNo(), SheetStatus.valueOf(row.status()),
                        row.submittedAt(), row.decidedAt(), row.approvalRequestId())).toList();
    }

    /**
     * Whether the grid still is what a new sheet starts as: the placeholder columns and, for a sheet that names its
     * rows, the unnamed rows, and nothing else. A sheet with a header band, a named row, a cell, or a column the
     * author changed (a label of their own, another type, a width, a default, a list, required) has been
     * worked on.
     */
    static boolean empty(SheetGrid grid) {
        return grid.headerRows().isEmpty() && grid.cells().isEmpty()
                && grid.rows().stream().allMatch(row -> row.label() == null || row.label().isBlank())
                && grid.columns().stream().allMatch(DefaultSheetLifecycle::untouched);
    }

    private static boolean untouched(SheetGrid.Column column) {
        return column.label().matches("Column [0-9]+") && column.type() == SheetGrid.ColumnType.TEXT
                && !column.required() && column.defaultValue() == null
                && column.picklist() == null && column.width() == null;
    }

    private SheetMoveRefusal refused(String operation, Reason reason) {
        changes.refused(operation, reason.name().toLowerCase(java.util.Locale.ROOT));
        return new SheetMoveRefusal(reason);
    }

    private SheetMoveRefusal refused(String operation, Reason reason, String detail) {
        changes.refused(operation, reason.name().toLowerCase(java.util.Locale.ROOT));
        return new SheetMoveRefusal(reason, detail);
    }
}
