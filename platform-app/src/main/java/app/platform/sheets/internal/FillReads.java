package app.platform.sheets.internal;

import app.platform.sharedkernel.solution.OtherSheetReads;
import app.platform.sharedkernel.solution.OtherSheetReads.Found;
import app.platform.sharedkernel.solution.OtherSheetReads.Source;
import app.platform.sharedkernel.solution.OtherSheetReads.Want;
import app.platform.sheets.FillContext;
import app.platform.sheets.internal.FillReadStore.Kept;
import app.platform.sheets.internal.FillReadStore.Kind;
import app.platform.sheets.internal.FillReadStore.State;
import app.platform.sheets.internal.formula.XlError;
import app.platformapi.ApiException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the cells of other templates a fill-in's formulas name and keeps what was read with where it came from (X1,
 * ADR-0322). It is called at the places the decision lists and nowhere else: a save of the cells by the person who
 * fills
 * the fill-in, the send, and the filler's explicit refresh; the database refuses any other write (V111). Opening a
 * fill-in never calls it.
 *
 * <p>Which fill-in of the other template is meant, and whether the person may read it, is the answer of the module that
 * owns the objects ({@link OtherSheetReads}); this class only reads the cell of the fill-ins it is told about, in the
 * Revision each is pinned to, and a cell that the Revision in use of the other template no longer has is a reference
 * error. A value is never logged, audited or put in an event.
 */
@Component
class FillReads {

    private static final int LONGEST_TEXT = 10_000;

    private final FillReadStore store;
    private final SheetFillStore fills;
    private final SheetVersionStore versions;
    private final FillValidator validator;
    private final FillArchive archive;
    private final FillCalculations calculations;
    private final ReferenceProperties properties;
    private final FormulaProperties formulas;
    private final ObjectProvider<OtherSheetReads> seams;
    private final JsonMapper json = JsonMapper.builder().build();

    FillReads(FillReadStore store, SheetFillStore fills, SheetVersionStore versions, FillValidator validator,
            FillArchive archive, FillCalculations calculations, ReferenceProperties properties,
            FormulaProperties formulas, ObjectProvider<OtherSheetReads> seams) {
        this.store = store;
        this.fills = fills;
        this.versions = versions;
        this.validator = validator;
        this.archive = archive;
        this.calculations = calculations;
        this.properties = properties;
        this.formulas = formulas;
        this.seams = seams;
    }

    /** What the sheet of a fill-in reads from other templates, in order; empty for the usual fill-in. */
    List<ExternalReads.Read> readsOf(FillStructures structures) {
        return ExternalReads.any(structures.document()) ? ExternalReads.of(structures.document(), formulas.limits())
                : List.of();
    }

    /**
     * Reads every reference of the fill-in as the person of this thread may, and keeps what was read, in the caller's
     * transaction. The caller has decided that this person may do it (the filler, while the fill-in can still change).
     *
     * @return how many references were read
     */
    int keep(String fillObject, UUID fillId, SheetFillStore.Row row, FillStructures structures, UUID actor) {
        List<Kept> out = read(fillObject, fillId, row, structures);
        store.keep(fillObject, fillId, out, actor);
        return out.size();
    }

