package app.platform.security;

import app.platformapi.QueryFilterNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * "The current user" in the condition of a record level policy (ADR-0324): a comparison of its own that takes no value,
 * so that no typed text can ever be read as it. It is not one of the comparisons of the query model: a list, a saved
 * view, a workflow selection or a report that sends it is refused like any unknown comparison. A condition that holds
 * it is made into an ordinary condition before the statement is built, by {@link #bind} or {@link #asFalse}, so the
 * statement builder and the data module's stages never see it.
 */
public final class CurrentUserCriterion {

    /** The comparison, as it is written in a condition. */
    public static final String OP = "IS_CURRENT_USER";

    private static final String AND = "AND";
    private static final String OR = "OR";
    private static final String EQUALS = "EQ";

    private CurrentUserCriterion() {
    }

    /** Whether any part of the condition compares with the current user. */
    public static boolean uses(QueryFilterNode node) {
        if (node == null) {
            return false;
        }
        if (OP.equals(node.op())) {
            return true;
        }
        return node.items() != null && node.items().stream().anyMatch(CurrentUserCriterion::uses);
    }

    /** The condition with every "current user" comparison turned into "equals this user". */
    public static QueryFilterNode bind(QueryFilterNode node, UUID user) {
        if (OP.equals(node.op())) {
            return new QueryFilterNode(EQUALS, null, node.field(), List.of(user.toString()));
        }
        if (node.items() == null) {
            return node;
        }
        return new QueryFilterNode(node.op(), node.items().stream().map(item -> bind(item, user)).toList(),
                node.field(), node.values());
    }

    /**
     * The condition with every "current user" comparison taken as false: what is left is what the condition gives a
     * person for a reason other than being named in the record. A filter has only AND and OR, so this is exact: an AND
     * that holds a false part is false, and an OR drops it.
     *
     * @return the condition that is left, or empty when nothing can meet it any more
     */
    public static Optional<QueryFilterNode> asFalse(QueryFilterNode node) {
        if (OP.equals(node.op())) {
            return Optional.empty();
        }
        if (node.items() == null || !uses(node)) {
            return Optional.of(node);
        }
        boolean all = AND.equals(node.op());
        if (!all && !OR.equals(node.op())) {
            // A grouping this release does not know gives nothing.
            return Optional.empty();
        }
        List<QueryFilterNode> left = new ArrayList<>();
        for (QueryFilterNode item : node.items()) {
            Optional<QueryFilterNode> kept = asFalse(item);
            if (kept.isPresent()) {
                left.add(kept.get());
            } else if (all) {
                return Optional.empty();
            }
        }
        if (left.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(left.size() == 1 ? left.get(0)
                : new QueryFilterNode(node.op(), left, node.field(), node.values()));
    }
}
