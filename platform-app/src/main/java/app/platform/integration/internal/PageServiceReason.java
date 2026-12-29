package app.platform.integration.internal;

/**
 * The stable keys of why a call to the page service did not give an answer, and the platform's own sentence for each
 * (CP1, ADR-0323). Never a word of the service: the key and the sentence are all that reach the page, the audit trail,
 * the metrics and the screens. The database checks that a stored key has the shape of one.
 *
 * <p>{@code maybeDone} says whether the service may have carried out what was asked before the call failed: a call that
 * never left the platform certainly did not, one that was sent and then went wrong may have.
 */
enum PageServiceReason {

    NOT_SWITCHED_ON("not_switched_on", "No page service is switched on for this organization.", false),
    SWITCHED_OFF_FOR_ALL("kill_switch", "Calls to the page service are stopped on this platform for now.", false),
    PAGE_NOT_ALLOWED("page_not_allowed", "This page may not use the page service.", false),
    PLAN_OFF("plan_off", "The organization's plan does not include the page service.", false),
    PATH_REFUSED("path_refused", "The path is not allowed.", false),
    MESSAGE_TOO_LARGE("request_too_large", "What the page sent is larger than the page service accepts.", false),
    LIMITED("limited", "Too many calls were made. Try again in a moment.", false),
    BUSY("busy", "The page service is busy with other calls. Try again in a moment.", false),
    CIRCUIT_OPEN("unavailable", "The page service kept failing, so the platform is not calling it for a short time.",
            false),
    ADDRESS_NOT_ALLOWED("address_not_allowed", "The address of the page service points to a network the platform does "
            + "not connect to.", false),
    NAME_NOT_FOUND("name_not_found", "The name of the page service could not be found.", false),
    CONNECT_FAILED("connect_failed", "The platform could not connect to the page service.", false),
    TLS_FAILED("tls_failed", "A secure connection to the page service could not be set up.", false),
    CREDENTIAL_UNAVAILABLE("secret_unavailable", "The platform could not sign the call, so nothing was sent.", false),
    TIMED_OUT("timed_out", "The page service did not answer in time.", true),
    CONNECTION_BROKEN("response_invalid", "The page service gave an answer the platform could not read.", true),
    ANSWER_TOO_LARGE("response_too_large", "The page service's answer was larger than the platform accepts.", true),
    REDIRECTED("redirect_refused", "The page service tried to send the platform elsewhere, which it does not do.",
            true),
    SERVICE_FAILED("service_failed", "The page service reported an error.", true),
    SERVICE_BUSY("service_busy", "The page service said it is too busy to answer.", true),
    ANSWER_NOT_JSON("answer_not_json", "The page service did not answer with JSON.", true),
    UNEXPECTED("unexpected", "The call could not be completed.", false);

    private final String key;
    private final String words;
    private final boolean maybeDone;

    PageServiceReason(String key, String words, boolean maybeDone) {
        this.key = key;
        this.words = words;
        this.maybeDone = maybeDone;
    }

    /** The key that is stored and counted. */
    String key() {
        return key;
    }

    /** Whether the service may have done what was asked. */
    boolean maybeDone() {
        return maybeDone;
    }

    /** The platform's own sentence, with the plain warning when the service may have done the work. */
    String words() {
        return maybeDone ? words + " We do not know whether it did what was asked." : words;
    }

    /** The sentence without the warning, for a screen that shows the last failure of the service itself. */
    String plainWords() {
        return words;
    }

    /** The reason with this stored key, or null for one this release does not know. */
    static PageServiceReason ofKey(String key) {
        for (PageServiceReason reason : values()) {
            if (reason.key.equals(key)) {
                return reason;
            }
        }
        return null;
    }
}
