package app.platform.identity.internal;

import app.platform.licensing.Entitlements;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.core.endpoint.PkceParameterNames;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientAuthenticationToken;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Proves who a connected application is at the token endpoint (Sprint 31, ADR-0268; user applications Sprint 31A,
 * ADR-0298). It replaces the library's check of a client secret, because an application can hold several secrets at
 * once
 * (a rotation overlaps), a secret is only a hash here, and every refusal must look the same.
 *
 * <p>The order is fixed: the switch, the limit of failed attempts, the application (found only on the host of its
 * organization), then the secrets that work now, all compared in constant time, and only after a secret matched are the
 * state, the member, the kind, the flow and the plan feature judged. An unknown application, a wrong secret, a disabled
 * application, an application on the wrong host, a member who can no longer act, a plan without the feature, a switch
 * being off and a flow the application's kind may not use all end in the one answer {@code invalid_client}; the true
 * reason is audited for an application that exists (at most once for each window) and never said to the caller. Only a
 * caller who has used up the limit is told to wait.
 *
 * <p>Two things are specific to user applications. They have no member to judge (the person who consents is judged at
 * every request). And because this provider stands where the library's would, the check of the PKCE verifier at the
 * code
 * exchange of a confidential one is made here ({@link Pkce}); the library still makes it for a public client, which
 * never reaches this provider except to refresh (a public client has no secret to prove).
 */
final class ClientAuthenticationProvider implements AuthenticationProvider {

    /** The error code of a caller who has used up the failed attempts; the handler answers it with 429. */
    static final String LIMITED = "temporarily_unavailable";

    private static final String FEATURE = "integrations";

    private final ClientStore store;
    private final TransactionTemplate transaction;
    private final ClientAuthLimiter limiter;
    private final Counters counters;
    private final ClientProperties properties;
    private final IdentityProperties.Tokens tokens;
    private final Entitlements entitlements;
    private final MembershipGate gate;
    private final OAuth2AuthorizationService authorizations;
    private final AuthAudit audit;
    private final MeterRegistry meters;
    private final boolean trustForwardedFor;
    private final Clock clock;

    ClientAuthenticationProvider(ClientStore store, TransactionTemplate transaction, ClientAuthLimiter limiter,
            Counters counters, ClientProperties properties, IdentityProperties.Tokens tokens,
            Entitlements entitlements, MembershipGate gate, OAuth2AuthorizationService authorizations,
            AuthAudit audit, MeterRegistry meters, boolean trustForwardedFor, Clock clock) {
        this.store = store;
        this.transaction = transaction;
        this.limiter = limiter;
        this.counters = counters;
        this.properties = properties;
        this.tokens = tokens;
        this.entitlements = entitlements;
        this.gate = gate;
        this.authorizations = authorizations;
        this.audit = audit;
        this.meters = meters;
        this.trustForwardedFor = trustForwardedFor;
        this.clock = clock;
    }

    @Override
    public boolean supports(Class<?> authentication) {
        return OAuth2ClientAuthenticationToken.class.isAssignableFrom(authentication);
    }

    @Override
    public Authentication authenticate(Authentication authentication) {
        OAuth2ClientAuthenticationToken token = (OAuth2ClientAuthenticationToken) authentication;
        ClientAuthenticationMethod method = token.getClientAuthenticationMethod();
        boolean publicRefresh = PublicClientRefresh.METHOD.equals(method);
        if (!ClientAuthenticationMethod.CLIENT_SECRET_BASIC.equals(method)
                && !ClientAuthenticationMethod.CLIENT_SECRET_POST.equals(method) && !publicRefresh) {
            // Another kind of client (the web application's own, which holds no secret): not ours to judge.
            return null;
        }
        String clientId = String.valueOf(token.getPrincipal());
        Object credentials = token.getCredentials();
        String presented = credentials == null ? null : credentials.toString();
        String source = source();

        if (!properties.enabled()) {
            ClientSecrets.matchesNothing(presented);
            throw refused(null, clientId, "switched_off", source, false);
        }
        if (!limiter.allowed(source, clientId)) {
            meters.counter("platform.clients.auth.failures", "reason", "limited").increment();
            throw new OAuth2AuthenticationException(new OAuth2Error(LIMITED));
        }
        Optional<ClientStore.ClientRow> found = transaction.execute(status -> store.findByClientId(clientId));
        ClientStore.ClientRow row = found == null ? null : found.orElse(null);
        if (row == null) {
            ClientSecrets.matchesNothing(presented);
            throw refused(null, clientId, "unknown_client", source, false);
        }
        if (publicRefresh) {
            return refreshOfPublicClient(row, clientId, source);
        }
        List<ClientStore.SecretRow> working = transaction.execute(status -> store.workingSecrets(row.id()));
        ClientStore.SecretRow matched = null;
        // Every working secret is compared, whichever matches first, so the time does not say which one it was.
        for (ClientStore.SecretRow secret : working) {
            if (ClientSecrets.matches(presented, secret.hash()) && secret.works(clock.instant())) {
                matched = secret;
            }
        }
        if (working.isEmpty()) {
            ClientSecrets.matchesNothing(presented);
        }
        if (matched == null) {
            throw refused(row, clientId, "wrong_secret", source, true);
        }
        judge(row, clientId, source);
        if (row.kind() == ClientKind.USER_APP) {
            requireVerifierForCode(row, clientId, source);
        }
        OAuth2ClientAuthenticationToken result = new OAuth2ClientAuthenticationToken(
                PersistentRegisteredClients.build(row, tokens), method, presented);
        result.setDetails(new AuthorizationStore.ClientAuthentication(matched.id()));
        return result;
    }

