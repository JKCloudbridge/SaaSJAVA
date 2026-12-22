package app.platform.sheets.internal;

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
 * What the database itself holds for the tabs of a version, whatever the application does (V100, SH7, ADR-0264): the
 * tabs of a version are written only while it is a draft and are replaced as a whole, never changed; they are kept for
 * good once the version leaves draft; a tab whose key was in the first version keeps the shape it had there while a new
 * key is free and a key may be left out; a key and a place appear once. Each rule is tried with direct statements, as
 * the application role and as the owner.
 */
@PlatformIntegrationTest
class SheetVersionTabGuardIT {

    /** Who runs the statement. */
    enum Role { APP, OWNER }

    private static final String GRID = "{\"formatVersion\":2,\"sheets\":[{\"key\":\"main\",\"dimension\":2,"
            + "\"rowsMode\":\"FIXED\",\"columns\":[],\"rows\":[],\"cells\":{},\"merges\":[]}]}";
    private static final String CHECK_VIOLATION = "23514";
    private static final String UNIQUE_VIOLATION = "23505";
    private static final UUID ACTOR = ActorId.SYSTEM.value();

    private static final String INSERT_VERSION = "insert into sheet_version (tenant_id, owner_object, owner_id, "
            + "version_no, dimension, rows_mode, grid, grid_hash, grid_bytes, created_by, updated_by) values (?, "
            + "'Subject', ?, ?, 2, 'FIXED', cast(? as jsonb), ?, ?, ?, ?)";
    private static final String INSERT_TAB = "insert into sheet_version_tab (tenant_id, owner_object, owner_id, "
            + "version_no, sheet_key, tab_no, dimension, rows_mode, created_by, updated_by) values (?, 'Subject', ?, "
            + "?, ?, ?, ?, ?, ?, ?)";

    // ---- helpers: every statement is its own transaction, as one request would be ----

    private static Throwable attempt(Role role, TenantId tenant, String sql, Object... parameters) {
        try {
            run(role, tenant, sql, parameters);
            return null;
        } catch (SQLException e) {
            return e;
        }
    }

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

    private static void version(Role role, TenantId tenant, UUID owner, int number) throws SQLException {
        run(role, tenant, INSERT_VERSION, tenant.value(), owner, number, GRID, new byte[32], GRID.length(), ACTOR,
                ACTOR);
    }

    private static Throwable tab(Role role, TenantId tenant, UUID owner, int number, String key, int place,
            int dimension, String mode) {
        return attempt(role, tenant, INSERT_TAB, tenant.value(), owner, number, key, place, dimension, mode, ACTOR,
                ACTOR);
    }

    private static void leaveDraft(Role role, TenantId tenant, UUID owner, int number, String... path)
            throws SQLException {
        for (String status : path) {
            run(role, tenant, "update sheet_version set status = ?, version = version + 1, updated_by = ? "
                    + "where owner_id = ? and version_no = ?", status, ACTOR, owner, number);
        }
    }

    private static void assertRefused(Throwable failure, String sqlState, String why) {
        assertThat(failure).as(why + ": the database must refuse").isNotNull();
        assertThat(((SQLException) failure).getSQLState()).as(why + " (" + failure.getMessage() + ")")
                .isEqualTo(sqlState);
    }

    private static TenantId newTenant() {
        return TenantFixtures.createActiveTenant().id();
    }

    private static long count(Role role, TenantId tenant, UUID owner, int number) throws SQLException {
        return TenantFixtures.asTenant(tenant, connection -> {
            try (var statement = connection.prepareStatement("select count(*) from sheet_version_tab "
                    + "where owner_id = ? and version_no = ?")) {
                statement.setObject(1, owner);
                statement.setInt(2, number);
                try (var rs = statement.executeQuery()) {
                    rs.next();
                    return rs.getLong(1);
                }
            }
        });
    }

    // ---- who may write a tab ----

