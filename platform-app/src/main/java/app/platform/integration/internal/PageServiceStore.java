package app.platform.integration.internal;

import app.platform.integration.internal.CircuitBreaker.Mode;
import app.platform.integration.internal.CircuitBreaker.State;
import app.platform.integration.internal.RateLimiter.Bucket;
import app.platform.sharedkernel.ActorId;
import app.platform.tenant.TenantContexts;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The only class that names {@code page_service} (CP1, ADR-0323). The one address of the organization's own software
 * that
 * its custom pages call through the platform: the address, the state, the number of its signing secret, the pages
 * that may
 * use it, and the circuit breaker and token bucket of the address, kept here and handled under the row's lock so that
 * every
 * instance agrees. It never holds a secret and never what a call carried; the address is the organization's own data
 * and
 * is read only for its own screen and for the call.
 *
 * <p>Every statement runs in the organization's own tenant context, in the caller's transaction, and row level security
 * refuses any other.
 */
@Repository
class PageServiceStore {

    /**
     * A page service as stored.
     *
     * @param allPages whether every page may use it
     * @param pages the chosen pages (empty with {@code allPages})
     * @param circuit the breaker of the address
     * @param bucket the token bucket of the address
     * @param openedAt when the circuit last opened, or null
     */
    record Service(UUID id, String address, SubscriptionMachine.State state, String disabledReason,
            String fingerprint, String verifiedFingerprint, Instant verifiedAt, boolean allPages, List<String> pages,
            int secretNumber, Instant secretMadeAt, Integer previousSecretNumber, Instant previousSecretUntil,
            State circuit, Bucket bucket, Instant openedAt, Instant lastSuccessAt, Instant lastFailureAt,
            String lastFailureReason, Instant createdAt, long version) {

        /** Whether the address answered a test exactly as it stands. */
        boolean verified() {
            return verifiedFingerprint != null && verifiedFingerprint.equals(fingerprint);
        }

        /** The address is the organization's own text: it never appears in a log line that prints the row. */
        @Override
        public String toString() {
            return "Service[" + id + "]";
        }
    }

    private static final String COLUMNS = "id, address, state, disabled_reason, fingerprint, verified_fingerprint, "
            + "verified_at, pages_mode, array_to_string(pages, ',') as pages, secret_number, secret_made_at, "
            + "previous_secret_number, previous_secret_until, circuit_state, consecutive_failures, opened_at, "
            + "open_until, probes_in_flight, probe_started_at, tokens, tokens_at, last_success_at, last_failure_at, "
            + "last_failure_reason, created_at, version";

    private final JdbcClient jdbc;
    private final TenantContexts contexts;

    PageServiceStore(JdbcClient jdbc, TenantContexts contexts) {
        this.jdbc = jdbc;
        this.contexts = contexts;
    }

    // ---- making and changing ----

    /** Makes the service, switched off, with its first secret number and a full bucket. Returns its identifier. */
    UUID insert(String address, String fingerprint, double initialTokens, UUID actor) {
        return jdbc.sql("insert into page_service (address, fingerprint, tokens, created_by, updated_by) "
                        + "values (:address, :fingerprint, :tokens, :actor, :actor) returning id")
                .param("address", address).param("fingerprint", fingerprint).param("tokens", initialTokens)
                .param("actor", actor).query(UUID.class).single();
    }

    /** Changes the address of a switched-off service; it stays off and the last test no longer counts. */
    boolean update(UUID id, long version, String address, String fingerprint, UUID actor) {
        return jdbc.sql("update page_service set address = :address, fingerprint = :fingerprint, "
                        + "disabled_reason = 'changed', version = version + 1, updated_by = :actor "
                        + "where tenant_id = :tenant and id = :id and version = :version and state = 'DISABLED' "
                        + "and deleted_at is null")
                .param("address", address).param("fingerprint", fingerprint).param("actor", actor)
                .param("tenant", tenant()).param("id", id).param("version", version).update() == 1;
    }

    /** Chooses the pages that may use the service; allowed at any time. False when the version is not the one read. */
    boolean savePages(UUID id, long version, boolean allPages, List<String> pages, UUID actor) {
        return jdbc.sql("update page_service set pages_mode = :mode, pages = string_to_array(:pages, ','), "
                        + "version = version + 1, updated_by = :actor where tenant_id = :tenant and id = :id "
                        + "and version = :version and deleted_at is null")
                .param("mode", allPages ? "ALL" : "LISTED").param("pages", allPages ? "" : String.join(",", pages))
                .param("actor", actor).param("tenant", tenant()).param("id", id).param("version", version)
                .update() == 1;
    }

