package app.platform.identity.internal;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.web.authentication.AuthenticationConverter;

/**
 * The reviewed hook that lets a <em>public</em> user application (one that cannot keep a secret, such as a mobile
 * application) be given refresh tokens and use them (Sprint 31A, ADR-0298). The library gives a public client none, so
 * that decision is made here, in one place, and every rule the platform already holds for refresh tokens stays:
 *
 * <ul>
 *   <li><b>Only a client that was allowed one</b>: the registration says so ({@code allows_refresh}), the switch
 *       {@code platform.identity.clients.user-apps.public-refresh} says so, and the library's own condition (the client
 * has the refresh grant) still applies. An application that did not ask for the grant never receives a token.</li>
 *   <li><b>PKCE first</b>: the code exchange of a public client is authenticated by the library, which checks the
 *       verifier; this wrapper only changes how the library <em>names</em> the client afterwards, so the token it makes
 *       includes a refresh token. The rule "the library gives none to a public client" is the library's way of saying
 *       it cannot tell who is asking; here the code, the verifier and the registered address have already said so.</li>
 * <li><b>Rotation with reuse detection</b>: the refresh token is opaque, stored as a hash, replaced on every use, and a
 *       replayed replaced token ends the whole family ({@link AuthorizationStore}, ADR-0019). It is bound to the client
 *       and the person: it cannot be used for another client.</li>
 *   <li><b>No secret to present</b>: a public client refreshes by sending its identifier and the refresh token; the
 *       converter below takes exactly that request and nothing else.</li>
 * </ul>
 */
final class PublicClientRefresh {

    /** How the platform names a public client that presents a refresh token. Never accepted from the wire as such. */
    static final ClientAuthenticationMethod METHOD = new ClientAuthenticationMethod("platform_public_refresh");

    private PublicClientRefresh() {
    }

    /**
     * Turns a refresh request that carries a client identifier of a user application and no credentials into a client
     * authentication of the method above. Anything else (a secret, an authorization header, another kind of client, a
     * repeated parameter) is left to the library's converters.
     */
    static final class Converter implements AuthenticationConverter {

        @Override
        public Authentication convert(HttpServletRequest request) {
            if (!AuthorizationGrantType.REFRESH_TOKEN.getValue().equals(request.getParameter("grant_type"))) {
                return null;
            }
            String[] ids = request.getParameterValues("client_id");
            if (ids == null || ids.length != 1 || request.getParameter("client_secret") != null
                    || request.getHeader("Authorization") != null
                    || ClientKind.ofClientId(ids[0]).orElse(null) != ClientKind.USER_APP) {
                return null;
            }
            return new OAuth2ClientAuthenticationToken(ids[0], METHOD, null, null);
        }
    }

    /**
     * Wraps the library's code-exchange provider: a public user application that has the refresh grant (and the switch
     * is on) is named with {@link #METHOD} for the library's last step, which is the one that decides whether a refresh
     * token is made. The check of the verifier has already happened when the client was authenticated.
     */
    static final class RefreshingCodeProvider implements AuthenticationProvider {

        private final OAuth2AuthorizationCodeAuthenticationProvider library;
        private final ClientProperties properties;

        RefreshingCodeProvider(OAuth2AuthorizationCodeAuthenticationProvider library, ClientProperties properties) {
            this.library = library;
            this.properties = properties;
        }

        @Override
        public Authentication authenticate(Authentication authentication) throws AuthenticationException {
            OAuth2AuthorizationCodeAuthenticationToken token =
                    (OAuth2AuthorizationCodeAuthenticationToken) authentication;
            if (token.getPrincipal() instanceof OAuth2ClientAuthenticationToken client
                    && ClientAuthenticationMethod.NONE.equals(client.getClientAuthenticationMethod())
                    && client.isAuthenticated() && client.getRegisteredClient() != null
                    && refreshable(client.getRegisteredClient())) {
                OAuth2ClientAuthenticationToken named = new OAuth2ClientAuthenticationToken(
                        client.getRegisteredClient(), METHOD, null);
                return library.authenticate(new OAuth2AuthorizationCodeAuthenticationToken(token.getCode(), named,
                        token.getRedirectUri(), token.getAdditionalParameters()));
            }
            return library.authenticate(authentication);
        }

        private boolean refreshable(RegisteredClient client) {
            return properties.userApps().publicRefresh()
                    && ClientKind.ofClientId(client.getClientId()).orElse(null) == ClientKind.USER_APP
                    && client.getAuthorizationGrantTypes().contains(AuthorizationGrantType.REFRESH_TOKEN);
        }

        @Override
        public boolean supports(Class<?> authentication) {
            return library.supports(authentication);
        }
    }
}
