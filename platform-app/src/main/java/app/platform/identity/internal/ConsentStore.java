package app.platform.identity.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The consents of people to user applications (V098, ADR-0299). Tenant-scoped: every statement runs under the tenant
 * context that was open when the transaction began, and row level security refuses anything else, so a consent is found
 * only on the host of the organization it was given in. Only this class names the table {@code oauth_consent}
 * ({@code ClientsArchitectureTest}). A consent is never changed after it is written except for its end mark and "last
 * used"; the database holds the same rules.
 */
@Repository
class ConsentStore {

    /**
     * One consent.
     *
     * @param scopes what the person agreed to, by key
     * @param lastUsedAt when a token that hangs on it was last used (at most one minute behind), or null
     */
    record ConsentRow(UUID id, UUID clientRowId, UUID userId, List<String> scopes, Instant grantedAt,
            Instant lastUsedAt) {
    }

    private static final String COLUMNS = "id, client_row_id, user_id, array_to_string(scopes, ',') as scopes, "
            + "granted_at, last_used_at";

    private final JdbcClient jdbc;

    ConsentStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The consent in force of a person for an application, if there is one. */
    Optional<ConsentRow> liveOf(UUID userId, UUID clientRowId) {
        return jdbc.sql("select " + COLUMNS + " from oauth_consent where user_id = :user and client_row_id = :client "
                        + "and ended_at is null and deleted_at is null")
                .param("user", userId)
                .param("client", clientRowId)
                .query(ConsentStore::row)
                .optional();
    }

    /** A consent by its identifier, only while it is in force. */
    Optional<ConsentRow> findLive(UUID id) {
        return jdbc.sql("select " + COLUMNS + " from oauth_consent where id = :id and ended_at is null "
                        + "and deleted_at is null")
                .param("id", id)
                .query(ConsentStore::row)
                .optional();
    }

    /** A person's own consents in force, newest first. */
    List<ConsentRow> liveOfUser(UUID userId) {
        return jdbc.sql("select " + COLUMNS + " from oauth_consent where user_id = :user and ended_at is null "
                        + "and deleted_at is null order by granted_at desc, id")
                .param("user", userId)
                .query(ConsentStore::row)
                .list();
    }

    /** One of a person's own consents in force: another person's, an ended one and an unknown one are all empty. */
    Optional<ConsentRow> liveOfUser(UUID userId, UUID id) {
        return jdbc.sql("select " + COLUMNS + " from oauth_consent where id = :id and user_id = :user "
                        + "and ended_at is null and deleted_at is null")
                .param("id", id)
                .param("user", userId)
                .query(ConsentStore::row)
                .optional();
    }

    /** Makes a consent in force. The database refuses a second one in force for the same person and application. */
    UUID insert(UUID userId, UUID clientRowId, List<String> scopes) {
        return jdbc.sql("insert into oauth_consent (client_row_id, user_id, scopes, created_by, updated_by) "
                        + "values (:client, :user, string_to_array(:scopes, ','), :user, :user) returning id")
                .param("client", clientRowId)
                .param("user", userId)
                .param("scopes", String.join(",", scopes))
                .query(UUID.class)
                .single();
    }

    /** Ends a consent. @return whether it was in force */
    boolean end(UUID id, String reason, UUID actor) {
        return jdbc.sql("update oauth_consent set ended_at = now(), ended_reason = :reason, updated_by = :actor, "
                        + "version = version + 1 where id = :id and ended_at is null")
                .param("reason", reason)
                .param("actor", actor)
                .param("id", id)
                .update() == 1;
    }

    /** Ends every consent in force for an application (it was removed). @return how many were in force */
    int endAllOfClient(UUID clientRowId, String reason, UUID actor) {
        return jdbc.sql("update oauth_consent set ended_at = now(), ended_reason = :reason, updated_by = :actor, "
                        + "version = version + 1 where client_row_id = :client and ended_at is null")
                .param("reason", reason)
                .param("actor", actor)
                .param("client", clientRowId)
                .update();
    }

    /** How many people have an application authorised now. */
    int countLive(UUID clientRowId) {
        return jdbc.sql("select count(*) from oauth_consent where client_row_id = :client and ended_at is null "
                        + "and deleted_at is null")
                .param("client", clientRowId)
                .query(Integer.class)
                .single();
    }

    /** The count of people for every application at once, for a list. */
    Map<UUID, Integer> countsLive() {
        Map<UUID, Integer> counts = new HashMap<>();
        jdbc.sql("select client_row_id, count(*) as people from oauth_consent where ended_at is null "
                        + "and deleted_at is null group by client_row_id")
                .query((rs, row) -> {
                    counts.put(rs.getObject("client_row_id", UUID.class), rs.getInt("people"));
                    return null;
                })
                .list();
        return counts;
    }

    /** The latest use of any consent of an application, for the administrator's "last used". */
    Optional<Instant> lastUsedOfClient(UUID clientRowId) {
        return jdbc.sql("select max(last_used_at) from oauth_consent where client_row_id = :client "
                        + "and deleted_at is null")
                .param("client", clientRowId)
                .query((rs, row) -> instant(rs, 1))
                .optional();
    }

    /** Says that a token of the person for the application was used (the consent in force, whichever grant it was). */
    void touchLive(UUID userId, UUID clientRowId) {
        jdbc.sql("update oauth_consent set last_used_at = now(), updated_by = :user, version = version + 1 "
                        + "where user_id = :user and client_row_id = :client and ended_at is null")
                .param("user", userId)
                .param("client", clientRowId)
                .update();
    }

    private static ConsentRow row(ResultSet rs, int row) throws SQLException {
        String scopes = rs.getString("scopes");
        return new ConsentRow(
                rs.getObject("id", UUID.class),
                rs.getObject("client_row_id", UUID.class),
                rs.getObject("user_id", UUID.class),
                scopes == null || scopes.isEmpty() ? List.of() : List.copyOf(Arrays.asList(scopes.split(","))),
                rs.getObject("granted_at", OffsetDateTime.class).toInstant(),
                instant(rs, "last_used_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static Instant instant(ResultSet rs, int column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
