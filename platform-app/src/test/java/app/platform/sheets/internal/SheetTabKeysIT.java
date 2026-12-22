package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sharedkernel.ActorId;
import app.platform.sharedkernel.TenantId;
import app.platform.tenant.TenantContext;
import app.platform.tenant.TenantContexts;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.tenancy.TenantFixtures;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The two questions the author's editor for tabs asks the store (ED1, ADR-0305), against the real database: which tab
 * keys has any version of a sheet ever stored, and which keys did a revision in use have that the latest revision
 * in use no longer has. Versions are written with direct statements and moved along the lifecycle the database
 * allows, so that the revision numbers are the ones the database gives.
 */
@PlatformIntegrationTest
class SheetTabKeysIT {

    private static final String GRID = "{\"formatVersion\":2,\"sheets\":[{\"key\":\"main\",\"dimension\":2,"
            + "\"rowsMode\":\"FIXED\",\"columns\":[],\"rows\":[],\"cells\":{},\"merges\":[]}]}";
    private static final UUID ACTOR = ActorId.SYSTEM.value();
    private static final String OBJECT = "Subject";

    @Autowired
    private SheetVersionStore store;
    @Autowired
    private TenantContexts contexts;
    @Autowired
    private PlatformTransactionManager transactions;

    private <T> T asTenant(TenantId tenant, Supplier<T> work) {
        AtomicReference<T> out = new AtomicReference<>();
        contexts.run(TenantContext.of(tenant),
                () -> out.set(new TransactionTemplate(transactions).execute(status -> work.get())));
        return out.get();
    }

    private static void version(TenantId tenant, UUID owner, int number, String... keys) throws SQLException {
        TenantFixtures.asTenant(tenant, connection -> TenantFixtures.update(connection,
                "insert into sheet_version (tenant_id, owner_object, owner_id, version_no, dimension, rows_mode, "
                        + "grid, grid_hash, grid_bytes, created_by, updated_by) values (?, ?, ?, ?, 2, 'FIXED', "
                        + "cast(? as jsonb), ?, ?, ?, ?)", tenant.value(), OBJECT, owner, number, GRID, new byte[32],
                GRID.length(), ACTOR, ACTOR));
        for (int i = 0; i < keys.length; i++) {
            int place = i + 1;
            String key = keys[i];
            TenantFixtures.asTenant(tenant, connection -> TenantFixtures.update(connection,
                    "insert into sheet_version_tab (tenant_id, owner_object, owner_id, version_no, sheet_key, "
                            + "tab_no, dimension, rows_mode, created_by, updated_by) values (?, ?, ?, ?, ?, ?, 2, "
                            + "'FIXED', ?, ?)", tenant.value(), OBJECT, owner, number, key, place, ACTOR, ACTOR));
        }
    }

    private static void move(TenantId tenant, UUID owner, int number, String... path) throws SQLException {
        for (String status : path) {
            TenantFixtures.asTenant(tenant, connection -> TenantFixtures.update(connection,
                    "update sheet_version set status = ?, version = version + 1, updated_by = ? where owner_id = ? "
                            + "and version_no = ?", status, ACTOR, owner, number));
        }
    }

    private static void toActive(TenantId tenant, UUID owner, int number) throws SQLException {
        move(tenant, owner, number, "IN_REVIEW", "APPROVED", "ACTIVE");
    }

    @Test
    void everyKeyAnyVersionStoredIsListedOnce() throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        UUID owner = UUID.randomUUID();
        version(tenant, owner, 1, "main", "t2");
        move(tenant, owner, 1, "IN_REVIEW");
        version(tenant, owner, 2, "main", "t3");

        List<String> used = asTenant(tenant, () -> store.usedKeys(OBJECT, owner));

        assertThat(used).containsExactly("main", "t2", "t3");
    }

    @Test
    void aSheetWithNoRevisionInUseHasNoKeyLeftOut() throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        UUID owner = UUID.randomUUID();
        version(tenant, owner, 1, "main", "t2");

        assertThat(asTenant(tenant, () -> store.leftOutKeys(OBJECT, owner))).isEmpty();
    }

    @Test
    void aKeyTheLatestRevisionDroppedIsLeftOutAndAKeyOnlyADraftOrRejectedVersionHadIsNot() throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        UUID owner = UUID.randomUUID();
        version(tenant, owner, 1, "main", "t2");
        toActive(tenant, owner, 1);
        assertThat(asTenant(tenant, () -> store.leftOutKeys(OBJECT, owner))).as("revision 1 alone").isEmpty();

        // Revision 2 leaves t2 out and has a new tab t3; a version that was rejected had t4 and never was in use.
        version(tenant, owner, 2, "main", "t3");
        move(tenant, owner, 1, "SUPERSEDED");
        toActive(tenant, owner, 2);
        version(tenant, owner, 3, "main", "t4");
        move(tenant, owner, 3, "IN_REVIEW", "REJECTED");
        version(tenant, owner, 4, "main", "t2", "t5");

        List<String> leftOut = asTenant(tenant, () -> store.leftOutKeys(OBJECT, owner));
        List<String> used = asTenant(tenant, () -> store.usedKeys(OBJECT, owner));

        assertThat(leftOut).containsExactly("t2");
        assertThat(used).containsExactly("main", "t2", "t3", "t4", "t5");
    }

    @Test
    void aKeyIsNeverLeftOutWhileTheLatestRevisionStillHasIt() throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        UUID owner = UUID.randomUUID();
        version(tenant, owner, 1, "main", "t2", "t3");
        toActive(tenant, owner, 1);
        version(tenant, owner, 2, "t3", "main");
        move(tenant, owner, 1, "SUPERSEDED");
        toActive(tenant, owner, 2);

        assertThat(asTenant(tenant, () -> store.leftOutKeys(OBJECT, owner))).containsExactly("t2");
    }

    @Test
    void anotherSheetOrAnotherOrganizationsKeysAreNeverSeen() throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        TenantId other = TenantFixtures.createActiveTenant().id();
        UUID owner = UUID.randomUUID();
        UUID another = UUID.randomUUID();
        version(tenant, owner, 1, "main");
        version(tenant, another, 1, "main", "t9");
        version(other, owner, 1, "main", "t8");

        assertThat(asTenant(tenant, () -> store.usedKeys(OBJECT, owner))).containsExactly("main");
        assertThat(asTenant(other, () -> store.usedKeys(OBJECT, another))).isEmpty();
    }
}
