package app.platform.integration.internal;

import app.platform.integration.internal.EgressClient.Answer;
import app.platform.integration.internal.EndpointRules.Endpoint;
import app.platform.observability.ErrorReport;
import app.platform.observability.ErrorTracker;
import app.platform.sharedkernel.TenantId;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.stereotype.Component;

/**
 * Makes the one call to the organization's page service, or its test (CP1, ADR-0323): signs the exact body with every
 * secret that signs, sets the three headers the service reads, and calls the address through {@link EgressClient}, so
 * every
 * rule of an outside address applies unchanged: https only, every address the name resolves to public, the socket
 * opened to
 * the address that was checked, no redirect followed, one deadline that includes the name lookup. The body of the
 * answer is
 * read up to a bound and handed back to the caller to judge; no header of the answer is handed back at all.
 *
 * <p>The signing is the webhooks': {@link WebhookSigner} holds the secrets (it is the one class that reveals a signing
 * secret) and {@link WebhookSignatures} makes the {@code v1=<hex>} signature over {@code <timestamp>.<body>}. The time
 * signed is the time inside the message, so a message and its signature cannot be mixed. It holds no transaction and no
 * row, and nothing here logs an address, a header, a signature or a body.
 *
 * <p>Headers: {@code Platform-Call-Id}, {@code Platform-Timestamp} (whole seconds, also signed) and
 * {@code Platform-Signature} (one {@code v1=<hex>} for each secret that signs).
 */
@Component
class PageServiceCaller {

    /**
     * What to send.
     *
     * @param tenant the organization, whose scope holds the secrets
     * @param service the service whose secrets sign
     * @param secrets the numbers of the secrets that sign: the current one and, while it overlaps, the previous one
     * @param endpoint the checked address
     * @param path the path below the address, starting with a slash; empty for a test, which goes to the address itself
     * @param call the call identifier
     * @param time the time inside the message, which is signed
     * @param body the exact body that is signed and sent
     */
    record Request(TenantId tenant, UUID service, List<Integer> secrets, Endpoint endpoint, String path, UUID call,
            Instant time, byte[] body) {

        Request {
            secrets = List.copyOf(secrets);
        }

        /** Prints identifiers only: the endpoint is an address and the body is a message. */
        @Override
        public String toString() {
            return "Request[" + call + "]";
        }
    }

    private final WebhookSigner signer;
    private final EgressClient egress;
    private final PageServiceProperties properties;
    private final ErrorTracker tracker;
    private final ExecutorService calls = Executors.newVirtualThreadPerTaskExecutor();

    PageServiceCaller(WebhookSigner signer, EgressClient egress, PageServiceProperties properties,
            ErrorTracker tracker) {
        this.signer = signer;
        this.egress = egress;
        this.properties = properties;
        this.tracker = tracker;
    }

    /** Signs and sends. A failure of signing is an answer with its reason, and nothing is sent unsigned. */
    Answer send(Request request) {
        long timestamp = request.time().getEpochSecond();
        WebhookSigner.Signed signed = signer.sign(request.tenant(), request.service(), request.secrets(), timestamp,
                request.body());
        if (signed.failure() != null) {
            return Answer.failed(signed.failure());
        }
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Platform-Call-Id", request.call().toString());
        headers.put("Platform-Timestamp", Long.toString(timestamp));
        headers.put("Platform-Signature", signed.header());
        String path = request.path().isEmpty() && request.endpoint().basePath().isEmpty() ? "/" : request.path();
        EgressClient.Call call = new EgressClient.Call(request.endpoint(), "POST", path, null, "application/json",
                request.body(), properties.deadline(), properties.maxResponseBytes(), headers, false);
        return bounded(call);
    }

    /** One deadline for the whole exchange, enforced here as well as inside the client. */
    private Answer bounded(EgressClient.Call call) {
        Future<Answer> pending = calls.submit(() -> egress.call(call));
        try {
            return pending.get(properties.deadline().toMillis() + 1000, TimeUnit.MILLISECONDS);
        } catch (TimeoutException tooSlow) {
            pending.cancel(true);
            return Answer.failed(TestReason.TIMED_OUT);
        } catch (InterruptedException interrupted) {
            pending.cancel(true);
            Thread.currentThread().interrupt();
            return Answer.failed(TestReason.UNEXPECTED);
        } catch (ExecutionException failed) {
            tracker.track(ErrorReport.current(new ConnectionTesting.IntegrationFailure(failed.getCause()), "POST",
                    "/integration/page-service"));
            return Answer.failed(TestReason.UNEXPECTED);
        }
    }

    @PreDestroy
    void close() {
        calls.shutdownNow();
    }
}
