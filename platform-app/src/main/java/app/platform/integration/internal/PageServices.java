package app.platform.integration.internal;

import app.platform.integration.internal.PageServiceStore.Service;
import app.platform.integration.internal.SubscriptionMachine.Event;
import app.platform.metadata.CustomPage;
import app.platform.metadata.Metadata;
import app.platform.security.Ability;
import app.platform.sharedkernel.TenantId;
import app.platform.sharedkernel.audit.AuditOutcome;
import app.platform.sharedkernel.audit.AuditRecord;
import app.platform.sharedkernel.audit.AuditRecorder;
import app.platform.tenant.TenantContext;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import app.platformapi.PageServiceCatalogue;
import app.platformapi.PageServiceNewSecret;
import app.platformapi.PageServicePageView;
import app.platformapi.PageServiceView;
import app.platformapi.SavePageServicePagesRequest;
import app.platformapi.SavePageServiceRequest;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.transaction.annotation.Transactional;

/**
 * The page service of an organization: register, read, change the address, choose the pages that may use it, switch
 * on and
 * off, replace the signing secret and remove it (CP1, ADR-0323). Sending a test is {@link PageServiceTesting},
 * because a test
 * must not hold a transaction while it waits for another system.
 *
 * <p>Every call decides who may ask first (membership, ability, plan feature: three separate mechanisms, never
 * merged), then
 * what is allowed in the state the service is in; the same table is held by the database. There is one service for each
 * organization. Nothing here logs, and the audit and the metrics carry identifiers, keys and counts only: never an
 * address,
 * a path, a page's input or answer, or a secret.
 */
@org.springframework.stereotype.Service
@Transactional
class PageServices {

    private static final String NEEDS = "A page service is an https address of your own software, reachable from the "
            + "internet with a certificate a browser would accept. A server that only your office network can reach "
            + "cannot be used.";
    private static final String ACTS_AS = "The platform calls the service with a signed message that names the person "
            + "only by an identifier. The service reads and writes records through the public API as the member who "
            + "registered its connected application, not as the person, so it must check the person before it returns "
            + "data.";
    private static final String SECRET_ONCE = "The signing secret is shown once, when it is made. The platform "
            + "keeps it "
            + "sealed so that it can sign, and cannot show it again: if it was not copied, replace it.";
    private static final String UNKNOWN = "When a call times out or breaks after it was sent, the platform does not "
            + "know "
            + "whether the service did what was asked. It never repeats a call by itself.";

    private final PageServiceStore store;
    private final WebhookSigner signer;
    private final IntegrationAccess access;
    private final EndpointRules.Policy policy;
    private final PageServiceProperties properties;
    private final Metadata metadata;
    private final TenantContexts contexts;
    private final AuditRecorder audit;
    private final MeterRegistry meters;
    private final Clock clock;

    PageServices(PageServiceStore store, WebhookSigner signer, IntegrationAccess access, EndpointRules.Policy policy,
            PageServiceProperties properties, Metadata metadata, TenantContexts contexts, AuditRecorder audit,
            MeterRegistry meters, Clock clock) {
        this.store = store;
        this.signer = signer;
        this.access = access;
        this.policy = policy;
        this.properties = properties;
        this.metadata = metadata;
        this.contexts = contexts;
        this.audit = audit;
        this.meters = meters;
        this.clock = clock;
    }

    // ---- reading ----

    @Transactional(readOnly = true)
    PageServiceCatalogue catalogue() {
        access.require(Ability.PAGE_SERVICE_VIEW);
        Optional<Service> current = store.current();
        return new PageServiceCatalogue((int) properties.deadline().toSeconds(), properties.maxRequestBytes(),
                properties.maxResponseBytes(), properties.maxPathChars(), properties.perPersonPerMinute(),
                properties.maxInProgressPerOrganization(), (int) properties.maxOverlap().toHours(), NEEDS, ACTS_AS,
                SECRET_ONCE, UNKNOWN, pagesView(current.orElse(null)));
    }

    @Transactional(readOnly = true)
    PageServiceView get() {
        access.require(Ability.PAGE_SERVICE_VIEW);
        return view(current());
    }

    // ---- making and changing ----

    PageServiceNewSecret create(SavePageServiceRequest request) {
        TenantContext caller = access.require(Ability.PAGE_SERVICE_VIEW, Ability.PAGE_SERVICE_MANAGE);
        if (request.version() != 0) {
            throw ApiException.validation("version", "A new page service starts at version 0.");
        }
        if (store.current().isPresent()) {
            throw new ApiException(ErrorCode.CONFLICT, "This organization has a page service already. Change it or "
                    + "remove it first.");
        }
        String address = checkedAddress(request.address());
        UUID id = store.insert(address, fingerprint(address), RateLimiter.capacity(properties.perMinute()),
                caller.userId());
        String secret = signer.generate();
        signer.seal(tenant(), id, 1, secret);
        changed("created", caller, id);
        return new PageServiceNewSecret(view(current()), secret);
    }

