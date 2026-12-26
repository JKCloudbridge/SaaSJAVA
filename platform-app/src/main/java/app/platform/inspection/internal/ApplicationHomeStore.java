package app.platform.inspection.internal;

import app.platform.tenant.TenantContexts;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Which dashboard an organization chose as the Home page of an application (R4 follow-up, ADR-0318): at most one live
 * row for each application. Only this class names {@code inspection_application_home} (a test scans the sources). Every
 * statement is a constant with parameters; the organization is a parameter taken from the tenant context in addition to
 * the forced row level security of the table. Who may choose is decided by {@link ApplicationHomes}, not here.
 */
@Repository
class ApplicationHomeStore {

    /** The choice as stored. */
    record Row(UUID id, String application, UUID dashboardId, long version) {
    }

    private static final String COLUMNS = "id, application, dashboard_id, version";

    private final JdbcClient jdbc;
    private final TenantContexts contexts;

    ApplicationHomeStore(JdbcClient jdbc, TenantContexts contexts) {
        this.jdbc = jdbc;
        this.contexts = contexts;
    }

    Optional<Row> find(String application) {
        return jdbc.sql("select " + COLUMNS + " from inspection_application_home where tenant_id = :tenant "
                        + "and application = :application and deleted_at is null")
                .param("tenant", tenant()).param("application", application).query(ApplicationHomeStore::map)
                .optional();
    }

    Row insert(String application, UUID dashboard, UUID actor) {
        return jdbc.sql("insert into inspection_application_home (tenant_id, application, dashboard_id, created_by, "
                        + "updated_by) values (:tenant, :application, :dashboard, :actor, :actor) returning "
                        + COLUMNS)
                .param("tenant", tenant()).param("application", application).param("dashboard", dashboard)
                .param("actor", actor).query(ApplicationHomeStore::map).single();
    }

    /** The changed choice, or empty when the version was stale (or the choice is gone). */
    Optional<Row> update(UUID id, long version, UUID dashboard, UUID actor) {
        return jdbc.sql("update inspection_application_home set dashboard_id = :dashboard, version = version + 1, "
                        + "updated_by = :actor where tenant_id = :tenant and id = :id and version = :version "
                        + "and deleted_at is null returning " + COLUMNS)
                .param("tenant", tenant()).param("id", id).param("version", version).param("dashboard", dashboard)
                .param("actor", actor).query(ApplicationHomeStore::map).optional();
    }

    /** Takes the choice away (a soft delete); false when the version was stale or the choice is gone. */
    boolean remove(UUID id, long version, UUID actor) {
        return jdbc.sql("update inspection_application_home set deleted_at = now(), deleted_by = :actor, "
                        + "version = version + 1, updated_by = :actor where tenant_id = :tenant and id = :id "
                        + "and version = :version and deleted_at is null")
                .param("tenant", tenant()).param("id", id).param("version", version).param("actor", actor)
                .update() == 1;
    }

    private UUID tenant() {
        return contexts.require().tenantId().value();
    }

    private static Row map(ResultSet rs, int row) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getString("application"),
                rs.getObject("dashboard_id", UUID.class), rs.getLong("version"));
    }
}
