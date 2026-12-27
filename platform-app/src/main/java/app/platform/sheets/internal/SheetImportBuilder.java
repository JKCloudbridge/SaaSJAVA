package app.platform.sheets.internal;

import app.platform.sheets.internal.SheetDocument.Condition;
import app.platform.sheets.internal.SheetDocument.Freeze;
import app.platform.sheets.internal.SheetDocument.Input;
import app.platform.sheets.internal.SheetDocument.InputClass;
import app.platform.sheets.internal.SheetDocument.Print;
import app.platform.sheets.internal.SheetDocument.Tab;
import app.platform.sheets.internal.SheetGrid.Alignment;
import app.platform.sheets.internal.SheetGrid.Cell;
import app.platform.sheets.internal.SheetGrid.Column;
import app.platform.sheets.internal.SheetGrid.ColumnType;
import app.platform.sheets.internal.SheetGrid.FontSize;
import app.platform.sheets.internal.SheetGrid.Kind;
import app.platform.sheets.internal.SheetGrid.Line;
import app.platform.sheets.internal.SheetGrid.Merge;
import app.platform.sheets.internal.SheetGrid.RowsMode;
import app.platform.sheets.internal.SheetGrid.Style;
import app.platform.sheets.internal.formula.FormulaLimits;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;

/**
 * Turns what a reader found into a grid, by the rules the author was told (UI3B, ADR-0195): the first row names the
 * columns (when asked), every text of the file is fixed text of the sheet, a cell with no text is left to be typed
 * into, widths, heights and merged areas come with it, and what the sheet cannot hold is counted. The result is not
 * trusted: {@link SheetGridValidator} runs on it as on every grid, and this class checks only what it can say by
 * <em>position in the file</em> (a row number and a column letter), which the validator, naming generated identifiers,
 * cannot. Nothing of the file is put in a message.
 *
 * <p><strong>Format version 2 (SH1B, ADR-0253; the only format since RV1, ADR-0304).</strong> A document of format
 * version 2 is made around the grid: the look of each cell, links, yes/no cells from check boxes, conditional colours,
 * the frozen panes and the page set-up, with the limits of version 2 (a fixed text up to 5,000 characters, narrower
 * columns and shorter rows). The rules of ADR-0250 for the extent of the table, bordered blank cells and the title row
 * apply. A text file has no look, so its sheet is its rows and columns with the key {@code main} and nothing more.
 */
final class SheetImportBuilder {

    /**
     * How the grid is made.
     *
     * @param firstRowLabels whether the first row of the table names the columns; null leaves the choice to the
     *         server, which says no when that row is a title (FA14) and yes otherwise
     * @param dimension the shape of the sheet: 2 when the sheet names its rows, 1 when the filler adds them
     * @param rowsMode the rows mode that goes with the dimension
     * @param worksheet the worksheet to read, as its number among the visible ones from zero, or null for the first
     *         that holds anything (a text file has one)
     */
    record Options(Boolean firstRowLabels, int dimension, RowsMode rowsMode, Integer worksheet) {

        Options(Boolean firstRowLabels, int dimension, RowsMode rowsMode) {
            this(firstRowLabels, dimension, rowsMode, null);
        }
    }

    /**
     * What the person is told about a file that was read.
     *
     * @param columns the columns of the grid
     * @param rows the rows of the grid (0 for a sheet whose filler adds the rows)
     * @param mergedAreas the merged areas that came in
     * @param notes what was left out or came in another form, each with a count
     * @param firstRowLabels whether the first row names the columns in this grid (the choice that was applied)
     * @param firstRowIsTitle whether the first row of the table is a title: one merged area across its whole width
     * @param worksheets the visible worksheets of a workbook, empty for a text file
     * @param worksheet the worksheet that was read, among the visible ones, or -1 for a text file
     * @param embeddedFilePlaces the cells where an embedded file stood that did not become an attachment cell, at
     *         most a hundred
     * @param unplacedBoxPlaces the cells where a check box stood that could not be made part of a cell, at most a
     *         hundred (SH5.1)
     * @param firstBodyRow the row of the file, from zero, that became the first row of the sheet, or -1 when the
     *         sheet names no rows (the filler adds them); a place of the file is on the sheet's row
     *         {@code row - firstBodyRow + 1} and in the same column, because the table always starts at column A
     * @param tabs each sheet of the document, in order (SH7); for a document of several sheets the totals above add
     *         them up and the rest describe the first
     */
    record Report(int columns, int rows, int mergedAreas, List<ImportNote.Entry> notes, boolean firstRowLabels,
            boolean firstRowIsTitle, List<RawSheet.Worksheet> worksheets, int worksheet,
            List<RawSheet.Place> embeddedFilePlaces, List<RawSheet.Place> unplacedBoxPlaces, int firstBodyRow,
            List<TabReport> tabs) {

        /** The sheet's row number (from one) of a place of the file, or null when the place is not a row of it. */
        Integer sheetRow(RawSheet.Place place, int sheetRows) {
            return sheetRow(place, firstBodyRow, sheetRows);
        }

        /** The sheet's row number (from one) of a place of the file, given where the sheet's rows start in the file. */
        static Integer sheetRow(RawSheet.Place place, int firstBodyRow, int sheetRows) {
            int row = firstBodyRow < 0 ? -1 : place.row() - firstBodyRow + 1;
            return row >= 1 && row <= sheetRows ? row : null;
        }
    }

