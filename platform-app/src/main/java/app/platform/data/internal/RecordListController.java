package app.platform.data.internal;

import app.platform.data.RecordListSupport;
import app.platform.data.Records;
import app.platform.metadata.FieldConfiguration.ReferenceConfiguration;
import app.platform.metadata.Metadata;
import app.platform.security.ObjectAction;
import app.platformapi.ApiException;
import app.platformapi.ApiPaths;
import app.platformapi.ApiResponse;
import app.platformapi.RecordListResultView;
import app.platformapi.RecordListView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** The buttons and warnings of the rows kept on a record (AP2, ADR-0333). */
@RestController
@Tag(name = "Records")
class RecordListController {

    private static final String LIST = ApiPaths.OBJECTS + "/{objectApiName}/records/{id}/lists/{rows}";
    private static final String UNKNOWN = "NOT_FOUND for a record or an object of rows the caller cannot read, for an "
            + "object whose rows are not kept on this one and on the platform host (all alike). ";
    private static final String NOT_HERE = "This record keeps no such list.";

    private final RecordGate gate;
    private final Records records;
    private final Metadata metadata;
    private final List<RecordListSupport> support;

    RecordListController(RecordGate gate, Records records, Metadata metadata, List<RecordListSupport> support) {
        this.gate = gate;
        this.records = records;
        this.metadata = metadata;
        this.support = support;
    }

    @GetMapping(LIST)
    @Operation(
            operationId = "getRecordRows",
            summary = "The buttons and warnings of the rows kept on a record",
            description = "Nothing is offered and nothing warned about for an object that adds none. " + UNKNOWN)
    ApiResponse<RecordListView> describe(@PathVariable String objectApiName, @PathVariable UUID id,
            @PathVariable String rows) {
        return ApiResponse.of(of(objectApiName, id, rows).map(found -> found.describe(id))
                .orElse(new RecordListView(List.of(), List.of())));
    }

    @PostMapping(LIST + "/actions/{key}")
    @Operation(
            operationId = "runRecordRowsAction",
            summary = "Press a button of the rows kept on a record",
            description = "Every row it makes is written as the caller, who is judged as for any record. NOT_FOUND "
                    + "for a button that is not offered; CONFLICT with fixed words when it cannot be done. " + UNKNOWN)
    ApiResponse<RecordListResultView> run(@PathVariable String objectApiName, @PathVariable UUID id,
            @PathVariable String rows, @PathVariable String key) {
        RecordListSupport found = of(objectApiName, id, rows).filter(one -> one.offers(key, id))
                .orElseThrow(() -> ApiException.notFound(NOT_HERE));
        return ApiResponse.of(found.run(key, id));
    }

    /** What the rows' module adds, for a caller who may read the record and rows that are kept on it. */
    private Optional<RecordListSupport> of(String objectApiName, UUID id, String rows) {
        records.get(objectApiName, id);
        gate.pass(rows, ObjectAction.READ);
        boolean kept = metadata.object(rows).flatMap(object -> object.behaviour().screens().rowEditing()
                .flatMap(editing -> object.field(editing.link()))
                .map(field -> (ReferenceConfiguration) field.configuration())
                .filter(link -> link.pointsTo(objectApiName)))
                .isPresent();
        if (!kept) {
            throw ApiException.notFound(NOT_HERE);
        }
        return support.stream().filter(one -> one.object().equals(rows)).findFirst();
    }
}
