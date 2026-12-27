package app.platform.sheets.internal;

import app.platform.sheets.internal.SheetDocument.Tab;
import app.platform.sheets.internal.SheetLabels.AxisType;
import app.platform.sheets.internal.SheetLabels.Label;
import app.platform.sheets.internal.formula.ExternalOptions;
import app.platform.sheets.internal.formula.ExternalRefs;
import app.platform.sheets.internal.formula.FormulaLimits;
import app.platform.sheets.internal.formula.FormulaParser;
import app.platform.sheets.internal.formula.FormulaRefused;
import app.platform.sheets.internal.formula.Node;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Every reference to a cell of another template that a pinned sheet holds (X1, ADR-0322), in a fixed order, each with
 * the name its kept value has and the month its formula's own cell stands in. A pure function of the stored document:
 * what is to be read for a fill-in is derived here and decided nowhere else, so the save, the refresh, the calculation
 * and the check at the author's save cannot disagree. A formula that does not parse is skipped here (the checks of the
 * validator refuse it elsewhere).
 */
final class ExternalReads {

    private ExternalReads() {
    }

    /**
     * One reference to read.
     *
     * @param sheetKey the sheet the formula is on
     * @param node the formula: {@code c:} and the cell key, or {@code k:} and the column identifier
     * @param ordinal the position of the reference among the external references of the formula
     * @param ref the reference
     * @param options the choices made with it
     * @param monthPosition the month of the period (1 to 12) the formula's own cell stands in on a period axis, or 0
     */
    record Read(String sheetKey, String node, int ordinal, Node.Ref ref, ExternalOptions options, int monthPosition) {

        /** The name of the kept value in the whole sheet: unique among the references of one fill-in. */
        String key() {
            return sheetKey + "|" + SheetCalculator.externalKey(node, ordinal);
        }

        @Override
        public String toString() {
            return "Read[redacted]";
        }
    }

    /**
     * Bounds wide enough to read any formula that was ever accepted, for the places that only list what a stored
     * document reads (a formula that is not accepted now was refused at save, so nothing here judges one).
     */
    static final FormulaLimits LISTING = new FormulaLimits(1_000_000, 256, 1_000_000, 1_000_000, 1_000_000, 2000, 10,
            500);

    /** Whether a stored formula can hold such a reference: a cheap look before any parsing. */
    static boolean mayRead(String stored) {
        int at = stored.indexOf("@{");
        while (at >= 0) {
            int close = stored.indexOf('}', at);
            if (close < 0) {
                return false;
            }
            int commas = 0;
            for (int i = at; i < close; i++) {
                if (stored.charAt(i) == ',') {
                    commas++;
                }
            }
            if (commas >= 4) {
                return true;
            }
            at = stored.indexOf("@{", close);
        }
        return false;
    }

    /** Whether any formula of the document reads another template. */
    static boolean any(SheetDocument document) {
        for (Tab tab : document.sheets()) {
            for (String stored : tab.formulas().values()) {
                if (mayRead(stored)) {
                    return true;
                }
            }
            for (String stored : tab.columnFormulas().values()) {
                if (mayRead(stored)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The references of every formula of the document, in the order of the sheets and then of the formulas' names. */
    static List<Read> of(SheetDocument document, FormulaLimits limits) {
        List<Read> out = new ArrayList<>();
        for (Tab tab : document.sheets()) {
            for (Map.Entry<String, String> formula : new TreeMap<>(tab.formulas()).entrySet()) {
                add("c:" + formula.getKey(), formula.getValue(), tab, document, limits, out);
            }
            for (Map.Entry<String, String> formula : new TreeMap<>(tab.columnFormulas()).entrySet()) {
                add("k:" + formula.getKey(), formula.getValue(), tab, document, limits, out);
            }
        }
        return out;
    }

    private static void add(String node, String stored, Tab tab, SheetDocument document, FormulaLimits limits,
            List<Read> out) {
        if (!mayRead(stored)) {
            return;
        }
        try {
            List<Node.Ref> refs = ExternalRefs.ordered(FormulaParser.parse(stored, limits));
            for (int i = 0; i < refs.size(); i++) {
                Node.Ref ref = refs.get(i);
                ExternalOptions options = ExternalOptions.parse(ref.options());
                int month = options.period() == ExternalOptions.Period.COLUMN
                        ? monthOf(document, tab.key(), node) : 0;
                out.add(new Read(tab.key(), node, i, ref, options, month));
            }
        } catch (FormulaRefused refused) {
            // Refused by the validator; nothing to read.
        }
    }

    /**
     * The month of the period the cell of a formula stands in: the point of a period series (or of its target line)
     * the cell lies on, mapped to the month of the period it was given. 0 when the cell is on no period axis.
     */
    static int monthOf(SheetDocument document, String sheetKey, String node) {
        if (!node.startsWith("c:")) {
            return 0;
        }
        String key = node.substring(2);
        int colon = key.indexOf(':');
        String row = key.substring(0, colon);
        String column = key.substring(colon + 1);
        for (Label label : document.labels().labels()) {
            if (label.kind() != SheetLabels.Kind.SERIES || !label.sheet().equals(sheetKey) || label.axis() == null
                    || label.axis().type() != AxisType.PERIOD || label.points() == null) {
                continue;
            }
            List<Integer> months = label.axis().months();
            int at;
            if (label.alongRow()) {
                boolean onLine = row.equals(label.row()) || row.equals(label.targetLine());
                at = onLine ? label.points().indexOf(column) : -1;
            } else {
                boolean onLine = column.equals(label.column()) || column.equals(label.targetLine());
                at = onLine ? label.points().indexOf(row) : -1;
            }
            if (at >= 0 && months != null && at < months.size()) {
                return months.get(at);
            }
        }
        return 0;
    }
}
