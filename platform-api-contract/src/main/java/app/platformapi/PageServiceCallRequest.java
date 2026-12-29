package app.platformapi;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * The one call a custom page's script makes to the organization's page service (CP1, ADR-0323). The page that makes
 * it is
 * never named here: the platform reads it from the access token the call arrives with.
 *
 * @param path a short path below the service's address, for example {@code /quotes/calculate}: letters, digits, dash,
 *        underscore, dot and slash only, no empty or dotted segment, no query
 * @param input any JSON the page wants to send (an object, a list, a text, a number, true, false or null); the signed
 *        message that holds it is limited in size
 * @param requestId an identifier of the page's own for this call, shown back in the answer and sent to the service, or
 *        null to have one made
 */
public record PageServiceCallRequest(@NotBlank @Size(max = 500) String path, Object input,
        @Size(max = 64) String requestId) {

    /** Prints nothing: the path and the input belong to the organization and must not reach a log. */
    @Override
    public String toString() {
        return "PageServiceCallRequest[redacted]";
    }
}
