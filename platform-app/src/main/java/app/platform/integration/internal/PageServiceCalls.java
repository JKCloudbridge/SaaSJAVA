package app.platform.integration.internal;

import app.platform.integration.internal.EgressClient.Answer;
import app.platform.integration.internal.PageServiceStore.Service;
import app.platform.licensing.Entitlements;
import app.platform.sharedkernel.TenantId;
import app.platform.sharedkernel.access.EmbeddedPageCaller;
import app.platform.tenant.TenantContext;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import app.platformapi.PageServiceAnswerView;
import app.platformapi.PageServiceCallRequest;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * The one call a custom page's script makes through the platform to the organization's page service (CP1, ADR-0323).
 * The
 * browser never contacts the outside address: the page asks, and the platform checks, signs, calls and hands back the
 * status
 * and the JSON answer.
 *
 * <p>Three steps, so that waiting holds nothing: a short transaction decides whether the call may be made (who the
 * page is,
 * whether the service is on, whether this page may use it, the limits, the breaker) and counts it; the call, with no
 * transaction and no database connection held, under one deadline; a short transaction records how it ended. A call
 * is never
 * repeated by itself, and one that timed out says that it is not known whether the work was done.
 *
 * <p><strong>Which page calls is read from the token, never from the request</strong> ({@link EmbeddedPageCaller}):
 * the page
 * was checked when the token was issued. A person's own session, a client token and a token with no checked page
 * cannot call.
 * Nothing here logs, audits or counts a path, an input, an answer, an address or a secret: only the stable reason.
 */
@org.springframework.stereotype.Service
class PageServiceCalls {

    /** What the first step decided: either the call may be made, or why it may not. */
    private record Prepared(PageServiceReason refused, Duration retryAfter, TenantId tenant, UUID service, UUID row,
            EndpointRules.Endpoint endpoint, List<Integer> secrets) {

        static Prepared refused(PageServiceReason reason, Duration retryAfter) {
            return new Prepared(reason, retryAfter, null, null, null, null, List.of());
        }
    }

    private final TransactionTemplate transaction;
    private final EmbeddedPageCaller pageCaller;
    private final PageServices services;
    private final PageServiceStore store;
    private final PageServiceGate gate;
    private final PageServiceCallStore calls;
    private final PageServiceCaller caller;
    private final EndpointRules.Policy policy;
    private final PageServiceProperties properties;
    private final Entitlements entitlements;
    private final TenantContexts contexts;
    private final MeterRegistry meters;
    private final Clock clock;
    private final JsonMapper mapper;
    private final Semaphore instance;

    PageServiceCalls(PlatformTransactionManager transactions, EmbeddedPageCaller pageCaller, PageServices services,
            PageServiceStore store, PageServiceGate gate, PageServiceCallStore calls, PageServiceCaller caller,
            EndpointRules.Policy policy, PageServiceProperties properties, Entitlements entitlements,
            TenantContexts contexts, MeterRegistry meters, Clock clock, JsonMapper mapper) {
        this.transaction = new TransactionTemplate(transactions);
        this.pageCaller = pageCaller;
        this.services = services;
        this.store = store;
        this.gate = gate;
        this.calls = calls;
        this.caller = caller;
        this.policy = policy;
        this.properties = properties;
        this.entitlements = entitlements;
        this.contexts = contexts;
        this.meters = meters;
        this.clock = clock;
        this.mapper = mapper;
        this.instance = new Semaphore(properties.maxInProgressPerInstance());
    }

