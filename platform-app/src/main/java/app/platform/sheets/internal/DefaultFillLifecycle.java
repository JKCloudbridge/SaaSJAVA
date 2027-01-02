package app.platform.sheets.internal;

import app.platform.sheets.FillContext;
import app.platform.sheets.FillLifecycle;
import app.platform.sheets.FillRefusal;
import app.platform.sheets.FillRefusal.Reason;
import app.platform.sharedkernel.files.RecordFileDirectory;
import app.platform.sharedkernel.solution.FillGate;
import app.platform.sheets.FillStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * The moves of a fill-in, for the module that owns its header record (FF1, ADR-0192). It is called inside the caller's
 * transaction: the submit and the end of a review run inside the approval engine's own, so a refusal here undoes the
 * decision that asked.
 *
 * <p>Every move first takes the lock of the fill-in that a save takes, so a save and a submit arriving together (two
 * instances, a double click) are decided one after the other, and then names the row it means by its status: a move
 * that no longer applies finds nothing and says so. The database refuses the moves the lifecycle lacks whatever this
 * class does ({@code SheetFillGuardIT}).
 *
 * <p>The cells are checked once more when the fill-in is sent: against the version it is pinned to, as that version is
 * now, because the limits are settings and may have been lowered since the last save, and because the draft may have
 * been saved half done on purpose. Nothing here ever reads a value out loud; a refusal names a place by identifiers.
 */
@Service
@Transactional
class DefaultFillLifecycle implements FillLifecycle {

    private static final Set<FillStatus> ENDINGS = Set.of(FillStatus.APPROVED, FillStatus.RETURNED, FillStatus.DRAFT);

    private final SheetFillStore store;
    private final SheetVersionStore versions;
    private final FillValidator validator;
    private final FillChanges changes;
    private final RecordFileDirectory directory;
    private final FillCalculations calculations;
    private final FillReads reads;
    private final FillLabelValues labelValues;
    private final List<FillGate> gates;
    private final JsonMapper json = JsonMapper.builder().build();

    DefaultFillLifecycle(SheetFillStore store, SheetVersionStore versions, FillValidator validator,
            FillChanges changes, RecordFileDirectory directory, FillCalculations calculations,
            FillReads reads, FillLabelValues labelValues, List<FillGate> gates) {
        this.gates = List.copyOf(gates);
        this.calculations = calculations;
        this.reads = reads;
        this.labelValues = labelValues;
        this.store = store;
        this.versions = versions;
        this.validator = validator;
        this.changes = changes;
        this.directory = directory;
    }

    @Override
    public void start(String fillObject, UUID fillId, String ownerObject, UUID ownerId, int versionNo,
            FillContext context, UUID actor) {
        store.lock(fillObject, fillId);
        if (store.find(fillObject, fillId).isPresent()) {
            throw refused("start", Reason.ALREADY_STARTED);
        }
        // A fill-in is in fill format 3 from its first moment (RV1, ADR-0304), so it starts as the empty document of
        // its sheet; a tab that is not fillable takes no fill-in. The version itself is judged by the database when
        // the row is inserted (it must be the one in use).
        Optional<FillStructures> pinned = versions.findGrid(ownerObject, ownerId, versionNo)
                .map(found -> FillStructures.of(json.readTree(found.grid())));
        if (pinned.map(structures -> !structures.takesFillIns()).orElse(false)) {
            throw refused("start", Reason.SHEET_NOT_FILLABLE);
        }
        // One empty entry for each tab of the Revision that takes a fill-in (SH7, ADR-0264).
        List<String> sheetKeys = pinned.map(FillStructures::fillableKeys).orElse(List.of(SheetDocument.FIRST_KEY));
        try {
            store.insert(fillObject, fillId, ownerObject, ownerId, versionNo, sheetKeys, context, actor);
        } catch (DuplicateKeyException e) {
            // The lock makes this unreachable through this class; the unique index is the backstop.
            throw refused("start", Reason.ALREADY_STARTED);
        } catch (DataIntegrityViolationException e) {
            // The database says the version is not the one in use (V069). Its message is not repeated.
            throw refused("start", Reason.NOT_IN_USE);
        }
        changes.started(actor, fillObject, fillId, versionNo);
    }

    @Override
    public void handOver(String fillObject, UUID fillId, UUID newFiller, UUID actor) {
        store.lock(fillObject, fillId);
        if (!store.handOver(fillObject, fillId, newFiller, actor)) {
            throw refused("handover", Reason.NOT_FILLABLE);
        }
    }

