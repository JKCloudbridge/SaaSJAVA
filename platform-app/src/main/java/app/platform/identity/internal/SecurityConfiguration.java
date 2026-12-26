package app.platform.identity.internal;

import app.platform.licensing.Entitlements;
import app.platform.tenant.OrganizationLimits;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiPaths;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.authentication.ClientSecretAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientCredentialsAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * The two security filter chains (ADR-0019). Spring Security's filter runs after the correlation and tenant filters, so
 * a refusal still carries the request ID, the tenant ID is already in the logs, and the tenant context is open when the
 * token is checked.
 *
 * <ol>
 *   <li><b>The authorization server's endpoints</b> (authorize, token, revoke, key set): the library's own filters,
 * with       the login cookie as the way the authorization endpoint learns who signed in, PKCE required, and the
 * redirect       address restricted to this host's callback.</li>
 *   <li><b>The API</b>: <em>everything denied unless allowed</em>. A short list of public paths (status, the OpenAPI
 *       document, the organization of the host, and the sign-in endpoints); every other request needs a valid token. A
 *       test walks every controller mapping and fails when a path is public without being on that list. State-changing
 *       requests that rely on the cookie need the CSRF header; a request with an {@code Authorization} header cannot be
 *       forged from another site and is exempt.</li>
 * </ol>
 */
@Configuration
@EnableWebSecurity
class SecurityConfiguration {

    /** The only public API paths. Anything else under {@code /api/v1} needs a signed-in caller. */
    static final String[] PUBLIC_GET = {
        ApiPaths.PLATFORM_STATUS, ApiPaths.OPENAPI, ApiPaths.TENANT_CURRENT, ApiPaths.AUTH_CSRF, ApiPaths.AUTH_START,
        ApiPaths.AUTH_CALLBACK, "/error", ApiPaths.PUBLIC_OPENAPI
    };

    /**
     * Public POST paths. Sign-in checks the password itself; refresh and sign-out work from the refresh cookie, so they
     * must be reachable when the access token has already expired. Sign-up and password reset (Sprint 4) are for people
     * who have no session: the request steps are anonymous by nature, and the completing steps are authorized by the
     * one-time token from the e-mailed link. Sprint 5 adds three of the same kind: reading an invitation link,
     * accepting
     * it as a new person (both prove themselves with the link's token), and completing an organization switch on the
     * destination host (it proves itself with the one-time handoff). All of them are still protected by CSRF.
     */
    static final String[] PUBLIC_POST = {ApiPaths.AUTH_SIGN_IN, ApiPaths.AUTH_REFRESH, ApiPaths.AUTH_SIGN_OUT,
        ApiPaths.AUTH_SIGN_UP, ApiPaths.AUTH_SIGN_UP_COMPLETE, ApiPaths.AUTH_PASSWORD_FORGOT,
        ApiPaths.AUTH_PASSWORD_RESET, ApiPaths.AUTH_INVITATION_PREVIEW, ApiPaths.AUTH_INVITATION_ACCEPT_NEW,
        ApiPaths.AUTH_SWITCH_COMPLETE};

    /**
     * The one public path that is not an exact match (Sprint 28, ADR-0221): the receiver of signed changes from an
     * external system, {@code /api/v1/inbound/<connection identity>/<entity>}. It proves itself with a signature over
     * the exact bytes of the body, so it needs no sign-in and, having no cookie to forge, no forgery check.
     */
    static boolean isInbound(HttpServletRequest request) {
        if (!"POST".equals(request.getMethod())) {
            return false;
        }
        String path = request.getRequestURI();
        String prefix = ApiPaths.INBOUND + "/";
        if (!path.startsWith(prefix)) {
            return false;
        }
        String[] rest = path.substring(prefix.length()).split("/", -1);
        return rest.length == 2 && !rest[0].isEmpty() && !rest[1].isEmpty();
    }

    /**
     * A request to the public API (Sprint 30, ADR-0249). It proves itself with a bearer token in the header and with
     * nothing else: the session cookie is never turned into a token for it (and the browser does not send that cookie
     * to this prefix at all), so there is no cookie to forge a request with and no forgery check to ask for.
     */
    static boolean isPublicApi(HttpServletRequest request) {
        return ApiPaths.isPublicApiPath(request.getRequestURI());
    }