    /**
     * What the person is told about one sheet of a document made from a workbook (SH7).
     *
     * @param key the key the sheet was given
     * @param title the title it was given, or null when the worksheet's name could not be used
     * @param worksheet the number of the worksheet among the visible ones, from zero
     * @param dimension 2 when the sheet names its rows, 1 when the filler adds them
     * @param columns the columns of the sheet
     * @param rows the named rows of the sheet (0 when the filler adds the rows)
     * @param mergedAreas the merged areas that came in
     * @param firstRowLabels whether the first row names the columns in this sheet
     * @param firstRowIsTitle whether the first row of its table is a title
     * @param embeddedFilePlaces the cells where an embedded file stood that did not become an attachment cell
     * @param unplacedBoxPlaces the cells where a check box stood that could not be made part of a cell
     * @param firstBodyRow where the sheet's rows start in the worksheet, from zero, or -1
     * @param chartsLeftOut the charts of the worksheet that were not brought in (SE-5)
     */
    record TabReport(String key, String title, int worksheet, int dimension, int columns, int rows, int mergedAreas,
            boolean firstRowLabels, boolean firstRowIsTitle, List<RawSheet.Place> embeddedFilePlaces,
            List<RawSheet.Place> unplacedBoxPlaces, int firstBodyRow, int chartsLeftOut) {

        @Override
        public String toString() {
            return "TabReport[redacted]";
        }
    }

    /**
     * One worksheet that is to become a sheet of the document (SH7).
     *
     * @param raw what the reader found
     * @param key the key of the sheet
     * @param dimension the shape of the sheet: 2 when the sheet names its rows, 1 when the filler adds them
     * @param rowsMode the rows mode that goes with the dimension
     */
    record Source(RawSheet raw, String key, int dimension, RowsMode rowsMode) {
    }

    /**
     * The document and its report.
     *
     * @param grid the body of the document's one sheet, not yet checked by the validator
     * @param document the document of format version 2, not yet checked by the validator
     * @param report what the person is told
     */
    record Built(SheetGrid grid, SheetDocument document, Report report) {

        @Override
        public String toString() {
            return "Built[redacted]";
        }
    }

    /**
     * The shape of a sheet: 2 when the sheet names its rows, 1 when the filler adds them, with the rows mode that goes
     * with it (SH7: each sheet of a template has its own, kept by its key).
     */
    record Shape(int dimension, RowsMode rowsMode) {

        /** The shape a new sheet is made in unless the person chooses otherwise: the sheet names its rows. */
        static final Shape NAMED = new Shape(2, RowsMode.FIXED);

        /** The shape where the filler adds all the rows. */
        static final Shape ADDED = new Shape(1, RowsMode.REPEATABLE);
    }

    /**
     * The document made from every worksheet of a workbook and its report (SH7).
     *
     * @param document the document of format version 2, not yet checked by the validator
     * @param report what the person is told
     */
    record BuiltBook(SheetDocument document, Report report) {

        @Override
        public String toString() {
            return "BuiltBook[redacted]";
        }
    }

    private static final int MOST_PLACES = 100;
    /** The most labels the defined names of a workbook make (the template's own limit judges again on save). */
    private static final int MOST_LABELS = 300;
    private static final int MOST_CONDITIONS = 50;
    private static final int MOST_FREEZE_ROWS = 50;
    private static final int MOST_FREEZE_COLUMNS = 20;
    /** The key of the one sheet a template holds for now. */
    private static final String SHEET_KEY = "main";
    /** The kind of an input cell that takes files (SH5, ADR-0254). */
    private static final String ATTACHMENT = "attachment";

    private final SheetProperties.Limits limits;
    private final FormulaLimits formulaLimits;

    SheetImportBuilder(SheetProperties.Limits limits) {
        this(limits, FormulaLimits.DEFAULTS);
    }

    SheetImportBuilder(SheetProperties.Limits limits, FormulaLimits formulaLimits) {
        this.limits = limits;
        this.formulaLimits = formulaLimits;
    }

    Built build(RawSheet raw, Options options) {
        Frame frame = frame(raw, options.dimension(), options.rowsMode(), options.firstRowLabels());
        FormulaImport.Result formulas = FormulaImport.convert(raw, frame.dimension2, frame.bodyStart, frame.maxRow,
                frame.columns, frame.rowIds, frame.covered, formulaLimits);
        return complete(frame, formulas, SHEET_KEY, new HashSet<>());
    }

