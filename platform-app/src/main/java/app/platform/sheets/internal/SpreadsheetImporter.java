package app.platform.sheets.internal;

import app.platform.sheets.internal.formula.FormulaLimits;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Semaphore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Reads a spreadsheet file into a checked grid (UI3B, ADR-0195): the reader of its format, the builder, then the
 * validator every grid passes. Pure with respect to the database: it reads bytes and answers a grid or a refusal, so
 * what it gives can be tested without one, and the module's one place for who may change a sheet stays
 * {@link SheetOwners}.
 *
 * <p>The number of files read at the same moment on one instance is bounded ({@code max-concurrent}): a file that
 * arrives when all places are taken is told to try again and nothing about it is read. A file is held in memory only
 * while it is read; nothing is written to disk and nothing is kept.
 */
@Component
final class SpreadsheetImporter {

    /** The kinds of file that can be read. */
    enum Format {
        XLSX, CSV;

        static Optional<Format> of(String name) {
            if (name == null) {
                return Optional.empty();
            }
            return switch (name.toLowerCase(Locale.ROOT)) {
                case "xlsx" -> Optional.of(XLSX);
                case "csv" -> Optional.of(CSV);
                default -> Optional.empty();
            };
        }
    }

    /**
     * A file made into a grid.
     *
     * @param checked the grid in its canonical form
     * @param report what the person is told
     */
    record Imported(SheetGridValidator.Checked checked, SheetImportBuilder.Report report) {
    }

    private final ImportProperties settings;
    private final SheetProperties.Limits limits;
    private final SheetGridValidator validator;
    private final Semaphore places;
    private final FormulaLimits formulaLimits;

    SpreadsheetImporter(ImportProperties settings, SheetProperties properties, SheetGridValidator validator) {
        this(settings, properties, validator, FormulaLimits.DEFAULTS);
    }

    @Autowired
    SpreadsheetImporter(ImportProperties settings, SheetProperties properties, SheetGridValidator validator,
            FormulaProperties formulas) {
        this(settings, properties, validator, formulas.limits());
    }

    SpreadsheetImporter(ImportProperties settings, SheetProperties properties, SheetGridValidator validator,
            FormulaLimits formulaLimits) {
        this.settings = settings;
        this.limits = properties.limits();
        this.validator = validator;
        this.places = new Semaphore(settings.maxConcurrent());
        this.formulaLimits = formulaLimits;
    }

    /** The places that bound the files read at once; a test takes them all to see the answer for one more. */
    Semaphore places() {
        return places;
    }

    /** The size a file may have, for the endpoint that reads the bytes. */
    int maxFileBytes() {
        return settings.maxFileBytes();
    }

    /**
     * Reads the file.
     *
     * @throws ImportRefusal when the file cannot become a sheet; the words are safe to show
     */
    Imported read(byte[] file, Format format, SheetImportBuilder.Options options) {
        if (file.length > settings.maxFileBytes()) {
            throw tooLarge(settings.maxFileBytes());
        }
        if (file.length == 0) {
            throw new ImportRefusal("empty_file", "The file is empty.");
        }
        if (!places.tryAcquire()) {
            throw new ImportRefusal(ImportRefusal.Kind.BUSY, "busy", "Other files are being read right now. Try "
                    + "again in a moment.");
        }
        try {
            RawSheet raw = format == Format.XLSX
                    ? new WorkbookReader(settings, limits).read(file, options.worksheet())
                    : new SheetCsvReader(settings, limits).read(file);
            raw.dropFooter();
            // A text file holds nothing of the look, so its sheet is its rows and columns and nothing more (RV1).
            SheetImportBuilder.Built built = new SheetImportBuilder(limits, formulaLimits).build(raw, options);
            // The document goes through the validator as its text, the way a saved one does, so every rule of the
            // format is asked in the one place.
            SheetGridValidator.Result result = validator.check(SheetDocumentWriter.write(built.document())
                    .getBytes(StandardCharsets.UTF_8));
            if (!result.accepted()) {
                // The words of a problem are fixed and repeat nothing; the place names generated identifiers and is
                // left out.
                throw new ImportRefusal("grid_invalid", "The sheet made from this file is not accepted: "
                        + result.problems().get(0).message());
            }
            return new Imported(result.checked(), built.report());
        } finally {
            places.release();
        }
    }

