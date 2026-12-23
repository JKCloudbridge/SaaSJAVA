package app.platform.inspection.internal;

import app.platform.inspection.internal.ReportViews.ReportDatasetView;
import app.platform.inspection.internal.ReportViews.ReportResultView;
import app.platformapi.ApiPaths;
import app.platformapi.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The report engine's endpoints (R1, ADR-0308): what a template offers a report, and the totals or rows of a closed
 * question. Thin: the rules are in {@link ReportEngine}. Answered only on an organization host, for a signed-in member.
 * Viewing needs no ability, because every number is counted over the fill-ins the caller may already read.
 */
@RestController
@Tag(name = "Reports")
class ReportController {

    private static final String APPLICATION = "The application whose records are meant (its API name). It chooses "
            + "among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application "
            + "that does not exist or that the organization does not have.";

    private final ReportEngine engine;
    private final RecordSets sets;

    ReportController(ReportEngine engine, RecordSets sets) {
        this.engine = engine;
        this.sets = sets;
    }

    @GetMapping(ApiPaths.V1 + "/reports/templates/{templateId}/dataset")
    @Operation(
            operationId = "reportTemplateDataset",
            summary = "What a template offers a report: its fields, its labels with their details, the conditions",
            description = "The dimensions, totals and conditions a question may name, the comparisons each takes, the "
                    + "ways of totalling, the labels of the template (a chain of labels that continue each other is "
                    + "one; a label the Revision in use no longer has is marked removed) with their unit, way of "
                    + "totalling and direction, and the statuses counted when none is named (approved only). All of "
                    + "it comes from the server, so no screen holds a list. A field of the fill-in's header the "
                    + "caller may not read is not offered. NOT_FOUND for a template the caller cannot see, for the "
                    + "platform host and for an application the organization does not have; the same words for "
                    + "each. Needs no ability. Nothing typed is logged or audited.")
    ApiResponse<ReportDatasetView> dataset(@PathVariable UUID templateId,
            @RequestParam @Parameter(description = APPLICATION) String application) {
        return ApiResponse.of(engine.describe(sets.require(application), templateId));
    }

    @PostMapping(ApiPaths.V1 + "/reports/templates/{templateId}/query")
    @Operation(
            operationId = "reportTemplateQuery",
            summary = "Totals of the labels of a template's fill-ins by plant, month, label or point, or its values",
            description = "A closed question: TOTALS (dimensions, totals, conditions, at most two order keys) or "
                    + "ROWS (the values one by one in the order of their month). Every number is counted only over "
                    + "the fill-ins the caller may read, by the statement the lists use, and only those with the "
                    + "status asked for (approved when none is named). A post, because the question does not belong "
                    + "in an address. The page is bounded and says whether another follows; a question that reached "
                    + "the bound of one question says atLeast and never cuts in silence. A number is text, the "
                    + "digits as kept; a group with no value for a total has none (null), never a zero. "
                    + "VALIDATION_ERROR names each problem by place and its stable code under fields.code; the "
                    + "first stage that finds problems answers alone and nothing typed is repeated. NOT_FOUND for a "
                    + "template the caller cannot see, an object they cannot read and the platform host. Needs no "
                    + "ability. No filter value, label, plant, month, cursor or number is logged or audited.")
    ApiResponse<ReportResultView> query(@PathVariable UUID templateId,
            @RequestParam @Parameter(description = APPLICATION) String application,
            @RequestBody(required = false) ReportQuery query) {
        return ApiResponse.of(engine.run(sets.require(application), templateId,
                query == null ? new ReportQuery(null, null, null, null, null, null, null) : query));
    }
}