    /**
     * The document and its report for a workbook of several worksheets (SH7, ADR-0264). Every worksheet is laid out
     * first, so that a formula of one can name a cell of another by identifier; then the formulas of all are read
     * together and the sheets are made.
     *
     * @param sources the worksheets in the order of the tabs, at least one
     * @param firstRowLabels whether the first row of each table names its columns; null lets the server decide for each
     */
    BuiltBook buildAll(List<Source> sources, Boolean firstRowLabels) {
        List<Frame> frames = new ArrayList<>();
        for (Source source : sources) {
            frames.add(frame(source.raw(), source.dimension(), source.rowsMode(), firstRowLabels));
        }
        List<FormulaImport.Unit> units = new ArrayList<>();
        for (int i = 0; i < frames.size(); i++) {
            Frame frame = frames.get(i);
            units.add(new FormulaImport.Unit(frame.raw, frame.dimension2, frame.bodyStart, frame.maxRow, frame.columns,
                    frame.rowIds, frame.covered, sources.get(i).key(), sources.get(i).raw().fileName));
        }
        List<FormulaImport.Result> formulas = FormulaImport.convertAll(units, formulaLimits);
        List<Built> built = new ArrayList<>();
        // The names of the labels are the template's, so two worksheets cannot both make one of the same name.
        Set<String> labelNames = new HashSet<>();
        List<SheetLabels.Label> labels = new ArrayList<>();
        for (int i = 0; i < frames.size(); i++) {
            Built one = complete(frames.get(i), formulas.get(i), sources.get(i).key(), labelNames);
            built.add(one);
            labels.addAll(one.document().labels().labels());
        }
        // A title that another sheet's key spells would make two sheets of one name: the sheet is shown by its key.
        Set<String> keys = new HashSet<>();
        sources.forEach(source -> keys.add(source.key().toLowerCase(java.util.Locale.ROOT)));
        List<Tab> tabs = new ArrayList<>();
        for (int i = 0; i < built.size(); i++) {
            Tab tab = built.get(i).document().sheets().get(0);
            String title = tab.title();
            boolean clash = title != null && keys.contains(title.toLowerCase(java.util.Locale.ROOT))
                    && !title.equalsIgnoreCase(tab.key());
            tabs.add(clash ? tab.withTitle(null) : tab);
        }
        ImportNote.Counts notes = new ImportNote.Counts();
        List<TabReport> reports = new ArrayList<>();
        int columns = 0;
        int rows = 0;
        int merged = 0;
        for (int i = 0; i < built.size(); i++) {
            Report one = built.get(i).report();
            notes.addAll(sources.get(i).raw().notes);
            columns += one.columns();
            rows += one.rows();
            merged += one.mergedAreas();
            reports.add(new TabReport(tabs.get(i).key(), tabs.get(i).title(), sources.get(i).raw().worksheet,
                    sources.get(i).dimension(), one.columns(), one.rows(), one.mergedAreas(), one.firstRowLabels(),
                    one.firstRowIsTitle(), one.embeddedFilePlaces(), one.unplacedBoxPlaces(), one.firstBodyRow(),
                    sources.get(i).raw().chartsLeftOut));
        }
        Report first = built.get(0).report();
        Report report = new Report(columns, rows, merged, notes.entries(), first.firstRowLabels(),
                first.firstRowIsTitle(), first.worksheets(), -1, first.embeddedFilePlaces(),
                first.unplacedBoxPlaces(), first.firstBodyRow(), reports);
        return new BuiltBook(new SheetDocument(tabs, labels.isEmpty() ? SheetLabels.NONE
                : new SheetLabels(labels, List.of())), report);
    }

    /**
     * What the sheet needs to know of its worksheet before its formulas are read: the table, the columns and the
     * rows. Mutable only while the build runs.
     */
    private static final class Frame {
        RawSheet raw;
        Options options;
        RawSheet.Extent extent;
        boolean title;
        boolean labels;
        boolean dimension2;
        int bodyStart;
        int minRow;
        int maxRow;
        int maxColumn;
        int bodyCount;
        List<Column> columns;
        List<String> rowIds = new ArrayList<>();
        List<Line> lines = new ArrayList<>();
        List<Merge> merges = new ArrayList<>();
        Set<Long> covered = new HashSet<>();
        List<RawSheet.Area> accepted = List.of();
    }

    private Frame frame(RawSheet raw, int dimension, RowsMode rowsMode, Boolean firstRowLabels) {
        if (raw.holdsNothing()) {
            throw new ImportRefusal("empty_file", "The file holds no text, so there is nothing to make a sheet "
                    + "from.");
        }
        Frame f = new Frame();
        f.raw = raw;
        f.options = new Options(firstRowLabels, dimension, rowsMode);
        // The table is every cell with text or a border (FA14, ADR-0250): a bordered blank cell extends it, a blank
        // cell with no border does not.
        f.extent = raw.extent(true);
        f.minRow = f.extent.top();
        f.maxRow = f.extent.bottom();
        f.maxColumn = f.extent.right();
        int columnCount = f.maxColumn + 1;
        if (columnCount > limits.maxColumns()) {
            throw tooManyColumns(columnCount, limits.maxColumns());
        }
        f.title = isTitle(raw, f.extent);
        f.labels = firstRowLabels == null ? !f.title : firstRowLabels;
        f.dimension2 = dimension == 2;
        f.bodyStart = f.labels ? f.minRow + 1 : f.minRow;
        f.bodyCount = Math.max(0, f.maxRow - f.bodyStart + 1);
        if (f.dimension2 && f.bodyCount > limits.maxRows()) {
            throw new ImportRefusal("too_many_rows", "The file has " + f.bodyCount + " rows"
                    + (f.labels ? " below the first" : "") + "; a sheet may have at most " + limits.maxRows() + ".");
        }
        checkTexts(raw, f.labels, f.minRow, f.bodyStart, f.dimension2, limits.maxFixedTextChars());

        ImportNote.Counts notes = raw.notes;
        f.columns = columns(raw, f.labels, f.minRow, columnCount);
        if (f.dimension2) {
            for (int i = 0; i < f.bodyCount; i++) {
                String id = BlankGrids.identifier("r");
                f.rowIds.add(id);
                f.lines.add(new Line(id, null, height(raw, f.bodyStart + i)));
            }
        } else {
            int dropped = 0;
            for (Integer row : raw.rows.keySet()) {
                if (row >= f.bodyStart) {
                    dropped++;
                }
            }
            notes.add(ImportNote.ROWS_NOT_KEPT, dropped);
        }
        if (f.dimension2) {
            f.accepted = merges(raw, f.bodyStart, f.maxRow, f.maxColumn, f.columns, f.rowIds, f.merges, f.covered,
                    notes);
        } else {
            notes.add(ImportNote.MERGES_LEFT_OUT, raw.merges.size());
        }
        return f;
    }

