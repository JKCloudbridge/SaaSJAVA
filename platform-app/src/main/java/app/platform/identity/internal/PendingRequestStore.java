package app.platform.identity.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Authorization requests that wait for the person to answer (V098, ADR-0300). The table is platform-level, like the
 * authorization records: a request is made before anybody has signed in, so no tenant context is needed to write it. It
 * is found only by the hash of a secret (the secret is given once, to the browser, in the address of the consent page)
 * and only on the host it was made on, which the caller checks against {@link Pending#boundTenantId()}. Only this
 * class names the table {@code oauth_pending_request}.
 *
 * <p>A row holds the text of another party (the address, the state, the challenge): it is never logged, audited or put
 * in a metric. It lives minutes, is decided once, and is removed by the clean-up long after it ended.
 */
@Repository
class PendingRequestStore {

    /**
     * One request. Not a secret itself (the secret is only its hash), but its text is another party's.
     *
     * @param boundTenantId the organization host it arrived on
     * @param redirectUri the address, as the application sent it: it equals a registered one, or a registered loopback
     *        address with a port
     * @param state the application's own state, echoed back untouched, or null
     */
    record Pending(UUID id, UUID boundTenantId, UUID clientRowId, String redirectUri, List<String> scopes,
            String state, String codeChallenge, Instant expiresAt, Instant decidedAt, String outcome) {

        /** Nothing of the other party's text is printed. */
        @Override
        public String toString() {
            return "Pending[" + id + "]";
        }
    }

    private static final String COLUMNS = "id, bound_tenant_id, client_row_id, redirect_uri, "
            + "array_to_string(scopes, ',') as scopes, state, code_challenge, expires_at, decided_at, outcome";

    private final JdbcClient jdbc;

    PendingRequestStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Stores a request and returns its secret, which is shown once and kept nowhere. */
    String create(UUID boundTenantId, UUID clientRowId, String redirectUri, List<String> scopes, String state,
            String codeChallenge, Duration life) {
        String secret = Hashes.randomSecret();
        jdbc.sql("insert into oauth_pending_request (bound_tenant_id, request_hash, client_row_id, redirect_uri, "
                        + "scopes, state, code_challenge, expires_at, created_by, updated_by) values (:tenant, :hash, "
                        + ":client, :redirect, string_to_array(:scopes, ','), :state, :challenge, "
                        + "now() + make_interval(secs => :seconds), :nobody, :nobody)")
                .param("tenant", boundTenantId)
                .param("hash", Hashes.hashed(secret))
                .param("client", clientRowId)
                .param("redirect", redirectUri)
                .param("scopes", String.join(",", scopes))
                .param("state", state, Types.VARCHAR)
                .param("challenge", codeChallenge)
                .param("seconds", (double) life.toSeconds())
                .param("nobody", NOBODY)
                .update();
        return secret;
    }

    /** The request behind a secret while it can still be answered: not expired and not decided. */
    Optional<Pending> findOpen(String secret) {
        if (secret == null || secret.isEmpty() || secret.length() > 128) {
            return Optional.empty();
        }
        return jdbc.sql("select " + COLUMNS + " from oauth_pending_request where request_hash = :hash "
                        + "and decided_at is null and expires_at > now() and deleted_at is null")
                .param("hash", Hashes.hashed(secret))
                .query(PendingRequestStore::row)
                .optional();
    }

    /**
     * Records the answer, once. @return whether this call was the one that decided it (a second answer, from another
     * tab or another instance, loses)
     */
    boolean decide(UUID id, String outcome, UUID actor) {
        return jdbc.sql("update oauth_pending_request set decided_at = now(), outcome = :outcome, "
                        + "updated_by = :actor, version = version + 1 where id = :id and decided_at is null "
                        + "and expires_at > now()")
                .param("outcome", outcome)
                .param("actor", actor)
                .param("id", id)
                .update() == 1;
    }

    /** Removes requests that ended long ago. @return how many */
    int purgeEndedBefore(Duration age) {
        return jdbc.sql("delete from oauth_pending_request where expires_at < now() - make_interval(secs => :seconds)")
                .param("seconds", (double) age.toSeconds())
                .update();
    }

    /** The "actor" of a request that arrived before anybody signed in. */
    private static final UUID NOBODY = new UUID(0L, 0L);

    private static Pending row(ResultSet rs, int row) throws SQLException {
        String scopes = rs.getString("scopes");
        OffsetDateTime decided = rs.getObject("decided_at", OffsetDateTime.class);
        return new Pending(
                rs.getObject("id", UUID.class),
                rs.getObject("bound_tenant_id", UUID.class),
                rs.getObject("client_row_id", UUID.class),
                rs.getString("redirect_uri"),
                scopes == null || scopes.isEmpty() ? List.of() : List.copyOf(Arrays.asList(scopes.split(","))),
                rs.getString("state"),
                rs.getString("code_challenge"),
                rs.getObject("expires_at", OffsetDateTime.class).toInstant(),
                decided == null ? null : decided.toInstant(),
                rs.getString("outcome"));
    }
}
