package app.platform.sheets.internal;

import app.platform.sheets.internal.FillReadStore.Kept;
import app.platform.sheets.internal.formula.XlError;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The kept values of a fill-in as the calculator is given them (X1, ADR-0322): by sheet, then by the name the formula
 * and the position of the reference make. A reference that kept no value is simply not there, and the calculator
 * answers
 * "not available" for it, never zero. Pure.
 */
final class FillReadValues {

    private FillReadValues() {
    }

    /** The value of a kept reference as a formula sees it, or null when it has none. */
    static Object valueOf(Kept kept) {
        return switch (kept.state()) {
            case GONE -> XlError.REF;
            case KEPT -> switch (kept.kind()) {
                case TEXT -> kept.text();
                case NUMBER -> kept.number().doubleValue();
                case BOOLEAN -> kept.flag();
                case ERROR -> new XlError(kept.error());
            };
            default -> null;
        };
    }

    /** Every kept value that has one, by sheet key and then by calculator key. */
    static Map<String, Map<String, Object>> byKey(List<Kept> all) {
        Map<String, Map<String, Object>> out = new HashMap<>();
        for (Kept kept : all) {
            Object value = valueOf(kept);
            if (value != null) {
                out.computeIfAbsent(kept.sheetKey(), key -> new HashMap<>()).put(kept.calculatorKey(), value);
            }
        }
        return out;
    }
}
