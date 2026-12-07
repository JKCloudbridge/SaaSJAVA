package app.platform.publicapi.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sharedkernel.ActorId;
import app.platform.sharedkernel.TenantId;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestDatabase;
import app.platform.testsupport.tenancy.SqlWork;
import app.platform.testsupport.tenancy.TenantFixtures;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * What the database itself holds for applications for people (V098, ADR-0296 to ADR-0301), whatever the application
 * does: a user application names no member and a machine application always does, and neither kind changes; the
 * redirect
 * addresses are of one shape, never edited, never deleted, at most five in use; a consent never changes except for its
 * end
 * mark and "last used", ends once, is never deleted and is one in force for a person and an application; a pending
 * request
 * is decided once and only an old one is removed; and a delegated grant always names its consent. Each rule is tried
 * with
 * direct statements as the application role and as the owner of the database, because a revoked grant would not hold.
 */
@PlatformIntegrationTest
class UserAppGuardIT {

    enum Role { APP, OWNER }

    private static final UUID ACTOR = ActorId.SYSTEM.value();
    private static final String CHECK_VIOLATION = "23514";
    private static final String UNIQUE_VIOLATION = "23505";

    /** The rows a test needs: a person, a user application, a machine application of that person. */
    private record Ids(UUID user, UUID membership, UUID app, UUID machine) {
    }

    private static <T> T inTransaction(Role role, TenantId tenant, SqlWork<T> work) throws SQLException {
        if (role == Role.APP) {
            return TenantFixtures.asTenant(tenant, work);
        }
        try (Connection connection = TestDatabase.ownerConnection()) {
            connection.setAutoCommit(false);
            try {
                TenantFixtures.setTenant(connection, tenant);
                T result = work.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        }
    }

    private static Throwable attempt(Role role, TenantId tenant, SqlWork<?> work) {
        try {
            inTransaction(role, tenant, work);
            return null;
        } catch (SQLException e) {
            return e;
        }
    }

    private static String state(Throwable failure) {
        return failure instanceof SQLException sql ? sql.getSQLState() : null;
    }

    private static int update(Connection connection, String sql, Object... parameters) throws SQLException {
        return TenantFixtures.update(connection, sql, parameters);
    }

    private static long rows(TenantId tenant, String sql, Object... parameters) throws SQLException {
        return TenantFixtures.asTenant(tenant, connection -> TenantFixtures.count(connection, sql, parameters));
    }

    private static String id(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 24);
    }

    private static final String USER_APP = "insert into oauth_client (id, tenant_id, client_id, name, scopes, "
            + "token_seconds, kind, confidential, created_by, updated_by) values (?, ?, ?, 'guard', "
            + "array['records.read'], 900, 'USER_APP', true, ?, ?)";

    private static final String MACHINE = "insert into oauth_client (id, tenant_id, client_id, name, membership_id, "
            + "user_id, scopes, token_seconds, created_by, updated_by) values (?, ?, ?, 'guard', ?, ?, "
            + "array['records.read'], 900, ?, ?)";

    private static final String REDIRECT = "insert into oauth_client_redirect (tenant_id, client_row_id, uri, "
            + "created_by, updated_by) values (?, ?, ?, ?, ?)";

    private static final String CONSENT = "insert into oauth_consent (tenant_id, client_row_id, user_id, scopes, "
            + "created_by, updated_by) values (?, ?, ?, array['records.read'], ?, ?)";

