package app.platform.inspection.internal;

import app.platform.data.DataRecord;
import app.platform.metadata.RecordScreens.Tally;
import app.platform.sheets.FillLifecycle;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Compares the records below a record that count with the number a cell label of its form holds (AP5, ADR-0337). The
 * records are counted as the platform, so that everybody who reads the form is told the same; only the count leaves
 * here. It warns and never refuses. Nothing counted or typed is logged.
 */
@Component
class RecordFillTallies {

    /**
     * @param warning what differs, or null
     * @param hint what the owner of the record should know, or null
     */
    record Tallied(String warning, String hint) {

        @Override
        public String toString() {
            return "Tallied[redacted]";
        }
    }

    private final RecordFillLinks links;
    private final FillLifecycle fills;

    RecordFillTallies(RecordFillLinks links, FillLifecycle fills) {
        this.links = links;
        this.fills = fills;
    }

    Tallied compare(Tally tally, UUID recordId, String fillObject, UUID fillId) {
        FillLifecycle.LabelNumber label = fills.numberOfLabel(fillObject, fillId, tally.label());
        if (!label.present()) {
            return new Tallied(null, "This form has no label " + tally.label() + ", so the number of "
                    + tally.noun() + "s is not checked.");
        }
        long count = links.below(tally.object(), tally.link(), recordId).stream()
                .filter(record -> counts(tally, record)).count();
        return new Tallied(warning(tally.noun(), count, label.value()), null);
    }

    private static boolean counts(Tally tally, DataRecord record) {
        return tally.status() == null || !tally.except().contains(String.valueOf(record.fields().get(tally.status())));
    }

    /** The words of a difference, or null when the two agree. A form with no number agrees with no record at all. */
    static String warning(String noun, long count, BigDecimal written) {
        if (written == null ? count == 0 : written.compareTo(BigDecimal.valueOf(count)) == 0) {
            return null;
        }
        String recorded = count + " " + noun + (count == 1 ? " is" : "s are") + " recorded, but the summary ";
        return recorded + (written == null ? "gives no number for them."
                : "counts " + written.stripTrailingZeros().toPlainString() + ".");
    }
}
