package app.platformapi;

import jakarta.validation.constraints.NotNull;

/**
 * A field a step may open to its approver (AP4, ADR-0335).
 *
 * @param field the field
 * @param label its label
 */
public record ApprovalOpenFieldChoiceView(@NotNull String field, @NotNull String label) {

    @Override
    public String toString() {
        return "ApprovalOpenFieldChoiceView[" + field + "]";
    }
}