    private static Ids world(TenantId tenant) throws SQLException {
        Ids ids = new Ids(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        inTransaction(Role.APP, tenant, connection -> {
            update(connection, "insert into platform_user (id, email, display_name, created_by, updated_by) "
                    + "values (?, ?, 'Probe', ?, ?)", ids.user(), "probe-" + ids.user() + "@example.test", ACTOR,
                    ACTOR);
            update(connection, "insert into membership (id, tenant_id, user_id, created_by, updated_by) "
                    + "values (?, ?, ?, ?, ?)", ids.membership(), tenant.value(), ids.user(), ACTOR, ACTOR);
            update(connection, USER_APP, ids.app(), tenant.value(), id("ua_"), ACTOR, ACTOR);
            update(connection, MACHINE, ids.machine(), tenant.value(), id("ca_"), ids.membership(), ids.user(),
                    ACTOR, ACTOR);
            return null;
        });
        return ids;
    }

    // ---- the kind ----

    @Test
    void aUserApplicationNamesNoMemberAndAMachineApplicationAlwaysDoesAndTheIdentifierSaysWhichIsWhich()
            throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        Ids ids = world(tenant);

        for (Role role : Role.values()) {
            assertThat(state(attempt(role, tenant, connection -> update(connection,
                    "insert into oauth_client (tenant_id, client_id, name, membership_id, user_id, scopes, "
                            + "token_seconds, kind, confidential, created_by, updated_by) values (?, ?, 'x', ?, ?, "
                            + "array['records.read'], 900, 'USER_APP', true, ?, ?)", tenant.value(), id("ua_"),
                    ids.membership(), ids.user(), ACTOR, ACTOR)))).as(role + " a user application with a member")
                    .isEqualTo(CHECK_VIOLATION);
            assertThat(state(attempt(role, tenant, connection -> update(connection,
                    "insert into oauth_client (tenant_id, client_id, name, scopes, token_seconds, created_by, "
                            + "updated_by) values (?, ?, 'x', array['records.read'], 900, ?, ?)", tenant.value(),
                    id("ca_"), ACTOR, ACTOR)))).as(role + " a machine application with no member")
                    .isEqualTo(CHECK_VIOLATION);
            assertThat(state(attempt(role, tenant, connection -> update(connection, USER_APP, UUID.randomUUID(),
                    tenant.value(), id("ca_"), ACTOR, ACTOR)))).as(role + " a user application called ca_")
                    .isEqualTo(CHECK_VIOLATION);
            assertThat(state(attempt(role, tenant, connection -> update(connection, MACHINE, UUID.randomUUID(),
                    tenant.value(), id("ua_"), ids.membership(), ids.user(), ACTOR, ACTOR)))).as(role
                    + " a machine application called ua_").isEqualTo(CHECK_VIOLATION);
            assertThat(state(attempt(role, tenant, connection -> update(connection,
                    "insert into oauth_client (tenant_id, client_id, name, membership_id, user_id, scopes, "
                            + "token_seconds, confidential, created_by, updated_by) values (?, ?, 'x', ?, ?, "
                            + "array['records.read'], 900, false, ?, ?)", tenant.value(), id("ca_"),
                    ids.membership(), ids.user(), ACTOR, ACTOR)))).as(role + " a machine application with no secret")
                    .isEqualTo(CHECK_VIOLATION);
            assertThat(state(attempt(role, tenant, connection -> update(connection,
                    "insert into oauth_client (tenant_id, client_id, name, membership_id, user_id, scopes, "
                            + "token_seconds, allows_refresh, created_by, updated_by) values (?, ?, 'x', ?, ?, "
                            + "array['records.read'], 900, true, ?, ?)", tenant.value(), id("ca_"),
                    ids.membership(), ids.user(), ACTOR, ACTOR)))).as(role + " a machine application that refreshes")
                    .isEqualTo(CHECK_VIOLATION);
        }
    }

    @Test
    void theKindAndTheSecretKeepingOfAnApplicationNeverChange() throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        Ids ids = world(tenant);

