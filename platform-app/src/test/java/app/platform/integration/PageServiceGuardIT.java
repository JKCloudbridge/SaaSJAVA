package app.platform.integration;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sharedkernel.ActorId;
import app.platform.sharedkernel.TenantId;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestDatabase;
import app.platform.testsupport.tenancy.TenantFixtures;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * What the database itself holds for the page service (V113, ADR-0323), whatever the application does: one live
 * service for each organization; it starts switched off; it is switched on only for an address that was tested
 * exactly as it stands; the address changes only while it is switched off; it moves only along the three states; the
 * number of a signing secret never goes back; it is removed by marking it, never deleted; and a pages list that is
 * not a list of page names is refused. Each rule is tried with direct statements as the application role and as the
 * owner of the database, because a revoked grant would not hold.
 */
@PlatformIntegrationTest
class PageServiceGuardIT {

    enum Role { APP, OWNER }

    private static final UUID ACTOR = ActorId.SYSTEM.value();
    private static final String CHECK_VIOLATION = "23514";
    private static final String UNIQUE_VIOLATION = "23505";
    private static final String FINGERPRINT = "f".repeat(64);

    private static int run(Role role, TenantId tenant, String sql, Object... parameters) throws SQLException {
        if (role == Role.APP) {
            return TenantFixtures.asTenant(tenant, connection -> TenantFixtures.update(connection, sql, parameters));
        }
        try (Connection connection = TestDatabase.ownerConnection()) {
            connection.setAutoCommit(false);
            try {
                TenantFixtures.setTenant(connection, tenant);
                int changed = TenantFixtures.update(connection, sql, parameters);
                connection.commit();
                return changed;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        }
    }

    private static String stateOf(Role role, TenantId tenant, String sql, Object... parameters) {
        try {
            run(role, tenant, sql, parameters);
            return null;
        } catch (SQLException e) {
            return e.getSQLState();
        }
    }

    private static UUID service(Role role, TenantId tenant) throws SQLException {
        UUID id = UUID.randomUUID();
        run(role, tenant, "insert into page_service (id, tenant_id, address, fingerprint, created_by, updated_by) "
                + "values (?, ?, 'https://service.example.test', ?, ?, ?)", id, tenant.value(), FINGERPRINT, ACTOR,
                ACTOR);
        return id;
    }

    private static String change(String set) {
        return "update page_service set " + set + ", version = version + 1, updated_by = ? where id = ?";
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void aServiceStartsSwitchedOffAndThereIsOneForEachOrganization(Role role) throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        service(role, tenant);

        assertThat(stateOf(role, tenant, "insert into page_service (tenant_id, address, fingerprint, state, "
                + "disabled_reason, created_by, updated_by) values (?, 'https://other.example.test', ?, 'ACTIVE', "
                + "null, ?, ?)", tenant.value(), FINGERPRINT, ACTOR, ACTOR)).isIn(CHECK_VIOLATION, UNIQUE_VIOLATION);
        assertThat(stateOf(role, tenant, "insert into page_service (tenant_id, address, fingerprint, created_by, "
                + "updated_by) values (?, 'https://other.example.test', ?, ?, ?)", tenant.value(), FINGERPRINT,
                ACTOR, ACTOR)).as("a second live service").isEqualTo(UNIQUE_VIOLATION);
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void aServiceIsSwitchedOnOnlyForAnAddressThatWasTestedAsItStandsAndMovesOnlyAlongTheStates(Role role)
            throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        UUID id = service(role, tenant);

        assertThat(stateOf(role, tenant, change("state = 'ACTIVE', disabled_reason = null"), ACTOR, id))
                .as("not tested").isEqualTo(CHECK_VIOLATION);
        run(role, tenant, change("verified_fingerprint = fingerprint, verified_at = now()"), ACTOR, id);
        assertThat(stateOf(role, tenant, change("state = 'ACTIVE', disabled_reason = null"), ACTOR, id)).isNull();
        assertThat(stateOf(role, tenant, change("state = 'FAILING'"), ACTOR, id)).isNull();
        assertThat(stateOf(role, tenant, change("state = 'ACTIVE'"), ACTOR, id)).isNull();
        assertThat(stateOf(role, tenant, change("state = 'DISABLED', disabled_reason = 'switched_off'"), ACTOR, id))
                .isNull();
        assertThat(stateOf(role, tenant, change("state = 'FAILING', disabled_reason = null"), ACTOR, id))
                .as("off to failing is not a move").isEqualTo(CHECK_VIOLATION);
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void theAddressChangesOnlyWhileTheServiceIsSwitchedOff(Role role) throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        UUID id = service(role, tenant);

        assertThat(stateOf(role, tenant, change("address = 'https://changed.example.test', fingerprint = ?"),
                "a".repeat(64), ACTOR, id)).as("while off").isNull();
        run(role, tenant, change("verified_fingerprint = fingerprint, verified_at = now()"), ACTOR, id);
        run(role, tenant, change("state = 'ACTIVE', disabled_reason = null"), ACTOR, id);
        assertThat(stateOf(role, tenant, change("address = 'https://again.example.test', fingerprint = ?"),
                "b".repeat(64), ACTOR, id)).as("while on").isEqualTo(CHECK_VIOLATION);
        assertThat(stateOf(role, tenant, change("pages_mode = 'LISTED', pages = array['Quotes__c']"), ACTOR, id))
                .as("the list of pages may change while on").isNull();
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void theNumberOfASecretNeverGoesBackAndAServiceIsMarkedRemovedNeverDeleted(Role role) throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        UUID id = service(role, tenant);
        run(role, tenant, change("secret_number = 2"), ACTOR, id);

        assertThat(stateOf(role, tenant, change("secret_number = 1"), ACTOR, id)).isEqualTo(CHECK_VIOLATION);
        String denied = stateOf(role, tenant, "delete from page_service where id = ?", id);
        assertThat(run(role, tenant, change("secret_number = 2"), ACTOR, id)).as("the row is still there")
                .isEqualTo(1);
        assertThat(denied).isNotEqualTo("00000");
        run(role, tenant, "update page_service set deleted_at = now(), deleted_by = ?, version = version + 1, "
                + "updated_by = ? where id = ?", ACTOR, ACTOR, id);
        assertThat(stateOf(role, tenant, change("address = 'https://x.example.test', fingerprint = ?"),
                "c".repeat(64), ACTOR, id)).as("a removed service is kept as it is").isNotNull();
        assertThat(stateOf(role, tenant, "insert into page_service (tenant_id, address, fingerprint, created_by, "
                + "updated_by) values (?, 'https://new.example.test', ?, ?, ?)", tenant.value(), FINGERPRINT, ACTOR,
                ACTOR)).as("a new one after the removal").isNull();
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void theListOfPagesHoldsPageNamesAndNothingElseAndOnlyWhenItIsAList(Role role) throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        UUID id = service(role, tenant);

        assertThat(stateOf(role, tenant, change("pages_mode = 'LISTED', pages = array['not a name']"), ACTOR, id))
                .isEqualTo(CHECK_VIOLATION);
        assertThat(stateOf(role, tenant, change("pages_mode = 'LISTED', pages = array['a,b__c']"), ACTOR, id))
                .isEqualTo(CHECK_VIOLATION);
        assertThat(stateOf(role, tenant, change("pages_mode = 'ALL', pages = array['Quotes__c']"), ACTOR, id))
                .as("a list while every page may").isEqualTo(CHECK_VIOLATION);
        assertThat(stateOf(role, tenant, change("pages_mode = 'LISTED', pages = array['Quotes__c', 'Orders__c']"),
                ACTOR, id)).isNull();
        assertThat(stateOf(role, tenant, change("pages_mode = 'LISTED', pages = array[]::text[]"), ACTOR, id))
                .as("a list of none").isNull();
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void aFailureReasonIsAStableKeyAndNeverFreeText(Role role) throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        UUID id = service(role, tenant);

        assertThat(stateOf(role, tenant, change("last_failure_reason = 'timed_out'"), ACTOR, id)).isNull();
        assertThat(stateOf(role, tenant, change("last_failure_reason = 'The service said: no'"), ACTOR, id))
                .isEqualTo(CHECK_VIOLATION);
    }
}
