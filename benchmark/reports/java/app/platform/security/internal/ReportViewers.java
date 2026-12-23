package app.platform.security.internal;

import app.platform.security.Admission;
import app.platform.security.RecordAction;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Sprint R0 harness (benchmark/reports, outside the build and CI): makes the closed description of what a viewer may
 * read ({@link Admission}) with the product's own resolver, from facts, so that the statement the harness measures is
 * built from the real description and never from an imitation. It lives in the package of the resolver only because
 * the resolver is package private; it is compiled by run-reports-benchmark.ps1 against the built classes.
 */
public final class ReportViewers {

    private ReportViewers() {
    }

    /** The read admission of a member of the object, as {@link RecordAccessResolver#resolve} gives it. */
    public static Admission read(UUID user, Set<UUID> groups, UUID role, Set<UUID> roleChain, Set<UUID> subordinates,
            boolean hierarchy) {
        RecordAccessResolver.Facts facts = new RecordAccessResolver.Facts("InspectionFill", true, false, false,
                SharingDefault.PRIVATE, hierarchy, user, groups, role, roleChain, subordinates, List.of(), 20_000);
        return RecordAccessResolver.resolve(facts).forAction(RecordAction.READ);
    }
}
