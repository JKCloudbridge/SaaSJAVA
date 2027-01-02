package app.platform.data.internal;

import app.platform.data.RecordUpkeep;
import app.platform.data.StorageStrategy;
import app.platform.sharedkernel.lifecycle.WorkerStop;
import app.platform.tenant.Tenant;
import app.platform.tenant.TenantContext;
import app.platform.tenant.TenantContexts;
import app.platform.tenant.Tenants;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Empties the recycle bin: removes, for good, records that have been in it longer than the retention period ({@link
 * RecordProperties.Retention}, ADR-0086). Runs on every instance that has it switched on; two instances doing the same
 * work at once is harmless (the second delete matches nothing of what the first one already removed).
 *
 * <p>It works organization by organization, in that organization's own tenant context and its own transaction: row
 * level security stays on, no system scope is needed, and an organization that fails does not hold up the others. Every
 * removed record writes the event of a permanent delete, and one audit record per organization and pass counts them.
 * Nothing of the records themselves is logged.
 *
 * <p>The same pass runs the record upkeep modules register ({@link RecordUpkeep}, ADR-0338), so there is no second
 * timer for it; the upkeep runs even where the emptying of the bin is switched off.
 */
@Component
class RecycleBinRetention implements SmartLifecycle {

    private static final Logger LOG = LoggerFactory.getLogger(RecycleBinRetention.class);
    private static final int TENANT_PAGE = 200;

    private final Tenants tenants;
    private final TenantContexts contexts;
    private final StorageStrategy storage;
    private final RecordChanges changes;
    private final TransactionTemplate transaction;
    private final RecordProperties.Retention settings;
    private final List<RecordUpkeep> upkeep;
    private ScheduledExecutorService executor;

    RecycleBinRetention(Tenants tenants, TenantContexts contexts, StorageStrategy storage, RecordChanges changes,
            PlatformTransactionManager transactions, RecordProperties properties, List<RecordUpkeep> upkeep) {
        this.upkeep = List.copyOf(upkeep);
        this.tenants = tenants;
        this.contexts = contexts;
        this.storage = storage;
        this.changes = changes;
        this.transaction = new TransactionTemplate(transactions);
        this.settings = properties.retention();
    }

    /**
     * One pass over every organization. Public to the package so a test can run it without waiting.
     *
     * @return how many records were removed for good
     */
    int runOnce() {
        int removed = 0;
        String after = null;
        while (true) {
            List<Tenant> page = tenants.list(after, null, TENANT_PAGE);
            for (Tenant tenant : page) {
                removed += purgeOne(tenant);
            }
            if (page.size() < TENANT_PAGE) {
                break;
            }
            after = page.get(page.size() - 1).slug().value();
        }
        if (removed > 0) {
            LOG.info("Removed {} records from recycle bins after {}", removed, settings.recycleBin());
        }
        return removed;
    }

    /** One pass of the record upkeep over every organization; an organization that fails holds up no other. */
    void upkeepOnce() {
        if (upkeep.isEmpty()) {
            return;
        }
        String after = null;
        while (true) {
            List<Tenant> page = tenants.list(after, null, TENANT_PAGE);
            for (Tenant tenant : page) {
                try {
                    contexts.run(TenantContext.of(tenant.id()), () -> upkeep.forEach(RecordUpkeep::run));
                } catch (RuntimeException e) {
                    LOG.warn("The upkeep of records failed ({})", e.getClass().getSimpleName());
                }
            }
            if (page.size() < TENANT_PAGE) {
                break;
            }
            after = page.get(page.size() - 1).slug().value();
        }
    }

    private int purgeOne(Tenant tenant) {
        try {
            Integer count = contexts.call(TenantContext.of(tenant.id()),
                    () -> transaction.execute(status -> removeFor(tenant)));
            return count == null ? 0 : count;
        } catch (RuntimeException e) {
            LOG.warn("Emptying a recycle bin failed ({})", e.getClass().getSimpleName());
            return 0;
        }
    }

    /** Runs inside the organization's own context and transaction. */
    private int removeFor(Tenant tenant) {
        List<StorageStrategy.Purged> purged = storage.purgeDeletedOlderThan(settings.recycleBin(),
                settings.batchSize());
        purged.forEach(one -> changes.purgedByRetention(one.objectApiName(), one.id()));
        if (!purged.isEmpty()) {
            changes.retentionPass(tenant.id(), purged.size());
        }
        return purged.size();
    }

    @Override
    public void start() {
        if (!settings.enabled() && upkeep.isEmpty() || executor != null) {
            return;
        }
        executor = Executors.newSingleThreadScheduledExecutor(runnable -> new Thread(runnable, "recycle-bin-cleanup"));
        executor.scheduleWithFixedDelay(() -> {
            try {
                if (settings.enabled()) {
                    runOnce();
                }
                upkeepOnce();
            } catch (RuntimeException e) {
                LOG.warn("The recycle bin clean-up failed ({})", e.getClass().getSimpleName());
            }
        }, settings.interval().toMillis(), settings.interval().toMillis(), TimeUnit.MILLISECONDS);
    }

    @Override
    public void stop() {
        if (executor != null) {
            WorkerStop.drain("recycle bin retention", executor);
            executor = null;
        }
    }

    @Override
    public void stop(Runnable callback) {
        WorkerStop.concurrently("recycle bin retention", this::stop, callback);
    }

    @Override
    public boolean isRunning() {
        return executor != null;
    }
}
