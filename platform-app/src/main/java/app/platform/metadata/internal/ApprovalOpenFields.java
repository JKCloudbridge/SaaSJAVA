package app.platform.metadata.internal;

import app.platform.expression.ExpressionException;
import app.platform.metadata.ApprovalProcessDefinition.Approver;
import app.platform.metadata.ApprovalProcessDefinition.ApproverKind;
import app.platform.metadata.DefinitionKind;
import app.platform.metadata.FieldConfiguration.FormulaConfiguration;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.FieldType;
import app.platform.metadata.ObjectDefinition;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * Which fields a step may open to its approver (AP4, ADR-0335): a field a person may write, which is not the
 * master-detail link and which the process itself does not read, so that an approver cannot change who approves next.
 * A pure function of the definitions, used by the checks of a process and by the choices of the builder.
 */
final class ApprovalOpenFields {

    private ApprovalOpenFields() {
    }

    /**
     * The fields the process reads: what its entry criteria read, following formulas, and the user fields its approver
     * rules name.
     *
     * @param criteriaFields the fields the entry criteria name
     * @param approvers every approver rule of the process, the fallback included
     * @param parser the fields an expression names
     */
    static Set<String> readByProcess(ObjectDefinition object, Collection<String> criteriaFields,
            Collection<Approver> approvers, Function<String, List<String>> parser) {
        Set<String> read = new HashSet<>();
        Deque<String> waiting = new ArrayDeque<>(criteriaFields);
        while (!waiting.isEmpty()) {
            String name = waiting.pop();
            if (read.add(name)) {
                object.field(name).ifPresent(field -> {
                    if (field.configuration() instanceof FormulaConfiguration formula) {
                        waiting.addAll(parser.apply(formula.expression()));
                    }
                });
            }
        }
        approvers.stream().filter(rule -> rule.kind() == ApproverKind.RECORD_USER).map(Approver::value)
                .filter(Objects::nonNull).forEach(read::add);
        return read;
    }

    /** The fields an expression names, or none when it cannot be read (it is refused elsewhere). */
    static Function<String, List<String>> parser(ExpressionSupport support) {
        return expression -> {
            if (expression == null || expression.isBlank()) {
                return List.of();
            }
            try {
                return new ArrayList<>(support.engine().parse(expression.strip()).fields());
            } catch (ExpressionException problem) {
                return List.of();
            }
        };
    }

    /** Why a step cannot open the field, in words, or null when it can. */
    static String refusal(FieldDefinition field, Set<String> read) {
        if (field.retired()) {
            return "This field is no longer in use.";
        }
        if (field.kind() == DefinitionKind.SYSTEM || field.platformWritten() || field.type().calculated()) {
            return "Only the platform writes this field, so a step cannot open it.";
        }
        if (field.type() == FieldType.MASTER_DETAIL) {
            return "A master-detail link cannot be opened by a step.";
        }
        return read.contains(field.apiName())
                ? "The process reads this field (entry criteria or who approves), so a step cannot open it." : null;
    }
}
