package app.platform.integration.internal;

import app.platform.integration.internal.EgressClient.Answer;
import app.platform.integration.internal.PageServiceStore.Service;
import app.platform.security.Ability;
import app.platform.sharedkernel.TenantId;
import app.platform.sharedkernel.audit.AuditOutcome;
import app.platform.sharedkernel.audit.AuditRecord;
import app.platform.sharedkernel.audit.AuditRecorder;
import app.platform.tenant.TenantContext;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import app.platformapi.PageServiceTestView;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends a signed {@code ping} to the address of the page service and records whether it answered (CP1, ADR-0323): the
 * verification that the service needs before it can be switched on, and the test an administrator may send at any time.
 * One bounded call, made outside every database transaction, in the organization's own context, and answered with a
 * stable
 * reason and the platform's own sentence; nothing the other side said is kept or shown. Three steps, as the test of a
 * webhook: a short transaction decides who may ask and loads the service, then the call, then a short transaction
 * stores the
 * result against the fingerprint that was tested, so a test can never vouch for an address it did not test.
 */
@org.springframework.stereotype.Service
class PageServiceTesting {

    /** What the first step decided. */
    private record Prepared(TenantContext caller, TenantId tenant, UUID service, String fingerprint,
            EndpointRules.Endpoint endpoint, List<Integer> secrets) {
    }

    private static final int REMEMBER_BOUND = 1_000;

    private final TransactionTemplate transaction;
    private final PageServiceStore store;
    private final IntegrationAccess access;
    private final PageServiceCaller caller;
    private final EndpointRules.Policy policy;
    private final PageServiceProperties properties;
    private final TenantContexts contexts;
    private final AuditRecorder audit;
    private final MeterRegistry meters;
    private final Clock clock;
    private final JsonMapper mapper;
    private final Semaphore slots;
    private final ConcurrentHashMap<UUID, Long> lastAt = new ConcurrentHashMap<>();

    PageServiceTesting(PlatformTransactionManager transactions, PageServiceStore store, IntegrationAccess access,
            PageServiceCaller caller, EndpointRules.Policy policy, PageServiceProperties properties,
            TenantContexts contexts, AuditRecorder audit, MeterRegistry meters, Clock clock, JsonMapper mapper) {
        this.transaction = new TransactionTemplate(transactions);
        this.store = store;
        this.access = access;
        this.caller = caller;
        this.policy = policy;
        this.properties = properties;
        this.contexts = contexts;
        this.audit = audit;
        this.meters = meters;
        this.clock = clock;
        this.mapper = mapper;
        this.slots = new Semaphore(properties.test().maxConcurrent());
    }

    /** Sends the ping and answers. */
    PageServiceTestView test() {
        Prepared prepared = transaction.execute(status -> prepare());
        if (prepared == null) {
            throw ApiException.notFound("No page service has been registered.");
        }
        if (!slots.tryAcquire()) {
            throw ApiException.rateLimited(1);
        }
        Answer sent;
        UUID ping = UUID.randomUUID();
        try {
            if (prepared.endpoint() == null) {
                sent = Answer.failed(TestReason.ADDRESS_NOT_ALLOWED);
            } else {
                Instant now = clock.instant();
                byte[] body = PageServiceMessage.ping(mapper, ping, now, prepared.tenant().value(),
                        prepared.caller().userId());
                sent = caller.send(new PageServiceCaller.Request(prepared.tenant(), prepared.service(),
                        prepared.secrets(), prepared.endpoint(), "", ping, now, body));
            }
        } finally {
            slots.release();
        }
        Answer answer = sent;
        return transaction.execute(status -> conclude(prepared, answer));
    }

    private Prepared prepare() {
        TenantContext who = access.require(Ability.PAGE_SERVICE_VIEW, Ability.PAGE_SERVICE_MANAGE);
        Service service = store.current().orElse(null);
        if (service == null) {
            return null;
        }
        claim(service.id());
        EndpointRules.Result address = EndpointRules.parse(service.address(), policy);
        EndpointRules.Endpoint endpoint = address.ok() ? address.endpoint() : null;
        Instant now = clock.instant();
        boolean overlapping = service.previousSecretNumber() != null && service.previousSecretUntil() != null
                && service.previousSecretUntil().isAfter(now);
        List<Integer> secrets = overlapping ? List.of(service.secretNumber(), service.previousSecretNumber())
                : List.of(service.secretNumber());
        return new Prepared(who, contexts.require().tenantId(), service.id(), service.fingerprint(), endpoint,
                secrets);
    }

    /** One test every few seconds, whichever instance asks. */
    private void claim(UUID id) {
        long now = clock.millis();
        long minimum = properties.test().minInterval().toMillis();
        if (lastAt.size() > REMEMBER_BOUND) {
            lastAt.clear();
        }
        Long previous = lastAt.put(id, now);
        if (previous != null && now - previous < minimum) {
            lastAt.put(id, previous);
            throw ApiException.rateLimited(Math.max(1, (minimum - (now - previous) + 999) / 1000));
        }
    }

    private PageServiceTestView conclude(Prepared prepared, Answer answer) {
        Service current = store.current().orElse(null);
        if (current == null) {
            throw ApiException.notFound("No page service has been registered.");
        }
        PageServiceOutcomes.Outcome outcome = PageServiceOutcomes.classify(mapper, answer);
        boolean passed = answer.failure() == null && answer.status() >= 200 && answer.status() < 300
                && outcome.answered();
        String reason = passed ? "ok" : outcome.reason() != null ? outcome.reason().key()
                : "service_refused";
        String message = passed ? "The address answered the test."
                : outcome.reason() != null ? outcome.reason().plainWords()
                : "The address answered, but not with a success. It must answer a test with a status from 200 to 299 "
                        + "and a JSON body.";
        boolean verified = false;
        if (!current.fingerprint().equals(prepared.fingerprint())) {
            passed = false;
            reason = TestReason.CHANGED_DURING_TEST.key();
            message = TestReason.CHANGED_DURING_TEST.words();
        } else if (prepared.endpoint() == null) {
            passed = false;
            reason = PageServiceReason.ADDRESS_NOT_ALLOWED.key();
            message = PageServiceReason.ADDRESS_NOT_ALLOWED.plainWords();
        } else if (passed) {
            store.markVerified(current.id(), current.fingerprint());
            verified = true;
        }
        audit.record(AuditRecord.of("page_service.tested", passed ? AuditOutcome.SUCCESS : AuditOutcome.FAILURE)
                .forUser(prepared.caller().userId()).inTenant(prepared.tenant())
                .with("service", current.id().toString()).with("reason", reason));
        meters.counter("platform.pageservice.tests", "result", passed ? "ok" : "failed").increment();
        return new PageServiceTestView(passed, reason, message, verified || current.verified());
    }
}