    private Built complete(Frame f, FormulaImport.Result formulas, String key, Set<String> labelNames) {
        RawSheet raw = f.raw;
        ImportNote.Counts notes = raw.notes;
        boolean dimension2 = f.dimension2;
        int bodyStart = f.bodyStart;
        List<Column> columns = f.columns;
        List<String> rowIds = f.rowIds;
        Set<Long> covered = f.covered;
        Map<String, Cell> cells = new LinkedHashMap<>();
        Set<Long> captions = captionCells(raw);
        if (dimension2) {
            for (Map.Entry<Integer, TreeMap<Integer, RawSheet.Cell>> row : raw.rows.tailMap(bodyStart).entrySet()) {
                for (Map.Entry<Integer, RawSheet.Cell> cell : row.getValue().entrySet()) {
                    if (covered.contains(key(row.getKey(), cell.getKey()))
                            || captions.contains(key(row.getKey(), cell.getKey()))
                            || formulas.positions().contains(key(row.getKey(), cell.getKey()))) {
                        continue;
                    }
                    RawSheet.Cell found = cell.getValue();
                    String id = rowIds.get(row.getKey() - bodyStart) + ":" + columns.get(cell.getKey()).id();
                    cells.put(id, new Cell(found.text(), styleTwo(found), null));
                }
            }
        }
        for (long position : formulas.positions()) {
            // A cell that holds a formula is a fixed cell with no text of its own; its answer is calculated.
            if (dimension2) {
                int row = (int) (position >> 32);
                int column = (int) (position & 0xffffffffL);
                var held = raw.rows.get(row);
                RawSheet.Cell found = held == null ? null : held.get(column);
                cells.put(rowIds.get(row - bodyStart) + ":" + columns.get(column).id(),
                        new Cell(null, found == null ? null : styleTwo(found), Kind.FIXED));
            }
        }
        if (dimension2) {
            notes.add(ImportNote.BORDERED_BLANKS, blankBorderedCells(raw, bodyStart, f.accepted));
            if (f.title && !f.labels) {
                notes.add(ImportNote.TITLE_ROW);
            }
        }
        SheetGrid grid = new SheetGrid(f.options.dimension(), f.options.rowsMode(), columns, List.of(), f.lines,
                cells, f.merges);
        List<RawSheet.Place> unplaced = new ArrayList<>();
        List<RawSheet.Place> filesNotPlaced = new ArrayList<>();
        Context context = new Context(raw, f.bodyStart, f.maxRow, f.maxColumn, rowIds, columns, cells, dimension2,
                formulas, f.accepted, unplaced, new HashSet<>(), filesNotPlaced, key);
        SheetDocument document = new SheetDocument(List.of(sheet(context, grid)),
                nameLabels(f, key, notes, labelNames, cells));
        // A cell that became a Yes/No cell with a reason no longer holds its text: the body is the document's.
        grid = document.sheets().get(0).body();
        return new Built(grid, document, new Report(columns.size(), f.lines.size(), f.merges.size(), notes.entries(),
                f.labels, f.title, raw.worksheets, raw.worksheet, firstPlaces(filesNotPlaced), firstPlaces(unplaced),
                dimension2 ? bodyStart : -1, List.of(new TabReport(key, raw.title, Math.max(0, raw.worksheet),
                        f.options.dimension(), columns.size(), f.lines.size(), f.merges.size(), f.labels, f.title,
                        firstPlaces(filesNotPlaced), firstPlaces(unplaced), dimension2 ? bodyStart : -1,
                        raw.chartsLeftOut))));
    }

    /**
     * The labels the defined names of a worksheet make (L1, ADR-0306): a name that points at one cell of the table
     * is a cell label, a name that points at a whole column of a sheet where the filler adds the rows is a list
     * label. A row or a column of a sheet that names its rows would be a series, which needs its months or its
     * names, so it is left out and counted. Every other name is counted by the reason it was not used, and
     * nothing is made twice: a name or a cell another label has is left out. The server's validator judges what is
     * made, as it judges every label; nothing a name says is written to a log.
     *
     * @param names the names of the labels made so far in the template, which this adds to
     */
    private SheetLabels nameLabels(Frame f, String key, ImportNote.Counts notes, Set<String> names,
            Map<String, Cell> cells) {
        List<SheetLabels.Label> made = new ArrayList<>();
        Set<String> places = new HashSet<>();
        for (RawSheet.DefinedName defined : f.raw.definedNames) {
            String name = labelName(defined.name());
            if (name == null) {
                notes.add(ImportNote.NAMES_UNUSABLE);
                continue;
            }
            SheetLabels.Label label;
            String place;
            if (defined.kind() == RawSheet.DefinedName.Kind.ROW
                    || (defined.kind() == RawSheet.DefinedName.Kind.COLUMN && f.dimension2)) {
                notes.add(ImportNote.NAMES_OF_LINES);
                continue;
            }
            if (defined.kind() == RawSheet.DefinedName.Kind.CELL) {
                int row = defined.row() - f.bodyStart;
                if (!f.dimension2 || row < 0 || row >= f.rowIds.size() || defined.column() >= f.columns.size()) {
                    notes.add(ImportNote.NAMES_OUTSIDE);
                    continue;
                }
                String column = f.columns.get(defined.column()).id();
                place = f.rowIds.get(row) + ":" + column;
                Cell held = cells.get(place);
                if (held != null && held.value() != null) {
                    notes.add(ImportNote.NAMES_ON_TEXT);
                    continue;
                }
                label = new SheetLabels.Label(BlankGrids.identifier("lbl"), name, defined.name(),
                        SheetLabels.Kind.CELL, key, f.rowIds.get(row), column, null, null, null, null);
            } else {
                if (defined.column() >= f.columns.size()) {
                    notes.add(ImportNote.NAMES_OUTSIDE);
                    continue;
                }
                String column = f.columns.get(defined.column()).id();
                place = "column:" + column;
                label = new SheetLabels.Label(BlankGrids.identifier("lbl"), name, defined.name(),
                        SheetLabels.Kind.LIST, key, null, column, null, null, null, null);
            }
            if (names.size() >= MOST_LABELS) {
                notes.add(ImportNote.NAMES_OVER_LIMIT);
                continue;
            }
            if (names.contains(name) || !places.add(place)) {
                notes.add(ImportNote.NAMES_TAKEN);
                continue;
            }
            names.add(name);
            made.add(label);
        }
        notes.add(ImportNote.LABELS_MADE, made.size());
        return made.isEmpty() ? SheetLabels.NONE : new SheetLabels(made, List.of());
    }