    /** Whether the request is for one of the public endpoints (by method and path). */
    static boolean isPublic(HttpServletRequest request) {
        if (isInbound(request) || isPublicApi(request)) {
            return true;
        }
        String path = request.getRequestURI();
        String[] publicPaths = "GET".equals(request.getMethod()) ? PUBLIC_GET
                : "POST".equals(request.getMethod()) ? PUBLIC_POST : new String[0];
        for (String publicPath : publicPaths) {
            if (publicPath.equals(path)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The probes and metrics. They are served on their own port, which only the platform's infrastructure can reach
     * (ADR-0012), and must answer without a sign-in: a load balancer and a metrics collector have none. On the API port
     * these paths are not served at all.
     */
    @Bean
    @Order(0)
    SecurityFilterChain managementChain(HttpSecurity http) throws Exception {
        http.securityMatcher(EndpointRequest.toAnyEndpoint())
                .authorizeHttpRequests(authorize -> authorize.anyRequest().permitAll())
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        return http.build();
    }

    @Bean
    @Order(1)
    SecurityFilterChain authorizationServerChain(HttpSecurity http, RegisteredClientRepository clients,
            OAuth2AuthorizationService authorizations, AuthorizationServerSettings settings,
            OAuth2TokenGenerator<?> tokenGenerator, LoginSessions loginSessions, TenantContexts contexts,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver errors, IdentityProperties properties,
            @Value("${platform.tenancy.trust-forwarded-host:false}") boolean trustForwardedHost,
            ClientStore clientStore, TransactionTemplate transaction, Counters counters,
            ClientProperties clientProperties, Entitlements entitlements, MembershipGate gate, AuthAudit audit,
            MeterRegistry meters, Clock clock, UserAppAuthorization userApps,
            RememberedConsents rememberedConsents) throws Exception {
        ApiSecurityHandlers.EntryPoint entryPoint = new ApiSecurityHandlers.EntryPoint(errors);
        // Where the one-time code may go is decided by the client the request names: this host's own callback for the
        // platform's web client (unchanged), the exactly registered addresses for a user application (ADR-0297).
        ClientAwareRedirectValidator redirects = new ClientAwareRedirectValidator(
                new CallbackRedirectValidator(trustForwardedHost, properties.cookies().secure()));
        // Connected applications (Sprint 31): the client check and the grant of the client-credentials flow are ours;
        // the library does the rest of the flow (ADR-0268, ADR-0270). User applications (Sprint 31A) use the same
        // client
        // check, plus a converter for a public client that refreshes and a wrapper that lets it be given a refresh
        // token (ADR-0298).
        ClientAuthLimiter limiter = new ClientAuthLimiter(counters, clientProperties.failures());
        ClientAuthenticationProvider clientAuthentication = new ClientAuthenticationProvider(clientStore,
                transaction, limiter, counters, clientProperties, properties.tokens(), entitlements, gate,
                authorizations, audit, meters, properties.trustForwardedFor(), clock);
        http.oauth2AuthorizationServer(server -> {
            http.securityMatcher(server.getEndpointsMatcher());
            server.registeredClientRepository(clients)
                    .authorizationService(authorizations)
                    .authorizationConsentService(rememberedConsents)
                    .authorizationServerSettings(settings)
                    .tokenGenerator(tokenGenerator)
                    .clientAuthentication(client -> client
                            .authenticationConverters(converters -> converters.add(new PublicClientRefresh.Converter()))
                            .authenticationProviders(providers -> {
                                providers.removeIf(provider -> provider instanceof ClientSecretAuthenticationProvider);
                                providers.add(0, clientAuthentication);
                            })
                            .errorResponseHandler(
                                    new ClientAuthenticationFailureHandler(limiter.retryAfter().toSeconds())))
                    .tokenEndpoint(token -> token.authenticationProviders(providers -> {
                        for (int index = 0; index < providers.size(); index++) {
                            if (providers.get(index) instanceof OAuth2ClientCredentialsAuthenticationProvider library) {
                                providers.set(index, new ScopedClientCredentialsProvider(library, meters));
                            } else if (providers.get(index)
                                    instanceof OAuth2AuthorizationCodeAuthenticationProvider code) {
                                providers.set(index, new PublicClientRefresh.RefreshingCodeProvider(code,
                                        clientProperties));
                            }
                        }
                    }))
                    .authorizationEndpoint(endpoint -> endpoint.authenticationProviders(providers ->
                            providers.forEach(provider -> {
                                if (provider instanceof OAuth2AuthorizationCodeRequestAuthenticationProvider code) {
                                    code.setAuthenticationValidator(redirects);
                                }
                            })));
        });
        http.authorizeHttpRequests(authorize -> authorize.anyRequest().authenticated())
                .securityContext(context -> context.securityContextRepository(
                        new LoginSessionSecurityContextRepository(loginSessions, contexts)))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(new ApiSecurityHandlers.AuthorizeEntryPoint(entryPoint, userApps))
                        .accessDeniedHandler(new ApiSecurityHandlers.Denied(errors)));
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain apiChain(HttpSecurity http, AuthorizationStore store, TenantContexts contexts,
            MembershipGate gate, AuthAudit audit, PlatformRoleRepository platformRoles, Clock clock,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver errors, IdentityProperties properties,
            OrganizationLimits limits, MachineTokens machineTokens, RateLimits publicLimits,
            RateLimitProperties publicLimitProperties, MeterRegistry meters,
            @Value("${platform.publicapi.limits.max-bulk-body-bytes:8388608}") int maxBulkBodyBytes)
            throws Exception {
        ApiSecurityHandlers.EntryPoint entryPoint = new ApiSecurityHandlers.EntryPoint(errors);
        ApiSecurityHandlers.Denied denied = new ApiSecurityHandlers.Denied(errors);

        CookieCsrfTokenRepository cookieTokens = CookieCsrfTokenRepository.withHttpOnlyFalse();
        cookieTokens.setCookiePath("/");
        cookieTokens.setCookieCustomizer(cookie -> cookie.sameSite("Strict").secure(properties.cookies().secure()));
        CsrfTokenRepository csrfTokens = new StableCsrfTokens(cookieTokens);
        // The browser script reads the cookie and sends it back as a header; the token is not secret from that script.
        CsrfTokenRequestAttributeHandler csrfHandler = new CsrfTokenRequestAttributeHandler();

        RequestMatcher hasAuthorizationHeader = request -> {
            String header = request.getHeader("Authorization");
            return header != null && header.regionMatches(true, 0, "Bearer ", 0, 7);
        };

        http.cors(cors -> cors.configurationSource(new EmbeddedCors()))
                .csrf(csrf -> csrf.csrfTokenRepository(csrfTokens).csrfTokenRequestHandler(csrfHandler)
                        .ignoringRequestMatchers(hasAuthorizationHeader, SecurityConfiguration::isInbound,
                                SecurityConfiguration::isPublicApi))
                .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable())
                .formLogin(login -> login.disable())
                .httpBasic(basic -> basic.disable())
                .logout(logout -> logout.disable())
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.GET, PUBLIC_GET).permitAll()
                        .requestMatchers(HttpMethod.POST, PUBLIC_POST).permitAll()
                        .requestMatchers(SecurityConfiguration::isInbound).permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(resource -> resource
                        .bearerTokenResolver(new TokenAuthentication.Resolver())
                        .opaqueToken(token -> token
                                .introspector(new TokenAuthentication.Introspector(store, gate, audit,
                                        platformRoles, clock, properties.tokens().platformSessionMax(),
                                        machineTokens)))
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(denied))
                .exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(denied))
                // The cookie becomes a header only after the forgery check, so a cookie alone never skips that check.
                .addFilterBefore(new TokenAuthentication.CookieTokenFilter(SecurityConfiguration::isPublic),
                        BearerTokenAuthenticationFilter.class)
                // The token of a custom page's script reaches the data interface and nothing else (ADR-0127).
                .addFilterAfter(new EmbeddedAccessFilter(denied), BearerTokenAuthenticationFilter.class)
                // The token of a connected application reaches the public API and nothing else (ADR-0271).
                .addFilterAfter(new ClientTokenAccessFilter(denied), EmbeddedAccessFilter.class)
                // What a token may reach of the public API: the scopes it carries (ADR-0249, ADR-0270).
                .addFilterAfter(new PublicApiAccessFilter(denied), ClientTokenAccessFilter.class)
                .addFilterAfter(new UserContextFilter(contexts), BearerTokenAuthenticationFilter.class)
                // Once the caller is a known member: a stranger cannot use up an organization's turns (ADR-0108).
                .addFilterAfter(limits.requestFilter(), UserContextFilter.class)
                // The rate and the quota of the public API, counted once the caller is a known member of the
                // organization the host names and the token is allowed to reach the operation (ADR-0280); fails open
                // on its own faults, never on abuse.
                .addFilterAfter(new PublicRateLimitFilter(publicLimits, publicLimitProperties, contexts, errors,
                        meters, maxBulkBodyBytes), PublicApiAccessFilter.class);
        return http.build();
    }

