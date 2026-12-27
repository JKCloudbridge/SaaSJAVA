package app.platform.inspection.internal;

import app.platform.sheets.SheetLifecycle;
import app.platform.sheets.SheetLifecycle.CellRead;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Which templates read which, kept by the cluster because the dependency graph of the metadata module knows neither
 * templates nor their numbers (X1, ADR-0322 decision 12). The edges are those of the Revisions in use: written when a
 * Revision is published, ended when it stops being in use. A publish that would make templates read each other in a
 * loop, or in a chain longer than the bound, is refused with fixed words, under a lock of the organization's
 * whole graph so that two publishes cannot together do what neither could alone.
 *
 * <p>Nothing here is a value, a number or a name: identifiers and counts only.
 */
@Component
class TemplateReadGraph {

    static final String CYCLE_WORDS = "This Revision cannot be published: it would make templates read one another in "
            + "a loop.";
    private static final String CHAIN_WORDS = "This Revision cannot be published: templates would read one another "
            + "in a chain longer than the allowed ";

    private final TemplateReadStore store;
    private final SheetLifecycle sheets;
    private final ReferenceGraphProperties properties;

    TemplateReadGraph(TemplateReadStore store, SheetLifecycle sheets, ReferenceGraphProperties properties) {
        this.store = store;
        this.sheets = sheets;
        this.properties = properties;
    }

    /**
     * Checks and records the reads of a Revision that is about to be published, in the publishing transaction.
     *
     * @throws ApiException {@code CONFLICT} for a loop or a chain that is too long
     */
    void admit(RecordSet set, UUID templateId, int versionNo, UUID actor) {
        List<CellRead> reads = sheets.externalReadsOf(set.template(), templateId, versionNo);
        store.lockGraph();
        if (!reads.isEmpty()) {
            ReadGraph.Refusal refusal = graph(templateId).judge(templateId, sources(reads),
                    properties.maxChainDepth());
            if (refusal == ReadGraph.Refusal.CYCLE) {
                throw new ApiException(ErrorCode.CONFLICT, CYCLE_WORDS);
            }
            if (refusal == ReadGraph.Refusal.CHAIN) {
                throw new ApiException(ErrorCode.CONFLICT, CHAIN_WORDS + properties.maxChainDepth() + ".");
            }
        }
        store.replace(templateId, versionNo, reads, actor);
    }

    /** Ends the reads of a template that is no longer in use (unpublished or retired). */
    void release(UUID templateId, UUID actor) {
        store.lockGraph();
        store.release(templateId, actor);
    }

    /**
     * Whether a draft that reads these templates would, once published, loop or chain too far: the early warning an
     * author gets when they save, with the same rule the publish applies. Reads no lock.
     *
     * @return the stable reason, or null
     */
    String foresee(UUID templateId, Set<UUID> sources) {
        ReadGraph.Refusal refusal = graph(templateId).judge(templateId, sources, properties.maxChainDepth());
        return refusal == ReadGraph.Refusal.CYCLE ? TemplateSheetReads.CYCLE
                : refusal == ReadGraph.Refusal.CHAIN ? TemplateSheetReads.CHAIN : null;
    }

    private ReadGraph graph(UUID except) {
        ReadGraph graph = new ReadGraph();
        for (TemplateReadStore.Edge edge : store.live()) {
            if (!edge.reader().equals(except)) {
                graph.add(edge.reader(), edge.source());
            }
        }
        return graph;
    }

    private static Set<UUID> sources(List<CellRead> reads) {
        Set<UUID> sources = new LinkedHashSet<>();
        reads.forEach(read -> sources.add(read.sourceOwner()));
        return sources;
    }

    /**
     * What publishing a version would take away from other templates (X1, ADR-0322, the warning "N templates read this
     * cell"): how many cells that Revisions in use of other templates read are not in this version, and how many
     * templates read them. A count only; nobody is told which, and a publish is never refused for it.
     *
     * @return {@code [cells, templates]}
     */
    int[] removedFor(RecordSet set, UUID templateId, int versionNo) {
        List<TemplateReadStore.ReadCell> read = store.cellsReadOf(templateId);
        if (read.isEmpty()) {
            return new int[] {0, 0};
        }
        Optional<SheetLifecycle.VersionLayout> layout = sheets.versionLayout(set.template(), templateId, versionNo);
        if (layout.isEmpty()) {
            return new int[] {0, 0};
        }
        Set<String> cells = new LinkedHashSet<>();
        Set<UUID> readers = new LinkedHashSet<>();
        for (TemplateReadStore.ReadCell one : read) {
            boolean present = layout.get().tabs().stream().anyMatch(tab -> tab.key().equals(one.sheetKey())
                    && tab.columns().stream().anyMatch(line -> line.id().equals(one.columnId()))
                    && tab.rows().stream().anyMatch(line -> line.id().equals(one.rowId())));
            if (!present) {
                cells.add(one.sheetKey() + "|" + one.rowId() + "|" + one.columnId());
                readers.add(one.reader());
            }
        }
        return new int[] {cells.size(), readers.size()};
    }
}
