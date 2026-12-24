package app.platform.inspection.internal;

import app.platform.tenant.TenantContexts;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The saved dashboards of the report engine (R3, ADR-0316): one row each. Only this class names
 * {@code inspection_report_dashboard} (a test scans the sources). Every statement is a constant with parameters; the
 * organization is a parameter taken from the tenant context in addition to the forced row level security of the table.
 * What a person may see or change is decided by {@link ReportDashboards}, not here: this class does what it is told.
 * The name and the definition are the organization's text and are never printed.
 */
@Repository
class DashboardStore {

    /** A dashboard as stored; the body is the JSON text the database holds. */
    record Row(UUID id, String application, String name, String scope, String definition, long version,
            Instant updatedAt, UUID createdBy) {

        /** Prints the identity only: the name is text a person chose. */
        @Override
        public String toString() {
            return "DashboardStore.Row[" + id + " v" + version + "]";
        }
    }

    private static final String COLUMNS = "id, application, name, scope, definition::text as definition, version, "
            + "updated_at, created_by";

    private static final String INSERT = "insert into inspection_report_dashboard (tenant_id, application, name, "
            + "scope, definition, created_by, updated_by) values (:tenant, :application, :name, :scope, "
            + "cast(:definition as jsonb), :actor, :actor) returning " + COLUMNS;

    // The version in the where clause is the optimistic check: nothing changes when it is stale; the row guard asks
    // for the version to rise by exactly one.
    private static final String UPDATE = "update inspection_report_dashboard set name = :name, scope = :scope, "
            + "definition = cast(:definition as jsonb), version = version + 1, updated_by = :actor "
            + "where tenant_id = :tenant and id = :id and version = :version and deleted_at is null "
            + "returning " + COLUMNS;

    private static final String DELETE = "update inspection_report_dashboard set deleted_at = now(), "
            + "deleted_by = :actor, version = version + 1, updated_by = :actor where tenant_id = :tenant "
            + "and id = :id and version = :version and deleted_at is null";

    private final JdbcClient jdbc;
    private final TenantContexts contexts;

    DashboardStore(JdbcClient jdbc, TenantContexts contexts) {
        this.jdbc = jdbc;
        this.contexts = contexts;
    }

    /**
     * The dashboards of an application this person sees: every shared one and their own personal ones, the shared
     * first, then by name. A hard ceiling bounds the statement; the settings bound what a person can make.
     */
    List<Row> visibleTo(String application, UUID user) {
        return jdbc.sql("select " + COLUMNS + " from inspection_report_dashboard where tenant_id = :tenant "
                        + "and application = :application and deleted_at is null "
                        + "and (scope = 'SHARED' or created_by = :user) "
                        + "order by case scope when 'SHARED' then 0 else 1 end, lower(name), id limit 1000")
                .param("tenant", tenant()).param("application", application).param("user", user)
                .query(DashboardStore::map).list();
    }

    Optional<Row> find(UUID id) {
        return jdbc.sql("select " + COLUMNS + " from inspection_report_dashboard where tenant_id = :tenant "
                        + "and id = :id and deleted_at is null")
                .param("tenant", tenant()).param("id", id).query(DashboardStore::map).optional();
    }

    /** How many dashboards of this scope the person holds in the application (shared ones: whoever made them). */
    long count(String application, String scope, UUID user) {
        return jdbc.sql("select count(*) from inspection_report_dashboard where tenant_id = :tenant "
                        + "and application = :application and scope = :scope and deleted_at is null "
                        + "and (scope = 'SHARED' or created_by = :user)")
                .param("tenant", tenant()).param("application", application).param("scope", scope)
                .param("user", user).query(Long.class).single();
    }

    Row insert(String application, String name, String scope, String definition, UUID actor) {
        return jdbc.sql(INSERT).param("tenant", tenant()).param("application", application).param("name", name)
                .param("scope", scope).param("definition", definition).param("actor", actor)
                .query(DashboardStore::map).single();
    }

    /** The changed dashboard, or empty when the version was stale (or the dashboard is gone). */
    Optional<Row> update(UUID id, long version, String name, String scope, String definition, UUID actor) {
        return jdbc.sql(UPDATE).param("tenant", tenant()).param("id", id).param("version", version)
                .param("name", name).param("scope", scope).param("definition", definition).param("actor", actor)
                .query(DashboardStore::map).optional();
    }

    /** Removes the dashboard (soft delete); false when the version was stale or the dashboard is gone. */
    boolean delete(UUID id, long version, UUID actor) {
        return jdbc.sql(DELETE).param("tenant", tenant()).param("id", id).param("version", version)
                .param("actor", actor).update() == 1;
    }

    private UUID tenant() {
        return contexts.require().tenantId().value();
    }

    private static Row map(ResultSet rs, int row) throws SQLException {
        OffsetDateTime at = rs.getObject("updated_at", OffsetDateTime.class);
        return new Row(rs.getObject("id", UUID.class), rs.getString("application"), rs.getString("name"),
                rs.getString("scope"), rs.getString("definition"), rs.getLong("version"), at.toInstant(),
                rs.getObject("created_by", UUID.class));
    }
}
