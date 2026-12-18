package app.platform.identity.internal;

import java.util.function.Consumer;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationContext;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationException;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationValidator;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;

/**
 * Chooses the rule for where the authorization endpoint may send the one-time code, by the <em>client</em> the request
 * names and by nothing else in the request (Sprint 31A, ADR-0297).
 *
 * <ul>
 *   <li>A user application ({@code ua_}): the address must exactly equal one its administrator registered
 *       ({@link UserAppRedirects}); the library's scope check applies as well.</li>
 *   <li>Every other client, the platform's own web client: the rule of {@link CallbackRedirectValidator}, unchanged
 *       (this host's own callback and nothing else).</li>
 * </ul>
 * The client is the one the library found through the repository, so a request cannot name one kind and be judged as
 * another. A refused address is the library's one error for an address it cannot use, which names no part of it and
 * redirects nowhere.
 */
final class ClientAwareRedirectValidator implements Consumer<OAuth2AuthorizationCodeRequestAuthenticationContext> {

    private final CallbackRedirectValidator web;

    ClientAwareRedirectValidator(CallbackRedirectValidator web) {
        this.web = web;
    }

    @Override
    public void accept(OAuth2AuthorizationCodeRequestAuthenticationContext context) {
        RegisteredClient client = context.getRegisteredClient();
        if (client == null || ClientKind.ofClientId(client.getClientId()).orElse(null) != ClientKind.USER_APP) {
            web.accept(context);
            return;
        }
        OAuth2AuthorizationCodeRequestAuthenticationValidator.DEFAULT_SCOPE_VALIDATOR.accept(context);
        OAuth2AuthorizationCodeRequestAuthenticationToken request = context.getAuthentication();
        if (!UserAppRedirects.matches(client.getRedirectUris(), request.getRedirectUri())) {
            OAuth2Error error = new OAuth2Error(OAuth2ErrorCodes.INVALID_REQUEST,
                    "OAuth 2.0 Parameter: " + OAuth2ParameterNames.REDIRECT_URI, null);
            // No redirect to the rejected address: the error is shown by the endpoint itself.
            throw new OAuth2AuthorizationCodeRequestAuthenticationException(error, null);
        }
    }
}