    /** Records that the address answered a test for this fingerprint. */
    void markVerified(UUID id, String fingerprint) {
        jdbc.sql("update page_service set verified_fingerprint = :fingerprint, verified_at = now(), "
                        + "version = version + 1, updated_by = :system where tenant_id = :tenant and id = :id "
                        + "and fingerprint = :fingerprint and deleted_at is null")
                .param("fingerprint", fingerprint).param("system", ActorId.SYSTEM.value())
                .param("tenant", tenant()).param("id", id).update();
    }

    /**
     * Moves the service to a state. Switching on starts afresh: a closed circuit and a full bucket. Returns false when
     * the version is not the one read (a null version skips the check, for the platform's own moves).
     */
    boolean setState(UUID id, Long version, SubscriptionMachine.State state, String disabledReason, double tokens,
            UUID actor) {
        boolean on = state == SubscriptionMachine.State.ACTIVE;
        return jdbc.sql("update page_service set state = :state, disabled_reason = :reason, "
                        + "circuit_state = case when :on then 'CLOSED' else circuit_state end, "
                        + "consecutive_failures = case when :on then 0 else consecutive_failures end, "
                        + "opened_at = case when :on then null else opened_at end, "
                        + "open_until = case when :on then null else open_until end, "
                        + "probes_in_flight = case when :on then 0 else probes_in_flight end, "
                        + "probe_started_at = case when :on then null else probe_started_at end, "
                        + "tokens = case when :on then :tokens else tokens end, "
                        + "tokens_at = case when :on then now() else tokens_at end, "
                        + "version = version + 1, updated_by = :actor where tenant_id = :tenant and id = :id "
                        + "and (cast(:version as bigint) is null or version = :version) and deleted_at is null")
                .param("state", state.name()).param("reason", disabledReason, Types.VARCHAR).param("on", on)
                .param("tokens", tokens).param("actor", actor).param("tenant", tenant()).param("id", id)
                .param("version", version, Types.BIGINT).update() == 1;
    }

    /**
     * Moves a switched-on service between {@code ACTIVE} and {@code FAILING}: what its calls show. Nothing else changes
     * (the breaker and the bucket are not reset).
     */
    void markState(UUID id, SubscriptionMachine.State state) {
        jdbc.sql("update page_service set state = :state, disabled_reason = null, version = version + 1, "
                        + "updated_by = :system where tenant_id = :tenant and id = :id and deleted_at is null "
                        + "and state <> 'DISABLED' and state <> :state")
                .param("state", state.name()).param("system", ActorId.SYSTEM.value()).param("tenant", tenant())
                .param("id", id).update();
    }

    /** Makes a new secret current; the earlier one may keep signing until {@code previousUntil}. */
    boolean rotate(UUID id, int number, Integer previousNumber, Instant previousUntil, UUID actor) {
        return jdbc.sql("update page_service set secret_number = :number, secret_made_at = now(), "
                        + "previous_secret_number = :previous, previous_secret_until = :until, "
                        + "version = version + 1, updated_by = :actor where tenant_id = :tenant and id = :id "
                        + "and deleted_at is null")
                .param("number", number).param("previous", previousNumber, Types.INTEGER)
                .param("until", previousUntil == null ? null : Timestamp.from(previousUntil), Types.TIMESTAMP)
                .param("actor", actor).param("tenant", tenant()).param("id", id).update() == 1;
    }

    /** Ends the overlap: the earlier secret no longer signs. */
    boolean endPrevious(UUID id) {
        return jdbc.sql("update page_service set previous_secret_number = null, previous_secret_until = null, "
                        + "version = version + 1, updated_by = :system where tenant_id = :tenant and id = :id "
                        + "and previous_secret_number is not null")
                .param("system", ActorId.SYSTEM.value()).param("tenant", tenant()).param("id", id).update() == 1;
    }

    /** Removes the service by marking it; it stays removed. */
    boolean remove(UUID id, UUID actor) {
        return jdbc.sql("update page_service set deleted_at = now(), deleted_by = :actor, state = 'DISABLED', "
                        + "disabled_reason = coalesce(disabled_reason, 'switched_off'), version = version + 1, "
                        + "updated_by = :actor where tenant_id = :tenant and id = :id and deleted_at is null")
                .param("actor", actor).param("tenant", tenant()).param("id", id).update() == 1;
    }