    /** A defined name as a label's name, or null when it cannot be one: lower case, digits and underscores. */
    static String labelName(String defined) {
        String name = defined.toLowerCase(java.util.Locale.ROOT).replace('.', '_');
        return name.matches("[a-z][a-z0-9_]{0,39}") ? name : null;
    }

    private static List<RawSheet.Place> firstPlaces(List<RawSheet.Place> places) {
        return List.copyOf(places.size() > MOST_PLACES ? places.subList(0, MOST_PLACES) : places);
    }

    /**
     * The cells that hold nothing but the words Yes or No under a check box (SH1B): the text is the caption of the box,
     * not a question, so the cell becomes the yes/no cell and the caption is left out. A cell with any other text is a
     * question and keeps it.
     */
    private static Set<Long> captionCells(RawSheet raw) {
        Set<Long> cells = new HashSet<>();
        for (RawSheet.YesNo box : raw.yesNo) {
            var row = raw.rows.get(box.row());
            RawSheet.Cell held = row == null ? null : row.get(box.column());
            if (held != null) {
                String bare = held.text().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]", "");
                if (bare.equals("yes") || bare.equals("no") || bare.equals("yesno") || bare.equals("noyes")) {
                    cells.add(key(box.row(), box.column()));
                }
            }
        }
        return cells;
    }

    /** The refusal for a table wider than a sheet may be, shared with the reader that stops a file early. */
    static ImportRefusal tooManyColumns(int count, int most) {
        return new ImportRefusal("too_many_columns", "The file has " + count + " columns; a sheet may have at most "
                + most + ".");
    }

    /**
     * Whether the first row of the table is a title (FA14, ADR-0250): the only text in that row is in its first
     * column, and that cell is a merged area of this one row that spans the whole width of the table, which is at
     * least two columns wide. A merge over part of the width is an ordinary row.
     */
    private static boolean isTitle(RawSheet raw, RawSheet.Extent extent) {
        NavigableMap<Integer, RawSheet.Cell> first = raw.rows.get(extent.top());
        if (extent.right() < 1 || first == null || first.size() != 1 || first.firstKey() != 0) {
            return false;
        }
        for (RawSheet.Area area : raw.merges) {
            if (area.top() == extent.top() && area.bottom() == extent.top() && area.left() == 0
                    && area.right() == extent.right()) {
                return true;
            }
        }
        return false;
    }

    /**
     * How many cells with a border and no text lie in the rows that become the body of the sheet, not counting the
     * ones under a merged area that came in (a merged area is one cell, its top left).
     */
    private static int blankBorderedCells(RawSheet raw, int bodyStart, List<RawSheet.Area> accepted) {
        int count = 0;
        for (java.util.BitSet columns : raw.bordered.tailMap(bodyStart).values()) {
            count += columns.cardinality();
        }
        for (RawSheet.Area area : accepted) {
            for (Map.Entry<Integer, java.util.BitSet> row : raw.bordered
                    .subMap(area.top(), true, area.bottom(), true).entrySet()) {
                int inside = row.getValue().get(area.left(), area.right() + 1).cardinality();
                boolean anchor = row.getKey() == area.top() && row.getValue().get(area.left());
                count -= inside - (anchor ? 1 : 0);
            }
        }
        return count;
    }

    // ---- the columns and the heights ----

    private List<Column> columns(RawSheet raw, boolean labels, int minRow, int count) {
        List<Column> columns = new ArrayList<>();
        Integer[] widths = new Integer[count];
        for (RawSheet.ColumnSpec spec : raw.columnSpecs) {
            if (!spec.custom() || spec.hidden()) {
                continue;
            }
            int pixels = Math.max(limits.minColumnWidth(), Math.min(limits.maxColumnWidth(),
                    (int) Math.round(spec.chars() * 7)));
            for (int c = spec.first(); c <= Math.min(spec.last(), count - 1); c++) {
                widths[c] = pixels;
            }
        }
        NavigableMap<Integer, RawSheet.Cell> labelRow = labels ? raw.rows.get(minRow) : null;
        for (int c = 0; c < count; c++) {
            RawSheet.Cell label = labelRow == null ? null : labelRow.get(c);
            String text = label == null ? "Column " + (c + 1) : label.text().strip();
            columns.add(new Column(BlankGrids.identifier("c"), text, ColumnType.TEXT, false, null, null, widths[c]));
        }
        return columns;
    }

    private Integer height(RawSheet raw, int row) {
        RawSheet.RowSpec spec = raw.rowSpecs.get(row);
        if (spec == null || !spec.custom() || spec.hidden()) {
            return null;
        }
        return Math.max(limits.minRowHeight(), Math.min(limits.maxRowHeight(), (int) Math.round(spec.points() * 4
                / 3)));
    }

    // ---- merged areas ----

    private List<RawSheet.Area> merges(RawSheet raw, int bodyStart, int maxRow, int maxColumn, List<Column> columns,
            List<String> rowIds, List<Merge> merges, Set<Long> covered, ImportNote.Counts notes) {
        List<RawSheet.Area> accepted = new ArrayList<>();
        int leftOut = 0;
        int under = 0;
        for (RawSheet.Area area : raw.merges) {
            boolean outside = area.top() < bodyStart || area.bottom() > maxRow || area.right() > maxColumn;
            if (outside || overlaps(accepted, area)) {
                leftOut++;
                continue;
            }
            accepted.add(area);
            merges.add(new Merge(rowIds.get(area.top() - bodyStart) + ":" + columns.get(area.left()).id(),
                    rowIds.get(area.bottom() - bodyStart) + ":" + columns.get(area.right()).id()));
            for (Map.Entry<Integer, TreeMap<Integer, RawSheet.Cell>> row
                    : raw.rows.subMap(area.top(), true, area.bottom(), true).entrySet()) {
                for (Integer column : row.getValue().subMap(area.left(), true, area.right(), true).keySet()) {
                    if (row.getKey() != area.top() || column != area.left()) {
                        covered.add(key(row.getKey(), column));
                        under++;
                    }
                }
            }
        }
        notes.add(ImportNote.MERGES_LEFT_OUT, leftOut);
        notes.add(ImportNote.COVERED_CELLS, under);
        return accepted;
    }

    private static boolean overlaps(List<RawSheet.Area> accepted, RawSheet.Area area) {
        for (RawSheet.Area other : accepted) {
            if (area.top() <= other.bottom() && area.bottom() >= other.top() && area.left() <= other.right()
                    && area.right() >= other.left()) {
                return true;
            }
        }
        return false;
    }

    private static long key(int row, int column) {
        return ((long) row << 32) | column;
    }

    // ---- what a position can say ----

    /** Refuses the first text that is too long or unsafe, naming its row and column in the file. */
    private void checkTexts(RawSheet raw, boolean labels, int minRow, int bodyStart, boolean dimension2,
            int fixedMost) {
        int problems = 0;
        ImportRefusal first = null;
        for (Map.Entry<Integer, TreeMap<Integer, RawSheet.Cell>> row : raw.rows.entrySet()) {
            boolean label = labels && row.getKey() == minRow;
            if (!label && (!dimension2 || row.getKey() < bodyStart)) {
                continue;
            }
            int most = label ? limits.maxLabelChars() : fixedMost;
            for (Map.Entry<Integer, RawSheet.Cell> cell : row.getValue().entrySet()) {
                String text = cell.getValue().text();
                String where = "Row " + (row.getKey() + 1) + ", column " + letters(cell.getKey());
                ImportRefusal found = null;
                if (text.length() > most) {
                    found = new ImportRefusal("text_too_long", where + " has a text longer than the allowed " + most
                            + " characters.");
                } else if (CellValues.unsafe(text)) {
                    found = new ImportRefusal("unsafe_text", where + " holds markup or a control character, which a "
                            + "sheet does not accept.");
                }
                if (found != null) {
                    problems++;
                    if (first == null) {
                        first = found;
                    }
                }
            }
        }
        if (first != null) {
            throw problems == 1 ? first : new ImportRefusal(first.code(), first.words() + " " + (problems - 1)
                    + " more place" + (problems == 2 ? " is" : "s are") + " also wrong.");
        }
    }

    /** The letters of a column, from zero: A, B, ... Z, AA. */
    static String letters(int column) {
        StringBuilder out = new StringBuilder();
        int n = column + 1;
        while (n > 0) {
            int rest = (n - 1) % 26;
            out.insert(0, (char) ('A' + rest));
            n = (n - 1) / 26;
        }
        return out.toString();
    }

    private static Style style(RawSheet.Cell cell) {
        FontSize size = cell.points() <= 0 ? null : cell.points() <= 9 ? FontSize.SMALL
                : cell.points() <= 12 ? null : cell.points() <= 16 ? FontSize.LARGE : FontSize.TITLE;
        if (!cell.bold() && !cell.italic() && size == null) {
            return null;
        }
        return new Style(cell.bold(), cell.italic(), size);
    }

    // ---- format version 2 ----

    /**
     * What the version 2 part of the build needs to know about the grid that was made.
     *
     * @param areas the merged areas that came in
     * @param unplaced where a check box stood that could not be made part of a cell, filled by the build
     * @param prompted the cell keys whose text became the prompt of a Yes/No cell with a reason, filled by the build
     * @param filesNotPlaced where an embedded file stood that did not become an attachment cell, filled by the build
     * @param sheetKey the key the sheet is given in the document
     */
    private record Context(RawSheet raw, int bodyStart, int maxRow, int maxColumn, List<String> rowIds,
            List<Column> columns, Map<String, Cell> cells, boolean named, FormulaImport.Result formulas,
            List<RawSheet.Area> areas, List<RawSheet.Place> unplaced, Set<String> prompted,
            List<RawSheet.Place> filesNotPlaced, String sheetKey) {

        String key(int row, int column) {
            return rowIds.get(row - bodyStart) + ":" + columns.get(column).id();
        }

        boolean inside(int row, int column) {
            return named && row >= bodyStart && row <= maxRow && column >= 0 && column <= maxColumn;
        }
    }

    /**
     * The style a version 2 cell keeps: bold, italic, underline and alignment. The size, the colour and everything
     * else go in the look, so a cell never states the same thing twice.
     */
    private static Style styleTwo(RawSheet.Cell cell) {
        StyleBook.Format format = cell.format();
        if (format == null) {
            return style(cell);
        }
        Alignment alignment = format.horizontal() == null ? null : Alignment.valueOf(format.horizontal());
        if (!format.bold() && !format.italic() && !format.underline() && alignment == null) {
            return null;
        }
        return new Style(format.bold(), format.italic(), null, format.underline(), alignment, null);
    }

    private Tab sheet(Context context, SheetGrid grid) {
        RawSheet raw = context.raw();
        ImportNote.Counts notes = raw.notes;
        Map<String, SheetLook> looks = new LinkedHashMap<>();
        Map<String, String> links = new LinkedHashMap<>();
        Map<String, Input> inputs = new LinkedHashMap<>();
        List<Condition> conditions = new ArrayList<>();
        if (context.named()) {
            // The inputs first: a cell whose text becomes a prompt is no longer fixed text, so it keeps no link.
            inputs(context, inputs);
            attachments(context, inputs);
            looks(context, looks);
            links(context, links);
            conditions(context, conditions);
        } else {
            notes.add(ImportNote.CONDITIONS_LEFT_OUT, raw.rules.size());
            notes.add(ImportNote.LINKS_NOT_KEPT, raw.links.size());
            notes.add(ImportNote.BOXES_NOT_PLACED, boxesIn(raw.yesNo) + raw.unplacedBoxes.size());
            raw.yesNo.forEach(box -> context.unplaced().add(new RawSheet.Place(box.row(), box.column())));
            context.unplaced().addAll(raw.unplacedBoxes);
            // A sheet whose filler adds the rows has no cell where a file stood: every place is listed.
            context.filesNotPlaced().addAll(raw.embeddedAt);
            notes.add(ImportNote.FILES_NOT_PLACED, raw.embeddedAt.size());
        }
        Freeze freeze = freeze(context, grid);
        Print print = raw.print == null ? null : new Print(raw.print.paper(), raw.print.orientation(),
                raw.print.fitToWidth(), raw.print.repeatHeaderRows());
        return new Tab(context.sheetKey(), raw.title, true, freeze, print, inputs,
                withoutPrompts(grid, context.prompted()), looks, links, conditions)
                .withFormulas(context.formulas().cells(), context.formulas().columns());
    }

    /** The body with the cells whose text became a prompt left empty: the prompt lives in the stated input cell. */
    private static SheetGrid withoutPrompts(SheetGrid grid, Set<String> prompted) {
        if (prompted.isEmpty()) {
            return grid;
        }
        Map<String, Cell> cells = new LinkedHashMap<>(grid.cells());
        prompted.forEach(cells::remove);
        return new SheetGrid(grid.dimension(), grid.rowsMode(), grid.columns(), grid.headerRows(), grid.rows(), cells,
                grid.merges());
    }

    private static int boxesIn(List<RawSheet.YesNo> cells) {
        int count = 0;
        for (RawSheet.YesNo cell : cells) {
            count += cell.boxes();
        }
        return count;
    }

    /** The look of every cell that has one: cells with text, and blank cells that show a fill or a border. */
    private static void looks(Context context, Map<String, SheetLook> looks) {
        RawSheet raw = context.raw();
        for (Map.Entry<Integer, TreeMap<Integer,
                RawSheet.Cell>> row : raw.rows.tailMap(context.bodyStart()).entrySet()) {
            for (Map.Entry<Integer, RawSheet.Cell> cell : row.getValue().entrySet()) {
                StyleBook.Format format = cell.getValue().format();
                if (format != null && format.look() != null && context.inside(row.getKey(), cell.getKey())) {
                    looks.put(context.key(row.getKey(), cell.getKey()), format.look());
                }
            }
        }
        for (Map.Entry<Integer, TreeMap<Integer, StyleBook.Format>> row : raw.blankLooks
                .tailMap(context.bodyStart()).entrySet()) {
            for (Map.Entry<Integer, StyleBook.Format> cell : row.getValue().entrySet()) {
                StyleBook.Format format = cell.getValue();
                if (format.look() != null && context.inside(row.getKey(), cell.getKey())) {
                    looks.putIfAbsent(context.key(row.getKey(), cell.getKey()), format.look());
                }
            }
        }
    }

    /** A link stays on a cell that holds fixed text; any other link is counted and left out. */
    private void links(Context context, Map<String, String> links) {
        RawSheet raw = context.raw();
        for (Map.Entry<Long, String> link : raw.links.entrySet()) {
            int row = (int) (link.getKey() >> 32);
            int column = (int) (link.getKey() & 0xffffffffL);
            String cellKey = context.inside(row, column) ? context.key(row, column) : null;
            Cell cell = cellKey == null || context.prompted().contains(cellKey) ? null : context.cells().get(cellKey);
            if (cell != null && cell.value() instanceof String text && !text.isEmpty()
                    && link.getValue().length() <= limits.maxLinkChars()) {
                links.put(cellKey, link.getValue());
            } else {
                raw.notes.add(ImportNote.LINKS_NOT_KEPT);
            }
        }
    }

    /**
     * Check boxes become cells to fill in, in the cell they stand on (SH5.1, ADR-0263). A box on a cell under a
     * merged area stands on the area's top left cell. On a blank cell (or one whose text is only the words Yes or No,
     * the box's caption) the cell becomes a yes/no cell; on a cell that holds any other text the cell becomes a Yes/No
     * cell with a reason and its text becomes the prompt. A box outside the table, or on a cell that holds a formula or
     * other fixed content without text, is listed by its place for the author to set by hand.
     */
    private static void inputs(Context context, Map<String, Input> inputs) {
        RawSheet raw = context.raw();
        int boxes = 0;
        int pairs = 0;
        int prompted = 0;
        int notPlaced = raw.unplacedBoxes.size();
        context.unplaced().addAll(raw.unplacedBoxes);
        for (RawSheet.YesNo cell : raw.yesNo) {
            int[] at = anchorOf(context.areas(), cell.row(), cell.column());
            String cellKey = context.inside(at[0], at[1]) ? context.key(at[0], at[1]) : null;
            Cell found = cellKey == null ? null : context.cells().get(cellKey);
            Input before = cellKey == null ? null : inputs.get(cellKey);
            String text = found != null && found.value() instanceof String held && !held.isBlank() ? held : null;
            boolean formula = cellKey != null && context.formulas().positions().contains(key(at[0], at[1]));
            boolean otherFixed = found != null && text == null && (found.kind() == Kind.FIXED || found.value() != null);
            if (cellKey == null || formula || otherFixed) {
                notPlaced += cell.boxes();
                context.unplaced().add(new RawSheet.Place(cell.row(), cell.column()));
                continue;
            } else if (text != null || before != null && before.prompt() != null) {
                if (text != null) {
                    inputs.put(cellKey, new Input(SheetDocument.BOOLEAN_REASON, false, InputClass.FILLER, null, null,
                            text));
                    context.prompted().add(cellKey);
                }
                prompted += cell.boxes();
            } else {
                if (before == null) {
                    inputs.put(cellKey, new Input("boolean", false, InputClass.FILLER, null, null));
                }
                boxes += cell.boxes();
            }
            if (cell.boxes() == 2) {
                pairs++;
            }
        }
        raw.notes.add(ImportNote.CHECK_BOXES, boxes);
        raw.notes.add(ImportNote.YES_NO_PAIRS, pairs);
        raw.notes.add(ImportNote.BOXES_WITH_PROMPT, prompted);
        raw.notes.add(ImportNote.BOXES_NOT_PLACED, notPlaced);
    }

    /**
     * The cells where an embedded file stood become attachment cells (SH5.1, ADR-0263): the form asked for a file
     * there, so the person who fills it in attaches one. The file itself is never kept. A file on a cell under a merged
     * area stands on the area's top left cell. The cell must be inside the table and hold nothing: no text, no formula,
     * no other fixed content and no cell to fill of another kind (a check box on the same cell wins, because it says
     * more). Two files on one cell make one attachment cell. A cell that holds text becomes an attachment cell too and
     * its text becomes the prompt (the text and the file shared one box). Every other place is listed for the author.
     * The cell takes the defaults of an attachment cell: up to 5 files, not required, filled by the filler.
     */
    private static void attachments(Context context, Map<String, Input> inputs) {
        RawSheet raw = context.raw();
        Set<String> made = new HashSet<>();
        int withPrompt = 0;
        int notPlaced = 0;
        for (RawSheet.Place place : raw.embeddedAt) {
            int[] at = anchorOf(context.areas(), place.row(), place.column());
            String cellKey = context.inside(at[0], at[1]) ? context.key(at[0], at[1]) : null;
            if (cellKey != null && made.contains(cellKey)) {
                continue;
            }
            Cell found = cellKey == null ? null : context.cells().get(cellKey);
            // Text and a file in one box: the text is the prompt of the attachment cell (SH5.1, ADR-0263).
            String text = found != null && found.value() instanceof String held && !held.isBlank() ? held : null;
            boolean holds = found != null && text == null && (found.value() != null || found.kind() == Kind.FIXED);
            boolean formula = cellKey != null && context.formulas().positions().contains(key(at[0], at[1]));
            if (cellKey == null || holds || formula || inputs.containsKey(cellKey)
                    || context.prompted().contains(cellKey)) {
                notPlaced++;
                context.filesNotPlaced().add(place);
                continue;
            }
            if (text != null) {
                inputs.put(cellKey, new Input(ATTACHMENT, false, InputClass.FILLER, null, null, text));
                context.prompted().add(cellKey);
                withPrompt++;
            } else {
                inputs.put(cellKey, new Input(ATTACHMENT, false, InputClass.FILLER, null, null));
            }
            made.add(cellKey);
        }
        raw.notes.add(ImportNote.ATTACHMENT_CELLS, made.size() - withPrompt);
        raw.notes.add(ImportNote.ATTACHMENT_PROMPTS, withPrompt);
        raw.notes.add(ImportNote.FILES_NOT_PLACED, notPlaced);
    }

    /** The top left cell of the merged area (one that came in) that covers the position, else the position itself. */
    private static int[] anchorOf(List<RawSheet.Area> areas, int row, int column) {
        for (RawSheet.Area area : areas) {
            if (row >= area.top() && row <= area.bottom() && column >= area.left() && column <= area.right()) {
                return new int[] {area.top(), area.left()};
            }
        }
        return new int[] {row, column};
    }

    /** The conditional colours, cut to the part of the sheet that was kept; one that lies outside is counted. */
    private static void conditions(Context context, List<Condition> conditions) {
        RawSheet raw = context.raw();
        for (RawSheet.Rule rule : raw.rules) {
            int top = Math.max(rule.top(), context.bodyStart());
            int bottom = Math.min(rule.bottom(), context.maxRow());
            int left = Math.max(rule.left(), 0);
            int right = Math.min(rule.right(), context.maxColumn());
            if (top > bottom || left > right || conditions.size() >= MOST_CONDITIONS) {
                raw.notes.add(ImportNote.CONDITIONS_LEFT_OUT);
                continue;
            }
            conditions.add(new Condition(context.key(top, left), context.key(bottom, right), rule.operator(),
                    rule.first(), rule.second(), rule.fill(), rule.colour()));
        }
    }

    /** The frozen panes: the rows below the labels and the columns, never more than the sheet or the format holds. */
    private static Freeze freeze(Context context, SheetGrid grid) {
        RawSheet raw = context.raw();
        int rows = context.named() ? Math.min(MOST_FREEZE_ROWS, Math.min(grid.rows().size(),
                Math.max(0, raw.freezeRows - context.bodyStart()))) : 0;
        int columns = Math.min(MOST_FREEZE_COLUMNS, Math.min(grid.columns().size(), raw.freezeColumns));
        return rows == 0 && columns == 0 ? null : new Freeze(rows, columns);
    }
}
