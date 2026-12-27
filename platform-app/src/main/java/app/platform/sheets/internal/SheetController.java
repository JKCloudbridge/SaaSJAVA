package app.platform.sheets.internal;

import app.platformapi.ApiException;
import app.platformapi.ApiPaths;
import app.platformapi.ApiResponse;
import app.platformapi.ErrorCode;
import app.platformapi.NewSheetVersionRequest;
import app.platformapi.SheetCalculationView;
import app.platformapi.SheetImportNoteView;
import app.platformapi.SheetImportPlaceView;
import app.platformapi.SheetImportReportView;
import app.platformapi.SheetImportResultView;
import app.platformapi.SheetImportTabView;
import app.platformapi.SheetImportWorksheetView;
import app.platformapi.SheetVersionSummaryView;
import app.platformapi.SheetVersionView;
import app.platformapi.SheetVersionsView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The versions of a sheet (FA3, ADR-0186). Thin: the rules are in {@link SheetVersions}. Answered only on an
 * organization host, for a signed-in member who may read the record the sheet belongs to. The address names the record
 * ({@code ownerObject} and {@code ownerId}), never the organization.
 */
@RestController
@Tag(name = "Sheets")
class SheetController {

    private static final String VERSIONS = ApiPaths.SHEETS + "/{ownerObject}/{ownerId}/versions";
    private static final String UNKNOWN = "NOT_FOUND for an object that cannot own a sheet, for a record that does not "
            + "exist and for a record the caller may not read (all three answer alike). A sheet has no permission of "
            + "its own: reading it needs the right to read the record and changing it the right to update the "
            + "record. ";

    private final SheetVersions versions;
    private final SheetProperties properties;
    private final SheetImports imports;
    private final SpreadsheetImporter importer;

    SheetController(SheetVersions versions, SheetProperties properties, SheetImports imports,
            SpreadsheetImporter importer) {
        this.versions = versions;
        this.properties = properties;
        this.imports = imports;
        this.importer = importer;
    }

    @GetMapping(VERSIONS)
    @Operation(
            operationId = "listSheetVersions",
            summary = "The versions of a sheet the caller may see",
            description = "Newest first, without their grids (a list never reads a grid). A caller who may only read "
                    + "the record sees the versions that are in use or were (ACTIVE, SUPERSEDED, RETIRED); a caller "
                    + "who may change it sees every version, drafts included. canChange says whether the screen may "
                    + "offer to start or save a draft; every request that follows is decided again. " + UNKNOWN)
    ApiResponse<SheetVersionsView> list(@PathVariable String ownerObject, @PathVariable UUID ownerId) {
        return ApiResponse.of(versions.list(ownerObject, ownerId));
    }

    @PostMapping(VERSIONS)
    @Operation(
            operationId = "createSheetVersion",
            summary = "Start a new draft version of a sheet",
            description = "The first version is blank and names the shape of the sheet (dimension, and optionally "
                    + "rowsMode); every later one is a copy of the version named by basedOn, or of the active version "
                    + "(the latest when none is active), and keeps the shape: another shape is VALIDATION_ERROR. "
                    + "Versions are numbered automatically and a number is never reused. There is at most one draft "
                    + "at a time: CONFLICT names the number of the existing one, and two requests that arrive "
                    + "together get one draft and one answer. CONFLICT also at the most versions a sheet may have. "
                    + "FORBIDDEN for a caller who may read the record but not update it. Audited by the number of "
                    + "the version and the shape, never by content. " + UNKNOWN)
    ResponseEntity<ApiResponse<SheetVersionSummaryView>> create(@PathVariable String ownerObject,
            @PathVariable UUID ownerId, @Valid @RequestBody(required = false) NewSheetVersionRequest body) {
        NewSheetVersionRequest request = body == null ? new NewSheetVersionRequest(null, null, null) : body;
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(ApiResponse.of(versions.create(ownerObject, ownerId, request)));
    }

