package app.platform.inspection.internal;

import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionRequest;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionRun;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionRunView;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionView;
import app.platformapi.ApiPageResponse;
import app.platformapi.ApiPaths;
import app.platformapi.ApiResponse;
import app.platformapi.PageRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The saved dataset definitions of the report engine (R1C, ADR-0309). Thin: the rules are in
 * {@link ReportDefinitions}. Answered only on an organization host, for a signed-in member who may read the template.
 * A definition only stores how to ask; running one is the ordinary report question of the person who runs it.
 */
@RestController
@Tag(name = "Reports")
class ReportDefinitionController {

    private static final String PATH = ApiPaths.V1 + "/reports/definitions";
    private static final String APPLICATION = "The application whose records are meant (its API name). It chooses "
            + "among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application "
            + "that does not exist or that the organization does not have.";
    private static final String UNKNOWN = "NOT_FOUND for a template the caller cannot see, a definition that does not "
            + "exist, one of another application and another person's personal definition (all answer alike), and "
            + "for the platform host. ";

    private final ReportDefinitions definitions;
    private final RecordSets sets;

    ReportDefinitionController(ReportDefinitions definitions, RecordSets sets) {
        this.definitions = definitions;
        this.sets = sets;
    }

    @GetMapping(PATH)
    @Operation(
            operationId = "listReportDefinitions",
            summary = "The saved report definitions of a template that the caller sees",
            description = "The shared definitions of the template, then the caller's own personal ones, a page at a "
                    + "time. Each says whether it still passes the stages of a question against the template as it is "
                    + "now and for this caller (status OK or BROKEN, with the reasons), and which of its measures "
                    + "read a label that the Revision in use no longer has. A definition is not a permission: "
                    + "running it counts only what the caller may read. Needs no ability. " + UNKNOWN)
    ApiPageResponse<ReportDefinitionView> list(@RequestParam UUID templateId,
            @RequestParam @Parameter(description = APPLICATION) String application, PageRequest page) {
        return definitions.list(sets.require(application), application, templateId, page);
    }

    @GetMapping(PATH + "/{definitionId}")
    @Operation(
            operationId = "readReportDefinition",
            summary = "One saved report definition",
            description = "The choices, the status for this caller (OK or BROKEN, with the reasons) and the measures "
                    + "whose label the Revision in use no longer has. Needs no ability. " + UNKNOWN)
    ApiResponse<ReportDefinitionView> read(@PathVariable UUID definitionId,
            @RequestParam @Parameter(description = APPLICATION) String application) {
        return ApiResponse.of(definitions.read(sets.require(application), application, definitionId));
    }

    @PostMapping(PATH)
    @Operation(
            operationId = "createReportDefinition",
            summary = "Save a report definition",
            description = "PERSONAL is for the caller only and needs the ability to build reports; SHARED is for "
                    + "everyone who may read the template and needs the ability to share reports as well "
                    + "(FORBIDDEN without them). A label is named by its permanent identifier, never by its name. The "
                    + "definition passes its own shape and then the stages of a question against what the caller may "
                    + "read: VALIDATION_ERROR names each problem by place under definition, with the stable codes "
                    + "under fields.code, and repeats nothing typed. CONFLICT for a name already used among the "
                    + "definitions the caller sees for the template, and at the most definitions allowed. Nothing is "
                    + "run and no value is read. Audited by identifier, scope and counts. " + UNKNOWN)
    ResponseEntity<ApiResponse<ReportDefinitionView>> create(@RequestParam UUID templateId,
            @RequestParam @Parameter(description = APPLICATION) String application,
            @RequestBody ReportDefinitionRequest body) {
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(ApiResponse.of(definitions.create(sets.require(application), application, templateId, body)));
    }

    @PutMapping(PATH + "/{definitionId}")
    @Operation(
            operationId = "updateReportDefinition",
            summary = "Change a saved report definition",
            description = "The request carries the version that was read: CONCURRENT_MODIFICATION (409) when the "
                    + "definition has changed since, and nothing is changed. Needs the ability to build reports; a "
                    + "shared definition (or a change to shared) needs the ability to share reports, whoever made "
                    + "it, and only its maker can make it personal again. The same checks as making one. " + UNKNOWN)
    ApiResponse<ReportDefinitionView> update(@PathVariable UUID definitionId,
            @RequestParam @Parameter(description = APPLICATION) String application,
            @RequestBody ReportDefinitionRequest body) {
        return ApiResponse.of(definitions.update(sets.require(application), application, definitionId, body));
    }

    @DeleteMapping(PATH + "/{definitionId}")
    @Operation(
            operationId = "deleteReportDefinition",
            summary = "Remove a saved report definition",
            description = "The version that was read must be given: CONCURRENT_MODIFICATION (409) when the definition "
                    + "has changed since. The same rights as changing it. " + UNKNOWN)
    ResponseEntity<Void> delete(@PathVariable UUID definitionId,
            @RequestParam @Parameter(description = APPLICATION) String application, @RequestParam long version) {
        definitions.delete(sets.require(application), application, definitionId, version);
        return ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL, "no-store").build();
    }

    @PostMapping(PATH + "/{definitionId}/run")
    @Operation(
            operationId = "runReportDefinition",
            summary = "Run a saved report definition",
            description = "Gives the table the definition's choices ask for, exactly as the same question written out "
                    + "to the report endpoint would, counted only over the fill-ins the caller may read. The body may "
                    + "replace the conditions (condition by condition) and the grouping for this run, and carries "
                    + "the page and the place to continue from. A definition that no longer passes the stages is "
                    + "refused with VALIDATION_ERROR in the words of the definition and is never run. missingLabels "
                    + "lists the measures whose label the Revision in use no longer has: their values are still "
                    + "counted, and a screen says so. A post, because the question does not belong in an address. "
                    + "Needs no ability. " + UNKNOWN)
    ApiResponse<ReportDefinitionRunView> run(@PathVariable UUID definitionId,
            @RequestParam @Parameter(description = APPLICATION) String application,
            @RequestBody(required = false) ReportDefinitionRun body) {
        return ApiResponse.of(definitions.run(sets.require(application), application, definitionId, body));
    }
}
