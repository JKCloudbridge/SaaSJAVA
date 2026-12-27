package app.platform.inspection.internal;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The templates that read one another (X1, ADR-0322 decision 12), as a pure function of the edges of the Revisions in
 * use: whether a template that is about to read some others would close a loop, and how long the longest chain of
 * templates reading one another would become. Edges point from the reader to the template it reads.
 */
final class ReadGraph {

    /** The two ways a publish is refused. */
    enum Refusal {
        CYCLE, CHAIN
    }

    private final Map<UUID, Set<UUID>> reads = new HashMap<>();
    private final Map<UUID, Set<UUID>> readers = new HashMap<>();

    /** Adds an edge: {@code reader} reads {@code source}. */
    void add(UUID reader, UUID source) {
        reads.computeIfAbsent(reader, id -> new HashSet<>()).add(source);
        readers.computeIfAbsent(source, id -> new HashSet<>()).add(reader);
    }

    /** Removes everything the reader reads (a new Revision replaces what the old one read). */
    void forget(UUID reader) {
        Set<UUID> gone = reads.remove(reader);
        if (gone != null) {
            gone.forEach(source -> readers.getOrDefault(source, new HashSet<>()).remove(reader));
        }
    }

    /**
     * Whether the reader may read these sources: no loop, and no chain longer than the bound.
     *
     * @param reader the template that will read
     * @param sources the templates it will read, none of which is itself unless the caller wants a loop reported
     * @param maxChain the most reads in a row
     * @return what is wrong, or null when nothing is
     */
    Refusal judge(UUID reader, Set<UUID> sources, int maxChain) {
        for (UUID source : sources) {
            if (source.equals(reader) || reaches(source, reader)) {
                return Refusal.CYCLE;
            }
        }
        int below = 0;
        for (UUID source : sources) {
            below = Math.max(below, 1 + longest(source, reads, new HashSet<>()));
        }
        int above = longest(reader, readers, new HashSet<>());
        return sources.isEmpty() || above + below <= maxChain ? null : Refusal.CHAIN;
    }

    private boolean reaches(UUID from, UUID wanted) {
        Set<UUID> seen = new HashSet<>();
        java.util.ArrayDeque<UUID> open = new java.util.ArrayDeque<>();
        open.add(from);
        while (!open.isEmpty()) {
            UUID next = open.poll();
            if (!seen.add(next)) {
                continue;
            }
            if (next.equals(wanted)) {
                return true;
            }
            open.addAll(reads.getOrDefault(next, Set.of()));
        }
        return false;
    }

    /** The most edges on a path that starts at the node and follows the given direction; loops are cut. */
    private static int longest(UUID node, Map<UUID, Set<UUID>> direction, Set<UUID> path) {
        if (!path.add(node)) {
            return 0;
        }
        int deepest = 0;
        for (UUID next : direction.getOrDefault(node, Set.of())) {
            deepest = Math.max(deepest, 1 + longest(next, direction, path));
        }
        path.remove(node);
        return deepest;
    }
}