    @PostMapping(value = VERSIONS + "/import", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @Operation(
            operationId = "importSheetVersion",
            summary = "Make a new draft version from an uploaded spreadsheet file",
            description = "The body is the file itself (an .xlsx workbook or a UTF-8 text file with comma, semicolon "
                    + "or tab separated values) and nothing else; format says which. The file is read on the server "
                    + "and kept nowhere. Every visible worksheet of a workbook that holds anything becomes a sheet "
                    + "(tab) of the template, in the order of the tabs, up to the most a template may have: the "
                    + "first has the key main, the others t2, t3 and so on, and the title of each is the name of "
                    + "its worksheet. Hidden worksheets and visible worksheets that hold nothing are skipped and "
                    + "counted, and the report says how many formulas and lists read a hidden worksheet. A formula "
                    + "that reads another worksheet that came in becomes a formula across the two sheets. "
                    + "worksheet takes one worksheet only, by its number among the visible worksheets counted from "
                    + "zero (the report lists them by title so a person can choose); a text file is always one "
                    + "sheet. fillerAddsRows lists the worksheets, by the same number, whose sheet is made so that "
                    + "the person who fills it in adds the rows; a sheet the template already has keeps its shape. "
                    + "Text becomes fixed text of the sheet, a cell "
                    + "with no text is left to be typed into, and column widths, row heights, bold, italic, "
                    + "underline, alignment and merged areas come with it, and so does the look of the file: fonts "
                    + "mapped to a closed list, sizes, text and fill colours, borders, number formats, wrapping, "
                    + "frozen panes, the page set-up, conditional colours that compare a value with a number, links "
                    + "to secure web addresses and check boxes turned into yes/no cells. The sheet is always made in "
                    + "format version 2; a text file has no look and becomes one sheet of its rows and columns. A "
                    + "formula comes in as a formula when its functions are supported and every cell it points at "
                    + "can be named (in a sheet where the filler adds the rows, a formula in the first row that "
                    + "points only at cells of its own row becomes the formula of its column); any other formula "
                    + "comes in as its last value and is counted in the report. Dates come in as text written "
                    + "year-month-day. Images, charts, the other worksheets when one was chosen, embedded files, "
                    + "shapes and links to other files are left out and counted in the report, which says what was "
                    + "left out in plain words and where embedded files stood. "
                    + "firstRowLabels makes the first row of the table the names of the columns; when it is left "
                    + "out the server decides: no when that row is a title (one merged area across the whole width "
                    + "of the table), yes otherwise, and the report says which it applied. A cell with a border on "
                    + "any side is part of the table even when it holds no text, and becomes a cell to be filled "
                    + "in; a blank cell with no border does not extend the table. A "
                    + "sheet that has no version yet is made in the shape where the sheet names its rows; a sheet "
                    + "that has versions keeps its shape (where the filler adds the rows, only the names of the "
                    + "columns come in). preview=true answers with the report and saves nothing. The size is "
                    + "checked before anything is read, from the announced length and again on the bytes read: "
                    + "PAYLOAD_TOO_LARGE (also for a file that unpacks to more than is allowed). VALIDATION_ERROR "
                    + "for a file that is not what its format says, a workbook with macros, a limit of the sheet "
                    + "that the file goes over (it is named, with the row and column when a cell is the reason) or a "
                    + "text that holds markup; nothing is cut. CONFLICT names the number of the draft when one "
                    + "exists, or when the sheet has the most versions it can have. RATE_LIMITED when other files "
                    + "are being read at the same moment. FORBIDDEN for a caller who may read the record but not "
                    + "update it. replace=true puts the grid in the draft that is held for a change request, in "
                    + "place, instead of making a draft: only for the people asked to decide that request. Audited "
                    + "by the format, the sizes and the counts, never by what the file held. "
                    + UNKNOWN)
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(mediaType = "application/octet-stream",
            schema = @Schema(type = "string", format = "binary")))
    ResponseEntity<ApiResponse<SheetImportResultView>> importFile(@PathVariable String ownerObject,
            @PathVariable UUID ownerId, @RequestParam String format,
            @RequestParam(required = false) Boolean firstRowLabels,
            @RequestParam(defaultValue = "false") boolean preview,
            @RequestParam(defaultValue = "false") boolean replace,
            @RequestParam(required = false) Integer worksheet,
            @RequestParam(required = false) List<Integer> fillerAddsRows, HttpServletRequest request) {
        SpreadsheetImporter.Format kind = SpreadsheetImporter.Format.of(format)
                .orElseThrow(() -> ApiException.validation("format", "Choose xlsx or csv."));
        // Before the body is read: who may change the sheet, and whether a draft can be started at all.
        SheetImports.Plan plan = imports.plan(ownerObject, ownerId, replace);
        byte[] file = readBounded(request, importer.maxFileBytes(), true);
        Set<Integer> growing = fillerAddsRows == null ? Set.of() : new HashSet<>(fillerAddsRows);
        SpreadsheetImporter.Imported imported;
        try {
            if (kind == SpreadsheetImporter.Format.XLSX && worksheet == null) {
                // No worksheet chosen: every visible worksheet becomes a sheet of the template (SH7).
                imported = importer.readAll(file, plan.kept(), growing, firstRowLabels);
            } else {
                int chosen = worksheet == null ? 0 : worksheet.intValue();
                boolean added = plan.kept().get("main") == null && growing.contains(chosen);
                SheetImportBuilder.Shape shape = added ? SheetImportBuilder.Shape.ADDED
                        : new SheetImportBuilder.Shape(plan.dimension(), plan.rowsMode());
                imported = importer.read(file, kind, new SheetImportBuilder.Options(firstRowLabels,
                        shape.dimension(), shape.rowsMode(), worksheet));
            }
        } catch (ImportRefusal e) {
            imports.refused(e.code());
            throw refusal(e);
        }
        SheetVersionSummaryView saved = preview ? null : imports.start(ownerObject, ownerId, plan, imported,
                kind.name().toLowerCase(java.util.Locale.ROOT), file.length);
        return ResponseEntity.status(preview ? HttpStatus.OK : HttpStatus.CREATED)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(ApiResponse.of(new SheetImportResultView(!preview, saved,
                        view(imported.report()))));
    }