        for (Role role : Role.values()) {
            assertThat(state(attempt(role, tenant, connection -> update(connection, "update oauth_client set "
                    + "kind = 'MACHINE', version = version + 1, updated_by = ? where id = ?", ACTOR, ids.app()))))
                    .as(role + " kind").isEqualTo(CHECK_VIOLATION);
            assertThat(state(attempt(role, tenant, connection -> update(connection, "update oauth_client set "
                    + "confidential = false, version = version + 1, updated_by = ? where id = ?", ACTOR,
                    ids.app())))).as(role + " confidential").isEqualTo(CHECK_VIOLATION);
            assertThat(state(attempt(role, tenant, connection -> update(connection, "update oauth_client set "
                    + "user_id = ?, version = version + 1, updated_by = ? where id = ?", ids.user(), ACTOR,
                    ids.app())))).as(role + " a member given to a user application").isEqualTo(CHECK_VIOLATION);
        }
    }

    // ---- the redirect addresses ----

    @Test
    void anAddressIsOfOneShapeAndOnlyAUserApplicationHasThem() throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        Ids ids = world(tenant);
        List<String> bad = List.of("http://app.example.test/cb", "https://App.example.test/cb",
                "https://app.example.test",
                "https://app.example.test/cb?x=1", "https://app.example.test/cb#f", "https://*.example.test/cb",
                "https://app.example.test/c%62", "https://app.example.test/c b", "https://app.example.test/c\\b",
                "http://127.0.0.1:8080/cb", "myapp://callback", "https://x", "");

        for (Role role : Role.values()) {
            for (String address : bad) {
                assertThat(state(attempt(role, tenant, connection -> update(connection, REDIRECT, tenant.value(),
                        ids.app(), address, ACTOR, ACTOR)))).as(role + " " + address).isEqualTo(CHECK_VIOLATION);
            }
            assertThat(state(attempt(role, tenant, connection -> update(connection, REDIRECT, tenant.value(),
                    ids.machine(), "https://app.example.test/m-" + role, ACTOR, ACTOR))))
                    .as(role + " an address of a machine application").isEqualTo(CHECK_VIOLATION);
        }
    }

    @Test
    void anAddressNeverChangesIsEndedOnceAndIsNeverDeleted() throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        Ids ids = world(tenant);
        inTransaction(Role.APP, tenant, connection -> update(connection, REDIRECT, tenant.value(), ids.app(),
                "https://app.example.test/callback", ACTOR, ACTOR));

        for (Role role : Role.values()) {
            assertThat(state(attempt(role, tenant, connection -> update(connection,
                    "update oauth_client_redirect set uri = 'https://evil.example.test/cb', version = version + 1, "
                            + "updated_by = ? where client_row_id = ?", ACTOR, ids.app())))).as(role + " edited")
                    .isEqualTo(CHECK_VIOLATION);
            assertThat(state(attempt(role, tenant, connection -> update(connection,
                    "delete from oauth_client_redirect where client_row_id = ?", ids.app())))).as(role + " deleted")
                    .isIn(null, CHECK_VIOLATION);
        }
        assertThat(rows(tenant, "select count(*) from oauth_client_redirect where client_row_id = ?", ids.app()))
                .isEqualTo(1);
        inTransaction(Role.APP, tenant, connection -> update(connection, "update oauth_client_redirect set "
                + "ended_at = now(), ended_reason = 'replaced', version = version + 1, updated_by = ? "
                + "where client_row_id = ?", ACTOR, ids.app()));
        for (Role role : Role.values()) {
            assertThat(state(attempt(role, tenant, connection -> update(connection,
                    "update oauth_client_redirect set ended_at = null, ended_reason = null, version = version + 1, "
                            + "updated_by = ? where client_row_id = ?", ACTOR, ids.app())))).as(role + " revived")
                    .isEqualTo(CHECK_VIOLATION);
        }
    }

    @Test
    void anApplicationHasAtMostFiveAddressesInUseAndAnAddressIsInUseOnce() throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        Ids ids = world(tenant);
        for (int i = 0; i < 5; i++) {
            String address = "https://app.example.test/cb" + i;
            inTransaction(Role.APP, tenant, connection -> update(connection, REDIRECT, tenant.value(), ids.app(),
                    address, ACTOR, ACTOR));
        }

        for (Role role : Role.values()) {
            assertThat(state(attempt(role, tenant, connection -> update(connection, REDIRECT, tenant.value(),
                    ids.app(), "https://app.example.test/sixth", ACTOR, ACTOR)))).as(role + " a sixth")
                    .isEqualTo(CHECK_VIOLATION);
            assertThat(state(attempt(role, tenant, connection -> update(connection, REDIRECT, tenant.value(),
                    ids.app(), "https://app.example.test/cb0", ACTOR, ACTOR)))).as(role + " the same twice")
                    .isIn(UNIQUE_VIOLATION, CHECK_VIOLATION);
        }
    }

    // ---- the consents ----

    @Test
    void aConsentNeverChangesExceptForItsEndAndItsLastUseAndOnlyOneIsInForce() throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        Ids ids = world(tenant);
        inTransaction(Role.APP, tenant, connection -> update(connection, CONSENT, tenant.value(), ids.app(),
                ids.user(), ACTOR, ACTOR));

        for (Role role : Role.values()) {
            assertThat(state(attempt(role, tenant, connection -> update(connection,
                    "update oauth_consent set scopes = array['records.write'], version = version + 1, updated_by = ? "
                            + "where user_id = ?", ACTOR, ids.user())))).as(role + " scopes")
                    .isEqualTo(CHECK_VIOLATION);
            assertThat(state(attempt(role, tenant, connection -> update(connection,
                    "update oauth_consent set user_id = ?, version = version + 1, updated_by = ? where user_id = ?",
                    UUID.randomUUID(), ACTOR, ids.user())))).as(role + " person").isIn(CHECK_VIOLATION, "23503");
            assertThat(state(attempt(role, tenant, connection -> update(connection, CONSENT, tenant.value(),
                    ids.app(), ids.user(), ACTOR, ACTOR)))).as(role + " a second one in force")
                    .isEqualTo(UNIQUE_VIOLATION);
            assertThat(state(attempt(role, tenant, connection -> update(connection,
                    "delete from oauth_consent where user_id = ?", ids.user())))).as(role + " deleted")
                    .isIn(null, CHECK_VIOLATION);
            assertThat(state(attempt(role, tenant, connection -> update(connection, CONSENT, tenant.value(),
                    ids.machine(), ids.user(), ACTOR, ACTOR)))).as(role + " a consent to a machine application")
                    .isEqualTo(CHECK_VIOLATION);
        }
        assertThat(rows(tenant, "select count(*) from oauth_consent where user_id = ?", ids.user())).isEqualTo(1);
        assertThat(state(attempt(Role.APP, tenant, connection -> update(connection, "update oauth_consent set "
                + "last_used_at = now(), version = version + 1, updated_by = ? where user_id = ?", ACTOR,
                ids.user())))).as("last use moves forward").isNull();
        for (Role role : Role.values()) {
            assertThat(state(attempt(role, tenant, connection -> update(connection, "update oauth_consent set "
                    + "last_used_at = now() - interval '1 day', version = version + 1, updated_by = ? "
                    + "where user_id = ?", ACTOR, ids.user())))).as(role + " last use back").isEqualTo(CHECK_VIOLATION);
        }
    }

    @Test
    void aConsentEndsOnceAndTheEndIsFinalAndANewOneMayThenBeMade() throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        Ids ids = world(tenant);
        inTransaction(Role.APP, tenant, connection -> update(connection, CONSENT, tenant.value(), ids.app(),
                ids.user(), ACTOR, ACTOR));
        inTransaction(Role.APP, tenant, connection -> update(connection, "update oauth_consent set ended_at = now(), "
                + "ended_reason = 'revoked', version = version + 1, updated_by = ? where user_id = ?", ACTOR,
                ids.user()));

        for (Role role : Role.values()) {
            assertThat(state(attempt(role, tenant, connection -> update(connection, "update oauth_consent set "
                    + "ended_reason = 'superseded', version = version + 1, updated_by = ? where user_id = ?", ACTOR,
                    ids.user())))).as(role + " end changed").isEqualTo(CHECK_VIOLATION);
            assertThat(state(attempt(role, tenant, connection -> update(connection, "update oauth_consent set "
                    + "ended_at = null, ended_reason = null, version = version + 1, updated_by = ? where user_id = ?",
                    ACTOR, ids.user())))).as(role + " revived").isEqualTo(CHECK_VIOLATION);
        }
        assertThat(state(attempt(Role.APP, tenant, connection -> update(connection, CONSENT, tenant.value(),
                ids.app(), ids.user(), ACTOR, ACTOR)))).as("a new one after the end").isNull();
    }

    // ---- the pending requests ----

    private static final String PENDING = "insert into oauth_pending_request (id, bound_tenant_id, request_hash, "
            + "client_row_id, redirect_uri, scopes, state, code_challenge, expires_at, created_by, updated_by) "
            + "values (?, ?, ?, ?, 'https://app.example.test/callback', array['records.read'], 's', ?, "
            + "now() + make_interval(secs => ?), ?, ?)";

    private static String hash() {
        return "sha256:" + UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString()
                .replace("-", "");
    }

    @Test
    void aPendingRequestIsDecidedOnceAndOnlyOldOnesAreRemoved() throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        Ids ids = world(tenant);
        UUID recent = UUID.randomUUID();
        UUID old = UUID.randomUUID();
        String challenge = "a".repeat(43);
        inTransaction(Role.APP, tenant, connection -> {
            update(connection, PENDING, recent, tenant.value(), hash(), ids.app(), challenge, 600.0, ACTOR, ACTOR);
            update(connection, PENDING, old, tenant.value(), hash(), ids.app(), challenge, -7200.0, ACTOR, ACTOR);
            return null;
        });

        for (Role role : Role.values()) {
            assertThat(state(attempt(role, tenant, connection -> update(connection, "update oauth_pending_request "
                    + "set redirect_uri = 'https://evil.example.test/cb', version = version + 1, updated_by = ? "
                    + "where id = ?", ACTOR, recent)))).as(role + " edited").isEqualTo(CHECK_VIOLATION);
            assertThat(state(attempt(role, tenant, connection -> update(connection,
                    "delete from oauth_pending_request where id = ?", recent)))).as(role + " a recent one removed")
                    .isEqualTo(CHECK_VIOLATION);
        }
        inTransaction(Role.APP, tenant, connection -> update(connection, "update oauth_pending_request set "
                + "decided_at = now(), outcome = 'ALLOWED', version = version + 1, updated_by = ? where id = ?",
                ACTOR, recent));
        for (Role role : Role.values()) {
            assertThat(state(attempt(role, tenant, connection -> update(connection, "update oauth_pending_request "
                    + "set outcome = 'DENIED', version = version + 1, updated_by = ? where id = ?", ACTOR, recent))))
                    .as(role + " decided twice").isEqualTo(CHECK_VIOLATION);
        }
        assertThat(state(attempt(Role.APP, tenant, connection -> update(connection,
                "delete from oauth_pending_request where id = ?", old)))).as("an old one is removed").isNull();
    }

    @Test
    void aPendingRequestHasTheShapeOfAHashAndAChallenge() throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        Ids ids = world(tenant);

        for (Role role : Role.values()) {
            assertThat(state(attempt(role, tenant, connection -> update(connection, PENDING, UUID.randomUUID(),
                    tenant.value(), "not-a-hash", ids.app(), "a".repeat(43), 600.0, ACTOR, ACTOR)))).as(role
                    + " hash").isEqualTo(CHECK_VIOLATION);
            assertThat(state(attempt(role, tenant, connection -> update(connection, PENDING, UUID.randomUUID(),
                    tenant.value(), hash(), ids.app(), "short", 600.0, ACTOR, ACTOR)))).as(role + " challenge")
                    .isEqualTo(CHECK_VIOLATION);
        }
    }

    // ---- the grants ----

    private static final String GRANT = "insert into oauth2_authorization (registered_client_id, principal_name, "
            + "authorization_grant_type, user_id, security_version, %s created_by, updated_by) "
            + "values ('c', 'p', ?, ?, 0, %s ?, ?)";

    @Test
    void aDelegatedGrantAlwaysNamesItsConsentAndNoOtherKindOfGrantDoes() throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        Ids ids = world(tenant);
        UUID consent = UUID.randomUUID();
        inTransaction(Role.APP, tenant, connection -> update(connection,
                "insert into oauth_consent (id, tenant_id, client_row_id, user_id, scopes, created_by, updated_by) "
                        + "values (?, ?, ?, ?, array['records.read'], ?, ?)", consent, tenant.value(), ids.app(),
                ids.user(), ACTOR, ACTOR));

        for (Role role : Role.values()) {
            assertThat(state(attempt(role, tenant, connection -> update(connection, String.format(GRANT,
                    "oauth_client_id,", "?,"), "authorization_code", ids.user(), ids.app(), ACTOR, ACTOR))))
                    .as(role + " an application's code grant without a consent").isEqualTo(CHECK_VIOLATION);
            assertThat(state(attempt(role, tenant, connection -> update(connection, String.format(GRANT,
                    "consent_id,", "?,"), "authorization_code", ids.user(), consent, ACTOR, ACTOR))))
                    .as(role + " a consent without an application").isEqualTo(CHECK_VIOLATION);
            assertThat(state(attempt(role, tenant, connection -> update(connection, String.format(GRANT,
                    "oauth_client_id, consent_id,", "?, ?,"), "client_credentials", ids.user(), ids.machine(),
                    consent, ACTOR, ACTOR)))).as(role + " a consent on a machine grant").isEqualTo(CHECK_VIOLATION);
            assertThat(state(attempt(role, tenant, connection -> update(connection, String.format(GRANT,
                    "oauth_client_id, consent_id,", "?, ?,"), "authorization_code", ids.user(), ids.app(), consent,
                    ACTOR, ACTOR)))).as(role + " the complete delegated grant").isNull();
            assertThat(state(attempt(role, tenant, connection -> update(connection, String.format(GRANT, "", ""),
                    "authorization_code", ids.user(), ACTOR, ACTOR)))).as(role + " a person's own sign-in").isNull();
        }
    }
}
