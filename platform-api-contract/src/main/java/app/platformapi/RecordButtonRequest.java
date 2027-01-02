package app.platformapi;

import jakarta.validation.constraints.Size;

/**
 * Pressing a button of a record (AP2, ADR-0334).
 *
 * @param reason the reason, for a button that asks for one
 * @param value the new value, for a button that asks for one of a field (ADR-0337)
 */
public record RecordButtonRequest(@Size(max = 255) String reason, @Size(max = 100) String value) {

    @Override
    public String toString() {
        return "RecordButtonRequest[redacted]";
    }
}