    private static SheetImportReportView view(SheetImportBuilder.Report report) {
        // The places of the document's first sheet are told against that sheet's own rows (SH7).
        int firstRows = report.tabs().isEmpty() ? report.rows() : report.tabs().get(0).rows();
        return new SheetImportReportView(report.columns(), report.rows(), report.mergedAreas(),
                report.notes().stream().map(entry -> new SheetImportNoteView(entry.note().code(), entry.count(),
                        entry.note().leftOut(), entry.note().words(entry.count()))).toList(),
                report.firstRowLabels(), report.firstRowIsTitle(),
                report.worksheets().stream().map(one -> new SheetImportWorksheetView(one.index(), one.title(),
                        one.rows(), one.columns())).toList(),
                report.worksheet() < 0 ? null : report.worksheet(),
                places(report.firstBodyRow(), firstRows, report.embeddedFilePlaces()),
                places(report.firstBodyRow(), firstRows, report.unplacedBoxPlaces()),
                report.tabs().stream().map(tab -> new SheetImportTabView(tab.key(), tab.title(), tab.worksheet(),
                        tab.dimension(), tab.columns(), tab.rows(), tab.mergedAreas(), tab.firstRowLabels(),
                        tab.firstRowIsTitle(), places(tab.firstBodyRow(), tab.rows(), tab.embeddedFilePlaces()),
                        places(tab.firstBodyRow(), tab.rows(), tab.unplacedBoxPlaces()),
                        tab.chartsLeftOut())).toList());
    }

    private static List<SheetImportPlaceView> places(int firstBodyRow, int sheetRows, List<RawSheet.Place> places) {
        return places.stream().map(place -> new SheetImportPlaceView(place.row() + 1,
                SheetImportBuilder.letters(place.column()),
                SheetImportBuilder.Report.sheetRow(place, firstBodyRow, sheetRows))).toList();
    }

    private static ApiException refusal(ImportRefusal e) {
        return switch (e.kind()) {
            case TOO_LARGE -> new ApiException(ErrorCode.PAYLOAD_TOO_LARGE, e.words());
            case BUSY -> ApiException.rateLimited(2);
            default -> ApiException.validation("file", e.words());
        };
    }

