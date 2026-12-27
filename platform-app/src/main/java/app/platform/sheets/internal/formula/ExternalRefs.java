package app.platform.sheets.internal.formula;

import app.platform.sheets.internal.formula.Node.Binary;
import app.platform.sheets.internal.formula.Node.Call;
import app.platform.sheets.internal.formula.Node.Group;
import app.platform.sheets.internal.formula.Node.Negate;
import app.platform.sheets.internal.formula.Node.Percent;
import app.platform.sheets.internal.formula.Node.Ref;
import java.util.ArrayList;
import java.util.List;

/**
 * The references of a formula that read a cell of another template, in the one order everything agrees on (X1,
 * ADR-0322): left to right as the stored text is written. The position of a reference in this list is its ordinal; the
 * value kept for a fill-in is named by the formula and the ordinal, so the evaluator, the listing of what is to be read
 * and the two screens' evaluators all use this one function. Pure; a formula's tree is never run as code.
 */
public final class ExternalRefs {

    private ExternalRefs() {
    }

    /**
     * The external references of a tree in the order they were written.
     *
     * @param tree the parsed formula
     * @return the references; empty when the formula reads no other template
     */
    public static List<Ref> ordered(Node tree) {
        List<Ref> out = new ArrayList<>();
        walk(tree, out);
        return out;
    }

    private static void walk(Node node, List<Ref> out) {
        switch (node) {
            case Ref r -> {
                if (r.external()) {
                    out.add(r);
                }
            }
            case Negate n -> walk(n.operand(), out);
            case Percent p -> walk(p.operand(), out);
            case Group g -> walk(g.inner(), out);
            case Binary b -> {
                walk(b.left(), out);
                walk(b.right(), out);
            }
            case Call c -> c.arguments().forEach(argument -> walk(argument, out));
            default -> {
            }
        }
    }
}
