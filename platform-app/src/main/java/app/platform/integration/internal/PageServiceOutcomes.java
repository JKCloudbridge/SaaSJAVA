package app.platform.integration.internal;

import app.platform.integration.internal.EgressClient.Answer;
import app.platform.integration.internal.RetryPolicy.Health;
import java.util.Locale;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Turns what the network layer gave for a call into one of two things (CP1, ADR-0323): an answer to hand back to the
 * page,
 * or a stable reason, together with what it shows about the service for the circuit breaker. Pure; it classifies from
 * the
 * kind of failure, the status number, the media type and whether the body is JSON, and never from a word the service
 * said.
 *
 * <p>Handed back as data: a status from 200 to 299 or from 400 to 499 (except 429) with a body that is JSON, or no
 * body at
 * all for a 204. Everything else is a failure: a redirect, a status of the 500s, a 429, any other status, a body that
 * is not
 * declared and written as JSON, a body over the bound. A service that answers 400 is alive: its refusal is the page's
 * to read.
 */
final class PageServiceOutcomes {

    /**
     * The classification.
     *
     * @param reason why there is no answer, or null when there is one
     * @param health what it shows about the service
     * @param status the status of the answer, 0 when there is none
     * @param answer the JSON of the answer, or null when there is none or the service sent no body
     */
    record Outcome(PageServiceReason reason, Health health, int status, JsonNode answer) {

        boolean answered() {
            return reason == null;
        }
    }

    private PageServiceOutcomes() {
    }

    static Outcome classify(JsonMapper mapper, Answer answer) {
        if (answer.failure() != null) {
            return failure(answer.failure());
        }
        int status = answer.status();
        if (status >= 300 && status < 400) {
            return new Outcome(PageServiceReason.REDIRECTED, Health.UNHEALTHY, status, null);
        }
        if (status == 429) {
            return new Outcome(PageServiceReason.SERVICE_BUSY, Health.UNHEALTHY, status, null);
        }
        if (status >= 500) {
            return new Outcome(PageServiceReason.SERVICE_FAILED, Health.UNHEALTHY, status, null);
        }
        boolean successOrRefusal = (status >= 200 && status < 300) || (status >= 400 && status < 500);
        if (!successOrRefusal) {
            return new Outcome(PageServiceReason.CONNECTION_BROKEN, Health.UNHEALTHY, status, null);
        }
        if (answer.body().length == 0) {
            // Only a 204 may say nothing; any other status with no JSON is not an answer.
            return status == 204 ? new Outcome(null, Health.ALIVE, status, null)
                    : new Outcome(PageServiceReason.ANSWER_NOT_JSON, Health.UNHEALTHY, status, null);
        }
        if (!isJson(answer.contentType())) {
            return new Outcome(PageServiceReason.ANSWER_NOT_JSON, Health.UNHEALTHY, status, null);
        }
        JsonNode json = PageServiceMessage.parse(mapper, answer.body());
        if (json == null) {
            return new Outcome(PageServiceReason.ANSWER_NOT_JSON, Health.UNHEALTHY, status, null);
        }
        return new Outcome(null, Health.ALIVE, status, json);
    }

    /** Whether a media type is JSON: {@code application/json} or a {@code +json} type. */
    static boolean isJson(String contentType) {
        if (contentType == null) {
            return false;
        }
        String type = contentType.toLowerCase(Locale.ROOT);
        return type.equals("application/json") || (type.startsWith("application/") && type.endsWith("+json"));
    }

    private static Outcome failure(TestReason reason) {
        return switch (reason) {
            case ADDRESS_NOT_ALLOWED -> new Outcome(PageServiceReason.ADDRESS_NOT_ALLOWED, Health.UNHEALTHY, 0, null);
            case NAME_NOT_FOUND -> new Outcome(PageServiceReason.NAME_NOT_FOUND, Health.UNHEALTHY, 0, null);
            case CONNECT_FAILED -> new Outcome(PageServiceReason.CONNECT_FAILED, Health.UNHEALTHY, 0, null);
            case TLS_FAILED -> new Outcome(PageServiceReason.TLS_FAILED, Health.UNHEALTHY, 0, null);
            case TIMED_OUT -> new Outcome(PageServiceReason.TIMED_OUT, Health.UNHEALTHY, 0, null);
            case RESPONSE_INVALID -> new Outcome(PageServiceReason.CONNECTION_BROKEN, Health.UNHEALTHY, 0, null);
            case RESPONSE_TOO_LARGE -> new Outcome(PageServiceReason.ANSWER_TOO_LARGE, Health.UNHEALTHY, 0, null);
            case REDIRECT_REFUSED -> new Outcome(PageServiceReason.REDIRECTED, Health.UNHEALTHY, 0, null);
            case CREDENTIAL_MISSING, CREDENTIAL_UNUSABLE, CREDENTIAL_STORE_UNAVAILABLE ->
                    new Outcome(PageServiceReason.CREDENTIAL_UNAVAILABLE, Health.NEUTRAL, 0, null);
            default -> new Outcome(PageServiceReason.UNEXPECTED, Health.NEUTRAL, 0, null);
        };
    }
}
