package app.platform.sheets.internal;

import app.platform.sharedkernel.approval.RecordLocks;
import app.platform.sharedkernel.directory.ReferenceLabels;
import app.platform.sharedkernel.files.RecordFileDirectory;
import app.platform.sharedkernel.solution.FillCorrections;
import app.platform.sharedkernel.solution.FillGate;
import app.platform.sheets.FillStatus;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import app.platformapi.SheetCalculationView;
import app.platformapi.SheetFillLimitsView;
import app.platformapi.SheetFillReferenceView;
import app.platformapi.SheetFillReferencesView;
import app.platformapi.SheetFillSummaryView;
import app.platformapi.SheetFillTabView;
import app.platformapi.SheetFillTabsView;
import app.platformapi.SheetFillView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reading and saving the cells of a fill-in (FF1, ADR-0192): what a member sees of it and what a member may type.
 *
 * <p>Who may do what is {@link FillOwners}'s answer about the header record the fill-in belongs to. A member who may
 * read the header reads the fill-in together with the version of the sheet it is pinned to, whatever has happened to
 * that sheet since; a person who is asked to review it reads that one fill-in and nothing else of the header. A fill-in
 * the member may not see answers like one that does not exist.
 *
 * <p>The cells are the filler's own work while the fill-in is a draft or was returned. Once it was sent they are fixed,
 * except for the correction of a person who may edit after submit: that is the ability to override the lock of an
 * approval besides the right to change the header (decision 11 of the business analysis). A correction is counted, the
 * database holds it to one at a time, and it is audited by size, counts and the fingerprint, never by content; while
 * the review is pending it is also written into the history of the request. No version of the sheet is ever touched.
 *
 * <p>This class only changes cells. Moving a fill-in through its lifecycle is {@link DefaultFillLifecycle}'s, called by
 * the module that owns the header.
 */
@Service
@Transactional
class SheetFills {

    private static final String NO_FILL = "This fill-in does not exist.";
    private static final TypeReference<Map<String, Object>> DOCUMENT = new TypeReference<>() {
    };

    private final FillOwners owners;
    private final SheetFillStore store;
    private final SheetVersionStore versions;
    private final FillValidator validator;
    private final FillChanges changes;
    private final FillProperties properties;
    private final SheetProperties sheetProperties;
    private final RecordLocks locks;
    private final FillValueStore valueStore;
    private final LabelProperties labels;
    private final FillArchive archive;
    private final FillCalculations calculations;
    private final FillReads reads;
    private final FillLabelValues labelValues;
    private final FormulaProperties formulas;
    private final RecordFileDirectory directory;
    private final List<FillCorrections> corrections;
    private final List<ReferenceLabels> people;
    private final List<FillGate> gates;
    private final JsonMapper json = JsonMapper.builder().build();

    SheetFills(FillOwners owners, SheetFillStore store, SheetVersionStore versions, FillValidator validator,
            FillChanges changes, FillProperties properties, SheetProperties sheetProperties, RecordLocks locks,
            FillValueStore valueStore, FillArchive archive, FillCalculations calculations, FormulaProperties formulas,
            RecordFileDirectory directory, List<FillCorrections> corrections, List<ReferenceLabels> people,
            LabelProperties labels, FillReads reads, FillLabelValues labelValues, List<FillGate> gates) {
        this.gates = List.copyOf(gates);
        this.labels = labels;
        this.reads = reads;
        this.labelValues = labelValues;
        this.corrections = List.copyOf(corrections);
        this.people = List.copyOf(people);
        this.owners = owners;
        this.store = store;
        this.versions = versions;
        this.validator = validator;
        this.changes = changes;
        this.properties = properties;
        this.sheetProperties = sheetProperties;
        this.locks = locks;
        this.valueStore = valueStore;
        this.archive = archive;
        this.calculations = calculations;
        this.formulas = formulas;
        this.directory = directory;
    }

    /** What the caller may do with a fill-in and what it holds, read once for the view and for the tabs. */
    private record Loaded(SheetFillStore.Row row, SheetVersionStore.WithGrid pinned, String cells, FillStructures shape,
            boolean canEdit, boolean correction, String editAs) {
    }

