package app.platform.identity.internal;

import app.platform.licensing.Entitlements;
import java.time.Duration;
import java.util.UUID;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.OAuth2TokenFormat;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The connected applications as the authorization server library sees clients (Sprint 31, ADR-0267; user applications
 * Sprint 31A, ADR-0296). The library's {@link RegisteredClient} is built from the row at every lookup and never stored:
 * the table is the one truth, and a change of the row is seen by the next request on every instance.
 *
 * <p>An application is found only on the host of the organization that registered it (row level security: the lookup
 * runs under the tenant of the host), so the platform host, another organization's host and an unknown identifier all
 * answer the same way: no client. A disabled application is not found either. A <em>user</em> application is found only
 * while the switch of user applications is on and the organization's plan has the feature: with either gone it answers
 * exactly as one that does not exist, at the authorization endpoint, the token endpoint and wherever a grant of it is
 * read, which is how its live tokens stop. The library's own client check is replaced by
 * {@link ClientAuthenticationProvider}, so no secret is held here at all. Not a bean of its own: it is a part of the
 * one
 * repository built in {@link IdentityConfiguration}.
 */
class PersistentRegisteredClients implements RegisteredClientRepository {

    private static final String FEATURE = "integrations";

    private final ClientStore store;
    private final TransactionTemplate transaction;
    private final ClientProperties properties;
    private final IdentityProperties.Tokens tokens;
    private final Entitlements entitlements;

    PersistentRegisteredClients(ClientStore store, TransactionTemplate transaction, ClientProperties properties,
            IdentityProperties.Tokens tokens, Entitlements entitlements) {
        this.store = store;
        this.transaction = transaction;
        this.properties = properties;
        this.tokens = tokens;
        this.entitlements = entitlements;
    }

    @Override
    public void save(RegisteredClient registeredClient) {
        throw new UnsupportedOperationException("Connected applications are registered through ClientRegistry.");
    }

    @Override
    public RegisteredClient findById(String id) {
        UUID row;
        try {
            row = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            return null;
        }
        return build(transaction.execute(status -> store.find(row)).filter(ClientStore.ClientRow::active)
                .filter(this::available).orElse(null));
    }

    @Override
    public RegisteredClient findByClientId(String clientId) {
        if (ClientKind.ofClientId(clientId).isEmpty()) {
            return null;
        }
        return build(transaction.execute(status -> store.findByClientId(clientId))
                .filter(ClientStore.ClientRow::active).filter(this::available).orElse(null));
    }

    /** A user application exists only while its own switch and the plan feature allow it. */
    private boolean available(ClientStore.ClientRow row) {
        return row.kind() == ClientKind.MACHINE
                || (properties.allows(ClientKind.USER_APP) && entitlements.enabled(FEATURE));
    }

    private RegisteredClient build(ClientStore.ClientRow row) {
        if (row == null) {
            return null;
        }
        try {
            return build(row, tokens);
        } catch (IllegalArgumentException e) {
            // A user application with no address in use cannot start a flow: it is as good as not found.
            return null;
        }
    }

    /**
     * The library's view of a row. A machine application: client credentials only, opaque tokens, the life it was
     * given. A user application: the authorization code with PKCE required for every client, consent always required
     * (the library refuses to issue a code without a consent that covers the scopes), the exact addresses registered,
     * and a refresh token that is replaced on every use only when the application was allowed one. A public client
     * proves itself with PKCE alone; a confidential one also sends its secret.
     */
    static RegisteredClient build(ClientStore.ClientRow row, IdentityProperties.Tokens tokens) {
        RegisteredClient.Builder builder = RegisteredClient.withId(row.id().toString()).clientId(row.clientId());
        if (row.kind() == ClientKind.MACHINE) {
            return builder
                    .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                    .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
                    .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                    .scopes(scopes -> scopes.addAll(row.scopes()))
                    .clientSettings(ClientSettings.builder().build())
                    .tokenSettings(TokenSettings.builder()
                            .accessTokenFormat(OAuth2TokenFormat.REFERENCE)
                            .accessTokenTimeToLive(Duration.ofSeconds(row.tokenSeconds()))
                            .build())
                    .build();
        }
        if (row.confidential()) {
            builder.clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                    .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST);
        } else {
            builder.clientAuthenticationMethod(ClientAuthenticationMethod.NONE);
        }
        builder.authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE);
        if (row.allowsRefresh()) {
            builder.authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN);
        }
        row.redirects().forEach(builder::redirectUri);
        return builder
                .scopes(scopes -> scopes.addAll(row.scopes()))
                .clientSettings(ClientSettings.builder().requireProofKey(true).requireAuthorizationConsent(true)
                        .build())
                .tokenSettings(TokenSettings.builder()
                        .accessTokenFormat(OAuth2TokenFormat.REFERENCE)
                        .accessTokenTimeToLive(Duration.ofSeconds(row.tokenSeconds()))
                        .refreshTokenTimeToLive(tokens.refreshIdle())
                        .authorizationCodeTimeToLive(tokens.authorizationCode())
                        .reuseRefreshTokens(false)
                        .build())
                .build();
    }
}
