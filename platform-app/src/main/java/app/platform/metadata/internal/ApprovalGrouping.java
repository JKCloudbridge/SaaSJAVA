package app.platform.metadata.internal;

import app.platform.expression.Conditions;
import app.platform.expression.Conditions.Condition;
import app.platform.expression.Conditions.Kind;
import app.platform.metadata.FieldConfiguration.PicklistConfiguration;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.FieldType;
import app.platform.sharedkernel.solution.ShippedObjectApplications.ObjectApplication;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Which application an approval process belongs to, and whether two processes of an object can fit one record (AP4,
 * ADR-0336). Pure functions of the definitions and of the simple parts of the entry criteria.
 */
final class ApprovalGrouping {

    /** The section of a process that serves several applications. */
    static final String SEVERAL = "several";
    /** The section of a process of no application. */
    static final String OTHER = "other";
    /** The field that says which application a record of a shared object belongs to. */
    static final String APPLICATION_FIELD = "application";

    /** What can be said of two processes. */
    enum Overlap {
        /** No record can be told to fit both; never shown as a promise. */
        NONE,
        /** Both can fit the same record. */
        BOTH,
        /** It cannot be told. */
        UNKNOWN
    }

    private ApprovalGrouping() {
    }

    /**
     * The application of a process.
     *
     * @param object the object of the process
     * @param criteria the simple parts of its entry criteria
     * @param applications the organization's applications that work with each object, in the order of the tiles
     * @return the key of an application, {@link #SEVERAL} or {@link #OTHER}
     */
    static String applicationOf(String object, Conditions criteria, List<ObjectApplication> applications) {
        List<ObjectApplication> claiming = claiming(object, applications);
        if (claiming.size() <= 1) {
            return claiming.isEmpty() ? OTHER : claiming.get(0).key();
        }
        List<Condition> onApplication = criteria.all().stream()
                .filter(condition -> condition.field().equals(APPLICATION_FIELD)).toList();
        Set<String> named = onApplication.stream().filter(condition -> condition.kind() == Kind.EQUALS)
                .map(Condition::value).collect(Collectors.toSet());
        if (named.size() == 1) {
            return claiming.stream().map(ObjectApplication::key).filter(named::contains).findFirst().orElse(SEVERAL);
        }
        // A record no rule routed anywhere has no application: it is shown by the first application that is not
        // narrowed to the records that name it.
        if (onApplication.stream().anyMatch(condition -> condition.kind() == Kind.BLANK)) {
            return claiming.stream().filter(application -> !application.narrowed()).map(ObjectApplication::key)
                    .findFirst().orElse(SEVERAL);
        }
        return SEVERAL;
    }

    static List<ObjectApplication> claiming(String object, List<ObjectApplication> applications) {
        return applications.stream().filter(application -> application.objects().contains(object)).toList();
    }

    /**
     * Whether two processes of one object can fit the same record. Compared: a field equal or not equal to a text, a
     * field empty or not, and no criteria at all. Anything else gives {@link Overlap#UNKNOWN}, unless what was compared
     * already excludes a common record.
     */
    static Overlap overlap(Conditions first, Conditions second, Function<String, Optional<FieldDefinition>> fields) {
        Map<String, List<Condition>> byField = new LinkedHashMap<>();
        List<Condition> all = new ArrayList<>(first.all());
        all.addAll(second.all());
        all.forEach(condition -> byField.computeIfAbsent(condition.field(), name -> new ArrayList<>()).add(condition));
        boolean understood = first.complete() && second.complete();
        for (Map.Entry<String, List<Condition>> entry : byField.entrySet()) {
            FieldDefinition field = fields.apply(entry.getKey()).orElse(null);
            boolean texts = field != null && (field.type() == FieldType.TEXT || field.type() == FieldType.PICKLIST);
            boolean blank = true;
            // Null: any value. A picklist holds one of its values only.
            Set<String> only = field != null && field.configuration() instanceof PicklistConfiguration picklist
                    ? picklist.values().stream().map(value -> value.value()).collect(Collectors.toSet()) : null;
            Set<String> not = new HashSet<>();
            for (Condition condition : entry.getValue()) {
                boolean compares = condition.kind() == Kind.EQUALS || condition.kind() == Kind.NOT_EQUALS;
                if (compares && !texts) {
                    understood = false;
                    continue;
                }
                switch (condition.kind()) {
                    case EQUALS -> {
                        blank = false;
                        only = only == null || only.contains(condition.value())
                                ? new HashSet<>(Set.of(condition.value())) : new HashSet<>();
                    }
                    case NOT_EQUALS -> {
                        blank = false;
                        not.add(condition.value());
                    }
                    case NOT_BLANK -> blank = false;
                    default -> only = new HashSet<>(); // BLANK
                }
            }
            if (!blank && only != null && not.containsAll(only)) {
                return Overlap.NONE;
            }
        }
        return understood ? Overlap.BOTH : Overlap.UNKNOWN;
    }
}
