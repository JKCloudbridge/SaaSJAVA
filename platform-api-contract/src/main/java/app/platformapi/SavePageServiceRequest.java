package app.platformapi;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Registers the page service (the first save, version 0) or changes its address (CP1, ADR-0323). The address is
 * checked on
 * the server; a change is accepted only while the service is switched off and makes the last test void.
 *
 * @param address the https address to send calls to
 * @param version the version read, 0 for a new service
 */
public record SavePageServiceRequest(@NotBlank @Size(max = 2048) String address, long version) {

    /** Prints nothing typed: the address belongs to the organization. */
    @Override
    public String toString() {
        return "SavePageServiceRequest[redacted]";
    }
}