    /** One fill-in with the version of the sheet it is pinned to and its cells. */
    @Transactional(readOnly = true)
    SheetFillView get(String fillObject, UUID fillId) {
        Loaded loaded = load(fillObject, fillId);
        return new SheetFillView(summary(loaded.row(), loaded.pinned().row().status(), submitter(loaded.row())),
                json.readValue(loaded.pinned().grid(), DOCUMENT), json.readValue(loaded.cells(), DOCUMENT),
                loaded.canEdit(), loaded.correction(), limits(), loaded.editAs());
    }

    /**
     * What the server says about each tab of a fill-in (SH7): the title, whether the tab takes a fill-in, how many
     * required values it still lacks, whether the reviewer types in it, and whether the caller may type in it now, with
     * the reason when the reason is the tab's own. Who may read it is the rule of {@link #get}; the counts follow the
     * cells as they are stored, so they are asked for again after every save.
     */
    @Transactional(readOnly = true)
    SheetFillTabsView tabs(String fillObject, UUID fillId) {
        Loaded loaded = load(fillObject, fillId);
        Map<String, Integer> missing = validator.requiredEmptyCounts(loaded.shape(), validator.read(loaded.cells()));
        List<SheetFillTabView> out = new ArrayList<>();
        for (SheetDocument.Tab tab : SheetDocumentReader.read(json.readTree(loaded.pinned().grid())).sheets()) {
            FillStructure structure = loaded.shape().of(tab.key());
            boolean reviewer = structure != null && FillClassRules.hasReviewerCells(structure);
            boolean editable = loaded.canEdit() && structure != null;
            String note = null;
            if (structure == null) {
                note = "This sheet is for information. Nothing in it is filled in.";
            } else if (loaded.canEdit() && "REVIEWER".equals(loaded.editAs()) && !reviewer) {
                editable = false;
                note = "Nothing on this sheet is meant for the reviewer.";
            } else if (loaded.canEdit() && "FILLER".equals(loaded.editAs())
                    && !FillClassRules.hasFillerCells(structure)) {
                editable = false;
                note = "Only the reviewer fills in this sheet.";
            }
            int lacking = structure == null ? 0 : missing.getOrDefault(tab.key(), 0).intValue();
            out.add(new SheetFillTabView(tab.key(), tab.title(), structure != null, lacking, reviewer, editable,
                    note));
        }
        return new SheetFillTabsView(out);
    }

    private static final Map<FillReadStore.State, String> REFERENCE_WORDS = Map.of(
            FillReadStore.State.KEPT, "A value was read from another template.",
            FillReadStore.State.EMPTY, "The other template has nothing in this cell yet.",
            FillReadStore.State.CANNOT_READ, "No value is available for this cell yet.",
            FillReadStore.State.GONE, "The other template no longer has this cell.",
            FillReadStore.State.YEAR_MISMATCH, "The two templates do not start their financial year in the same "
                    + "month.");
    private static final String NOT_READ_WORDS = "Save to read this value from the other template.";

    /**
     * What the fill-in holds for each reference to a cell of another template (X1, ADR-0322), and whether a fresh read
     * by the person asking would give something else. Asking changes nothing. A kept value is shown to everyone who may
     * read the fill-in, like any figure its filler chose; where it came from is shown only to a person who may read
     * that fill-in too.
     */
    @Transactional(readOnly = true)
    SheetFillReferencesView references(String fillObject, UUID fillId) {
        Loaded loaded = load(fillObject, fillId);
        List<ExternalReads.Read> wanted = reads.readsOf(loaded.shape());
        if (wanted.isEmpty()) {
            return new SheetFillReferencesView(List.of(), false);
        }
        boolean mayRefresh = loaded.canEdit() && "FILLER".equals(loaded.editAs());
        Map<String, FillReadStore.Kept> kept = new LinkedHashMap<>();
        reads.kept(fillObject, fillId).forEach(one -> kept.put(one.sheetKey() + "|" + one.calculatorKey(), one));
        Map<String, FillReadStore.Kept> fresh = new LinkedHashMap<>();
        if (mayRefresh) {
            reads.read(fillObject, fillId, loaded.row(), loaded.shape())
                    .forEach(one -> fresh.put(one.sheetKey() + "|" + one.calculatorKey(), one));
        }
        List<SheetFillReferenceView> out = new ArrayList<>();
        for (ExternalReads.Read read : wanted) {
            String name = read.key();
            FillReadStore.Kept one = kept.get(name);
            boolean changed = mayRefresh && (one == null || !sameAnswer(one, fresh.get(name)));
            out.add(referenceView(read, one, changed));
        }
        return new SheetFillReferencesView(out, mayRefresh);
    }

