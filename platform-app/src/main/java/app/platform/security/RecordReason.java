package app.platform.security;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * One reason a member reaches records of an object, with the records it admits for each action (ADR-0324). The decision
 * of record-level security is the union of its reasons and nothing else, so an explanation that tests each reason
 * against one record cannot disagree with the decision.
 *
 * @param because which mechanism
 * @param rule the record level policy, for {@link Because#POLICY}; null otherwise
 * @param gives the admission for each action the reason gives; an action that is not there is given nothing
 */
public record RecordReason(Because because, UUID rule, Map<RecordAction, Admission> gives) {

    /** The mechanisms of record-level security. */
    public enum Because {
        /** The object flag "modify all". */
        MODIFY_ALL,
        /** The object flag "view all". */
        VIEW_ALL,
        /** The organization-wide default of the object. */
        DEFAULT,
        /** The member owns the record. */
        OWNER,
        /** The owner of the record is below the member in the role tree. */
        HIERARCHY,
        /** The member reads the parent record (ADR-0330). */
        PARENT,
        /** A record level policy. */
        POLICY,
        /** A share of the record itself. */
        SHARE
    }

    /** Copies the map. */
    public RecordReason {
        Map<RecordAction, Admission> copy = new EnumMap<>(RecordAction.class);
        copy.putAll(gives);
        gives = copy;
    }

    /** The records this reason admits for the action. */
    public Admission admitting(RecordAction action) {
        return gives.getOrDefault(action, Admission.nothing());
    }

    @Override
    public String toString() {
        return "RecordReason[" + because + (rule == null ? "" : " " + rule) + "]";
    }
}
