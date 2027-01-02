package app.platformapi;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * One field a step lets its approver fill in while the record waits (AP4, ADR-0335).
 *
 * @param field the field
 * @param requiredToApprove whether the field must hold a value before the step can be approved; left out means false
 */
public record ApprovalOpenFieldSpec(@NotBlank @Size(max = 60) String field, Boolean requiredToApprove) {

    /** Reads a missing flag as false. */
    public ApprovalOpenFieldSpec {
        requiredToApprove = Boolean.TRUE.equals(requiredToApprove);
    }
}
