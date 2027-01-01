package app.platformapi;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * The settings that belong to one field type (Sprint 10). Only the settings the type takes may be given (the field
 * types endpoint says which); a setting that is left out takes the default of the type. Typed text never prints.
 *
 * @param maxLength the most characters of a text, long text, e-mail, phone or URL value
 * @param digits the most digits of a whole number
 * @param precision the most digits of a decimal, currency or percent value, before and after the point together
 * @param scale how many of those digits come after the point
 * @param values the choices of a picklist or multi-picklist, in the order they are offered
 * @param targetObject the API name of the object a lookup or master-detail field points to; of the first one when
 *        it points to several
 * @param expression the text of a formula (stored, not calculated before Sprint 13)
 * @param resultType the type a formula yields
 * @param prefix the fixed text in front of an auto-number
 * @param startAt the first number of an auto-number
 * @param width how many digits an auto-number is padded to
 * @param onDelete what happens to a record that points at a removed one, for a lookup: {@code CLEAR} (the default,
 *        or {@code REFUSE} when the lookup is required) or {@code REFUSE}
 * @param reparentable whether a detail may be moved to another master, for a master-detail (default no)
 * @param listLabel the label of the list of these records on the parent object, for a lookup or master-detail
 * @param dependency for a single-value picklist: the values it allows for each value of another picklist of the same
 *        object; left out means it depends on nothing (FA2A)
 * @param targetObjects for a lookup that may point to one of several objects: all of them, the first first; left out
 *        for a field with one object (ADR-0326). Objects can be added to a field, never taken away
 */
public record FieldSettings(Integer maxLength, Integer digits, Integer precision, Integer scale,
        @Valid @Size(max = 1000) List<PicklistOption> values, @Size(max = 60) String targetObject,
        @Size(max = 4000) String expression, @Size(max = 20) String resultType, @Size(max = 10) String prefix,
        Long startAt, Integer width, @Size(max = 10) String onDelete, Boolean reparentable,
        @Size(max = 80) String listLabel, @Valid PicklistDependency dependency,
        @Size(max = 20) List<@Size(max = 60) String> targetObjects) {

    /** Copies the values (a list that was not given stays absent, which is not the same as an empty one). */
    public FieldSettings {
        values = values == null ? null : List.copyOf(values);
        targetObjects = targetObjects == null ? null : java.util.Collections.unmodifiableList(
                new java.util.ArrayList<>(targetObjects));
    }

    /** The settings of a field that points to at most one object. */
    public FieldSettings(Integer maxLength, Integer digits, Integer precision, Integer scale,
            List<PicklistOption> values, String targetObject, String expression, String resultType, String prefix,
            Long startAt, Integer width, String onDelete, Boolean reparentable, String listLabel,
            PicklistDependency dependency) {
        this(maxLength, digits, precision, scale, values, targetObject, expression, resultType, prefix, startAt,
                width, onDelete, reparentable, listLabel, dependency, null);
    }

    /** The settings of a field that has no dependency (every field before FA2A). */
    public FieldSettings(Integer maxLength, Integer digits, Integer precision, Integer scale,
            List<PicklistOption> values, String targetObject, String expression, String resultType, String prefix,
            Long startAt, Integer width, String onDelete, Boolean reparentable, String listLabel) {
        this(maxLength, digits, precision, scale, values, targetObject, expression, resultType, prefix, startAt,
                width, onDelete, reparentable, listLabel, null);
    }

    /** The settings of a picklist: its values and, if it depends on another picklist, the rule. */
    public static FieldSettings picklist(List<PicklistOption> values, PicklistDependency dependency) {
        return new FieldSettings(null, null, null, null, values, null, null, null, null, null, null, null, null,
                null, dependency);
    }

    /** The settings of a type that has no relationship behaviour (everything but a lookup or master-detail). */
    public FieldSettings(Integer maxLength, Integer digits, Integer precision, Integer scale,
            List<PicklistOption> values, String targetObject, String expression, String resultType, String prefix,
            Long startAt, Integer width) {
        this(maxLength, digits, precision, scale, values, targetObject, expression, resultType, prefix, startAt,
                width, null, null, null);
    }

    /** A lookup or master-detail pointing at an object, with the behaviour settings of the relationship. */
    public static FieldSettings reference(String targetObject, String onDelete, Boolean reparentable,
            String listLabel) {
        return reference(List.of(targetObject), onDelete, reparentable, listLabel);
    }

    /**
     * A lookup or master-detail pointing at one object or at one of several, with the behaviour settings of the
     * relationship.
     */
    public static FieldSettings reference(List<String> targets, String onDelete, Boolean reparentable,
            String listLabel) {
        return new FieldSettings(null, null, null, null, null, targets.get(0), null, null, null, null, null,
                onDelete, reparentable, listLabel, null, targets.size() > 1 ? targets : null);
    }

    /** The same settings, asking for these objects as the targets of the link (ADR-0326). */
    public FieldSettings withTargets(List<String> targets) {
        return new FieldSettings(maxLength, digits, precision, scale, values, null, expression, resultType, prefix,
                startAt, width, onDelete, reparentable, listLabel, dependency, targets);
    }

    /** No setting given: every default applies. */
    public static FieldSettings none() {
        return new FieldSettings(null, null, null, null, null, null, null, null, null, null, null);
    }

    @Override
    public String toString() {
        return "FieldSettings[redacted]";
    }
}
