package app.platform.inspection.internal;

import app.platform.inspection.internal.ApprovalReportViews.ApprovalReportDatasetView;
import app.platform.inspection.internal.ApprovalReportViews.ApprovalReportRequest;
import app.platform.inspection.internal.ApprovalReportViews.ApprovalReportResultView;
import app.platform.inspection.internal.ApprovalReportViews.ReportDatasetEntryView;
import app.platform.inspection.internal.SystemReportViews.SystemReportDatasetView;
import app.platformapi.ApiPaths;
import app.platformapi.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The endpoints of the approval dataset and of the registry of datasets (R1D, ADR-0313). Thin: the rules are in
 * {@link ReportApprovals}, {@link ReportDatasets} and the approval module. Organization hosts only, a signed-in member,
 * no new ability: every number counts only the requests the caller may already see.
 */
@RestController
@Tag(name = "Reports")
class ReportApprovalController {

    private static final String APPLICATION = "The application whose records are meant (its API name). It chooses "
            + "among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application "
            + "that does not exist or that the organization does not have.";

    private final ReportApprovals approvals;
    private final ReportDatasets datasets;
    private final RecordSets sets;

    ReportApprovalController(ReportApprovals approvals, ReportDatasets datasets, RecordSets sets) {
        this.approvals = approvals;
        this.datasets = datasets;
        this.sets = sets;
    }

    @GetMapping(ApiPaths.V1 + "/reports/datasets")
    @Operation(
            operationId = "reportDatasets",
            summary = "The datasets a report can be built on: one for the values of a template's labels, one for "
                    + "each object the caller may read, the approval requests and the system tables",
            description = "The closed registry of dataset kinds, each with where its description is read and where "
                    + "its questions are asked, so a screen that builds a report holds no list. It decides no "
                    + "access: each endpoint it points at does. NOT_FOUND for the platform host and an application "
                    + "the organization does not have. Needs no ability.")
    ApiResponse<List<ReportDatasetEntryView>> list(@RequestParam @Parameter(description = APPLICATION)
            String application) {
        return ApiResponse.of(datasets.describe(sets.reporting(application)));
    }

    @GetMapping(ApiPaths.V1 + "/reports/system/{dataset}/dataset")
    @Operation(
            operationId = "reportSystemDataset",
            summary = "What a system dataset offers a report: its tables, in words, and the columns each has",
            description = "A system dataset is a set of tables the platform works out itself of the records the caller "
                    + "may read (the plant comparison, the Quality page). A report built on one names a table and "
                    + "draws it; what a person sees of it is decided at every run, exactly as on the page the table "
                    + "came from, so this answer is the same for everyone. NOT_FOUND for the platform host, an "
                    + "application the organization does not have, a dataset the application has not and a name that "
                    + "is not one, in the same words. Needs no ability.")
    ApiResponse<SystemReportDatasetView> system(@PathVariable String dataset,
            @RequestParam @Parameter(description = APPLICATION) String application) {
        return ApiResponse.of(datasets.system(sets.require(application), dataset));
    }

    @GetMapping(ApiPaths.V1 + "/reports/approvals/dataset")
    @Operation(
            operationId = "reportApprovalDataset",
            summary = "What the approval requests offer a report: what to group by and what to total",
            description = "The closed lists of keys (process, status, the step a request waits at, why nobody can "
                    + "decide, the month sent, the month decided) and totals (requests, records, average and most "
                    + "days waiting, average days to decide), the states and the bounds. The same for everyone: what "
                    + "a person may see is decided when a question is asked. NOT_FOUND for the platform host and an "
                    + "application the organization does not have. Needs no ability.")
    ApiResponse<ApprovalReportDatasetView> dataset(@RequestParam @Parameter(description = APPLICATION)
            String application) {
        sets.require(application);
        return ApiResponse.of(approvals.describe());
    }

    @PostMapping(ApiPaths.V1 + "/reports/approvals/{object}/query")
    @Operation(
            operationId = "reportApprovalQuery",
            summary = "Counts and averages the approval requests of an object by group",
            description = "A closed question over the requests of the records of one object: up to three keys, at "
                    + "least one total and optionally the states wanted. A request is counted only for the person "
                    + "who submitted it, who holds a task of it, or who may view every approval and can read the "
                    + "record: the approval module's own rule, the same as the inbox shows. An approval grants no "
                    + "access to a record, so no count names or reveals one. For the objects several applications "
                    + "share, only requests whose record the caller can read and that belongs to the application "
                    + "are counted. A number is text; a group with no value for a total has none (null), never a "
                    + "zero. VALIDATION_ERROR names each problem by place and its stable code under fields.code; "
                    + "nothing typed is repeated. An object with no request the caller may see answers with no "
                    + "groups, alike for an object that does not exist. Needs no ability. Nothing typed is logged "
                    + "or audited.")
    ApiResponse<ApprovalReportResultView> query(@PathVariable String object,
            @RequestParam @Parameter(description = APPLICATION) String application,
            @RequestBody(required = false) ApprovalReportRequest request) {
        return ApiResponse.of(approvals.run(sets.require(application), object, request));
    }
}
