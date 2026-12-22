package app.platform.sheets.internal;

import app.platform.sheets.FillContext;
import app.platform.sheets.internal.SheetLabels.AxisType;
import app.platform.sheets.internal.SheetLabels.Label;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The values of the labels of a fill-in (L1, ADR-0306; before it the reportable columns of FF2, ADR-0193): for every
 * label of the pinned version, one row for each value it has in this fill-in, in the typed form a report compares. A
 * cell label gives one row, a series one row for each point (and one more for each point of its target), a list column
 * one row for each row the filler has. A pure function of the pinned document, the cells, the calculated answers and
 * the context of the fill-in, so what is copied to the value table is derived and never decided anywhere else, and it
 * can be tested without a database. A cell with no value yields nothing.
 *
 * <p>Where a value comes from: a formula cell or a calculated column gives its calculated answer (an error answer is
 * not a value and is left out); a fixed cell of the sheet, such as a target typed into the template, gives what the
 * sheet holds; an input cell gives what the filler typed. A plain number typed into a text cell counts as a number for
 * a cell or a series label, which are measures (the same rule a formula follows, ADR-0263); a list column keeps the
 * type of its column, so that a report finds what it was asked for.
 *
 * <p>A value that somehow does not fit its type is left out, never guessed. The month a value belongs to: a monthly
 * fill-in gives its month to every value; a point of a period series gives the month of the financial year it was
 * mapped to (month 1 is the first month of the year); everything else has none.
 */
final class FillValues {

    private static final int MOST_POINT_NAME = 1_000;

    /** The kind of value, which is also the column of the value table that holds it. */
    enum Kind {
        TEXT, NUMBER, DATE, BOOLEAN
    }

    /** Whether a value is the label's own, or a point of its target series. */
    enum Part {
        VALUE, TARGET
    }

    /**
     * One value of a label. Exactly the member of its kind is set. Everything in it is text of the organization, so it
     * prints as a marker.
     *
     * @param labelId the permanent identifier of the label
     * @param part the label's value or its target
     * @param sheetKey the tab of the sheet the value belongs to (SH7); a row and a column are named inside a tab
     * @param rowId the row of the cell
     * @param columnId the column of the cell
     * @param period the first day of the month the value belongs to, or null
     * @param point the name of a point of a dimension series, or null
     * @param kind which of the four members below holds the value
     */
    record Value(String labelId, Part part, String sheetKey, String rowId, String columnId, LocalDate period,
            String point, Kind kind, String text, BigDecimal number, LocalDate date, Boolean flag) {

        @Override
        public String toString() {
            return "Value[redacted]";
        }
    }

    private FillValues() {
    }

    /**
     * The values of every label of the document, in the order of the labels.
     *
     * @param structures the tabs of the pinned version
     * @param cells the cells of the fill-in
     * @param answers the calculated answers of each sheet, or null when no sheet has a formula
     * @param context the dimension and the period of the fill-in
     */
    static List<Value> of(FillStructures structures, FillCells cells,
            Map<String, SheetCalculator.Outcome> answers, FillContext context) {
        List<Value> values = new ArrayList<>();
        for (Label label : structures.document().labels().labels()) {
            FillStructure structure = structures.of(label.sheet());
            if (structure == null) {
                continue;
            }
            Sheet sheet = new Sheet(structure, cells.tab(label.sheet()),
                    answers == null ? null : answers.get(label.sheet()));
            switch (label.kind()) {
                case CELL -> sheet.cell(label.id(), Part.VALUE, label.row(), label.column(), monthOf(context), null,
                        true, values);
                case LIST -> sheet.list(label, monthOf(context), values);
                case SERIES -> sheet.series(label, context, values);
                default -> throw new IllegalStateException("Unreachable: every kind is handled above");
            }
        }
        return values;
    }

    /** Whether the document has any label, so that there is a copy to keep. */
    static boolean hasLabels(FillStructures structures) {
        return !structures.document().labels().labels().isEmpty();
    }

