package app.platform.identity.internal;

import app.platform.sharedkernel.lifecycle.WorkerStop;
import java.time.Clock;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Removes login sessions and grants that ended long ago and blanks the address of long-closed invitations
 * ({@link IdentityProperties.Cleanup}, ADR-0057). Runs on every instance that has it switched on; two instances doing
 * the same work at once is harmless (the statements only touch rows that still qualify).
 */
@Component
class IdentityCleanup implements SmartLifecycle {

    private static final Logger LOG = LoggerFactory.getLogger(IdentityCleanup.class);
    private static final java.time.Duration MIN_KEPT_REQUEST = java.time.Duration.ofHours(2);

    private final LoginSessions loginSessions;
    private final AuthorizationStore authorizations;
    private final AccountTokenRepository tokens;
    private final HandoffRepository handoffs;
    private final InvitationRetention invitations;
    private final PendingRequestStore pendingRequests;
    private final Clock clock;
    private final IdentityProperties.Cleanup settings;
    private ScheduledExecutorService executor;

    IdentityCleanup(LoginSessions loginSessions, AuthorizationStore authorizations, AccountTokenRepository tokens,
            HandoffRepository handoffs, InvitationRetention invitations, PendingRequestStore pendingRequests,
            Clock clock, IdentityProperties properties) {
        this.loginSessions = loginSessions;
        this.authorizations = authorizations;
        this.tokens = tokens;
        this.handoffs = handoffs;
        this.invitations = invitations;
        this.pendingRequests = pendingRequests;
        this.clock = clock;
        this.settings = properties.cleanup();
    }

    /** One pass. Public to the package so a test can run it without waiting. */
    void runOnce() {
        int sessions = loginSessions.purgeEndedBefore(settings.keepEnded());
        int grants = authorizations.purgeEnded(settings.keepEnded());
        authorizations.purgeEmbedded(settings.keepEnded());
        int links = tokens.purgeExpiredBefore(clock.instant().minus(settings.keepEnded()));
        int switches = handoffs.purgeExpiredBefore(clock.instant().minus(settings.keepEnded()));
        // Authorization requests of user applications that waited for a person: gone well after they ended (the
        // database refuses to delete one younger than an hour).
        pendingRequests.purgeEndedBefore(settings.keepEnded().compareTo(MIN_KEPT_REQUEST) < 0
                ? MIN_KEPT_REQUEST : settings.keepEnded());
        int blanked = invitations.anonymiseClosedBefore(clock.instant().minus(settings.keepClosedInvitations()));
        if (blanked > 0) {
            LOG.info("Blanked the address of {} closed invitations", blanked);
        }
        if (sessions + grants + links + switches > 0) {
            LOG.info("Removed {} ended login sessions, {} ended grants, {} old link tokens and {} old switch proofs",
                    sessions, grants, links, switches);
        }
    }

    @Override
    public void start() {
        if (!settings.enabled() || executor != null) {
            return;
        }
        executor = Executors.newSingleThreadScheduledExecutor(runnable -> new Thread(runnable, "identity-cleanup"));
        executor.scheduleWithFixedDelay(() -> {
            try {
                runOnce();
            } catch (RuntimeException e) {
                LOG.warn("Identity clean-up failed ({})", e.getClass().getSimpleName());
            }
        }, settings.interval().toMillis(), settings.interval().toMillis(), TimeUnit.MILLISECONDS);
    }

    @Override
    public void stop() {
        if (executor != null) {
            WorkerStop.drain("identity clean-up", executor);
            executor = null;
        }
    }

    @Override
    public void stop(Runnable callback) {
        WorkerStop.concurrently("identity clean-up", this::stop, callback);
    }

    @Override
    public boolean isRunning() {
        return executor != null;
    }
}
