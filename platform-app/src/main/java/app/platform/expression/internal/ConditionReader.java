package app.platform.expression.internal;

import app.platform.expression.Conditions;
import app.platform.expression.Conditions.Condition;
import app.platform.expression.Conditions.Kind;
import java.util.ArrayList;
import java.util.List;

/** Reads the simple parts of a condition off its tree. A walk over the closed set of parts, nothing is evaluated. */
public final class ConditionReader {

    private ConditionReader() {
    }

    /** The simple parts of the tree, and whether it holds nothing else. */
    public static Conditions read(Node root) {
        List<Condition> found = new ArrayList<>();
        return new Conditions(found, walk(root, found));
    }

    private static boolean walk(Node node, List<Condition> found) {
        if (node instanceof Node.Binary binary && binary.op() == Node.BinaryOp.AND) {
            boolean left = walk(binary.left(), found);
            return walk(binary.right(), found) && left;
        }
        Condition condition = simple(node);
        if (condition == null) {
            return false;
        }
        found.add(condition);
        return true;
    }

    private static Condition simple(Node node) {
        if (node instanceof Node.Binary binary
                && (binary.op() == Node.BinaryOp.EQUAL || binary.op() == Node.BinaryOp.NOT_EQUAL)) {
            Condition compared = compared(binary.left(), binary.right(), binary.op() == Node.BinaryOp.EQUAL);
            return compared != null ? compared
                    : compared(binary.right(), binary.left(), binary.op() == Node.BinaryOp.EQUAL);
        }
        if (node instanceof Node.Unary unary && unary.op() == Node.UnaryOp.NOT) {
            String field = blankTest(unary.operand());
            return field == null ? null : new Condition(field, Kind.NOT_BLANK, null);
        }
        String field = blankTest(node);
        return field == null ? null : new Condition(field, Kind.BLANK, null);
    }

    private static Condition compared(Node field, Node value, boolean equal) {
        if (!(field instanceof Node.FieldRef reference) || !(value instanceof Node.Literal literal)) {
            return null;
        }
        if (literal.value() == null) {
            return new Condition(reference.name(), equal ? Kind.BLANK : Kind.NOT_BLANK, null);
        }
        return literal.value() instanceof String text
                ? new Condition(reference.name(), equal ? Kind.EQUALS : Kind.NOT_EQUALS, text) : null;
    }

    private static String blankTest(Node node) {
        return node instanceof Node.Call call && "ISBLANK".equals(call.function()) && call.arguments().size() == 1
                && call.arguments().get(0) instanceof Node.FieldRef reference ? reference.name() : null;
    }
}