    PageServiceAnswerView call(PageServiceCallRequest request) {
        TenantContext who = contexts.current().filter(context -> context.membershipId() != null)
                .orElseThrow(() -> ApiException.notFound("This is not available at this address."));
        // The page comes from the token. A caller that holds no token of a checked page is refused outright.
        String page = pageCaller.checkedPage().orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN));
        if (!properties.enabled()) {
            throw failure(PageServiceReason.SWITCHED_OFF_FOR_ALL, Duration.ZERO);
        }
        PageServicePaths.Check path = PageServicePaths.check(request.path(), properties.maxPathChars());
        if (!path.ok()) {
            throw ApiException.validation("path", path.problem());
        }
        if (request.requestId() != null && !PageServicePaths.isRequestId(request.requestId())) {
            throw ApiException.validation("requestId", "Use 1 to 64 letters, digits, dashes and underscores.");
        }
        UUID callId = UUID.randomUUID();
        String requestId = request.requestId() == null ? callId.toString() : request.requestId();
        Instant now = clock.instant();
        TenantId tenant = who.tenantId();
        byte[] body = PageServiceMessage.call(mapper, callId, requestId, now, tenant.value(), who.userId(), page,
                request.path(), request.input());
        if (body.length > properties.maxRequestBytes()) {
            throw failure(PageServiceReason.MESSAGE_TOO_LARGE, Duration.ZERO);
        }
        if (!instance.tryAcquire()) {
            count(PageServiceReason.BUSY.key());
            throw failure(PageServiceReason.BUSY, Duration.ofSeconds(1));
        }
        try {
            Prepared prepared = transaction.execute(status -> prepare(page, who.userId(), now));
            if (prepared == null || prepared.refused() != null) {
                PageServiceReason reason = prepared == null ? PageServiceReason.UNEXPECTED : prepared.refused();
                count(reason.key());
                throw failure(reason, prepared == null ? Duration.ZERO : prepared.retryAfter());
            }
            Answer answer = caller.send(new PageServiceCaller.Request(prepared.tenant(), prepared.service(),
                    prepared.secrets(), prepared.endpoint(), request.path(), callId, now, body));
            PageServiceOutcomes.Outcome outcome = PageServiceOutcomes.classify(mapper, answer);
            Instant ended = clock.instant();
            transaction.executeWithoutResult(status -> gate.report(prepared.service(), prepared.row(),
                    outcome.health(), outcome.reason() == null ? null : outcome.reason().key(), ended));
            count(outcome.reason() == null ? "ok" : outcome.reason().key());
            if (!outcome.answered()) {
                throw failure(outcome.reason(), Duration.ZERO);
            }
            Object data = outcome.answer() == null ? null : mapper.convertValue(outcome.answer(), Object.class);
            return new PageServiceAnswerView(outcome.status(), data, requestId, callId.toString());
        } finally {
            instance.release();
        }
    }

    private Prepared prepare(String page, UUID user, Instant now) {
        if (!entitlements.enabled(IntegrationAccess.FEATURE)) {
            return Prepared.refused(PageServiceReason.PLAN_OFF, Duration.ZERO);
        }
        Service service = store.current().orElse(null);
        if (service == null || !SubscriptionMachine.sending(service.state())) {
            return Prepared.refused(PageServiceReason.NOT_SWITCHED_ON, Duration.ZERO);
        }
        if (!services.mayUse(service, page)) {
            return Prepared.refused(PageServiceReason.PAGE_NOT_ALLOWED, Duration.ZERO);
        }
        EndpointRules.Result address = EndpointRules.parse(service.address(), policy);
        if (!address.ok()) {
            return Prepared.refused(PageServiceReason.ADDRESS_NOT_ALLOWED, Duration.ZERO);
        }
        if (ThreadLocalRandom.current().nextInt(20) == 0) {
            calls.purge(properties.retention().toSeconds());
        }
        PageServiceGate.Verdict verdict = gate.admit(service.id(), user, now);
        if (!verdict.admitted()) {
            return Prepared.refused(verdict.reason(), verdict.retryAfter());
        }
        boolean overlapping = service.previousSecretNumber() != null && service.previousSecretUntil() != null
                && service.previousSecretUntil().isAfter(now);
        List<Integer> secrets = overlapping ? List.of(service.secretNumber(), service.previousSecretNumber())
                : List.of(service.secretNumber());
        return new Prepared(null, Duration.ZERO, contexts.require().tenantId(), service.id(), verdict.row(),
                address.endpoint(), secrets);
    }

    private void count(String result) {
        meters.counter("platform.pageservice.calls", "result", result).increment();
    }

    /** An error with the platform's own words, a stable reason, and whether the service may have done the work. */
    static ApiException failure(PageServiceReason reason, Duration retryAfter) {
        ErrorCode code = switch (reason) {
            case NOT_SWITCHED_ON, PLAN_OFF, SWITCHED_OFF_FOR_ALL -> ErrorCode.CONFLICT;
            case PAGE_NOT_ALLOWED -> ErrorCode.FORBIDDEN;
            case PATH_REFUSED -> ErrorCode.VALIDATION_ERROR;
            case MESSAGE_TOO_LARGE -> ErrorCode.PAYLOAD_TOO_LARGE;
            case LIMITED, BUSY -> ErrorCode.RATE_LIMITED;
            default -> ErrorCode.SERVICE_UNAVAILABLE;
        };
        Map<String, List<String>> fields = Map.of("reason", List.of(reason.key()), "outcome",
                List.of(reason.maybeDone() ? "unknown" : "not_done"));
        long seconds = Math.max(retryAfter.toSeconds(), retryAfter.isZero() ? 0 : 1);
        return seconds > 0 ? ApiException.waiting(code, reason.words(), fields, seconds)
                : new ApiException(code, reason.words(), fields);
    }
}