    private SheetFillReferenceView referenceView(ExternalReads.Read read, FillReadStore.Kept one, boolean changed) {
        String cell = read.node().startsWith("c:") ? read.node().substring(2) : "column:" + read.node().substring(2);
        if (one == null) {
            return new SheetFillReferenceView(read.sheetKey(), cell, read.ordinal(), "NOT_READ", NOT_READ_WORDS, null,
                    null, null, null, null, null, null, null, changed);
        }
        boolean mayKnow = one.sourceFillId() != null
                && owners.reachIfReadable(one.sourceFillObject(), one.sourceFillId()).isPresent();
        String value = one.kind() == null ? null : switch (one.kind()) {
            case TEXT -> one.text();
            case NUMBER -> one.number().toPlainString();
            case BOOLEAN -> one.flag() ? "TRUE" : "FALSE";
            case ERROR -> one.error();
        };
        return new SheetFillReferenceView(read.sheetKey(), cell, read.ordinal(), one.state().name(),
                REFERENCE_WORDS.get(one.state()), one.kind() == null ? null : one.kind().name(), value,
                mayKnow ? one.sourceStatus() : null, mayKnow ? one.sourcePeriod() : null,
                mayKnow ? one.sourceCount() : null, one.readAt(), mayKnow ? one.sourceFillObject() : null,
                mayKnow ? one.sourceFillId() : null, changed);
    }

    /** Whether two reads of a reference say the same: the state, the fill-in, its status and the value. */
    private static boolean sameAnswer(FillReadStore.Kept kept, FillReadStore.Kept fresh) {
        if (fresh == null) {
            return false;
        }
        boolean sameNumber = kept.number() == null ? fresh.number() == null
                : fresh.number() != null && kept.number().compareTo(fresh.number()) == 0;
        return kept.state() == fresh.state() && java.util.Objects.equals(kept.sourceFillId(), fresh.sourceFillId())
                && java.util.Objects.equals(kept.sourceStatus(), fresh.sourceStatus()) && sameNumber
                && java.util.Objects.equals(kept.text(), fresh.text())
                && java.util.Objects.equals(kept.flag(), fresh.flag())
                && java.util.Objects.equals(kept.error(), fresh.error())
                && java.util.Objects.equals(kept.sourceCount(), fresh.sourceCount());
    }

