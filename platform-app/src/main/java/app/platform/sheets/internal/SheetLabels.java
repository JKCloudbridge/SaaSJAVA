package app.platform.sheets.internal;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The labels of a template and their sets (L1, ADR-0306): the names an author gives to the cells that matter, so that
 * a report is built from a label and never from a cell address. A label is part of the document, so it is part of the
 * Revision and of its hash; the permanent {@code id} is made when the label is created and never changes, while the
 * {@code name} and the {@code display} text may. Everything that will point at a label (a report, a dashboard, a
 * formula) stores the identifier.
 *
 * <p>A label is one of three kinds: a <em>cell</em> (one value), a <em>series</em> (a row or a column whose other axis
 * is a period or a dimension) or a <em>list column</em> (a column of a sheet where the filler adds rows). A place is
 * always the permanent identifiers of the sheet's rows and columns, never a position.
 *
 * <p>Immutable. A label name, a display text and a set name are text of the organization, so every type prints as a
 * redacted marker. The reporting details of a label (unit, how to total, which way is better) are <strong>not</strong>
 * here: they live outside the Revision (L1, slice 4).
 *
 * @param labels the labels, in the order they were given (the writer puts them in the order of their identifiers)
 * @param sets the groups of labels
 */
record SheetLabels(List<Label> labels, List<LabelSet> sets) {

    /** A document with no label and no set: the shape of every document before L1, written exactly as it was. */
    static final SheetLabels NONE = new SheetLabels(List.of(), List.of());

    SheetLabels {
        labels = List.copyOf(labels);
        sets = List.copyOf(sets);
    }

    boolean isEmpty() {
        return labels.isEmpty() && sets.isEmpty();
    }

    /** What a label measures. The name in the document is the lower case one. */
    enum Kind {
        CELL, SERIES, LIST;

        String json() {
            return name().toLowerCase(Locale.ROOT);
        }

        static Optional<Kind> of(String json) {
            for (Kind kind : values()) {
                if (kind.json().equals(json)) {
                    return Optional.of(kind);
                }
            }
            return Optional.empty();
        }
    }

    /** What the other axis of a series is. */
    enum AxisType {
        PERIOD, DIMENSION;

        String json() {
            return name().toLowerCase(Locale.ROOT);
        }

        static Optional<AxisType> of(String json) {
            for (AxisType type : values()) {
                if (type.json().equals(json)) {
                    return Optional.of(type);
                }
            }
            return Optional.empty();
        }
    }

    /**
     * The meaning of the points of a series.
     *
     * @param type a period (each point is a month of the period of the fill-in) or a dimension (each point has a name)
     * @param months for a period: the month of the period of each point, 1 to 12, in the order of the points; month 1
     *        is the first month of the period (of the financial year, not a calendar month), so one template serves
     *        every year; null for a dimension
     * @param names for a dimension: the identifier of the row (for a series along a row) or of the column (for a series
     *        along a column) whose cells name the points; null for a period
     */
    record Axis(AxisType type, List<Integer> months, String names) {

        Axis {
            months = months == null ? null : List.copyOf(months);
        }

        @Override
        public String toString() {
            return "Axis[redacted]";
        }
    }

    /**
     * One label.
     *
     * @param id the permanent identifier, made when the label is created
     * @param name the name a report and a formula use, unique in the template
     * @param display the text a person reads, free to change
     * @param kind what the label measures
     * @param sheet the key of the sheet the label points into
     * @param row the row of a cell label, or the line of a series along a row; null otherwise
     * @param column the column of a cell label or a list label, or the line of a series along a column; null otherwise
     * @param points for a series: the identifiers along the other axis (the columns of a series along a row, the rows
     *        of a series along a column), in order; null for the other kinds
     * @param axis for a series: what its points are; null for the other kinds
     * @param targetLine for a series: the line of its target series, a row when the series runs along a row and a
     *        column when it runs along a column, over the same points; null for none and for the other kinds
     * @param continues the identifier of a label of an earlier Revision that this one continues, so that a chart over
     *        months stays one line across a replacement; null for none
     * @param header the field of the fill-in's header this label's value is copied to at every approval (R4: "use in
     *        header"); {@link #HEADER_SCORE} is the only one; null for none. Only a cell label may have one, and one
     *        header field has one label in a template
     */
    record Label(String id, String name, String display, Kind kind, String sheet, String row, String column,
            List<String> points, Axis axis, String targetLine, String continues, String header) {

        /** The header field of the score (the only header field a label may fill). */
        static final String HEADER_SCORE = "score";

        Label {
            points = points == null ? null : List.copyOf(points);
        }

        /** A label that fills no header field: the shape of every label before R4. */
        Label(String id, String name, String display, Kind kind, String sheet, String row, String column,
                List<String> points, Axis axis, String targetLine, String continues) {
            this(id, name, display, kind, sheet, row, column, points, axis, targetLine, continues, null);
        }

        /** Whether a series runs along a row (its points are columns). */
        boolean alongRow() {
            return kind == Kind.SERIES && row != null;
        }

        @Override
        public String toString() {
            return "Label[redacted]";
        }
    }

    /**
     * A group of labels, for example all the KPI rows of a sheet, so that a report can take them together.
     *
     * @param id the permanent identifier
     * @param name the name, unique among the sets of the template
     * @param display the text a person reads
     * @param members the identifiers of the labels in it
     */
    record LabelSet(String id, String name, String display, List<String> members) {

        LabelSet {
            members = List.copyOf(members);
        }

        @Override
        public String toString() {
            return "LabelSet[redacted]";
        }
    }

    @Override
    public String toString() {
        return "SheetLabels[redacted]";
    }
}
