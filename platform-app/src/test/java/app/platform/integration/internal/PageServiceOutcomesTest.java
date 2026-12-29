package app.platform.integration.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.integration.internal.EgressClient.Answer;
import app.platform.integration.internal.PageServiceOutcomes.Outcome;
import app.platform.integration.internal.RetryPolicy.Health;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Which answer is handed back and which is a failure, and what each shows about the service (CP1, ADR-0323). */
class PageServiceOutcomesTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private static Answer answer(int status, String type, String body) {
        return new Answer(null, status, body.getBytes(StandardCharsets.UTF_8), null, type);
    }

    @Test
    void aSuccessAndARefusalWithJsonAreHandedBackAndShowTheServiceIsAlive() {
        for (int status : new int[] {200, 201, 202, 400, 404, 409, 422}) {
            Outcome outcome = PageServiceOutcomes.classify(MAPPER, answer(status, "application/json", "{\"a\":1}"));

            assertThat(outcome.answered()).as(String.valueOf(status)).isTrue();
            assertThat(outcome.status()).isEqualTo(status);
            assertThat(outcome.health()).isEqualTo(Health.ALIVE);
        }
    }

    @Test
    void anyJsonMediaTypeIsAcceptedAndNothingElseIs() {
        for (String type : new String[] {"application/json", "application/problem+json", "application/vnd.x+json"}) {
            assertThat(PageServiceOutcomes.classify(MAPPER, answer(200, type, "{}")).answered()).as(type).isTrue();
        }
        for (String type : new String[] {null, "text/html", "text/plain", "application/xml", "application/jsonx"}) {
            Outcome outcome = PageServiceOutcomes.classify(MAPPER, answer(200, type, "{}"));
            assertThat(outcome.reason()).as(String.valueOf(type)).isEqualTo(PageServiceReason.ANSWER_NOT_JSON);
            assertThat(outcome.health()).isEqualTo(Health.UNHEALTHY);
        }
    }

    @Test
    void aBodyThatIsNotJsonIsAFailureWhateverItsMediaTypeSays() {
        Outcome outcome = PageServiceOutcomes.classify(MAPPER, answer(200, "application/json", "<html>"));

        assertThat(outcome.reason()).isEqualTo(PageServiceReason.ANSWER_NOT_JSON);
    }

    @Test
    void onlyA204MaySayNothing() {
        assertThat(PageServiceOutcomes.classify(MAPPER, answer(204, null, "")).answered()).isTrue();
        assertThat(PageServiceOutcomes.classify(MAPPER, answer(200, "application/json", "")).reason())
                .isEqualTo(PageServiceReason.ANSWER_NOT_JSON);
    }

    @Test
    void aRedirectAServerErrorATooBusyAnswerAndAnUnknownStatusAreFailuresThatShowTheServiceIsUnwell() {
        assertThat(PageServiceOutcomes.classify(MAPPER, answer(302, null, "")).reason())
                .isEqualTo(PageServiceReason.REDIRECTED);
        assertThat(PageServiceOutcomes.classify(MAPPER, answer(301, "application/json", "{}")).reason())
                .isEqualTo(PageServiceReason.REDIRECTED);
        assertThat(PageServiceOutcomes.classify(MAPPER, answer(500, "application/json", "{}")).reason())
                .isEqualTo(PageServiceReason.SERVICE_FAILED);
        assertThat(PageServiceOutcomes.classify(MAPPER, answer(503, "application/json", "{}")).reason())
                .isEqualTo(PageServiceReason.SERVICE_FAILED);
        assertThat(PageServiceOutcomes.classify(MAPPER, answer(429, "application/json", "{}")).reason())
                .isEqualTo(PageServiceReason.SERVICE_BUSY);
        assertThat(PageServiceOutcomes.classify(MAPPER, answer(100, null, "")).reason())
                .isEqualTo(PageServiceReason.CONNECTION_BROKEN);
        for (int status : new int[] {302, 500, 503, 429}) {
            assertThat(PageServiceOutcomes.classify(MAPPER, answer(status, null, "")).health())
                    .isEqualTo(Health.UNHEALTHY);
        }
    }

    @Test
    void everyFailureOfTheNetworkLayerHasAStableReasonAndOurOwnFailuresShowNothingAboutTheService() {
        for (TestReason failure : new TestReason[] {TestReason.ADDRESS_NOT_ALLOWED, TestReason.NAME_NOT_FOUND,
                TestReason.CONNECT_FAILED, TestReason.TLS_FAILED, TestReason.TIMED_OUT, TestReason.RESPONSE_INVALID,
                TestReason.RESPONSE_TOO_LARGE, TestReason.REDIRECT_REFUSED}) {
            Outcome outcome = PageServiceOutcomes.classify(MAPPER, Answer.failed(failure));
            assertThat(outcome.reason()).as(failure.key()).isNotNull();
            assertThat(outcome.health()).isEqualTo(Health.UNHEALTHY);
        }
        for (TestReason failure : new TestReason[] {TestReason.CREDENTIAL_MISSING,
                TestReason.CREDENTIAL_STORE_UNAVAILABLE, TestReason.UNEXPECTED}) {
            assertThat(PageServiceOutcomes.classify(MAPPER, Answer.failed(failure)).health())
                    .as(failure.key()).isEqualTo(Health.NEUTRAL);
        }
    }

    @Test
    void aFailureAfterTheCallWasSentSaysItDoesNotKnowWhetherTheWorkWasDone() {
        for (PageServiceReason reason : PageServiceReason.values()) {
            if (reason.maybeDone()) {
                assertThat(reason.words()).contains("We do not know whether it did what was asked.");
            } else {
                assertThat(reason.words()).doesNotContain("We do not know");
            }
        }
        assertThat(PageServiceReason.TIMED_OUT.maybeDone()).isTrue();
        assertThat(PageServiceReason.CONNECT_FAILED.maybeDone()).isFalse();
    }

    @Test
    void everyReasonKeyHasTheShapeTheDatabaseChecks() {
        for (PageServiceReason reason : PageServiceReason.values()) {
            assertThat(reason.key()).matches("[a-z_]{1,40}");
            assertThat(PageServiceReason.ofKey(reason.key())).isSameAs(reason);
        }
        assertThat(PageServiceReason.ofKey("no_such")).isNull();
    }
}