    /**
     * Reads the cells of other templates again and keeps what was read (X1, ADR-0322): the filler's own act, for a
     * fill-in that can still change. It changes no cell and no version of the fill-in; the label values are made again
     * from the new kept values. Nothing a person may not read is kept.
     *
     * @throws ApiException {@code NOT_FOUND}, {@code FORBIDDEN} (not the person who fills it, or it was sent), and
     *         {@code CONFLICT} (the sheet was retired, or the fill-in is archived)
     */
    SheetFillReferencesView refresh(String fillObject, UUID fillId) {
        FillOwners.Caller caller = owners.caller(fillObject);
        Optional<FillOwners.Reach> reach = owners.reachIfReadable(fillObject, fillId);
        if (reach.isEmpty()) {
            throw ApiException.notFound(NO_FILL);
        }
        store.lock(fillObject, fillId);
        SheetFillStore.Row current = store.find(fillObject, fillId).orElseThrow(() -> ApiException.notFound(NO_FILL));
        FillStatus status = FillStatus.valueOf(current.status());
        requireOpen("refresh", fillObject, fillId);
        if (current.archived()) {
            changes.refused("refresh", "archived");
            throw new ApiException(ErrorCode.CONFLICT, "This fill-in is archived, so it can no longer be changed.");
        }
        if (!status.fillerMayChange()) {
            changes.refused("refresh", "sent");
            throw new ApiException(ErrorCode.FORBIDDEN, "The values read from other templates are fixed once a "
                    + "fill-in is sent.");
        }
        if (!reach.get().canChange() || !reach.get().userId().equals(current.filler())) {
            changes.refused("refresh", "not_the_filler");
            throw new ApiException(ErrorCode.FORBIDDEN, "Only the person who started a fill-in can refresh it.");
        }
        SheetVersionStore.WithGrid pinned = versions.findGrid(current.ownerObject(), current.ownerId(),
                current.versionNo()).orElseThrow(() -> ApiException.notFound(NO_FILL));
        if (stopped(pinned, fillObject, fillId)) {
            changes.refused("refresh", "retired");
            throw new ApiException(ErrorCode.CONFLICT, "The sheet this fill-in was made for is retired, so the "
                    + "fill-in can no longer be changed.");
        }
        FillStructures structure = FillStructures.of(json.readTree(pinned.grid()));
        int count = reads.keep(fillObject, fillId, current, structure, caller.userId());
        if (count > 0) {
            FillCells cells = validator.read(store.findCells(fillObject, fillId).orElseThrow().cells());
            labelValues.keep(fillObject, fillId, current, structure, cells, caller.userId(), "refresh");
            changes.refreshed(caller.userId(), fillObject, fillId, count);
        }
        return references(fillObject, fillId);
    }

    /** The words of the module that ties the fill-in to a record, when that record lets nothing more be typed. */
    private Optional<String> closed(String fillObject, UUID fillId) {
        return gates.stream().flatMap(gate -> gate.closed(fillObject, fillId).stream()).findFirst();
    }

    private void requireOpen(String act, String fillObject, UUID fillId) {
        closed(fillObject, fillId).ifPresent(words -> {
            changes.refused(act, "closed");
            throw new ApiException(ErrorCode.CONFLICT, words);
        });
    }

    private Loaded load(String fillObject, UUID fillId) {
        Optional<FillOwners.Reach> reach = owners.reachIfReadable(fillObject, fillId);
        FillOwners.Caller caller = owners.caller(fillObject);
        SheetFillStore.WithCells found = store.findCells(fillObject, fillId)
                .orElseThrow(() -> ApiException.notFound(NO_FILL));
        SheetFillStore.Row row = found.row();
        boolean asked = FillStatus.SUBMITTED.name().equals(row.status())
                && owners.holdsOpenTask(row.approvalRequestId(), caller.userId());
        if (reach.isEmpty() && !asked) {
            throw ApiException.notFound(NO_FILL);
        }
        SheetVersionStore.WithGrid pinned = versions.findGrid(row.ownerObject(), row.ownerId(), row.versionNo())
                .orElseThrow(() -> ApiException.notFound(NO_FILL));
        FillStatus status = FillStatus.valueOf(row.status());
        boolean canEdit = false;
        boolean correction = false;
        String editAs = null;
        FillStructures shape = FillStructures.of(json.readTree(pinned.grid()));
        // The cells of an archived fill-in are read back from the object store and are read-only (ADR-0193).
        String cells = row.archived() ? archive.read(row) : found.cells();
        if (reach.isPresent() && reach.get().canChange() && !row.archived()) {
            if (status.fillerMayChange()) {
                canEdit = !stopped(pinned, fillObject, fillId) && caller.userId().equals(row.filler());
                editAs = canEdit ? "FILLER" : null;
            } else if (owners.mayCorrect(reach.get())) {
                canEdit = true;
                correction = true;
                editAs = "CORRECTOR";
            }
        }
        if (canEdit && closed(fillObject, fillId).isPresent()) {
            canEdit = false;
            correction = false;
            editAs = null;
        }
        if (!canEdit && asked && !row.archived() && shape.hasReviewerCells()) {
            // The person asked to review fills the cells of the reviewer's class while the review is pending (SH5).
            canEdit = true;
            editAs = "REVIEWER";
        }
        return new Loaded(row, pinned, cells, shape, canEdit, correction, editAs);
    }

