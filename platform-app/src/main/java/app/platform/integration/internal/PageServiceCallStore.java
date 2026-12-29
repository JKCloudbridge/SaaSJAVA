package app.platform.integration.internal;

import app.platform.tenant.TenantContexts;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The only class that names {@code page_service_call} (CP1, ADR-0323): a row for each call that was admitted, so that
 * every
 * instance can count the calls of one service that are under way and the calls one person started in the last minute. A
 * row holds a person's identifier and two times and nothing else: never a path, an input, an answer or an address.
 *
 * <p>Every statement runs in the organization's own tenant context in the caller's transaction.
 */
@Repository
class PageServiceCallStore {

    private final JdbcClient jdbc;
    private final TenantContexts contexts;

    PageServiceCallStore(JdbcClient jdbc, TenantContexts contexts) {
        this.jdbc = jdbc;
        this.contexts = contexts;
    }

    /** Calls of the service that have started and not ended, and are younger than the deadline plus a margin. */
    int inProgress(UUID service, double aliveSeconds) {
        return jdbc.sql("select count(*) from page_service_call where tenant_id = :tenant and service_id = :service "
                        + "and ended_at is null and started_at > now() - make_interval(secs => :alive) "
                        + "and deleted_at is null")
                .param("tenant", tenant()).param("service", service).param("alive", aliveSeconds)
                .query(Integer.class).single();
    }

    /** Calls one person started in the last minute. */
    int lastMinute(UUID service, UUID user) {
        return jdbc.sql("select count(*) from page_service_call where tenant_id = :tenant and service_id = :service "
                        + "and user_id = :user and started_at > now() - interval '1 minute' and deleted_at is null")
                .param("tenant", tenant()).param("service", service).param("user", user)
                .query(Integer.class).single();
    }

    /** Counts a call that was admitted. Returns its row. */
    UUID start(UUID service, UUID user) {
        return jdbc.sql("insert into page_service_call (service_id, user_id, created_by, updated_by) "
                        + "values (:service, :user, :user, :user) returning id")
                .param("service", service).param("user", user).query(UUID.class).single();
    }

    /** The call has ended, however it ended. */
    void end(UUID row) {
        jdbc.sql("update page_service_call set ended_at = now(), version = version + 1 "
                        + "where tenant_id = :tenant and id = :id and ended_at is null")
                .param("tenant", tenant()).param("id", row).update();
    }

    /** Removes what is older than the retention, so the table never grows without end. */
    int purge(double keepSeconds) {
        return jdbc.sql("delete from page_service_call where tenant_id = :tenant "
                        + "and started_at < now() - make_interval(secs => :keep)")
                .param("tenant", tenant()).param("keep", keepSeconds).update();
    }

    private UUID tenant() {
        return contexts.require().tenantId().value();
    }
}
