package app.platform.sheets.internal;

import app.platform.sheets.FillContext;
import app.platformapi.ApiException;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Replaces the copy of the label values of a fill-in (L1, ADR-0306): the sheets are calculated together, once, from the
 * cells and from the values the fill-in kept from other templates (X1, ADR-0322), and each value is kept with the
 * fill-in's dimension and period. It is called by the save and by the send, so what a report reads is always made from
 * the same cells and kept values the fill-in's own screens calculate. More values than the bound allows refuses the
 * whole call, so the copy is never a part of a fill-in.
 */
@Component
class FillLabelValues {

    private final SheetFillStore store;
    private final FillValueStore valueStore;
    private final FillCalculations calculations;
    private final LabelProperties labels;
    private final FillChanges changes;

    FillLabelValues(SheetFillStore store, FillValueStore valueStore, FillCalculations calculations,
            LabelProperties labels, FillChanges changes) {
        this.store = store;
        this.valueStore = valueStore;
        this.calculations = calculations;
        this.labels = labels;
        this.changes = changes;
    }

    /** Replaces the copy; does nothing for a sheet with no label. */
    void keep(String fillObject, UUID fillId, SheetFillStore.Row current, FillStructures structures, FillCells cells,
            UUID actor, String act) {
        if (!FillValues.hasLabels(structures)) {
            return;
        }
        FillContext context = store.contextOf(fillObject, fillId);
        List<FillValues.Value> values = FillValues.of(structures, cells,
                calculations.calculate(fillObject, fillId, structures, cells), context);
        if (values.size() > labels.maxValuesPerFill()) {
            changes.refused(act, "too_many_values");
            throw ApiException.validation("cells", "This fill-in holds more labelled values than the allowed "
                    + labels.maxValuesPerFill() + ".");
        }
        valueStore.replace(fillObject, fillId, current.ownerObject(), current.ownerId(), current.versionNo(), values,
                context, actor);
    }
}