    /**
     * The answers of the formulas of one sheet of a fill-in, calculated now from the version it is pinned to and its
     * cells (SH5); the sheets are calculated together, so a formula that reads another sheet has its answer (SH7).
     * Who may read it is the rule of {@link #get}; nothing is stored.
     *
     * @param sheet the key of the sheet whose answers are wanted, or null for the first sheet that is filled in
     */
    @Transactional(readOnly = true)
    SheetCalculationView calculation(String fillObject, UUID fillId, String sheet) {
        Optional<FillOwners.Reach> reach = owners.reachIfReadable(fillObject, fillId);
        FillOwners.Caller caller = owners.caller(fillObject);
        SheetFillStore.WithCells found = store.findCells(fillObject, fillId)
                .orElseThrow(() -> ApiException.notFound(NO_FILL));
        SheetFillStore.Row row = found.row();
        boolean asked = FillStatus.SUBMITTED.name().equals(row.status())
                && owners.holdsOpenTask(row.approvalRequestId(), caller.userId());
        if (reach.isEmpty() && !asked) {
            throw ApiException.notFound(NO_FILL);
        }
        SheetVersionStore.WithGrid pinned = versions.findGrid(row.ownerObject(), row.ownerId(), row.versionNo())
                .orElseThrow(() -> ApiException.notFound(NO_FILL));
        FillStructures structures = FillStructures.of(json.readTree(pinned.grid()));
        String key = sheet != null ? sheet
                : structures.fillable().isEmpty() ? null : structures.fillable().get(0).sheetKey();
        if (key == null || !structures.hasTab(key)) {
            throw ApiException.notFound(NO_FILL);
        }
        String cells = row.archived() ? archive.read(row) : found.cells();
        return calculations.view(fillObject, fillId, structures, validator.read(cells), key);
    }