    @Override
    public void submit(String fillObject, UUID fillId, UUID requestId, UUID actor) {
        store.lock(fillObject, fillId);
        SheetFillStore.WithCells found = store.findCells(fillObject, fillId)
                .orElseThrow(() -> refused("submit", Reason.NO_FILL));
        SheetFillStore.Row row = found.row();
        if (!FillStatus.valueOf(row.status()).fillerMayChange()) {
            throw refused("submit", Reason.NOT_FILLABLE);
        }
        if (actor != null && !actor.equals(row.filler())) {
            // A fill-in is its filler's own work: the person who is asked to review it, or one who may see every
            // fill-in, does not send it for them. The platform (no actor) may.
            throw refused("submit", Reason.NOT_THE_FILLER);
        }
        if (actor != null && gates.stream().anyMatch(gate -> gate.closed(fillObject, fillId).isPresent())) {
            throw refused("submit", Reason.NOT_FILLABLE);
        }
        SheetVersionStore.WithGrid pinned = versions.findGrid(row.ownerObject(), row.ownerId(), row.versionNo())
                .orElseThrow(() -> refused("submit", Reason.NO_FILL));
        if ("RETIRED".equals(pinned.row().status())
                && gates.stream().noneMatch(gate -> gate.outlivesRetirement(fillObject, fillId))) {
            throw refused("submit", Reason.VERSION_RETIRED);
        }
        FillStructures structure = FillStructures.of(json.readTree(pinned.grid()));
        FillCells doc = validator.read(found.cells());
        // What is stored passed the check when it was saved; the cells are judged again as complete, not as clean.
        List<FillValidator.Problem> missing = validator.completeness(structure, doc);
        if (!missing.isEmpty()) {
            FillValidator.Problem first = missing.get(0);
            Reason reason = "no_rows".equals(first.code()) ? Reason.NO_ROWS : Reason.INCOMPLETE;
            throw "no_rows".equals(first.code()) ? refused("submit", reason)
                    : refused("submit", reason, first.place());
        }
        String lost = requiredFileGone(structure, doc, fillId);
        if (lost != null) {
            throw refused("submit", Reason.INCOMPLETE, lost);
        }
        if (actor != null && reads.keep(fillObject, fillId, row, structure, actor) > 0) {
            // What is sent is what was just read from the other templates (X1, ADR-0322): the copy a report reads is
            // made again from it, before the values are frozen by the move to SUBMITTED.
            labelValues.keep(fillObject, fillId, row, structure, doc, actor, "submit");
        }
        store.submit(fillObject, fillId, requestId, actor).orElseThrow(() -> refused("submit", Reason.NOT_FILLABLE));
        changes.submitted(actor, fillObject, fillId, row.versionNo(), requestId, row.rowCount());
    }