    PageServiceView update(SavePageServiceRequest request) {
        TenantContext caller = access.require(Ability.PAGE_SERVICE_VIEW, Ability.PAGE_SERVICE_MANAGE);
        Service current = locked();
        if (!SubscriptionMachine.canChange(current.state())) {
            throw new ApiException(ErrorCode.CONFLICT, "Switch the page service off before changing its address.");
        }
        if (current.version() != request.version()) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        String address = checkedAddress(request.address());
        if (!store.update(current.id(), request.version(), address, fingerprint(address), caller.userId())) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        changed("updated", caller, current.id());
        return view(current());
    }

    /**
     * Chooses the pages that may use the service. Allowed while the service is on. A page that does not exist is
     * refused;
     * every page, those made later too, is the default.
     */
    PageServiceView savePages(SavePageServicePagesRequest request) {
        TenantContext caller = access.require(Ability.PAGE_SERVICE_VIEW, Ability.PAGE_SERVICE_MANAGE);
        Service current = locked();
        if (current.version() != request.version()) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        List<String> pages = List.of();
        if (!request.allPages()) {
            Set<String> wanted = new LinkedHashSet<>(request.pages());
            Set<String> known = existingPages();
            for (String name : wanted) {
                if (!known.contains(name)) {
                    throw ApiException.validation("pages", "A page in the list does not exist.");
                }
            }
            pages = List.copyOf(wanted);
        }
        if (!store.savePages(current.id(), request.version(), request.allPages(), pages, caller.userId())) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        audit.record(AuditRecord.of("page_service.pages_changed", AuditOutcome.SUCCESS).forUser(caller.userId())
                .inTenant(tenant()).with("service", current.id().toString())
                .with("all", Boolean.toString(request.allPages())).with("count", Integer.toString(pages.size())));
        meters.counter("platform.pageservice.changes", "result", "pages_changed").increment();
        return view(current());
    }

    PageServiceView enable(long version) {
        TenantContext caller = access.require(Ability.PAGE_SERVICE_VIEW, Ability.PAGE_SERVICE_MANAGE);
        Service current = locked();
        if (current.version() != version) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        Optional<SubscriptionMachine.State> next = SubscriptionMachine.next(current.state(), Event.ENABLE,
                current.verified());
        if (next.isEmpty()) {
            throw new ApiException(ErrorCode.CONFLICT, current.state() == SubscriptionMachine.State.DISABLED
                    ? "Send a test to the address first: the page service is switched on only after its address "
                            + "answered."
                    : "The page service is switched on already.");
        }
        if (!store.setState(current.id(), version, next.get(), null, RateLimiter.capacity(properties.perMinute()),
                caller.userId())) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        changed("enabled", caller, current.id());
        return view(current());
    }

    PageServiceView disable() {
        TenantContext caller = access.require(Ability.PAGE_SERVICE_VIEW, Ability.PAGE_SERVICE_MANAGE);
        Service current = locked();
        Optional<SubscriptionMachine.State> next = SubscriptionMachine.next(current.state(), Event.DISABLE,
                current.verified());
        if (next.isPresent()) {
            store.setState(current.id(), null, next.get(), SubscriptionMachine.disabledReason(Event.DISABLE), 0,
                    caller.userId());
            changed("disabled", caller, current.id());
        }
        return view(current());
    }

    /**
     * Replaces the signing secret. A new secret becomes the current one at once; the old one keeps signing as well for
     * {@code overlapHours} so that the service can change over without refusing a call, or ends at once with 0 (the
     * answer
     * to a leaked secret). A secret still overlapping from an earlier replacement ends now: at most two sign.
     */
    PageServiceNewSecret rotate(int overlapHours) {
        TenantContext caller = access.require(Ability.PAGE_SERVICE_VIEW, Ability.PAGE_SERVICE_MANAGE);
        if (overlapHours < 0 || overlapHours > properties.maxOverlap().toHours()) {
            throw ApiException.validation("overlapHours", "Choose a number of hours from 0 to "
                    + properties.maxOverlap().toHours() + ".");
        }
        Service current = locked();
        int number = current.secretNumber() + 1;
        String secret = signer.generate();
        signer.seal(tenant(), current.id(), number, secret);
        if (current.previousSecretNumber() != null) {
            signer.remove(tenant(), current.id(), current.previousSecretNumber());
        }
        Integer previous = overlapHours > 0 ? current.secretNumber() : null;
        Instant until = overlapHours > 0 ? clock.instant().plus(Duration.ofHours(overlapHours)) : null;
        if (overlapHours == 0) {
            signer.remove(tenant(), current.id(), current.secretNumber());
        }
        store.rotate(current.id(), number, previous, until, caller.userId());
        audit.record(AuditRecord.of("page_service.secret_rotated", AuditOutcome.SUCCESS).forUser(caller.userId())
                .inTenant(tenant()).with("service", current.id().toString())
                .with("overlap_hours", Integer.toString(overlapHours)));
        meters.counter("platform.pageservice.secrets", "result", "rotated").increment();
        return new PageServiceNewSecret(view(current()), secret);
    }

