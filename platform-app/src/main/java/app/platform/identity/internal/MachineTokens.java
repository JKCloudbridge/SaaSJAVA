package app.platform.identity.internal;

import app.platform.licensing.Entitlements;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * What is judged on every request that carries the token of a connected application of either kind, beyond what is
 * judged for any token (Sprint 31, ADR-0269; user applications Sprint 31A, ADR-0301): the switches, the plan feature,
 * and the registration as it is now. A token is only a reference to a grant; what the application may do is read from
 * the registration at the moment of the request, so a narrowing, a switch-off or a removal is seen by the very next
 * request on every instance, whatever the token says.
 *
 * <p>The scopes are those of the token that the registration still holds; for a user application they are also limited
 * to what the person's consent in force still covers, so a consent that was taken back stops the token even before the
 * grants are marked. The object list is the registration's own. All of it can only narrow. Nothing here grants
 * anything;
 * the member behind the token (the registered one for a machine application, the consenting person for a user
 * application) decides every record and field.
 *
 * <p>A grant is used only through its own kind's flow: a grant that names a secret belongs to a machine application and
 * one that does not to a user application, and a grant whose application is of the other kind is refused.
 */
@Component
class MachineTokens {

    private static final Logger LOG = LoggerFactory.getLogger(MachineTokens.class);
    private static final String FEATURE = "integrations";

    /**
     * What an application may do right now.
     *
     * @param clientId the public identifier of the application (not a secret)
     * @param scopes the scopes of the token that the application, and for a user application the consent, still hold
     * @param objects the only objects it may use, or null for every object its member may reach
     */
    record Live(String clientId, Set<String> scopes, Set<String> objects) {
    }

    private final ClientStore store;
    private final ConsentStore consents;
    private final TransactionTemplate transaction;
    private final ClientProperties properties;
    private final Entitlements entitlements;
    private final Counters counters;

    MachineTokens(ClientStore store, ConsentStore consents, TransactionTemplate transaction,
            ClientProperties properties, Entitlements entitlements, Counters counters) {
        this.store = store;
        this.consents = consents;
        this.transaction = transaction;
        this.properties = properties;
        this.entitlements = entitlements;
        this.counters = counters;
    }

    /**
     * Judges the grant of an application.
     *
     * @return what it may do, or empty when the token must not be used: a switch is off, the plan lacks the feature,
     * the
     *         application is off or gone, the grant does not match the kind of its application, or (user application)
     *         the person's consent is no longer in force
     */
    Optional<Live> check(AuthorizationStore.Introspected grant) {
        if (!properties.enabled() || !entitlements.enabled(FEATURE)) {
            return Optional.empty();
        }
        Optional<Live> live = transaction.execute(status -> judge(grant));
        if (live == null || live.isEmpty()) {
            return Optional.empty();
        }
        touch(grant);
        return live;
    }

    private Optional<Live> judge(AuthorizationStore.Introspected grant) {
        Optional<ClientStore.ClientRow> found = store.find(grant.clientRowId());
        if (found.isEmpty() || !found.get().active()) {
            return Optional.empty();
        }
        ClientStore.ClientRow row = found.get();
        // Never one kind through the other's flow: only a machine application's grant names a secret.
        if (!properties.allows(row.kind()) || (row.kind() == ClientKind.MACHINE) != grant.machine()) {
            return Optional.empty();
        }
        Set<String> scopes = new LinkedHashSet<>(grant.scopes());
        scopes.retainAll(row.scopes());
        if (row.kind() == ClientKind.USER_APP) {
            Optional<ConsentStore.ConsentRow> consent = consents.liveOf(grant.userId(), row.id());
            if (consent.isEmpty()) {
                return Optional.empty();
            }
            scopes.retainAll(consent.get().scopes());
        }
        Set<String> objects = row.objects() == null ? null : Set.copyOf(row.objects());
        return Optional.of(new Live(row.clientId(), Set.copyOf(scopes), objects));
    }

    /**
     * Says that the secret (machine) or the consent (user application) was used, at most once in the interval for one
     * application: no row is written on every request. A failure to write never fails the request.
     */
    private void touch(AuthorizationStore.Introspected grant) {
        boolean machine = grant.machine();
        String key = machine ? "clientuse:" + grant.clientRowId()
                : "consentuse:" + grant.clientRowId() + ":" + grant.userId();
        if (counters.increment(key, properties.lastUsedInterval()) != 1) {
            return;
        }
        try {
            transaction.executeWithoutResult(status -> {
                if (machine) {
                    store.touchSecret(grant.secretId(), grant.userId());
                } else {
                    consents.touchLive(grant.userId(), grant.clientRowId());
                }
            });
        } catch (RuntimeException e) {
            // "Last used" is for people to read; a request that is otherwise good is never refused because of it.
            LOG.warn("The last use of a connected application could not be written ({})",
                    e.getClass().getSimpleName());
        }
    }
}
