package app.platformapi;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Asks which fields of an object a step of the process being written may open (AP4, ADR-0335). The text is typed by a
 * person, so the record never prints.
 *
 * @param entryCriteria the entry criteria of the draft, or null; criteria that are not valid are ignored here
 * @param approverFields the user fields the approver rules of the draft name
 */
public record ApprovalOpenFieldsRequest(@Size(max = 4000) String entryCriteria,
        @Size(max = 200) List<@NotNull @Size(max = 60) String> approverFields) {

    /** Copies the list; a missing list is empty. */
    public ApprovalOpenFieldsRequest {
        approverFields = approverFields == null ? List.of() : List.copyOf(approverFields);
    }

    @Override
    public String toString() {
        return "ApprovalOpenFieldsRequest[redacted]";
    }
}
