package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sharedkernel.ActorId;
import app.platform.sharedkernel.TenantId;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestDatabase;
import app.platform.testsupport.tenancy.TenantFixtures;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * What the database itself holds for the values a fill-in kept from another template, whatever the application does
 * (V111, ADR-0322): a value is written only inside the window a save raises, only while its fill-in is a draft or was
 * returned, and never after it is sent; what names it never changes; it is never deleted or soft-deleted; and a kept
 * value has exactly the column of its kind. Each rule is tried with direct statements, as the application role and as
 * the owner, because the application is not the only thing that could write.
 */
@PlatformIntegrationTest
class FillReadGuardIT {

    enum Role { APP, OWNER }

    private static final String EMPTY = "{\"formatVersion\":3,\"sheets\":[{\"key\":\"main\",\"rows\":[]}]}";
    private static final String CHECK_VIOLATION = "23514";
    private static final UUID ACTOR = ActorId.SYSTEM.value();
    private static final String WINDOW = "select set_config('platform.fill_reads', 'on', true)";

    // ---- helpers: each call is one transaction, as one request would be ----

    /** Runs the statements in one transaction as the role; the window of a save is open when {@code window}. */
    private static void run(Role role, TenantId tenant, boolean window, String... statements) throws SQLException {
        if (role == Role.APP) {
            TenantFixtures.asTenant(tenant, connection -> {
                work(connection, window, statements);
                return null;
            });
            return;
        }
        try (Connection connection = TestDatabase.ownerConnection()) {
            connection.setAutoCommit(false);
            try {
                TenantFixtures.setTenant(connection, tenant);
                work(connection, window, statements);
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        }
    }

    private static void work(Connection connection, boolean window, String[] statements) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            if (window) {
                statement.execute(WINDOW);
            }
            for (String sql : statements) {
                statement.execute(sql);
            }
        }
    }

    private static Throwable attempt(Role role, TenantId tenant, boolean window, String... statements) {
        try {
            run(role, tenant, window, statements);
            return null;
        } catch (SQLException e) {
            return e;
        }
    }

    private static void assertRefused(Throwable failure, String why) {
        assertThat(failure).as(why + ": the database must refuse").isNotNull();
        assertThat(((SQLException) failure).getSQLState()).as(why + " (" + failure.getMessage() + ")")
                .isEqualTo(CHECK_VIOLATION);
    }

    private static String literal(UUID id) {
        return "'" + id + "'";
    }

    /** One insert of a kept value for the fill-in, with its own reference position. */
    private static String keep(TenantId tenant, UUID fill, int ordinal, String extra) {
        return "insert into sheet_fill_read (tenant_id, fill_object, fill_id, sheet_key, node, ordinal, "
                + "source_owner_id, state, kind, number_value, read_by, created_by, updated_by) values ("
                + literal(tenant.value()) + ", 'SubjectFill', " + literal(fill) + ", 'main', 'c:r1:c1', " + ordinal
                + ", " + literal(UUID.randomUUID()) + ", 'KEPT', 'NUMBER', 5, " + literal(ACTOR) + ", "
                + literal(ACTOR) + ", " + literal(ACTOR) + ")" + extra;
    }

    private static TenantId newTenant() {
        return TenantFixtures.createActiveTenant().id();
    }

    /** A sheet in use and a fill-in started on it; returns the fill-in. */
    private static UUID fillIn(Role role, TenantId tenant) throws SQLException {
        UUID owner = UUID.randomUUID();
        UUID fill = UUID.randomUUID();
        run(role, tenant, false, "insert into sheet_version (tenant_id, owner_object, owner_id, version_no, "
                + "dimension, rows_mode, grid, grid_hash, grid_bytes, created_by, updated_by) values ("
                + literal(tenant.value()) + ", 'Subject', " + literal(owner) + ", 1, 2, 'FIXED', "
                + "cast('{\"formatVersion\":2}' as jsonb), decode('" + "00".repeat(32) + "', 'hex'), 2, "
                + literal(ACTOR) + ", " + literal(ACTOR) + ")");
        for (String status : new String[] {"IN_REVIEW", "APPROVED", "ACTIVE"}) {
            run(role, tenant, false, "update sheet_version set status = '" + status + "', version = version + 1 "
                    + "where owner_id = " + literal(owner));
        }
        run(role, tenant, false, "insert into sheet_fill (tenant_id, fill_object, fill_id, owner_object, owner_id, "
                + "version_no, status, cells, cells_hash, cells_bytes, created_by, updated_by) values ("
                + literal(tenant.value()) + ", 'SubjectFill', " + literal(fill) + ", 'Subject', " + literal(owner)
                + ", 1, 'DRAFT', cast('" + EMPTY + "' as jsonb), decode('" + "00".repeat(32) + "', 'hex'), "
                + EMPTY.length() + ", " + literal(ACTOR) + ", " + literal(ACTOR) + ")");
        return fill;
    }

    private static void send(Role role, TenantId tenant, UUID fill) throws SQLException {
        run(role, tenant, false, "update sheet_fill set status = 'SUBMITTED', submitted_at = now(), "
                + "version = version + 1 where fill_id = " + literal(fill));
    }

    private static long count(TenantId tenant, UUID fill) throws SQLException {
        return TenantFixtures.asTenant(tenant, connection -> {
            try (Statement statement = connection.createStatement();
                    var rs = statement.executeQuery("select count(*) from sheet_fill_read where fill_id = "
                            + literal(fill))) {
                rs.next();
                return rs.getLong(1);
            }
        });
    }

    // ---- only inside the window of a save ----

    @ParameterizedTest
    @EnumSource(Role.class)
    void aKeptValueIsWrittenOnlyInsideTheWindowOfASave(Role role) throws SQLException {
        TenantId tenant = newTenant();
        UUID fill = fillIn(role, tenant);

        assertRefused(attempt(role, tenant, false, keep(tenant, fill, 0, "")), "no window");
        assertThat(attempt(role, tenant, true, keep(tenant, fill, 0, ""))).as("inside the window").isNull();
        assertThat(count(tenant, fill)).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void aKeptValueCanBeReplacedWhileTheFillInIsADraft(Role role) throws SQLException {
        TenantId tenant = newTenant();
        UUID fill = fillIn(role, tenant);
        run(role, tenant, true, keep(tenant, fill, 0, ""));

        assertThat(attempt(role, tenant, true, "update sheet_fill_read set number_value = 9, "
                + "version = version + 1 where fill_id = " + literal(fill))).isNull();
        assertRefused(attempt(role, tenant, false, "update sheet_fill_read set number_value = 8, "
                + "version = version + 1 where fill_id = " + literal(fill)), "an update with no window");
    }

    // ---- frozen once sent ----

    @ParameterizedTest
    @EnumSource(Role.class)
    void theValuesAreFrozenFromTheMomentTheFillInIsSent(Role role) throws SQLException {
        TenantId tenant = newTenant();
        UUID fill = fillIn(role, tenant);
        run(role, tenant, true, keep(tenant, fill, 0, ""));
        send(role, tenant, fill);

        assertRefused(attempt(role, tenant, true, keep(tenant, fill, 1, "")), "a new value after it was sent");
        assertRefused(attempt(role, tenant, true, "update sheet_fill_read set number_value = 9, "
                + "version = version + 1 where fill_id = " + literal(fill)), "a change after it was sent");
        assertThat(count(tenant, fill)).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void aReturnedFillInMayKeepValuesAgain(Role role) throws SQLException {
        TenantId tenant = newTenant();
        UUID fill = fillIn(role, tenant);
        send(role, tenant, fill);
        run(role, tenant, false, "update sheet_fill set status = 'RETURNED', decided_at = now(), "
                + "version = version + 1 where fill_id = " + literal(fill));

        assertThat(attempt(role, tenant, true, keep(tenant, fill, 0, ""))).isNull();
    }

    @Test
    void aKeptValueBelongsToAFillIn() throws SQLException {
        TenantId tenant = newTenant();

        assertRefused(attempt(Role.OWNER, tenant, true, keep(tenant, UUID.randomUUID(), 0, "")), "no such fill-in");
    }

    // ---- never removed, never renamed ----

    @ParameterizedTest
    @EnumSource(Role.class)
    void aKeptValueIsNeverDeletedOrSoftDeleted(Role role) throws SQLException {
        TenantId tenant = newTenant();
        UUID fill = fillIn(role, tenant);
        run(role, tenant, true, keep(tenant, fill, 0, ""));

        assertRefused(attempt(role, tenant, true, "delete from sheet_fill_read where fill_id = " + literal(fill)),
                "a delete");
        assertRefused(attempt(role, tenant, true, "update sheet_fill_read set deleted_at = now(), "
                + "deleted_by = " + literal(ACTOR) + ", version = version + 1 where fill_id = " + literal(fill)),
                "a soft delete");
        assertThat(count(tenant, fill)).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void whatNamesAKeptValueNeverChanges(Role role) throws SQLException {
        TenantId tenant = newTenant();
        UUID fill = fillIn(role, tenant);
        run(role, tenant, true, keep(tenant, fill, 0, ""));

        for (String change : new String[] {"ordinal = 1", "node = 'c:r2:c1'", "sheet_key = 'other'",
                "source_owner_id = " + literal(UUID.randomUUID()), "fill_id = " + literal(UUID.randomUUID())}) {
            assertRefused(attempt(role, tenant, true, "update sheet_fill_read set " + change
                    + ", version = version + 1 where fill_id = " + literal(fill)), change);
        }
    }

    @Test
    void oneKeptValueHasExactlyTheColumnOfItsKind() throws SQLException {
        TenantId tenant = newTenant();
        UUID fill = fillIn(Role.OWNER, tenant);
        String head = "insert into sheet_fill_read (tenant_id, fill_object, fill_id, sheet_key, node, ordinal, "
                + "source_owner_id, state, kind, number_value, text_value, read_by, created_by, updated_by) values ("
                + literal(tenant.value()) + ", 'SubjectFill', " + literal(fill) + ", 'main', 'c:r1:c1', ";
        String tail = ", " + literal(ACTOR) + ", " + literal(ACTOR) + ", " + literal(ACTOR) + ")";
        String owner = literal(UUID.randomUUID());

        assertRefused(attempt(Role.OWNER, tenant, true, head + "0, " + owner + ", 'KEPT', 'NUMBER', 5, 'x'" + tail),
                "a number with a text beside it");
        assertRefused(attempt(Role.OWNER, tenant, true, head + "1, " + owner + ", 'EMPTY', 'NUMBER', 5, null" + tail),
                "an empty state that holds a value");
        assertRefused(attempt(Role.OWNER, tenant, true, head + "2, " + owner + ", 'KEPT', 'NUMBER', null, null" + tail),
                "a kept value that holds nothing");
        assertThat(attempt(Role.OWNER, tenant, true, head + "3, " + owner + ", 'EMPTY', null, null, null" + tail))
                .as("a reference that was read and found nothing").isNull();
    }

    @Test
    void twoKeptValuesForOneReferenceCannotExist() throws SQLException {
        TenantId tenant = newTenant();
        UUID fill = fillIn(Role.OWNER, tenant);
        run(Role.OWNER, tenant, true, keep(tenant, fill, 0, ""));

        Throwable failure = attempt(Role.OWNER, tenant, true, keep(tenant, fill, 0, ""));

        assertThat(failure).isNotNull();
        assertThat(((SQLException) failure).getSQLState()).isEqualTo("23505");
    }
}
