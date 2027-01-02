package app.platform.inspection.internal;

import app.platform.inspection.internal.RecordFillViews.RecordFillHandOverRequest;
import app.platform.inspection.internal.RecordFillViews.RecordFillHomeView;
import app.platform.inspection.internal.RecordFillViews.RecordFillView;
import app.platformapi.ApiPaths;
import app.platformapi.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The fill-in tabs of a record (AP2, ADR-0333). */
@RestController
@Tag(name = "Fill-ins")
class RecordFillController {

    private static final String TAB = ApiPaths.OBJECTS + "/{objectApiName}/records/{id}/fill-tabs/{tab}";
    private static final String SEES = "NOT_FOUND for a record the caller cannot read, for an object with no such tab "
            + "and on the platform host (all alike). ";
    private static final String ROW = "The line of a tab that has a form for each record below the record.";

    private final RecordFills fills;

    RecordFillController(RecordFills fills) {
        this.fills = fills;
    }

    @GetMapping(TAB)
    @Operation(
            operationId = "getRecordFillTab",
            summary = "What a fill-in tab of a record shows",
            description = "state: NO_FORM, CAN_START, NOT_STARTED, STARTED or LIST, with the reason in words. "
                    + "fillId is given only when the caller may read the fill-in. handOverTo lists people only for "
                    + "the owner of the record while the fill-in is a draft. A tab with a form for each line answers "
                    + "LIST with its lines and the line to open (landOn) unless row names one. " + SEES)
    ApiResponse<RecordFillView> view(@PathVariable String objectApiName, @PathVariable UUID id,
            @PathVariable String tab, @RequestParam(required = false) @Parameter(description = ROW) UUID row) {
        return ApiResponse.of(fills.view(objectApiName, id, tab, row));
    }

    @PostMapping(TAB + "/start")
    @Operation(
            operationId = "startRecordFill",
            summary = "Start the fill-in of a tab of a record",
            description = "For the person the tab names, who may fill in: a fill-in of the chosen document, published "
                    + "to the record's plant and readable by the caller, pinned to the Revision in use, shared read "
                    + "only with the people of the record. A fill-in that exists is answered as it is, so two starts "
                    + "make one. CONFLICT with fixed words otherwise. " + SEES)
    ApiResponse<RecordFillView> start(@PathVariable String objectApiName, @PathVariable UUID id,
            @PathVariable String tab, @RequestParam(required = false) @Parameter(description = ROW) UUID row) {
        return ApiResponse.of(fills.start(objectApiName, id, tab, row));
    }

    @PostMapping(TAB + "/hand-over")
    @Operation(
            operationId = "handOverRecordFill",
            summary = "Give a draft fill-in of a record to another person",
            description = "For the owner of the record, to a person named on it who may fill in. FORBIDDEN, CONFLICT "
                    + "for a fill-in that is not a draft, VALIDATION_ERROR for a person who cannot be given it. "
                    + "Audited by identifiers. " + SEES)
    ApiResponse<RecordFillView> handOver(@PathVariable String objectApiName, @PathVariable UUID id,
            @PathVariable String tab, @RequestParam(required = false) @Parameter(description = ROW) UUID row,
            @Valid @RequestBody RecordFillHandOverRequest body) {
        return ApiResponse.of(fills.handOver(objectApiName, id, tab, row, body.userId()));
    }

    @GetMapping(ApiPaths.V1 + "/fill-ins/{fillId}/record")
    @Operation(
            operationId = "getFillInRecord",
            summary = "The record a fill-in was started in",
            description = "label and path are null for a fill-in that belongs to no record, and for a caller who may "
                    + "not read the record or the fill-in.")
    ApiResponse<RecordFillHomeView> record(@PathVariable UUID fillId) {
        return ApiResponse.of(fills.homeOf(fillId));
    }
}