    /**
     * Reads every visible worksheet of a workbook into one document of several sheets (SH7, ADR-0264). The first
     * worksheet that holds anything is the sheet {@code main}, the others {@code t2}, {@code t3} and so on, in the
     * order of the tabs; a visible worksheet that holds nothing and every hidden one are skipped and counted. A sheet
     * that the template already has keeps its shape; a new one is made as named rows unless the person chose that
     * the filler adds them.
     *
     * @param kept the shape of each sheet the template's first version has, by key
     * @param growing the worksheets, by their number among the visible ones, whose filler adds the rows
     * @param firstRowLabels whether the first row of each table names its columns, or null to let the server decide
     * @throws ImportRefusal when the file cannot become a template; the words are safe to show
     */
    Imported readAll(byte[] file, Map<String, SheetImportBuilder.Shape> kept, Set<Integer> growing,
            Boolean firstRowLabels) {
        if (file.length > settings.maxFileBytes()) {
            throw tooLarge(settings.maxFileBytes());
        }
        if (file.length == 0) {
            throw new ImportRefusal("empty_file", "The file is empty.");
        }
        if (!places.tryAcquire()) {
            throw new ImportRefusal(ImportRefusal.Kind.BUSY, "busy", "Other files are being read right now. Try "
                    + "again in a moment.");
        }
        try {
            List<RawSheet> raws = new WorkbookReader(settings, limits).readAll(file, limits.maxSheets());
            List<SheetImportBuilder.Source> sources = new ArrayList<>();
            for (int i = 0; i < raws.size(); i++) {
                RawSheet raw = raws.get(i);
                raw.dropFooter();
                String key = i == 0 ? "main" : "t" + (i + 1);
                SheetImportBuilder.Shape shape = kept.getOrDefault(key, growing.contains(raw.worksheet)
                        ? SheetImportBuilder.Shape.ADDED : SheetImportBuilder.Shape.NAMED);
                sources.add(new SheetImportBuilder.Source(raw, key, shape.dimension(), shape.rowsMode()));
            }
            SheetImportBuilder.BuiltBook built = new SheetImportBuilder(limits, formulaLimits).buildAll(sources,
                    firstRowLabels);
            SheetGridValidator.Result result = validator.check(SheetDocumentWriter.write(built.document())
                    .getBytes(StandardCharsets.UTF_8));
            if (!result.accepted()) {
                throw new ImportRefusal("grid_invalid", "The sheet made from this file is not accepted: "
                        + result.problems().get(0).message());
            }
            return new Imported(result.checked(), built.report());
        } finally {
            places.release();
        }
    }

    /**
     * The cells of the first sheet of a workbook, read under the same limits and the same places as a file that becomes
     * a sheet (FA8): for a module that fits the cells into something of its own. Nothing is kept.
     *
     * @throws ImportRefusal when the file cannot be read; the words are safe to show
     */
    RawSheet readCells(byte[] file) {
        if (file.length > settings.maxFileBytes()) {
            throw tooLarge(settings.maxFileBytes());
        }
        if (file.length == 0) {
            throw new ImportRefusal("empty_file", "The file is empty.");
        }
        if (!places.tryAcquire()) {
            throw new ImportRefusal(ImportRefusal.Kind.BUSY, "busy", "Other files are being read right now. Try "
                    + "again in a moment.");
        }
        try {
            return new WorkbookReader(settings, limits).read(file, null);
        } finally {
            places.release();
        }
    }

    static ImportRefusal tooLarge(int most) {
        return new ImportRefusal(ImportRefusal.Kind.TOO_LARGE, "file_too_large", "The file is larger than the "
                + "allowed size of " + most + " bytes.");
    }
}
