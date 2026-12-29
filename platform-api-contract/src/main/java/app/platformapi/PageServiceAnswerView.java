package app.platformapi;

import jakarta.validation.constraints.NotNull;

/**
 * What the organization's service answered, handed back as data (CP1, ADR-0323): the status it gave and the JSON of its
 * answer. No header, cookie or address of the service ever reaches the browser. A failure is not this: it is an error
 * with a stable reason in the platform's words.
 *
 * @param status the status the service gave: 200 to 299, or 400 to 499 (its own refusal of the request)
 * @param answer the JSON the service answered, or null when it sent none (a 204)
 * @param requestId the identifier of the page's request, as sent to the service
 * @param callId the identifier the platform gave the call, as sent to the service
 */
public record PageServiceAnswerView(int status, Object answer, @NotNull String requestId, @NotNull String callId) {

    /** Prints nothing: the answer is the organization's own data. */
    @Override
    public String toString() {
        return "PageServiceAnswerView[redacted]";
    }
}
