package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sharedkernel.ActorId;
import app.platform.sharedkernel.TenantId;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestDatabase;
import app.platform.testsupport.tenancy.TenantFixtures;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The statements that replace and count the copy of one fill-in must be able to use the partial unique index of the
 * copy (R1, ADR-0307 finding 1). The index is partial on live rows, so PostgreSQL uses it only when the statement
 * repeats that condition; without it every save scanned the whole table (about 0.9 s at 8.9 million rows). The test
 * asks the planner, as the application role, for the plan of the exact statements of {@link FillValueStore} over a
 * table big enough to make a scan the wrong choice, and shows that the old form of the statement does scan, so the
 * test can fail for the right reason.
 */
@PlatformIntegrationTest
class FillValueStorePlanIT {

    private static final int FILL_INS = 2_000;
    private static final int ROWS_EACH = 30;
    private static final UUID ACTOR = ActorId.SYSTEM.value();

    private static void seed(TenantId tenant, UUID owner, UUID target) throws SQLException {
        try (Connection connection = TestDatabase.ownerConnection();
                PreparedStatement insert = connection.prepareStatement("insert into sheet_fill_value (tenant_id, "
                        + "fill_object, fill_id, owner_object, owner_id, version_no, sheet_key, row_id, column_id, "
                        + "kind, number_value, label_id, part, created_by, updated_by) select ?, 'Fill', "
                        + "case when f.n = 1 then ?::uuid else gen_random_uuid() end, 'Template', ?, 1, 'main', "
                        + "'r' || r.n, 'c', 'NUMBER', r.n, 'lbl' || lpad(r.n::text, 5, '0'), 'VALUE', ?, ? "
                        + "from generate_series(1, ?) as f(n), generate_series(1, ?) as r(n)")) {
            insert.setObject(1, tenant.value());
            insert.setObject(2, target);
            insert.setObject(3, owner);
            insert.setObject(4, ACTOR);
            insert.setObject(5, ACTOR);
            insert.setInt(6, FILL_INS);
            insert.setInt(7, ROWS_EACH);
            insert.executeUpdate();
            try (var statement = connection.createStatement()) {
                statement.execute("analyze sheet_fill_value");
            }
        }
    }

    /** The plan of a statement written with named parameters, as the application role of the organization. */
    private static String planOf(TenantId tenant, String named, Object... parameters) throws SQLException {
        String positional = named.replaceAll(":[a-zA-Z]+", "?");
        return TenantFixtures.asTenant(tenant, connection -> {
            try (PreparedStatement statement = connection.prepareStatement("explain (format json) " + positional)) {
                for (int index = 0; index < parameters.length; index++) {
                    statement.setObject(index + 1, parameters[index]);
                }
                try (ResultSet rs = statement.executeQuery()) {
                    rs.next();
                    return rs.getString(1);
                }
            }
        });
    }

    @Test
    void theReplaceAndTheCountReadTheCopyOfOneFillInByItsIndexAndTheOldFormScansTheTable() throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        UUID target = UUID.randomUUID();
        seed(tenant, UUID.randomUUID(), target);

        for (String statement : new String[] {FillValueStore.DELETE, FillValueStore.COUNT}) {
            String plan = planOf(tenant, statement, tenant.value(), "Fill", target);
            assertThat(plan).as("the statement uses the index of the copy\n" + plan)
                    .contains("sheet_fill_value_tab_cell").doesNotContain("Seq Scan");
        }

        String old = FillValueStore.DELETE.replace(" and " + FillValueStore.LIVE_ROWS, "");
        assertThat(old).as("the test builds the old statement").doesNotContain("deleted_at");
        String oldPlan = planOf(tenant, old, tenant.value(), "Fill", target);
        assertThat(oldPlan).as("without the condition the planner cannot use the partial index\n" + oldPlan)
                .contains("Seq Scan");
    }

    @Test
    void aLookupOfOneLabelUsesTheLabelledIndex() throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        UUID owner = UUID.randomUUID();
        seed(tenant, owner, UUID.randomUUID());

        String withCondition = "select count(*) from sheet_fill_value where tenant_id = :tenant and owner_object = "
                + ":object and owner_id = :owner and label_id = :label and " + FillValueStore.LABELLED_ROWS;
        String plan = planOf(tenant, withCondition, tenant.value(), "Template", owner, "lbl00007");
        assertThat(plan).as("repeating the condition of the partial index lets it be used\n" + plan)
                .contains("sheet_fill_value_label");
    }
}