    /**
     * What every reference of the fill-in would be if it were read now by the person of this thread, without keeping
     * anything: what Refresh would keep, and what the screen compares the kept values with to say that a source
     * changed.
     */
    List<Kept> read(String fillObject, UUID fillId, SheetFillStore.Row row, FillStructures structures) {
        List<ExternalReads.Read> reads = readsOf(structures);
        if (reads.isEmpty()) {
            return List.of();
        }
        if (reads.size() > properties.maxPerFill()) {
            throw ApiException.validation("cells", "This fill-in reads more cells of other templates than the allowed "
                    + properties.maxPerFill() + ".");
        }
        FillContext context = fills.contextOf(fillObject, fillId);
        OtherSheetReads.Target target = new OtherSheetReads.Target(fillObject, fillId, row.ownerObject(),
                row.ownerId(), context.dimension(), context.period(), context.periodStartMonth());
        List<Want> wants = new ArrayList<>();
        for (ExternalReads.Read read : reads) {
            wants.add(new Want(read.key(), UUID.fromString(read.ref().owner()), read.ref().sheet(), read.ref().row(),
                    read.ref().column(), read.options().approvedOnly(), read.options().period().name(),
                    read.options().month(), read.monthPosition()));
        }
        Map<String, Found> found = new HashMap<>();
        for (OtherSheetReads seam : seams.orderedStream().toList()) {
            if (seam.serves(fillObject)) {
                seam.find(target, wants).forEach(one -> found.put(one.key(), one));
                break;
            }
        }
        Set<UUID> distinct = new HashSet<>();
        found.values().forEach(one -> one.sources().forEach(source -> distinct.add(source.fillId())));
        if (distinct.size() > properties.maxSourcesPerFill()) {
            throw ApiException.validation("cells", "This fill-in reads more fill-ins of other templates than the "
                    + "allowed " + properties.maxSourcesPerFill() + ".");
        }
        Map<UUID, Loaded> loaded = new HashMap<>();
        List<Kept> out = new ArrayList<>();
        for (ExternalReads.Read read : reads) {
            out.add(one(read, found.getOrDefault(read.key(), Found.none(read.key())), loaded));
        }
        return out;
    }

    /** The values the fill-in has kept now, for a screen. */
    List<Kept> kept(String fillObject, UUID fillId) {
        return store.find(fillObject, fillId);
    }

    private Kept one(ExternalReads.Read read, Found found, Map<UUID, Loaded> loaded) {
        UUID owner = UUID.fromString(read.ref().owner());
        String sheet = read.ref().sheet();
        Kept none = Kept.without(read.sheetKey(), read.node(), read.ordinal(), owner, State.CANNOT_READ);
        if (found.outcome() == OtherSheetReads.Outcome.YEAR_MISMATCH) {
            return Kept.without(read.sheetKey(), read.node(), read.ordinal(), owner, State.YEAR_MISMATCH);
        }
        if (found.outcome() != OtherSheetReads.Outcome.FOUND || found.sources().isEmpty()) {
            return none;
        }
        if (!inUse(found.sourceOwnerObject(), owner, sheet, read.ref().row(), read.ref().column())) {
            return Kept.without(read.sheetKey(), read.node(), read.ordinal(), owner, State.GONE);
        }
        List<Reading> readings = new ArrayList<>();
        for (Source source : found.sources()) {
            Loaded one = loaded.computeIfAbsent(source.fillId(), id -> load(source));
            if (one == null) {
                continue;
            }
            readings.add(new Reading(source, one.version(), valueOf(one, sheet, read.ref().row(),
                    read.ref().column())));
        }
        if (readings.isEmpty()) {
            return none;
        }
        if (found.totalling() == null) {
            return single(read, owner, readings.get(0));
        }
        return total(read, owner, readings, found.totalling());
    }

    /** A source fill-in as it was read from the store: what a cell of it is, and the version it is pinned to. */
    private record Loaded(String fillObject, UUID fillId, int version, FillStructures structures, FillCells cells) {
    }

    private record Reading(Source source, int version, Object value) {
    }

    private Loaded load(Source source) {
        Optional<SheetFillStore.WithCells> found = fills.findCells(source.fillObject(), source.fillId());
        if (found.isEmpty()) {
            return null;
        }
        SheetFillStore.Row row = found.get().row();
        Optional<SheetVersionStore.WithGrid> pinned = versions.findGrid(row.ownerObject(), row.ownerId(),
                row.versionNo());
        if (pinned.isEmpty()) {
            return null;
        }
        FillStructures structures = FillStructures.of(json.readTree(pinned.get().grid()));
        String cells = row.archived() ? archive.read(row) : found.get().cells();
        return new Loaded(source.fillObject(), source.fillId(), row.versionNo(), structures,
                validator.read(cells));
    }

    /** The value of the cell in the source's own Revision: null when that Revision has no such cell. */
    private Object valueOf(Loaded source, String sheet, String row, String column) {
        if (!hasCell(source.structures().document(), sheet, row, column)) {
            return null;
        }
        return calculations.valueAt(source.fillObject(), source.fillId(), source.structures(), source.cells(), sheet,
                row, column);
    }

