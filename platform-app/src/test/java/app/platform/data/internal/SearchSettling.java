package app.platform.data.internal;

import app.platform.sharedkernel.TenantId;
import org.springframework.context.ApplicationContext;

/** For a test of another package: runs the background work that makes the words of searchable fields searchable. */
public final class SearchSettling {

    private static final int ROUNDS = 10;

    private SearchSettling() {
    }

    public static void settle(ApplicationContext context, TenantId organization) {
        IndexBackfill backfill = context.getBean(IndexBackfill.class);
        for (int round = 0; round < ROUNDS; round++) {
            backfill.workOn(organization);
        }
    }
}
