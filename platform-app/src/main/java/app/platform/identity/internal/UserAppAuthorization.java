package app.platform.identity.internal;

import app.platform.licensing.Entitlements;
import app.platform.tenant.TenantContext;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import app.platformapi.ApiPaths;
import app.platformapi.AuthorisedApplicationView;
import app.platformapi.AuthorizationDecisionView;
import app.platformapi.AuthorizationRequestView;
import app.platformapi.ConsentScopeView;
import app.platformapi.ErrorCode;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.endpoint.PkceParameterNames;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.context.AuthorizationServerContext;
import org.springframework.security.oauth2.server.authorization.context.AuthorizationServerContextHolder;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * The part of the authorization-code flow that belongs to a person (Sprint 31A, ADR-0298 to ADR-0301): starting a
 * request
 * that arrives from another site, showing what is asked, taking the person's answer, and the person's own list of what
 * they authorised.
 *
 * <p><strong>The design, and why.</strong> The browser reaches the authorization endpoint by a navigation that starts
 * on
 * the application's site, so the platform's session cookies (all {@code SameSite=Strict}) do not arrive on it, and no
 * cookie is weakened to make them. The endpoint therefore never learns who the person is. The library judges the
 * request
 * (the client, the exact address, the scopes, PKCE) and, finding nobody signed in, hands over to
 * {@link #begin}, which stores what was validated as a <em>pending request</em> and sends the browser to a page of the
 * platform's own web app with the one-time identifier the server made. That page is on the platform's site, so its
 * calls
 * to the API carry the person's cookies: {@link #read} shows the server's own record, and {@link #decide} takes the
 * answer with the person's session and the forgery token. The session is never read by the authorization endpoint for a
 * user application, so no cookie at all is needed on the first hop.
 *
 * <p><strong>The rules this class holds.</strong> Consent is recorded before any code exists, in the transaction that
 * makes the code (so a failure undoes both), and the library refuses to make a code unless the consent in force covers
 * every scope, which is a second lock. The address a code goes to is the one stored from the validated request, which
 * equals a registered address; the page only follows the address the server returns. The first answer wins; a second,
 * from another tab or instance, finds nothing. Nothing of another party's text (address, state, challenge, code) or of
 * the administrator's words is logged, audited or put in a metric.
 */
@Service
class UserAppAuthorization {

    static final String ACTING = "This application will act as you. It can do only what you are allowed to do, and "
            + "only what you agree to here. You can take this back at any time from your list of authorised "
            + "applications.";

    static final String REDIRECT = "After you answer, you will be sent back to the address shown. The administrator "
            + "of your organization registered it for this application.";

    private static final String UNAVAILABLE = "This request can no longer be answered.";
    private static final String NOT_AVAILABLE = "This is not available at this address.";
    private static final String CLOSED = "This request can no longer be completed. Start again from the application.";
    private static final int MAX_STATE = 512;
    private static final String FEATURE = "integrations";

    /** What the entry point of the authorization endpoint is told to do with a request. */
    record Begin(Outcome outcome, String location) {

        enum Outcome {
            /** The request is not one of a user application: the ordinary sign-in redirect applies. */
            NOT_MINE,
            /** Send the browser to the consent page at {@code location}. */
            REDIRECT,
            /** The request is one of a user application but cannot go on: answer with the one refusal. */
            REFUSED
        }
    }

    private final ClientStore clientStore;
    private final ConsentStore consents;
    private final PendingRequestStore pending;
    private final AuthorizationStore grants;
    private final RegisteredClientRepository clients;
    private final TenantContexts contexts;
    private final TransactionTemplate transaction;
    private final ClientProperties properties;
    private final IdentityProperties identity;
    private final Entitlements entitlements;
    private final AuthorizationServerSettings serverSettings;
    private final AuthAudit audit;
    private final MeterRegistry meters;
    private final boolean trustForwardedHost;
    private final OAuth2AuthorizationCodeRequestAuthenticationProvider codeRequests;

    UserAppAuthorization(ClientStore clientStore, ConsentStore consents, PendingRequestStore pending,
            AuthorizationStore grants, RegisteredClientRepository clients, OAuth2AuthorizationService authorizations,
            RememberedConsents rememberedConsents, TenantContexts contexts, TransactionTemplate transaction,
            ClientProperties properties, IdentityProperties identity, Entitlements entitlements,
            AuthorizationServerSettings serverSettings, AuthAudit audit, MeterRegistry meters,
            @Value("${platform.tenancy.trust-forwarded-host:false}") boolean trustForwardedHost) {
        this.clientStore = clientStore;
        this.consents = consents;
        this.pending = pending;
        this.grants = grants;
        this.clients = clients;
        this.contexts = contexts;
        this.transaction = transaction;
        this.properties = properties;
        this.identity = identity;
        this.entitlements = entitlements;
        this.serverSettings = serverSettings;
        this.audit = audit;
        this.meters = meters;
        this.trustForwardedHost = trustForwardedHost;
        // The library's own step that makes the one-time code, driven here with the person the page proved. The rule
        // for where the code may go is the same one the authorization endpoint applies.
        this.codeRequests = new OAuth2AuthorizationCodeRequestAuthenticationProvider(clients, authorizations,
                rememberedConsents);
        this.codeRequests.setAuthenticationValidator(new ClientAwareRedirectValidator(
                new CallbackRedirectValidator(trustForwardedHost, identity.cookies().secure())));
    }

    // ---- 1. the request arrives from another site ----

    /**
     * Called by the entry point of the authorization endpoint when nobody is signed in (always, for a user application:
     * its requests never use a session). The library has already judged the request; it is judged again here from the
     * raw parameters, because this is where it is kept, and every failure is the same one refusal that names no part.
     */
    Begin begin(HttpServletRequest request) {
        String clientId = request.getParameter("client_id");
        if (ClientKind.ofClientId(clientId).orElse(null) != ClientKind.USER_APP) {
            return new Begin(Begin.Outcome.NOT_MINE, null);
        }
        Optional<String> location = startPending(request, clientId);
        meters.counter("platform.clients.user_app.requests", "result", location.isPresent() ? "started" : "refused")
                .increment();
        return location.map(path -> new Begin(Begin.Outcome.REDIRECT, path))
                .orElse(new Begin(Begin.Outcome.REFUSED, null));
    }

    private Optional<String> startPending(HttpServletRequest request, String clientId) {
        Optional<TenantContext> tenant = contexts.current();
        if (tenant.isEmpty() || !properties.allows(ClientKind.USER_APP)) {
            return Optional.empty();
        }
        RegisteredClient registered = clients.findByClientId(clientId);
        if (registered == null) {
            return Optional.empty();
        }
        String redirect = single(request, "redirect_uri");
        String challenge = single(request, "code_challenge");
        String state = request.getParameterValues("state") == null ? null : single(request, "state");
        List<String> scopes = scopesOf(single(request, "scope"), registered.getScopes());
        boolean shaped = "code".equals(single(request, "response_type"))
                && "S256".equals(single(request, "code_challenge_method"))
                && Pkce.challengeShaped(challenge)
                && UserAppRedirects.matches(registered.getRedirectUris(), redirect)
                && !scopes.isEmpty()
                && (state == null || stateShaped(state));
        if (!shaped) {
            return Optional.empty();
        }
        UUID row = UUID.fromString(registered.getId());
        String secret = transaction.execute(status -> pending.create(tenant.get().tenantId().value(), row, redirect,
                scopes, state, challenge, properties.userApps().requestLife()));
        return Optional.of("/oauth/authorize?request=" + secret);
    }

    /** The one value of a parameter, or null when it is missing or repeated. */
    private static String single(HttpServletRequest request, String name) {
        String[] values = request.getParameterValues(name);
        return values == null || values.length != 1 ? null : values[0];
    }

    /** The requested scopes, in the order of the catalogue, all of them held by the application; empty when not. */
    private static List<String> scopesOf(String asked, Set<String> held) {
        if (asked == null || asked.isBlank() || asked.length() > 200) {
            return List.of();
        }
        Set<String> names = new LinkedHashSet<>(List.of(asked.split(" ", -1)));
        if (names.contains("") || !held.containsAll(names)) {
            return List.of();
        }
        return ClientScopes.normalize(List.copyOf(names)).orElse(List.of());
    }

    private static boolean stateShaped(String state) {
        if (state.isEmpty() || state.length() > MAX_STATE) {
            return false;
        }
        for (int i = 0; i < state.length(); i++) {
            if (state.charAt(i) < 0x20 || state.charAt(i) == 0x7f) {
                return false;
            }
        }
        return true;
    }

    // ---- 2. what the page shows ----

    /** What the application asks, from the server's own record of the pending request. */
    AuthorizationRequestView read(String secret) {
        return inTransaction(() -> {
            Caller caller = caller();
            PendingRequestStore.Pending request = open(secret, caller);
            ClientStore.ClientRow application = usable(request);
            Optional<ConsentStore.ConsentRow> consent = consents.liveOf(caller.userId(), application.id());
            List<String> consented = consent.map(ConsentStore.ConsentRow::scopes).orElse(null);
            return new AuthorizationRequestView(application.name(), application.description(),
                    UserAppRedirects.hostOf(request.redirectUri()), scopeViews(request.scopes(), consented),
                    ConsentRules.need(consented, request.scopes()) == ConsentRules.Need.NONE, ACTING, REDIRECT);
        });
    }

    // ---- 3. the person answers ----

    /**
     * Takes the answer. Deny sends the standard {@code access_denied} to the registered address. Allow records the
     * consent (asking again only for what is new), makes the one-time code and sends the person back with it. Both the
     * answer and, for Allow, the consent and the code are one transaction: a failure leaves nothing behind.
     */
    AuthorizationDecisionView decide(String secret, boolean allow, HttpServletRequest http) {
        return inTransaction(() -> {
            Caller caller = caller();
            PendingRequestStore.Pending request = open(secret, caller);
            ClientStore.ClientRow application = usable(request);
            if (!ConsentRules.mayAnswer(true, caller.membershipId() != null)) {
                throw ApiException.notFound(UNAVAILABLE);
            }
            if (!pending.decide(request.id(), allow ? "ALLOWED" : "DENIED", caller.userId())) {
                throw ApiException.notFound(UNAVAILABLE);
            }
            if (!allow) {
                audit.consentDenied(caller.userId(), application.clientId());
                meters.counter("platform.clients.user_app.decisions", "result", "denied").increment();
                return new AuthorizationDecisionView(redirectWith(request.redirectUri(),
                        Map.of("error", "access_denied"), request.state()), false);
            }
            Optional<ConsentStore.ConsentRow> existing = consents.liveOf(caller.userId(), application.id());
            List<String> before = existing.map(ConsentStore.ConsentRow::scopes).orElse(null);
            ConsentRules.Need need = ConsentRules.need(before, request.scopes());
            if (need != ConsentRules.Need.NONE) {
                List<String> after = ConsentRules.after(before, request.scopes());
                existing.ifPresent(row -> consents.end(row.id(), "superseded", caller.userId()));
                consents.insert(caller.userId(), application.id(), after);
                audit.consentGranted(caller.userId(), application.clientId(), after.size(),
                        need == ConsentRules.Need.ASK_MORE);
            }
            String code = issueCode(caller.userId(), application, request, http);
            meters.counter("platform.clients.user_app.decisions", "result", "allowed").increment();
            return new AuthorizationDecisionView(redirectWith(request.redirectUri(), Map.of("code", code),
                    request.state()), true);
        });
    }

    /** Makes the one-time code with the library's own step, for the person the page proved. */
    private String issueCode(UUID userId, ClientStore.ClientRow application, PendingRequestStore.Pending request,
            HttpServletRequest http) {
        Authentication principal = UsernamePasswordAuthenticationToken.authenticated(userId.toString(), null,
                List.of());
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put(PkceParameterNames.CODE_CHALLENGE, request.codeChallenge());
        extra.put(PkceParameterNames.CODE_CHALLENGE_METHOD, "S256");
        OAuth2AuthorizationCodeRequestAuthenticationToken asked = new OAuth2AuthorizationCodeRequestAuthenticationToken(
                ApiPaths.OAUTH2_AUTHORIZE, application.clientId(), principal, request.redirectUri(), request.state(),
                new LinkedHashSet<>(request.scopes()), extra);
        try {
            Authentication result = withServerContext(http, () -> codeRequests.authenticate(asked));
            if (result instanceof OAuth2AuthorizationCodeRequestAuthenticationToken issued) {
                // Read once: a second call is not known to give the same answer as the one that was checked.
                var code = issued.getAuthorizationCode();
                if (code != null) {
                    return code.getTokenValue();
                }
            }
        } catch (OAuth2AuthenticationException e) {
            // The library's reason (also its request-specific kind) is never shown or logged: it can quote the other
            // party's text.
            throw new ApiException(ErrorCode.CONFLICT, CLOSED);
        }
        throw new ApiException(ErrorCode.CONFLICT, CLOSED);
    }

    // ---- the person's own list ----

    /** The applications the signed-in person has authorised, newest first. */
    List<AuthorisedApplicationView> authorised() {
        return inTransaction(() -> {
            Caller caller = caller();
            List<AuthorisedApplicationView> views = new ArrayList<>();
            for (ConsentStore.ConsentRow consent : consents.liveOfUser(caller.userId())) {
                Optional<ClientStore.ClientRow> application = clientStore.find(consent.clientRowId());
                if (application.isEmpty()) {
                    continue;
                }
                List<String> hosts = application.get().redirects().stream().map(UserAppRedirects::hostOf).distinct()
                        .toList();
                views.add(new AuthorisedApplicationView(consent.id(), application.get().name(),
                        application.get().description(), hosts, scopeViews(consent.scopes(), consent.scopes()),
                        consent.grantedAt(), consent.lastUsedAt()));
            }
            return List.copyOf(views);
        });
    }

    /**
     * The person takes their consent back: it ends, and every access token and refresh token the application holds for
     * them ends in the same transaction. Another person's consent, an ended one and an unknown one answer alike.
     */
    void revoke(UUID consentId) {
        inTransaction(() -> {
            Caller caller = caller();
            ConsentStore.ConsentRow consent = consents.liveOfUser(caller.userId(), consentId)
                    .orElseThrow(() -> ApiException.notFound("This authorisation does not exist."));
            consents.end(consent.id(), "revoked", caller.userId());
            int ended = grants.revokeByUserAndClient(caller.userId(), consent.clientRowId(), "consent_revoked",
                    caller.userId());
            String clientId = clientStore.find(consent.clientRowId()).map(ClientStore.ClientRow::clientId)
                    .orElse("unknown");
            audit.consentRevoked(caller.userId(), clientId, ended);
            return Boolean.TRUE;
        });
    }

    // ---- shared ----

    private record Caller(UUID userId, UUID membershipId, UUID tenant) {
    }

    /** The signed-in member of the organization the host names; anything else is the answer for "not here". */
    private Caller caller() {
        TenantContext context = contexts.current().orElseThrow(() -> ApiException.notFound(NOT_AVAILABLE));
        if (!properties.allows(ClientKind.USER_APP) || context.userId() == null || context.membershipId() == null) {
            throw ApiException.notFound(NOT_AVAILABLE);
        }
        return new Caller(context.userId(), context.membershipId(), context.tenantId().value());
    }

    /** The open request behind a secret, on the host it was made on: every other case is the same answer. */
    private PendingRequestStore.Pending open(String secret, Caller caller) {
        return pending.findOpen(secret).filter(request -> request.boundTenantId().equals(caller.tenant()))
                .orElseThrow(() -> ApiException.notFound(UNAVAILABLE));
    }

    /** The application of the request, while it may still be used: on, not removed, switches and plan feature on. */
    private ClientStore.ClientRow usable(PendingRequestStore.Pending request) {
        return clientStore.find(request.clientRowId())
                .filter(row -> row.kind() == ClientKind.USER_APP && row.active() && entitlements.enabled(FEATURE))
                .orElseThrow(() -> ApiException.notFound(UNAVAILABLE));
    }

    private static List<ConsentScopeView> scopeViews(List<String> keys, List<String> alreadyAgreed) {
        List<ConsentScopeView> views = new ArrayList<>();
        for (String key : keys) {
            ClientScopes.ALL.stream().filter(scope -> scope.key().equals(key)).findFirst()
                    .ifPresent(scope -> views.add(new ConsentScopeView(scope.key(), scope.title(),
                            scope.description(), alreadyAgreed == null || !alreadyAgreed.contains(key))));
        }
        return List.copyOf(views);
    }

    /** The registered address with the given parameters and the application's own state, encoded. */
    private static String redirectWith(String address, Map<String, String> parameters, String state) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(address);
        Map<String, Object> variables = new LinkedHashMap<>();
        parameters.forEach((name, value) -> {
            builder.queryParam(name, "{" + name + "}");
            variables.put(name, value);
        });
        if (state != null) {
            builder.queryParam("state", "{state}");
            variables.put("state", state);
        }
        return builder.encode().buildAndExpand(variables).toUriString();
    }

    private <T> T inTransaction(Supplier<T> work) {
        return transaction.execute(status -> work.get());
    }

    /** The library's providers read the issuer and the settings from a holder its own filter fills. */
    private <T> T withServerContext(HttpServletRequest request, Supplier<T> work) {
        String issuer = (identity.cookies().secure() ? "https://" : "http://")
                + RequestHost.authority(request, trustForwardedHost);
        AuthorizationServerContextHolder.setContext(new AuthorizationServerContext() {
            @Override
            public String getIssuer() {
                return issuer;
            }

            @Override
            public AuthorizationServerSettings getAuthorizationServerSettings() {
                return serverSettings;
            }
        });
        try {
            return work.get();
        } finally {
            AuthorizationServerContextHolder.resetContext();
        }
    }
}
