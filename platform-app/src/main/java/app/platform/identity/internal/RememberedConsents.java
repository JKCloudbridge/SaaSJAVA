package app.platform.identity.internal;

import java.util.UUID;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsent;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The library's view of the consents of people (Sprint 31A, ADR-0299): what the person already agreed to for an
 * application, read from {@code oauth_consent}. The library asks it before it makes a one-time code for a client that
 * requires consent, and makes no code unless the consent in force covers every scope asked for. That is a second lock
 * behind the decision service, which writes the consent first: even a bug that skipped the question could not make a
 * code without a consent.
 *
 * <p>Nothing is saved or removed through it: a consent is written by the decision of the person
 * ({@link UserAppAuthorization}) and ended by the person, the administrator or the end of the application, each in its
 * own transaction with its own audit record; the library's own consent page and endpoint are not used.
 */
@Component
class RememberedConsents implements OAuth2AuthorizationConsentService {

    private final ConsentStore consents;
    private final TransactionTemplate transaction;

    RememberedConsents(ConsentStore consents, TransactionTemplate transaction) {
        this.consents = consents;
        this.transaction = transaction;
    }

    @Override
    public void save(OAuth2AuthorizationConsent authorizationConsent) {
        throw new UnsupportedOperationException("Consents are written by the decision of the person.");
    }

    @Override
    public void remove(OAuth2AuthorizationConsent authorizationConsent) {
        throw new UnsupportedOperationException("Consents are ended by the person or the administrator.");
    }

    @Override
    public OAuth2AuthorizationConsent findById(String registeredClientId, String principalName) {
        UUID client;
        UUID user;
        try {
            client = UUID.fromString(registeredClientId);
            user = UUID.fromString(principalName);
        } catch (IllegalArgumentException e) {
            return null;
        }
        return transaction.execute(status -> consents.liveOf(user, client)).map(row -> {
            OAuth2AuthorizationConsent.Builder builder =
                    OAuth2AuthorizationConsent.withId(registeredClientId, principalName);
            row.scopes().forEach(builder::scope);
            return builder.build();
        }).orElse(null);
    }
}
