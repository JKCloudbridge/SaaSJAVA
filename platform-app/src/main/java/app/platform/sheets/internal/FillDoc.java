package app.platform.sheets.internal;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The cells of a fill-in as a typed model (FF1, ADR-0192, ADR-0173 section 6, shape B; SH5, ADR-0258): the key of the
 * sheet they belong to and a list of rows, each with its cells keyed by the identifier of the column. It is written in
 * fill format 3, the only format since RV1 (ADR-0304): fill formats 1 and 2 belonged to sheets of the retired format
 * version 1. It is the only form of a cells document the rest of the module sees. Immutable. Everything in it is text
 * of the organization, so every type prints as a redacted marker.
 *
 * @param sheetKey the key of the sheet the cells belong to
 * @param rows the rows in order: the rows the sheet names (in its order) and then the rows the filler added (in the
 *        order the filler gave)
 */
record FillDoc(String sheetKey, List<Row> rows) {

    /** The format of the cells of every fill-in (SH5, ADR-0258; the only one since RV1, ADR-0304). */
    static final int FORMAT_THREE = 3;

    FillDoc {
        rows = List.copyOf(rows);
    }

    /**
     * One row.
     *
     * @param id the identifier: that of a row the sheet names, or one the browser generated for a row the filler added
     * @param cells the values by column identifier: a string, a boolean, in an attachment cell a list of file
     *        identifiers, or in a Yes/No cell with a reason a {@link Choice}; never null or an empty text
     */
    record Row(String id, Map<String, Object> cells) {

        Row {
            cells = Collections.unmodifiableMap(new LinkedHashMap<>(cells));
        }

        @Override
        public String toString() {
            return "Row[redacted]";
        }
    }

    /**
     * The value of a Yes/No cell with a reason (SH5.1, ADR-0263): the answer and the reason the person typed. Either
     * may be missing, never both. A formula and a report see the answer only; the reason is free text and is read by
     * nothing but the person.
     *
     * @param answer yes, no, or null when not given
     * @param reason the reason, or null; never an empty text
     */
    record Choice(Boolean answer, String reason) {

        /** Whether the cell holds nothing at all. */
        boolean isEmpty() {
            return answer == null && (reason == null || reason.isEmpty());
        }

        @Override
        public String toString() {
            return "Choice[redacted]";
        }
    }

    /** Prints a marker, never the content. */
    @Override
    public String toString() {
        return "FillDoc[redacted]";
    }
}