    /**
     * Saves the cells of a fill-in. The request carries the row version that was read: a fill-in changed since is
     * {@code CONCURRENT_MODIFICATION} and nothing changes.
     *
     * @param raw the bytes of the cells document as they arrived (their size has been bounded by the caller)
     * @throws ApiException {@code NOT_FOUND}, {@code FORBIDDEN} (the fill-in was sent and the caller may not correct
     *         it, or may read but not change it), {@code VALIDATION_ERROR} (every place of the first stage that found
     *         problems), {@code CONFLICT} (the sheet was retired, or the fill-in moved to another status),
     *         {@code CONCURRENT_MODIFICATION}
     */
    SheetFillSummaryView save(String fillObject, UUID fillId, long version, byte[] raw) {
        FillOwners.Caller caller = owners.caller(fillObject);
        Optional<FillOwners.Reach> reached = owners.reachIfReadable(fillObject, fillId);
        store.lock(fillObject, fillId);
        SheetFillStore.Row current = store.find(fillObject, fillId).orElseThrow(() -> ApiException.notFound(NO_FILL));
        FillStatus status = FillStatus.valueOf(current.status());
        boolean asked = status == FillStatus.SUBMITTED && !current.archived()
                && owners.holdsOpenTask(current.approvalRequestId(), caller.userId());
        if (reached.isEmpty() && !asked) {
            throw ApiException.notFound(NO_FILL);
        }
        requireOpen("save", fillObject, fillId);
        if (current.archived()) {
            changes.refused("save", "archived");
            throw new ApiException(ErrorCode.CONFLICT, "This fill-in is archived, so it can no longer be changed.");
        }
        boolean correction = !status.fillerMayChange();
        FillOwners.Reach reach = reached.orElse(null);
        if (!correction) {
            if (reach == null || !reach.canChange()) {
                throw new ApiException(ErrorCode.FORBIDDEN);
            }
            if (!reach.userId().equals(current.filler())) {
                // The cells of a draft are their filler's own work, whoever else may see the fill-in.
                changes.refused("save", "not_the_filler");
                throw new ApiException(ErrorCode.FORBIDDEN, "Only the person who started a fill-in can fill it in.");
            }
        }
        boolean mayCorrect = reach != null && reach.canChange() && owners.mayCorrect(reach);
        if (correction && !mayCorrect && !asked) {
            changes.refused("save", "sent");
            throw new ApiException(ErrorCode.FORBIDDEN, "A fill-in that was sent for review can be changed only by "
                    + "the people who may correct it.");
        }
        SheetVersionStore.WithGrid pinned = versions.findGrid(current.ownerObject(), current.ownerId(),
                current.versionNo()).orElseThrow(() -> ApiException.notFound(NO_FILL));
        if (!correction && stopped(pinned, fillObject, fillId)) {
            changes.refused("save", "retired");
            throw new ApiException(ErrorCode.CONFLICT, "The sheet this fill-in was made for is retired, so the "
                    + "fill-in can no longer be changed.");
        }
        FillStructures structure = FillStructures.of(json.readTree(pinned.grid()));
        FillValidator.Result result = validator.check(raw, structure);
        if (!result.accepted()) {
            changes.refused("save", "invalid");
            throw ApiException.validation(places(result.problems()));
        }
        FillValidator.Checked checked = result.checked();
        refuseUnknownFiles(fillId, checked.cells(), structure);
        FillCells stored = validator.read(store.findCells(fillObject, fillId).orElseThrow().cells());
        // Who writes which cells (SH5): what differs from the stored cells must be of the writer's own class. A
        // person who holds an open task and changes only the reviewer's cells makes the reviewer's counted edit; a
        // person who may override the lock may correct any input cell, as before.
        boolean review = false;
        if (!correction) {
            refuseOtherClass(FillClassRules.violations(structure, stored, checked.cells(),
                    SheetDocument.InputClass.FILLER));
        } else if (asked && FillClassRules.violations(structure, stored, checked.cells(),
                SheetDocument.InputClass.REVIEWER).isEmpty()) {
            review = true;
        }
        if (correction && !review && !mayCorrect) {
            if (asked) {
                refuseOtherClass(FillClassRules.violations(structure, stored, checked.cells(),
                        SheetDocument.InputClass.REVIEWER));
            }
            changes.refused("save", "sent");
            throw new ApiException(ErrorCode.FORBIDDEN, "A fill-in that was sent for review can be changed only by "
                    + "the people who may correct it.");
        }
        if (correction) {
            // A fill-in that was sent must stay a complete one: an edit cannot take a required value away.
            List<FillValidator.Problem> incomplete = validator.completeness(structure, checked.cells());
            if (!incomplete.isEmpty()) {
                changes.refused("save", "incomplete");
                throw ApiException.validation(places(incomplete));
            }
            if (SheetGridWriter.hex(checked.hash()).equals(current.cellsHash()) && version == current.version()) {
                // Nothing to change: the same cells are not an edit, and counting it would be a lie.
                changes.refused("save", "unchanged");
                return summary(current, pinned.row().status());
            }
        }
        UUID actor = caller.userId();
        SheetFillStore.Row saved = (review ? store.updateCellsReviewed(fillObject, fillId, version, checked, actor)
                : correction ? store.updateCellsCorrected(fillObject, fillId, version, checked, actor)
                : store.updateCells(fillObject, fillId, version, checked, actor)).orElse(null);
        if (saved == null) {
            // Changed since it was read, or moved to another status between the read above and the update.
            Optional<SheetFillStore.Row> now = store.find(fillObject, fillId);
            changes.refused("save", "conflict");
            if (now.isPresent() && !now.get().status().equals(current.status())) {
                throw new ApiException(ErrorCode.CONFLICT, "This fill-in has moved on since you opened it. Reload it.");
            }
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        if (!correction && !review) {
            // The cells of other templates this fill-in reads are read now, by the person who fills it, and kept with
            // where they came from (X1, ADR-0322); the label values below are made from them.
            reads.keep(fillObject, fillId, saved, structure, actor);
        }
        // In the transaction of the save: the copy a report reads is never ahead of or behind the cells (ADR-0193).
        // Every label is copied in one replacement, so the copy is never a mixture of two saves.
        labelValues.keep(fillObject, fillId, current, structure, checked.cells(), actor, "save");
        if (review) {
            changes.reviewEdited(actor, fillObject, fillId, saved.version(), checked);
        } else if (correction) {
            if (status == FillStatus.SUBMITTED) {
                // Into the history of the request: the member overrode the lock the review holds on the header.
                locks.overridden(fillObject, fillId, actor);
            }
            changes.corrected(actor, fillObject, fillId, saved.version(), saved.corrections(), checked);
            if (status != FillStatus.SUBMITTED) {
                // The header is not locked by a review: what it says about the cells (the score) is brought up to date
                // here, in the same transaction. While a review is open the next approval calculates again.
                corrections.stream().filter(one -> one.serves(fillObject))
                        .forEach(one -> one.corrected(fillObject, fillId));
            }
        } else {
            changes.saved(actor, fillObject, fillId, saved.version(), checked);
        }
        return summary(saved, pinned.row().status());
    }

    /** A cell may name only a file that is on this fill-in's header: asked of the file directory, never trusted. */
    private void refuseUnknownFiles(UUID fillId, FillCells cells, FillStructures structures) {
        List<String> named = FillValidator.attachmentIds(cells);
        if (named.isEmpty()) {
            return;
        }
        java.util.Set<String> present = new java.util.HashSet<>();
        directory.existing(fillId, named.stream().map(UUID::fromString).toList())
                .forEach(id -> present.add(id.toString()));
        List<FillValidator.Problem> unknown = FillValidator.unknownFiles(cells, structures, present);
        if (!unknown.isEmpty()) {
            changes.refused("save", "file_unknown");
            throw ApiException.validation(places(unknown));
        }
    }

    /** Refuses a save that changed cells of the other person's class, naming the places and never a value. */
    private void refuseOtherClass(List<String> others) {
        if (others.isEmpty()) {
            return;
        }
        changes.refused("save", "other_class");
        Map<String, List<String>> places = new LinkedHashMap<>();
        others.forEach(place -> places.put(place, List.of(FillClassRules.OTHER_PARTS)));
        throw ApiException.validation(places);
    }

    // ---- helpers ----

    /** Whether the retirement of the pinned version stops this fill-in. */
    private boolean stopped(SheetVersionStore.WithGrid pinned, String fillObject, UUID fillId) {
        return retired(pinned) && gates.stream().noneMatch(gate -> gate.outlivesRetirement(fillObject, fillId));
    }

    private static boolean retired(SheetVersionStore.WithGrid pinned) {
        return "RETIRED".equals(pinned.row().status());
    }

    private SheetFillLimitsView limits() {
        return new SheetFillLimitsView(properties.maxBytes(), properties.maxRows(),
                sheetProperties.limits().maxCellChars(), formulas.view());
    }

    /** The problems of the first stage that found any, as places with the words for each. */
    private static Map<String, List<String>> places(List<FillValidator.Problem> problems) {
        Map<String, List<String>> places = new LinkedHashMap<>();
        for (FillValidator.Problem problem : problems) {
            places.computeIfAbsent(problem.place(), place -> new ArrayList<>()).add(problem.message());
        }
        return places;
    }

    static SheetFillSummaryView summary(SheetFillStore.Row row, String versionStatus) {
        return summary(row, versionStatus, null);
    }

    private static SheetFillSummaryView summary(SheetFillStore.Row row, String versionStatus, String submittedBy) {
        return new SheetFillSummaryView(row.fillId(), row.ownerObject(), row.ownerId(), row.versionNo(),
                versionStatus, row.status(), row.version(), row.rowCount(), row.cellsBytes(), row.cellsHash(),
                row.corrections(), row.createdAt(), row.updatedAt(), row.submittedAt(), row.decidedAt(),
                row.archivedAt(), submittedBy);
    }

    /**
     * The display name of the person who sent the fill-in, for the footer of the View page (SH5.1, ADR-0263): its
     * filler, because only the person who started a fill-in may send it. Null until it is sent, and for a person who
     * is no longer an active member (the directory names active members only).
     */
    private String submitter(SheetFillStore.Row row) {
        if (row.submittedAt() == null || row.filler() == null) {
            return null;
        }
        return people.stream().filter(directory -> "User".equals(directory.object())).findFirst()
                .map(directory -> directory.labels(java.util.Set.of(row.filler())).get(row.filler()))
                .orElse(null);
    }
}