    /**
     * The place of the first required attachment cell that names no file that still exists, or null (SH5, ADR-0254):
     * a file that is gone does not satisfy a required cell, whatever the cell still says.
     */
    private String requiredFileGone(FillStructures structures, FillCells cells, UUID fillId) {
        List<String> named = FillValidator.attachmentIds(cells);
        Set<String> present = new java.util.HashSet<>();
        if (!named.isEmpty()) {
            directory.existing(fillId, named.stream().map(UUID::fromString).toList())
                    .forEach(id -> present.add(id.toString()));
        }
        for (FillStructure structure : structures.fillable()) {
            FillDoc doc = cells.tab(structure.sheetKey());
            if (doc == null) {
                continue;
            }
            String prefix = structures.prefix(structure.sheetKey());
            for (int i = 0; i < doc.rows().size(); i++) {
                FillDoc.Row row = doc.rows().get(i);
                for (Map.Entry<String, Object> cell : row.cells().entrySet()) {
                    if (cell.getValue() instanceof List<?> files && files.stream().noneMatch(present::contains)
                            && structure.effective(row.id(), cell.getKey()).required()) {
                        return structure.isNamedRow(row.id()) ? prefix + ".rows." + row.id() + ".cells." + cell.getKey()
                                : prefix + ".rows[" + i + "].cells." + cell.getKey();
                    }
                }
            }
        }
        return null;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean emptiesRequiredAttachment(String fillObject, UUID fillId, UUID fileId) {
        Optional<SheetFillStore.WithCells> found = store.findCells(fillObject, fillId);
        if (found.isEmpty()) {
            return false;
        }
        FillStructures structures = structureOf(found.get().row());
        if (structures == null) {
            return false;
        }
        String id = fileId.toString();
        for (FillDoc doc : validator.read(found.get().cells()).tabs()) {
            FillStructure structure = structures.of(doc.sheetKey());
            if (structure == null) {
                continue;
            }
            for (FillDoc.Row row : doc.rows()) {
                for (Map.Entry<String, Object> cell : row.cells().entrySet()) {
                    if (cell.getValue() instanceof List<?> files && files.contains(id)
                            && files.stream().allMatch(id::equals)
                            && structure.effective(row.id(), cell.getKey()).required()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Override
    public void forgetFile(String fillObject, UUID fillId, UUID fileId, UUID actor) {
        store.lock(fillObject, fillId);
        Optional<SheetFillStore.WithCells> found = store.findCells(fillObject, fillId);
        if (found.isEmpty() || found.get().row().archived()) {
            return;
        }
        SheetFillStore.Row row = found.get().row();
        FillStructures structures = structureOf(row);
        if (structures == null) {
            return;
        }
        String id = fileId.toString();
        FillCells before = validator.read(found.get().cells());
        List<FillDoc> docs = new java.util.ArrayList<>();
        boolean changed = false;
        for (FillDoc doc : before.tabs()) {
            FillStructure structure = structures.of(doc.sheetKey());
            List<FillDoc.Row> kept = new java.util.ArrayList<>();
            for (FillDoc.Row one : doc.rows()) {
                Map<String, Object> cells = new LinkedHashMap<>();
                for (Map.Entry<String, Object> cell : one.cells().entrySet()) {
                    if (cell.getValue() instanceof List<?> files && files.contains(id)) {
                        changed = true;
                        List<String> rest = files.stream().map(String.class::cast).filter(file -> !id.equals(file))
                                .toList();
                        if (!rest.isEmpty()) {
                            cells.put(cell.getKey(), rest);
                        }
                    } else {
                        cells.put(cell.getKey(), cell.getValue());
                    }
                }
                if (structure == null || !structure.isNamedRow(one.id()) || !cells.isEmpty()) {
                    kept.add(new FillDoc.Row(one.id(), cells));
                }
            }
            docs.add(new FillDoc(doc.sheetKey(), kept));
        }
        if (!changed) {
            return;
        }
        FillCells next = new FillCells(docs);
        String canonical = FillValidator.write(next);
        byte[] bytes = canonical.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        FillValidator.Checked checked = new FillValidator.Checked(next, canonical, SheetGridWriter.sha256(bytes),
                bytes.length);
        boolean draft = FillStatus.valueOf(row.status()).fillerMayChange();
        Optional<SheetFillStore.Row> saved = draft
                ? store.updateCells(fillObject, fillId, row.version(), checked, actor)
                : store.updateCellsCorrected(fillObject, fillId, row.version(), checked, actor);
        SheetFillStore.Row after = saved.orElseThrow(() -> refused("forget_file", Reason.INVALID));
        if (draft) {
            changes.saved(actor, fillObject, fillId, after.version(), checked);
        } else {
            changes.corrected(actor, fillObject, fillId, after.version(), after.corrections(), checked);
        }
    }

    private FillStructures structureOf(SheetFillStore.Row row) {
        return versions.findGrid(row.ownerObject(), row.ownerId(), row.versionNo())
                .map(pinned -> FillStructures.of(json.readTree(pinned.grid()))).orElse(null);
    }

    @Override
    public boolean ended(String fillObject, UUID fillId, UUID requestId, FillStatus result, UUID actor) {
        if (!ENDINGS.contains(result)) {
            throw new IllegalArgumentException("A review ends as approved, returned or back to a draft");
        }
        store.lock(fillObject, fillId);
        Optional<SheetFillStore.Row> moved = store.end(fillObject, fillId, requestId, result.name(), actor);
        if (moved.isPresent()) {
            changes.reviewed(actor, fillObject, fillId, result.name());
        }
        return moved.isPresent();
    }

    @Override
    @Transactional(readOnly = true)
    public Score scoreOf(String fillObject, UUID fillId) {
        Optional<SheetFillStore.WithCells> found = store.findCells(fillObject, fillId);
        if (found.isEmpty()) {
            return Score.notCalculated();
        }
        FillStructures structures = structureOf(found.get().row());
        // "Use in header" (R4): a label the author ticked is the score, read exactly as a rule's label is.
        SheetLabels.Label ticked = structures == null ? null : structures.document().labels().labels().stream()
                .filter(one -> SheetLabels.Label.HEADER_SCORE.equals(one.header())).findFirst().orElse(null);
        if (ticked != null) {
            return scoreOfLabel(found.get(), structures, ticked.id());
        }
        FillStructure marked = structures == null ? null : structures.scoreTab();
        if (marked == null) {
            return Score.notMarked();
        }
        Map<String, SheetCalculator.Outcome> answers = calculations.calculate(fillObject, fillId, structures,
                validator.read(found.get().cells()));
        return ScoreReading.of(marked, answers == null ? null : answers.get(marked.sheetKey()));
    }

    @Override
    @Transactional(readOnly = true)
    public Score scoreOfLabel(String fillObject, UUID fillId, String labelId) {
        Optional<SheetFillStore.WithCells> found = store.findCells(fillObject, fillId);
        if (found.isEmpty()) {
            return Score.notCalculated();
        }
        return scoreOfLabel(found.get(), structureOf(found.get().row()), labelId);
    }

    @Override
    @Transactional(readOnly = true)
    public LabelNumber numberOfLabel(String fillObject, UUID fillId, String name) {
        Optional<SheetFillStore.WithCells> found = store.findCells(fillObject, fillId);
        FillStructures structures = found.map(one -> structureOf(one.row())).orElse(null);
        SheetLabels.Label label = structures == null ? null : structures.document().labels().labels().stream()
                .filter(one -> one.name().equals(name) && one.kind() == SheetLabels.Kind.CELL).findFirst().orElse(null);
        if (label == null || structures.of(label.sheet()) == null) {
            return new LabelNumber(false, null);
        }
        FillValues.Value value = valueOfLabel(found.get(), structures, label.id());
        return new LabelNumber(true,
                value != null && value.kind() == FillValues.Kind.NUMBER ? value.number() : null);
    }

    /** What a cell label holds, from the cells as they are now. */
    private FillValues.Value valueOfLabel(SheetFillStore.WithCells found, FillStructures structures, String labelId) {
        FillCells cells = validator.read(found.cells());
        return FillValues.of(structures, cells,
                calculations.calculate(found.object(), found.row().fillId(), structures, cells),
                store.contextOf(found.object(), found.row().fillId())).stream()
                .filter(one -> labelId.equals(one.labelId()) && one.part() == FillValues.Part.VALUE).findFirst()
                .orElse(null);
    }

    /** The score a cell label holds, from the cells as they are now; the one reading of a label as the score. */
    private Score scoreOfLabel(SheetFillStore.WithCells found, FillStructures structures, String labelId) {
        SheetLabels.Label label = structures == null ? null : structures.document().labels().labels().stream()
                .filter(one -> one.id().equals(labelId) && one.kind() == SheetLabels.Kind.CELL).findFirst()
                .orElse(null);
        FillStructure tab = label == null ? null : structures.of(label.sheet());
        if (tab == null) {
            return Score.notMarked();
        }
        FillValues.Value value = valueOfLabel(found, structures, labelId);
        if (value == null || value.kind() != FillValues.Kind.NUMBER || value.number() == null) {
            return Score.notCalculated();
        }
        return ScoreReading.ofNumber(value.number(), tab.tab().looks().get(label.row() + ":" + label.column()));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Pin> pinOf(String fillObject, UUID fillId) {
        return store.find(fillObject, fillId).map(row -> new Pin(row.ownerObject(), row.ownerId(), row.versionNo()));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, Summary> summaries(String fillObject, Collection<UUID> fillIds) {
        Map<UUID, Summary> found = new LinkedHashMap<>();
        for (SheetFillStore.Row row : store.summaries(fillObject, fillIds)) {
            found.put(row.fillId(), new Summary(row.versionNo(), FillStatus.valueOf(row.status()), row.rowCount(),
                    row.cellsBytes(), row.corrections(), row.createdAt(), row.updatedAt(), row.submittedAt(),
                    row.decidedAt(), row.filler(), row.archivedAt()));
        }
        return found;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, FillContext> contexts(String fillObject, Collection<UUID> fillIds) {
        return store.contexts(fillObject, fillIds);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean anyStarted(String ownerObject, UUID ownerId) {
        return store.anyOf(ownerObject, ownerId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Submission> submittedBetween(String fillObject, Instant from, Instant to, int limit) {
        return store.submittedBetween(fillObject, from, to, limit).stream().map(DefaultFillLifecycle::submission)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Submission> awaitingReview(String fillObject, int limit) {
        return store.awaitingReview(fillObject, limit).stream().map(DefaultFillLifecycle::submission).toList();
    }

    private static Submission submission(SheetFillStore.Row row) {
        return new Submission(row.fillId(), row.ownerId(), FillStatus.valueOf(row.status()), row.submittedAt(),
                row.approvalRequestId(), row.filler());
    }

    private FillRefusal refused(String operation, Reason reason) {
        changes.refused(operation, reason.name().toLowerCase(Locale.ROOT));
        return new FillRefusal(reason);
    }

    private FillRefusal refused(String operation, Reason reason, String place) {
        changes.refused(operation, reason.name().toLowerCase(Locale.ROOT));
        return new FillRefusal(reason, place);
    }
}