    // ---- reading ----

    /** The organization's service, or empty when none was registered. */
    Optional<Service> current() {
        return jdbc.sql("select " + COLUMNS + " from page_service where tenant_id = :tenant and deleted_at is null")
                .param("tenant", tenant()).query((rs, row) -> service(rs)).optional();
    }

    /** The service held until the end of the transaction so that decisions about it are made one at a time. */
    Optional<Service> lock(UUID id) {
        return jdbc.sql("select " + COLUMNS + " from page_service where tenant_id = :tenant and id = :id "
                        + "and deleted_at is null for no key update")
                .param("tenant", tenant()).param("id", id).query((rs, row) -> service(rs)).optional();
    }

    // ---- the circuit breaker, the bucket and what was learned (the row is held by lock) ----

    /** Stores the breaker and the bucket after a decision. */
    void saveFlow(UUID id, State circuit, Bucket bucket, Instant openedAt) {
        jdbc.sql("update page_service set circuit_state = :mode, consecutive_failures = :failures, "
                        + "opened_at = :openedAt, open_until = :openUntil, probes_in_flight = :probes, "
                        + "probe_started_at = :probeAt, tokens = :tokens, tokens_at = :tokensAt, "
                        + "version = version + 1, updated_by = :system where tenant_id = :tenant and id = :id")
                .param("mode", circuit.mode().name()).param("failures", circuit.consecutiveFailures())
                .param("openedAt", ts(openedAt), Types.TIMESTAMP)
                .param("openUntil", ts(circuit.openUntil()), Types.TIMESTAMP)
                .param("probes", circuit.probesInFlight())
                .param("probeAt", ts(circuit.probeStartedAt()), Types.TIMESTAMP)
                .param("tokens", bucket.tokens()).param("tokensAt", ts(bucket.at()))
                .param("system", ActorId.SYSTEM.value()).param("tenant", tenant()).param("id", id).update();
    }

    /** A call was answered: the time of the last success. */
    void markSuccess(UUID id, Instant now) {
        jdbc.sql("update page_service set last_success_at = :now, version = version + 1, updated_by = :system "
                        + "where tenant_id = :tenant and id = :id")
                .param("now", ts(now)).param("system", ActorId.SYSTEM.value()).param("tenant", tenant())
                .param("id", id).update();
    }

    /** A call failed: when and why (a stable key). */
    void markFailure(UUID id, Instant now, String reason) {
        jdbc.sql("update page_service set last_failure_at = :now, last_failure_reason = :reason, "
                        + "version = version + 1, updated_by = :system where tenant_id = :tenant and id = :id")
                .param("now", ts(now)).param("reason", reason).param("system", ActorId.SYSTEM.value())
                .param("tenant", tenant()).param("id", id).update();
    }

    // ---- reading rows ----

    private static Service service(ResultSet rs) throws SQLException {
        int previous = rs.getInt("previous_secret_number");
        Integer previousNumber = rs.wasNull() ? null : previous;
        State circuit = new State(Mode.valueOf(rs.getString("circuit_state")), rs.getInt("consecutive_failures"),
                instant(rs, "open_until"), rs.getInt("probes_in_flight"), instant(rs, "probe_started_at"), null);
        return new Service(rs.getObject("id", UUID.class), rs.getString("address"),
                SubscriptionMachine.State.valueOf(rs.getString("state")), rs.getString("disabled_reason"),
                rs.getString("fingerprint"), rs.getString("verified_fingerprint"), instant(rs, "verified_at"),
                "ALL".equals(rs.getString("pages_mode")), split(rs.getString("pages")), rs.getInt("secret_number"),
                rs.getTimestamp("secret_made_at").toInstant(), previousNumber, instant(rs, "previous_secret_until"),
                circuit, new Bucket(rs.getDouble("tokens"), rs.getTimestamp("tokens_at").toInstant()),
                instant(rs, "opened_at"), instant(rs, "last_success_at"), instant(rs, "last_failure_at"),
                rs.getString("last_failure_reason"), rs.getTimestamp("created_at").toInstant(), rs.getLong("version"));
    }

    private static List<String> split(String joined) {
        return joined == null || joined.isEmpty() ? List.of() : List.copyOf(Arrays.asList(joined.split(",")));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static Timestamp ts(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private UUID tenant() {
        return contexts.require().tenantId().value();
    }
}