    // ---- the calendar ----

    /** The month of a monthly fill-in, as its first day; null for a yearly fill-in and one with no period. */
    static LocalDate monthOf(FillContext context) {
        String period = context.period();
        if (period == null || period.startsWith("FY")) {
            return null;
        }
        try {
            return YearMonth.parse(period).atDay(1);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /**
     * The first day of the month of a point of a period series: month {@code month} of the financial year of the
     * fill-in's period. Null when the fill-in has no period.
     */
    static LocalDate monthOfPoint(FillContext context, int month) {
        String period = context.period();
        Integer start = context.periodStartMonth();
        if (period == null || start == null) {
            return null;
        }
        try {
            int year;
            if (period.startsWith("FY")) {
                year = Integer.parseInt(period.substring(2));
            } else {
                YearMonth given = YearMonth.parse(period);
                year = given.getMonthValue() >= start ? given.getYear() : given.getYear() - 1;
            }
            return LocalDate.of(year, start, 1).plusMonths(month - 1L);
        } catch (NumberFormatException | DateTimeException e) {
            return null;
        }
    }

    // ---- one sheet ----

    /** What is needed to read the cells of one sheet; the rows are indexed once, so a large fill-in stays fast. */
    private static final class Sheet {

        private final FillStructure structure;
        private final FillDoc doc;
        private final SheetCalculator.Outcome outcome;
        private final Map<String, FillDoc.Row> rows = new HashMap<>();
        private final Map<String, Integer> places = new HashMap<>();

        Sheet(FillStructure structure, FillDoc doc, SheetCalculator.Outcome outcome) {
            this.structure = structure;
            this.doc = doc;
            this.outcome = outcome;
            if (doc != null) {
                for (int i = 0; i < doc.rows().size(); i++) {
                    rows.put(doc.rows().get(i).id(), doc.rows().get(i));
                    places.put(doc.rows().get(i).id(), i);
                }
            }
        }

        void list(Label label, LocalDate month, List<Value> out) {
            if (doc == null) {
                return;
            }
            for (FillDoc.Row row : doc.rows()) {
                cell(label.id(), Part.VALUE, row.id(), label.column(), month, null, false, out);
            }
        }

        void series(Label label, FillContext context, List<Value> out) {
            boolean alongRow = label.alongRow();
            for (int i = 0; i < label.points().size(); i++) {
                String point = label.points().get(i);
                LocalDate period;
                String name = null;
                if (label.axis().type() == AxisType.PERIOD) {
                    period = monthOfPoint(context, label.axis().months().get(i));
                } else {
                    period = monthOf(context);
                    name = text(alongRow ? label.axis().names() : point, alongRow ? point : label.axis().names());
                }
                cell(label.id(), Part.VALUE, alongRow ? label.row() : point, alongRow ? point : label.column(),
                        period, name, true, out);
                if (label.targetLine() != null) {
                    cell(label.id(), Part.TARGET, alongRow ? label.targetLine() : point,
                            alongRow ? point : label.targetLine(), period, name, true, out);
                }
            }
        }

        /** Adds the value of one cell, when it has one. */
        void cell(String labelId, Part part, String rowId, String columnId, LocalDate period, String point,
                boolean measure, List<Value> out) {
            Read read = read(rowId, columnId, measure);
            if (read != null) {
                out.add(new Value(labelId, part, structure.sheetKey(), rowId, columnId, period, point, read.kind(),
                        read.text(), read.number(), read.date(), read.flag()));
            }
        }

        private Read read(String rowId, String columnId, boolean measure) {
            String key = rowId + ":" + columnId;
            if (structure.isCalculatedColumn(columnId)) {
                return calculatedRow(rowId, columnId);
            }
            if (structure.tab().formulas().containsKey(key)) {
                return outcome == null ? null : answered(outcome.cells().get(key));
            }
            SheetGrid.Cell fixed = structure.grid().cells().get(key);
            if (fixed != null && fixed.value() != null && SheetGridValidator.isFixed(fixed, false)) {
                return fixed.value() instanceof Boolean flag ? Read.flag(flag)
                        : fixedText(String.valueOf(fixed.value()), measure);
            }
            return typed(rowId, columnId, measure);
        }

        /** The answer of a calculated column at the row's place among the rows of the fill-in. */
        private Read calculatedRow(String rowId, String columnId) {
            List<SheetCalculator.Answer> column = outcome == null ? null : outcome.columns().get(columnId);
            Integer at = places.get(rowId);
            return column == null || at == null || at >= column.size() ? null : answered(column.get(at));
        }

        private static Read answered(SheetCalculator.Answer answer) {
            if (answer == null) {
                return null;
            }
            try {
                return switch (answer.kind()) {
                    case NUMBER -> Read.number(new BigDecimal(answer.value()));
                    case TEXT -> answer.value().isEmpty() ? null : Read.text(answer.value());
                    case BOOLEAN -> Read.flag("TRUE".equals(answer.value()));
                    case ERROR -> null;
                };
            } catch (NumberFormatException e) {
                return null;
            }
        }

        private static Read fixedText(String value, boolean measure) {
            if (value.isEmpty()) {
                return null;
            }
            if (measure && FillCalculations.isPlainNumber(value)) {
                return Read.number(new BigDecimal(value.strip()));
            }
            return Read.text(value);
        }

        private Read typed(String rowId, String columnId, boolean measure) {
            Object value = value(rowId, columnId);
            if (value == null || value instanceof List<?> || structure.column(columnId) == null) {
                return null;
            }
            try {
                return switch (structure.effective(rowId, columnId).type()) {
                    case TEXT, PICKLIST -> value instanceof String text ? fixedText(text, measure) : null;
                    case NUMBER -> value instanceof String text ? Read.number(new BigDecimal(text)) : null;
                    case DATE -> value instanceof String text ? Read.date(LocalDate.parse(text)) : null;
                    case BOOLEAN -> value instanceof Boolean flag ? Read.flag(flag) : null;
                    // the answer of a Yes/No cell with a reason; the reason is free text and never reported
                    case BOOLEAN_REASON -> value instanceof FillDoc.Choice choice && choice.answer() != null
                            ? Read.flag(choice.answer()) : null;
                    case ATTACHMENT -> null;
                };
            } catch (NumberFormatException | DateTimeException e) {
                return null;
            }
        }

        /** What the filler typed at a cell, or null. */
        private Object value(String rowId, String columnId) {
            FillDoc.Row row = rows.get(rowId);
            return row == null ? null : row.cells().get(columnId);
        }

        /** The text of a cell that names a point of a series: what the sheet holds, else what was typed. */
        private String text(String rowId, String columnId) {
            SheetGrid.Cell fixed = structure.grid().cells().get(rowId + ":" + columnId);
            Object value = fixed != null && fixed.value() != null ? fixed.value() : value(rowId, columnId);
            if (!(value instanceof String text) || text.isBlank()) {
                return null;
            }
            return text.length() <= MOST_POINT_NAME ? text : text.substring(0, MOST_POINT_NAME);
        }
    }

    /** A value read from a cell, before it knows its label. */
    private record Read(Kind kind, String text, BigDecimal number, LocalDate date, Boolean flag) {

        static Read text(String text) {
            return new Read(Kind.TEXT, text, null, null, null);
        }

        static Read number(BigDecimal number) {
            return new Read(Kind.NUMBER, null, number, null, null);
        }

        static Read date(LocalDate date) {
            return new Read(Kind.DATE, null, null, date, null);
        }

        static Read flag(boolean flag) {
            return new Read(Kind.BOOLEAN, null, null, null, flag);
        }

        @Override
        public String toString() {
            return "Read[redacted]";
        }
    }
}
