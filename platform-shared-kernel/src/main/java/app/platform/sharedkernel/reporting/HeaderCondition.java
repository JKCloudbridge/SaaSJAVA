package app.platform.sharedkernel.reporting;

import java.util.List;

/**
 * A condition on one field of the records a fragment selects: the field holds one of these values (R1). It is the
 * whole language of the seam, on purpose: a report narrows the headers of its fill-ins by their status and nothing
 * more complicated is asked of the record store.
 *
 * @param field the API name of the field
 * @param values the values it may hold (at least one, at most a hundred)
 */
public record HeaderCondition(String field, List<String> values) {

    /** Checks the shape and copies the values. */
    public HeaderCondition {
        if (field == null || !field.matches("[A-Za-z][A-Za-z0-9_]{0,79}")) {
            throw new IllegalArgumentException("A condition names a field.");
        }
        values = values == null ? List.of() : List.copyOf(values);
        if (values.isEmpty() || values.size() > 100 || values.stream().anyMatch(v -> v == null || v.length() > 200)) {
            throw new IllegalArgumentException("A condition has between one and a hundred values.");
        }
    }

    /** Prints the field only: the values are the organization's. */
    @Override
    public String toString() {
        return "HeaderCondition[" + field + "]";
    }
}