    /**
     * A public user application presents its refresh token and no credentials: nothing to compare, so only the state of
     * the registration is judged. The refresh token itself proves possession, and it belongs to the client and the
     * person it was made for (the library's refresh step refuses another client's).
     */
    private OAuth2ClientAuthenticationToken refreshOfPublicClient(ClientStore.ClientRow row, String clientId,
            String source) {
        if (row.kind() != ClientKind.USER_APP || row.confidential() || !row.allowsRefresh()
                || !properties.userApps().publicRefresh()) {
            throw refused(row, clientId, "wrong_flow", source, true);
        }
        judge(row, clientId, source);
        return new OAuth2ClientAuthenticationToken(PersistentRegisteredClients.build(row, tokens),
                PublicClientRefresh.METHOD, null);
    }

    /** The state of the registration, the switches, the flow the kind may use and the plan feature. */
    private void judge(ClientStore.ClientRow row, String clientId, String source) {
        if (!row.active()) {
            throw refused(row, clientId, "disabled", source, true);
        }
        if (!properties.allows(row.kind())) {
            throw refused(row, clientId, "switched_off", source, true);
        }
        if (row.kind() == ClientKind.MACHINE
                && (!row.memberCanAct() || gate.activeMembership(row.userId()).isEmpty())) {
            throw refused(row, clientId, "member_not_active", source, true);
        }
        if (!entitlements.enabled(FEATURE)) {
            throw refused(row, clientId, "feature_off", source, true);
        }
        String grant = requestParameter(OAuth2ParameterNames.GRANT_TYPE);
        if (grant != null && !row.kind().mayUse(new AuthorizationGrantType(grant))) {
            // Never one kind through the other's flow: a machine application cannot start a code exchange and a user
            // application cannot ask for client credentials.
            throw refused(row, clientId, "wrong_flow", source, true);
        }
    }

    /**
     * The code exchange of a confidential user application needs the PKCE verifier that belongs to the challenge the
     * authorization request carried; a missing or wrong verifier is the protocol's {@code invalid_grant}, like a wrong
     * or used code. A code that does not exist, or belongs to another application, is left to the library's own
     * {@code invalid_grant} (the same answer); nothing is said about which part was wrong.
     */
    private void requireVerifierForCode(ClientStore.ClientRow row, String clientId, String source) {
        if (!AuthorizationGrantType.AUTHORIZATION_CODE.getValue().equals(requestParameter(
                OAuth2ParameterNames.GRANT_TYPE))) {
            return;
        }
        String code = requestParameter(OAuth2ParameterNames.CODE);
        String verifier = requestParameter(PkceParameterNames.CODE_VERIFIER);
        OAuth2Authorization authorization = code == null ? null : transaction.execute(status ->
                authorizations.findByToken(code, new OAuth2TokenType(OAuth2ParameterNames.CODE)));
        if (authorization == null || !row.id().toString().equals(authorization.getRegisteredClientId())) {
            return;
        }
        OAuth2AuthorizationRequest original = authorization.getAttribute(OAuth2AuthorizationRequest.class.getName());
        Object challenge = original == null ? null
                : original.getAdditionalParameters().get(PkceParameterNames.CODE_CHALLENGE);
        if (!(challenge instanceof String text) || !Pkce.verifies(text, verifier)) {
            limiter.recordFailure(source, clientId);
            meters.counter("platform.clients.auth.failures", "reason", "wrong_verifier").increment();
            throw new OAuth2AuthenticationException(new OAuth2Error(OAuth2ErrorCodes.INVALID_GRANT));
        }
    }

    /** One refusal: counted, audited for a known application, and the same words for every cause. */
    private OAuth2AuthenticationException refused(ClientStore.ClientRow row, String clientId, String reason,
            String source, boolean known) {
        limiter.recordFailure(source, clientId);
        meters.counter("platform.clients.auth.failures", "reason", reason).increment();
        if (known && row != null && counters.increment("cauditonce:" + row.id() + ":" + reason,
                limiter.retryAfter()) == 1) {
            audit.clientTokenRefused(row.userId(), row.clientId(), reason, source);
        }
        return new OAuth2AuthenticationException(new OAuth2Error(OAuth2ErrorCodes.INVALID_CLIENT));
    }

    private static String requestParameter(String name) {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest().getParameter(name);
        }
        return null;
    }

    private String source() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            HttpServletRequest request = attributes.getRequest();
            return ClientSource.of(request, trustForwardedFor);
        }
        return "unknown";
    }
}
