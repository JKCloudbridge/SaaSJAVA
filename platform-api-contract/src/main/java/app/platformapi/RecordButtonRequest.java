package app.platformapi;

import jakarta.validation.constraints.Size;

/**
 * Pressing a button of a record (AP2, ADR-0334).
 *
 * @param reason the reason, for a button that asks for one
 */
public record RecordButtonRequest(@Size(max = 255) String reason) {

    @Override
    public String toString() {
        return "RecordButtonRequest[redacted]";
    }
}
