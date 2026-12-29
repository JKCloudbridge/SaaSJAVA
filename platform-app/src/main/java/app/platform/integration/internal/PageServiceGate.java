package app.platform.integration.internal;

import app.platform.integration.internal.CircuitBreaker.Admission;
import app.platform.integration.internal.CircuitBreaker.Decision;
import app.platform.integration.internal.CircuitBreaker.Mode;
import app.platform.integration.internal.CircuitBreaker.State;
import app.platform.integration.internal.PageServiceStore.Service;
import app.platform.integration.internal.RateLimiter.Take;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The decision whether the page service may be called now (CP1, ADR-0323): switched on, the circuit breaker, the
 * calls of
 * the organization that are under way (on every instance), the calls this person started in the last minute and the
 * token
 * bucket of the address, asked in that order under the lock of the service's row. It is {@link WebhookGate} for the
 * page
 * service, with the same pure classes ({@link CircuitBreaker}, {@link RateLimiter}); because the row is locked, two
 * instances cannot both take the last token, both send the probe of a half-open circuit or both exceed the limit of
 * calls
 * in progress. A refusal is charged to nothing, and it is never a failure of the service.
 *
 * <p>Every method runs inside a transaction in the organization's own tenant context.
 */
@Component
class PageServiceGate {

    /**
     * The answer to "may I call now".
     *
     * @param row the counted call, when it may be made; null when it may not
     * @param reason why not, or null
     * @param retryAfter how long to wait before asking again, for a refusal
     */
    record Verdict(UUID row, PageServiceReason reason, Duration retryAfter) {

        boolean admitted() {
            return reason == null;
        }
    }

    private static final Duration SOON = Duration.ofSeconds(1);

    private final PageServiceStore services;
    private final PageServiceCallStore calls;
    private final PageServiceProperties settings;
    private final CircuitBreaker.Config circuit;
    private final MeterRegistry meters;

    PageServiceGate(PageServiceStore services, PageServiceCallStore calls, PageServiceProperties settings,
            MeterRegistry meters) {
        this.services = services;
        this.calls = calls;
        this.settings = settings;
        this.circuit = CircuitBreaker.Config.of(settings.circuit());
        this.meters = meters;
    }

    /** Asks whether the call may be made now; if so it is counted and its row is returned. */
    Verdict admit(UUID serviceId, UUID user, Instant now) {
        Service service = services.lock(serviceId).orElse(null);
        if (service == null || !SubscriptionMachine.sending(service.state())) {
            return refused(PageServiceReason.NOT_SWITCHED_ON, SOON, "off");
        }
        Decision decision = CircuitBreaker.admit(service.circuit(), now, circuit);
        if (decision.admission() == Admission.DEFER) {
            if (!decision.state().equals(service.circuit())) {
                services.saveFlow(serviceId, decision.state(), service.bucket(), service.openedAt());
            }
            Duration wait = decision.retryAt() != null ? Duration.between(now, decision.retryAt()) : SOON;
            return refused(PageServiceReason.CIRCUIT_OPEN, wait.compareTo(SOON) < 0 ? SOON : wait, "circuit_open");
        }
        double alive = settings.deadline().toSeconds() + 5.0;
        if (calls.inProgress(serviceId, alive) >= settings.maxInProgressPerOrganization()) {
            return refused(PageServiceReason.BUSY, SOON, "busy");
        }
        if (calls.lastMinute(serviceId, user) >= settings.perPersonPerMinute()) {
            return refused(PageServiceReason.LIMITED, Duration.ofSeconds(5), "person_limit");
        }
        Take take = RateLimiter.take(service.bucket(), now, settings.perMinute());
        if (!take.admitted()) {
            services.saveFlow(serviceId, service.circuit(), take.bucket(), service.openedAt());
            return refused(PageServiceReason.LIMITED, take.delay().compareTo(SOON) < 0 ? SOON : take.delay(),
                    "throttled");
        }
        services.saveFlow(serviceId, decision.state(), take.bucket(), service.openedAt());
        if (decision.state().mode() != service.circuit().mode()) {
            transition(decision.state().mode());
        }
        return new Verdict(calls.start(serviceId, user), null, Duration.ZERO);
    }

    /**
     * Tells the breaker and the service how a call that was admitted ended, and ends its counted row.
     *
     * @param health what it showed about the other side
     * @param reason the stable reason of a failure, or null for an answer
     */
    void report(UUID serviceId, UUID row, RetryPolicy.Health health, String reason, Instant now) {
        calls.end(row);
        Service service = services.lock(serviceId).orElse(null);
        if (service == null) {
            return;
        }
        State next = switch (health) {
            case ALIVE -> CircuitBreaker.alive(service.circuit());
            case UNHEALTHY -> CircuitBreaker.unhealthy(service.circuit(), now, circuit);
            case NEUTRAL -> CircuitBreaker.neutral(service.circuit());
        };
        Instant openedAt = next.mode() == Mode.OPEN && service.circuit().mode() != Mode.OPEN ? now
                : service.openedAt();
        services.saveFlow(serviceId, next, service.bucket(), openedAt);
        if (next.mode() != service.circuit().mode()) {
            transition(next.mode());
        }
        if (health == RetryPolicy.Health.ALIVE) {
            services.markSuccess(serviceId, now);
            if (service.state() == SubscriptionMachine.State.FAILING) {
                services.markState(serviceId, SubscriptionMachine.State.ACTIVE);
            }
        } else if (health == RetryPolicy.Health.UNHEALTHY) {
            services.markFailure(serviceId, now, reason);
            if (service.state() == SubscriptionMachine.State.ACTIVE) {
                services.markState(serviceId, SubscriptionMachine.State.FAILING);
            }
        }
    }

    private Verdict refused(PageServiceReason reason, Duration wait, String result) {
        meters.counter("platform.pageservice.gate", "result", result).increment();
        return new Verdict(null, reason, wait);
    }

    private void transition(Mode to) {
        meters.counter("platform.pageservice.circuit", "state", to.name().toLowerCase(Locale.ROOT)).increment();
    }
}
