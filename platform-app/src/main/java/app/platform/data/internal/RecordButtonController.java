package app.platform.data.internal;

import app.platform.data.DataRecord;
import app.platform.data.RecordButtons;
import app.platform.data.Records;
import app.platformapi.ApiException;
import app.platformapi.ApiPaths;
import app.platformapi.ApiResponse;
import app.platformapi.RecordButtonRequest;
import app.platformapi.RecordButtonResultView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Pressing a button a module puts on a record (AP2, ADR-0334). */
@RestController
@Tag(name = "Records")
class RecordButtonController {

    private final Records records;
    private final List<RecordButtons> buttons;

    RecordButtonController(Records records, List<RecordButtons> buttons) {
        this.records = records;
        this.buttons = buttons;
    }

    @PostMapping(ApiPaths.OBJECTS + "/{objectApiName}/records/{id}/buttons/{key}")
    @Operation(
            operationId = "pressRecordButton",
            summary = "Press a button of a record",
            description = "NOT_FOUND for a record the caller cannot read, for a button that is not offered to them on "
                    + "it and on the platform host (all alike). CONFLICT with words saying what is missing when it "
                    + "cannot be done yet.")
    ApiResponse<RecordButtonResultView> press(@PathVariable String objectApiName, @PathVariable UUID id,
            @PathVariable String key, @Valid @RequestBody RecordButtonRequest body) {
        DataRecord record = records.get(objectApiName, id);
        RecordButtons found = buttons.stream().filter(one -> one.object().equals(objectApiName))
                .filter(one -> one.offered(record).stream().anyMatch(button -> button.key().equals(key))).findFirst()
                .orElseThrow(() -> ApiException.notFound("This record offers no such button."));
        // Each form is called on the module itself, so that its transaction holds (a default that calls the other form
        // would pass by it).
        List<String> notes = body.value() == null ? found.press(key, id, body.reason())
                : found.press(key, id, body.reason(), body.value());
        return ApiResponse.of(new RecordButtonResultView(notes));
    }
}