    /** Whether the Revision in use of the owner has the cell: what makes a reference good or a reference error. */
    private boolean inUse(String ownerObject, UUID owner, String sheet, String row, String column) {
        if (ownerObject == null) {
            return false;
        }
        Optional<Integer> active = versions.activeNo(ownerObject, owner);
        if (active.isEmpty()) {
            return false;
        }
        return versions.findGrid(ownerObject, owner, active.get())
                .map(pinned -> hasCell(SheetDocumentReader.read(json.readTree(pinned.grid())), sheet, row, column))
                .orElse(false);
    }

    static boolean hasCell(SheetDocument document, String sheet, String row, String column) {
        for (SheetDocument.Tab tab : document.sheets()) {
            if (!tab.key().equals(sheet)) {
                continue;
            }
            SheetGrid body = tab.body();
            boolean columnThere = body.columns().stream().anyMatch(one -> one.id().equals(column));
            boolean rowThere = body.headerRows().stream().anyMatch(one -> one.id().equals(row))
                    || body.rows().stream().anyMatch(one -> one.id().equals(row));
            return columnThere && rowThere;
        }
        return false;
    }

    // ---- turning a value into a kept one ----

    private Kept single(ExternalReads.Read read, UUID owner, Reading reading) {
        Source source = reading.source();
        return valued(read, owner, source, reading.version(), null, reading.value());
    }

    private Kept total(ExternalReads.Read read, UUID owner, List<Reading> readings, String totalling) {
        List<Reading> sorted = new ArrayList<>(readings);
        sorted.sort(Comparator.comparing(one -> one.source().period() == null ? "" : one.source().period()));
        List<Double> numbers = new ArrayList<>();
        XlError failure = null;
        for (Reading one : sorted) {
            if (one.value() instanceof XlError error) {
                failure = failure == null ? error : failure;
            } else if (one.value() instanceof Double number) {
                numbers.add(number);
            }
        }
        Reading last = sorted.get(sorted.size() - 1);
        if (failure != null) {
            return valued(read, owner, last.source(), last.version(), numbers.size(), failure);
        }
        if (numbers.isEmpty()) {
            return valued(read, owner, last.source(), last.version(), 0, null);
        }
        double value = switch (totalling) {
            case "SUM" -> numbers.stream().mapToDouble(Double::doubleValue).sum();
            case "AVERAGE" -> numbers.stream().mapToDouble(Double::doubleValue).average().orElse(0);
            case "SMALLEST" -> numbers.stream().mapToDouble(Double::doubleValue).min().orElse(0);
            case "LARGEST" -> numbers.stream().mapToDouble(Double::doubleValue).max().orElse(0);
            case "LATEST" -> numbers.get(numbers.size() - 1);
            default -> throw new IllegalArgumentException("Unknown totalling");
        };
        return valued(read, owner, last.source(), last.version(), numbers.size(), value);
    }

    private static Kept valued(ExternalReads.Read read, UUID owner, Source source, int version, Integer count,
            Object value) {
        Kind kind = null;
        String text = null;
        BigDecimal number = null;
        Boolean flag = null;
        String error = null;
        if (value instanceof Double d) {
            kind = Kind.NUMBER;
            number = new BigDecimal(Double.toString(d)).stripTrailingZeros();
            if (number.scale() < 0) {
                number = number.setScale(0);
            }
        } else if (value instanceof Boolean b) {
            kind = Kind.BOOLEAN;
            flag = b;
        } else if (value instanceof XlError e) {
            kind = Kind.ERROR;
            error = e.code();
        } else if (value instanceof String s && !s.isEmpty()) {
            if (s.length() > LONGEST_TEXT) {
                kind = Kind.ERROR;
                error = XlError.VALUE.code();
            } else {
                kind = Kind.TEXT;
                text = s;
            }
        }
        State state = kind == null ? State.EMPTY : State.KEPT;
        return new Kept(read.sheetKey(), read.node(), read.ordinal(), owner, state, source.fillObject(),
                source.fillId(), version, source.status(), source.period(), count, kind, text, number, flag, error,
                null);
    }
}