    @ParameterizedTest
    @EnumSource(Role.class)
    void aTabBelongsToAVersionThatExistsAndIsADraft(Role role) throws SQLException {
        TenantId tenant = newTenant();
        UUID owner = UUID.randomUUID();

        assertRefused(tab(role, tenant, owner, 1, "main", 1, 2, "FIXED"), CHECK_VIOLATION, "a tab of no version");
        version(role, tenant, owner, 1);
        assertThat(tab(role, tenant, owner, 1, "main", 1, 2, "FIXED")).isNull();
        leaveDraft(role, tenant, owner, 1, "IN_REVIEW");
        assertRefused(tab(role, tenant, owner, 1, "second", 2, 2, "FIXED"), CHECK_VIOLATION,
                "a new tab on a version in review");
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void theTabsOfADraftAreReplacedAsAWholeAndNeverChanged(Role role) throws SQLException {
        TenantId tenant = newTenant();
        UUID owner = UUID.randomUUID();
        version(role, tenant, owner, 1);
        tab(role, tenant, owner, 1, "main", 1, 2, "FIXED");

        assertRefused(attempt(role, tenant, "update sheet_version_tab set tab_no = 2, version = version + 1, "
                + "updated_by = ? where owner_id = ?", ACTOR, owner), CHECK_VIOLATION, "an update of a tab");
        assertThat(attempt(role, tenant, "delete from sheet_version_tab where owner_id = ? and version_no = 1",
                owner)).isNull();
        assertThat(tab(role, tenant, owner, 1, "other", 1, 1, "REPEATABLE")).isNull();
        assertThat(count(role, tenant, owner, 1)).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void theTabsOfAVersionThatLeftDraftAreKeptForGood(Role role) throws SQLException {
        TenantId tenant = newTenant();
        UUID owner = UUID.randomUUID();
        version(role, tenant, owner, 1);
        tab(role, tenant, owner, 1, "main", 1, 2, "FIXED");

        for (String status : new String[] {"IN_REVIEW", "REJECTED"}) {
            leaveDraft(role, tenant, owner, 1, status);
            assertRefused(attempt(role, tenant, "delete from sheet_version_tab where owner_id = ?", owner),
                    CHECK_VIOLATION, "a delete of a tab of a version that is " + status);
        }
        assertThat(count(role, tenant, owner, 1)).isEqualTo(1);
    }

    // ---- the shape of a tab is chosen with the first version that has it ----

    @ParameterizedTest
    @EnumSource(Role.class)
    void aTabKeepsTheShapeItHadInTheFirstVersion(Role role) throws SQLException {
        TenantId tenant = newTenant();
        UUID owner = UUID.randomUUID();
        version(role, tenant, owner, 1);
        tab(role, tenant, owner, 1, "main", 1, 2, "FIXED");
        tab(role, tenant, owner, 1, "data", 2, 1, "REPEATABLE");
        leaveDraft(role, tenant, owner, 1, "IN_REVIEW", "REJECTED");
        version(role, tenant, owner, 2);

        assertRefused(tab(role, tenant, owner, 2, "main", 1, 1, "REPEATABLE"), CHECK_VIOLATION,
                "a tab of another dimension");
        assertRefused(tab(role, tenant, owner, 2, "main", 1, 2, "FIXED_AND_REPEATABLE"), CHECK_VIOLATION,
                "a tab of another rows mode");
        assertThat(tab(role, tenant, owner, 2, "main", 1, 2, "FIXED")).isNull();
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void aLaterVersionMayAddATabLeaveOneOutAndPutAnotherFirst(Role role) throws SQLException {
        TenantId tenant = newTenant();
        UUID owner = UUID.randomUUID();
        version(role, tenant, owner, 1);
        tab(role, tenant, owner, 1, "main", 1, 2, "FIXED");
        tab(role, tenant, owner, 1, "data", 2, 1, "REPEATABLE");
        leaveDraft(role, tenant, owner, 1, "IN_REVIEW", "REJECTED");
        version(role, tenant, owner, 2);

        assertThat(tab(role, tenant, owner, 2, "data", 1, 1, "REPEATABLE")).as("another tab first").isNull();
        assertThat(tab(role, tenant, owner, 2, "extra", 2, 2, "FIXED_AND_REPEATABLE")).as("a new key").isNull();
        assertThat(count(role, tenant, owner, 2)).as("main is left out").isEqualTo(2);
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void theFirstVersionIsFreeToChooseTheShapeOfEveryTab(Role role) throws SQLException {
        TenantId tenant = newTenant();
        UUID owner = UUID.randomUUID();
        version(role, tenant, owner, 1);
        tab(role, tenant, owner, 1, "main", 1, 2, "FIXED");

        assertThat(attempt(role, tenant, "delete from sheet_version_tab where owner_id = ?", owner)).isNull();
        assertThat(tab(role, tenant, owner, 1, "main", 1, 1, "REPEATABLE")).isNull();
    }

    // ---- a key and a place appear once; the values are constrained ----

    @ParameterizedTest
    @EnumSource(Role.class)
    void aKeyAndAPlaceAppearOnceInAVersion(Role role) throws SQLException {
        TenantId tenant = newTenant();
        UUID owner = UUID.randomUUID();
        version(role, tenant, owner, 1);
        tab(role, tenant, owner, 1, "main", 1, 2, "FIXED");

        assertRefused(tab(role, tenant, owner, 1, "main", 2, 2, "FIXED"), UNIQUE_VIOLATION, "a key twice");
        assertRefused(tab(role, tenant, owner, 1, "other", 1, 2, "FIXED"), UNIQUE_VIOLATION, "a place twice");
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void aRowThatBreaksAConstraintIsRefused(Role role) throws SQLException {
        TenantId tenant = newTenant();
        UUID owner = UUID.randomUUID();
        version(role, tenant, owner, 1);

        assertRefused(tab(role, tenant, owner, 1, "Upper", 1, 2, "FIXED"), CHECK_VIOLATION, "a key in capitals");
        assertRefused(tab(role, tenant, owner, 1, "a".repeat(41), 1, 2, "FIXED"), CHECK_VIOLATION, "a long key");
        assertRefused(tab(role, tenant, owner, 1, "main", 0, 2, "FIXED"), CHECK_VIOLATION, "place 0");
        assertRefused(tab(role, tenant, owner, 1, "main", 9, 2, "FIXED"), CHECK_VIOLATION, "place 9");
        assertRefused(tab(role, tenant, owner, 1, "main", 1, 3, "FIXED"), CHECK_VIOLATION, "dimension 3");
        assertRefused(tab(role, tenant, owner, 1, "main", 1, 1, "FIXED"), CHECK_VIOLATION, "a shape that is no shape");
    }
}