    @GetMapping(VERSIONS + "/{versionNo}")
    @Operation(
            operationId = "getSheetVersion",
            summary = "One version of a sheet with its grid",
            description = "The only call that reads a grid. NOT_FOUND also for a version that does not exist and for "
                    + "a version the caller may not see (a caller who may only read the record sees ACTIVE, "
                    + "SUPERSEDED and RETIRED versions; a draft or a version in review answers like a version that "
                    + "does not exist). " + UNKNOWN)
    ResponseEntity<ApiResponse<SheetVersionView>> get(@PathVariable String ownerObject, @PathVariable UUID ownerId,
            @PathVariable int versionNo) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(ApiResponse.of(versions.get(ownerObject, ownerId, versionNo)));
    }

    @GetMapping(VERSIONS + "/{versionNo}/calculation")
    @Operation(
            operationId = "calculateSheetVersion",
            summary = "The answers of the formulas of one version of a sheet",
            description = "The server calculates every formula of the version from the sheet alone: every input cell "
                    + "is empty, and a sheet where the filler adds all the rows is calculated for one row. The answer "
                    + "of each formula is its kind (number, text, boolean or error) and its value as text; an error "
                    + "is its code, such as #DIV/0!, and is never hidden. Answers are computed when asked and are "
                    + "not stored. The sheets of the template are calculated together, so a formula that reads "
                    + "another sheet has its answer; the sheet parameter names the sheet whose answers are wanted "
                    + "(the first one when it is left out). Who may read it is the rule of getSheetVersion: "
                    + "NOT_FOUND for a version the caller may not see. " + UNKNOWN)
    ResponseEntity<ApiResponse<SheetCalculationView>> calculate(@PathVariable String ownerObject,
            @PathVariable UUID ownerId, @PathVariable int versionNo, @RequestParam(required = false) String sheet) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(ApiResponse.of(versions.calculation(ownerObject, ownerId, versionNo, sheet)));
    }

    @PutMapping(value = VERSIONS + "/{versionNo}/grid", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            operationId = "saveSheetGrid",
            summary = "Save the grid of a draft version",
            description = "The body is the sheet itself (the schema SheetDocument of this document, format version "
                    + "2; a document of the retired format version 1 is refused with format_retired), as JSON, and "
                    + "nothing else; the row version that was read goes in the version parameter. The size is checked "
                    + "before anything is parsed, from the length the client announces and again on the bytes read "
                    + "(so a body without a length is bounded too): PAYLOAD_TOO_LARGE above the limit of the "
                    + "organization. Then the grid is checked in a fixed order and the first stage with a problem "
                    + "answers alone, with every place of that stage under grid: VALIDATION_ERROR. A grid is stored "
                    + "in a canonical form, so the same grid always has the same hash. CONCURRENT_MODIFICATION (409) "
                    + "when the draft has changed since it was read, and nothing changes; CONFLICT for a version "
                    + "that is no longer a draft. FORBIDDEN for a caller who may read the record but not update it. "
                    + "Audited by the number, the size, the hash and counts, never by content. " + UNKNOWN)
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(mediaType = "application/json",
            schema = @Schema(ref = "#/components/schemas/SheetDocument")))
    ApiResponse<SheetVersionSummaryView> save(@PathVariable String ownerObject, @PathVariable UUID ownerId,
            @PathVariable int versionNo, @RequestParam long version, HttpServletRequest request) {
        byte[] grid = readBounded(request);
        return ApiResponse.of(versions.save(ownerObject, ownerId, versionNo, version, grid));
    }

    /**
     * The bytes of the body, at most the size limit: the announced length is checked first by {@link SheetBodyLimit},
     * and here the bytes themselves are counted, so a client that announced less than it sends, or announced nothing
     * (a chunked body), cannot make the server hold more.
     */
    private byte[] readBounded(HttpServletRequest request) {
        return readBounded(request, properties.limits().maxBytes(), false);
    }

    private static byte[] readBounded(HttpServletRequest request, int most, boolean file) {
        try {
            byte[] bytes = request.getInputStream().readNBytes(most + 1);
            if (bytes.length > most) {
                throw file ? fileTooLarge(most) : tooLarge(most);
            }
            return bytes;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static ApiException fileTooLarge(int most) {
        return new ApiException(ErrorCode.PAYLOAD_TOO_LARGE, "The file is larger than the allowed size of " + most
                + " bytes.");
    }

    static ApiException tooLarge(int most) {
        return new ApiException(ErrorCode.PAYLOAD_TOO_LARGE, "The grid is larger than the allowed size of " + most
                + " bytes.");
    }
}
