package app.platform.inspection.internal;

import app.platform.inspection.internal.ObjectReportViews.ObjectReportDatasetView;
import app.platform.inspection.internal.ObjectReportViews.ObjectReportRequest;
import app.platform.inspection.internal.ObjectReportViews.ObjectReportResultView;
import app.platformapi.ApiPaths;
import app.platformapi.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The endpoints of the object datasets (R1D, ADR-0312): what an object offers a report, and the counts and totals of a
 * closed grouping question. Thin: the rules are in {@link ReportObjects} and the record store. Answered only on an
 * organization host, for a signed-in member. Viewing needs no ability, because every number is counted over the records
 * the caller may already read.
 */
@RestController
@Tag(name = "Reports")
class ReportObjectController {

    private static final String APPLICATION = "The application whose records are meant (its API name). It chooses "
            + "among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application "
            + "that does not exist or that the organization does not have. For the objects several applications "
            + "share (templates, fill-ins, change requests) the answer counts only the records of this application.";

    private final ReportObjects objects;
    private final RecordSets sets;

    ReportObjectController(ReportObjects objects, RecordSets sets) {
        this.objects = objects;
        this.sets = sets;
    }

    @GetMapping(ApiPaths.V1 + "/reports/objects/{object}/dataset")
    @Operation(
            operationId = "reportObjectDataset",
            summary = "What an object offers a report: its fields, with the role each plays",
            description = "The fields of the object the caller may read, each with its type, a role by the type "
                    + "(DIMENSION to group by, MEASURE for a number to total, NONE for a field no report can use), "
                    + "the comparisons a condition on it accepts, the grains of a day or a time and the ways of "
                    + "totalling it is offered for, and the bounds of a question. A field the caller may not read is "
                    + "not offered. NOT_FOUND, in the same words, for an object that does not exist, one the caller "
                    + "may not read, one a platform module owns, the platform host and an application the "
                    + "organization does not have. Needs no ability.")
    ApiResponse<ObjectReportDatasetView> dataset(@PathVariable String object,
            @RequestParam @Parameter(description = APPLICATION) String application) {
        return ApiResponse.of(objects.describe(sets.reporting(application), object));
    }

    @PostMapping(ApiPaths.V1 + "/reports/objects/{object}/query")
    @Operation(
            operationId = "reportObjectQuery",
            summary = "Counts and totals the records of an object by group",
            description = "A closed question: one to three keys (a field, a day or a time optionally cut by day, "
                    + "month or year), one to eight totals (COUNT, SUM, AVERAGE, SMALLEST, LARGEST, COUNT_DISTINCT), "
                    + "the filter of a list of records, an order of up to three terms and a page. Every number is "
                    + "counted only over the records the caller may read, by the statement the lists use. A post, "
                    + "because the question does not belong in an address. A number is text, the digits as kept; a "
                    + "group with no value for a total has none (null), never a zero; a group with no records does "
                    + "not exist; the group with no value comes last. A question that reached the bound of one "
                    + "question says atLeast and gives no cursor. VALIDATION_ERROR names each problem by place and "
                    + "its stable code under fields.code; nothing typed is repeated. An object with too many "
                    + "records to read whole without an index is refused with the fields to flag. NOT_FOUND as for "
                    + "the dataset. Needs no ability. No field, filter value, cursor or number is logged or "
                    + "audited.")
    ApiResponse<ObjectReportResultView> query(@PathVariable String object,
            @RequestParam @Parameter(description = APPLICATION) String application,
            @RequestBody(required = false) ObjectReportRequest request) {
        return ApiResponse.of(objects.run(sets.reporting(application), object, request));
    }
}