    /** Ends the overlap now: the earlier secret stops signing at once. */
    PageServiceView endOverlap() {
        TenantContext caller = access.require(Ability.PAGE_SERVICE_VIEW, Ability.PAGE_SERVICE_MANAGE);
        Service current = locked();
        if (current.previousSecretNumber() != null) {
            signer.remove(tenant(), current.id(), current.previousSecretNumber());
            store.endPrevious(current.id());
            audit.record(AuditRecord.of("page_service.secret_rotated", AuditOutcome.SUCCESS).forUser(caller.userId())
                    .inTenant(tenant()).with("service", current.id().toString()).with("overlap_hours", "0"));
        }
        return view(current());
    }

    void remove() {
        TenantContext caller = access.require(Ability.PAGE_SERVICE_VIEW, Ability.PAGE_SERVICE_MANAGE);
        Service current = locked();
        if (current.state() != SubscriptionMachine.State.DISABLED) {
            throw new ApiException(ErrorCode.CONFLICT, "Switch the page service off before removing it.");
        }
        store.remove(current.id(), caller.userId());
        signer.remove(tenant(), current.id(), current.secretNumber());
        if (current.previousSecretNumber() != null) {
            signer.remove(tenant(), current.id(), current.previousSecretNumber());
        }
        changed("removed", caller, current.id());
    }

    // ---- what a call asks ----

    /** The API names of the custom pages that exist now. */
    Set<String> existingPages() {
        return metadata.customPages().stream().map(CustomPage::apiName).collect(Collectors.toCollection(
                LinkedHashSet::new));
    }

    /** Whether a page, by API name, may use the service now: it exists, and every page may or it is on the list. */
    boolean mayUse(Service service, String page) {
        return existingPages().contains(page) && (service.allPages() || service.pages().contains(page));
    }

    // ---- checking ----

    String checkedAddress(String written) {
        String address = written == null ? "" : written.strip();
        EndpointRules.Result parsed = EndpointRules.parse(address, policy);
        if (!parsed.ok()) {
            throw ApiException.validation("address", parsed.refusal().words());
        }
        return address;
    }

    /** The fingerprint of what a test vouches for: the address. */
    static String fingerprint(String address) {
        return WebhookSubscriptions.fingerprintOf(address, List.of(), null);
    }

    // ---- helpers ----

    private Service current() {
        return store.current().orElseThrow(() -> ApiException.notFound("No page service has been registered."));
    }

    private Service locked() {
        Service found = current();
        return store.lock(found.id()).orElseThrow(() -> ApiException.notFound("No page service has been registered."));
    }

    private List<PageServicePageView> pagesView(Service service) {
        return metadata.customPages().stream()
                .map(page -> new PageServicePageView(page.apiName(), page.label(),
                        service == null || service.allPages() || service.pages().contains(page.apiName())))
                .toList();
    }

    private PageServiceView view(Service service) {
        Instant now = clock.instant();
        boolean overlapping = service.previousSecretNumber() != null && service.previousSecretUntil() != null
                && service.previousSecretUntil().isAfter(now);
        PageServiceReason reason = service.lastFailureReason() == null ? null
                : PageServiceReason.ofKey(service.lastFailureReason());
        return new PageServiceView(service.id(), service.address(), service.state().name(),
                SubscriptionMachine.sending(service.state()) && properties.enabled(), service.disabledReason(),
                service.verified(), service.verifiedAt(), service.secretNumber(), service.secretMadeAt(),
                overlapping ? service.previousSecretUntil() : null, service.allPages(),
                pagesView(service).stream()
                        .filter(page -> page.allowed()).toList(),
                service.circuit().mode().name(), service.lastSuccessAt(), service.lastFailureAt(),
                service.lastFailureReason(), reason == null ? null : reason.words(), service.createdAt(),
                service.version());
    }

    private TenantId tenant() {
        return contexts.require().tenantId();
    }

    private void changed(String what, TenantContext caller, UUID id) {
        audit.record(AuditRecord.of("page_service." + what, AuditOutcome.SUCCESS).forUser(caller.userId())
                .inTenant(tenant()).with("service", id.toString()));
        meters.counter("platform.pageservice.changes", "result", what).increment();
    }
}