    /**
     * The token cookie, kept as it is. The framework clears the cookie when a request is authenticated (a rule made for
     * sessions that change at sign-in) and a page that sends several requests at once then has a moment with no token:
     * the request that starts in it is refused as a forgery. Here the caller is known by a token on every request and
     * there is no session to fix, so the clearing is not carried out; the cookie keeps one value for as long as the
     * browser holds it, still same-site strict and still compared with the header.
     */
    private static final class StableCsrfTokens implements CsrfTokenRepository {

        private final CsrfTokenRepository cookies;

        StableCsrfTokens(CsrfTokenRepository cookies) {
            this.cookies = cookies;
        }

        @Override
        public CsrfToken generateToken(HttpServletRequest request) {
            return cookies.generateToken(request);
        }

        @Override
        public void saveToken(CsrfToken token, HttpServletRequest request, HttpServletResponse response) {
            if (token != null) {
                cookies.saveToken(token, request, response);
            }
        }

        @Override
        public CsrfToken loadToken(HttpServletRequest request) {
            return cookies.loadToken(request);
        }
    }

    /** Makes sure the CSRF cookie is sent: the framework creates the token lazily and a page needs it to post. */
    private static final class CsrfCookieFilter extends OncePerRequestFilter {

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                FilterChain chain) throws ServletException, IOException {
            CsrfToken token = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
            if (token != null) {
                token.getToken();
            }
            chain.doFilter(request, response);
        }
    }
}
