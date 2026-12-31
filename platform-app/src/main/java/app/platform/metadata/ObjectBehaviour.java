package app.platform.metadata;

import app.platformapi.ListViewDefinition;
import java.util.List;
import java.util.Map;

/**
 * What a shipped object's file declares the platform does with its records (ADR-0327). The data module carries it out
 * and knows nothing of which object it is.
 *
 * @param values the fields only the platform writes and when it writes them
 * @param creatorDefaults the links to a user that start as the person who creates the record
 * @param actions the buttons of a record's page that set values through the ordinary save
 * @param listViews the list views that come with the object: everyone who may read it has them, nobody changes them
 * @param assigneeField the link to a user whose change tells that person the record is theirs, or null
 */
public record ObjectBehaviour(List<PlatformValue> values, List<String> creatorDefaults, List<DeclaredAction> actions,
        List<ShippedView> listViews, String assigneeField) {

    private static final ObjectBehaviour NONE = new ObjectBehaviour(List.of(), List.of(), List.of(), List.of(),
            null);

    /** Copies what is given. */
    public ObjectBehaviour {
        values = List.copyOf(values);
        creatorDefaults = List.copyOf(creatorDefaults);
        actions = List.copyOf(actions);
        listViews = List.copyOf(listViews);
    }

    /** An object that declares nothing. */
    public static ObjectBehaviour none() {
        return NONE;
    }

    /** What the platform writes. */
    public enum Writes {
        /** The member who saves, when the watched field changes; emptied when the watched field is emptied. */
        SAVER,
        /** Today, when the watched field becomes the value; emptied when it leaves it. */
        TODAY
    }

    /**
     * One value the platform writes.
     *
     * @param field the field it writes, flagged as written by the platform only
     * @param writes what it writes
     * @param when the field whose change writes it
     * @param is the value the watched field becomes, for {@code TODAY}; null for {@code SAVER}
     */
    public record PlatformValue(String field, Writes writes, String when, String is) {
    }

    /**
     * One list view that comes with the object (ADR-0328). It is computed from the file, not stored, and like every
     * view it grants nothing.
     *
     * @param key its permanent name, from which its identifier is made
     * @param name what people read
     * @param opensFirst whether the list opens it before "All records"
     * @param definition the filter, the order and the columns, as a saved view holds them
     */
    public record ShippedView(String key, String name, boolean opensFirst, ListViewDefinition definition) {
    }

    /**
     * One button of a record's page.
     *
     * @param key its permanent name
     * @param label what people read
     * @param set the field values it saves
     * @param unless the field whose listed values hide the button
     * @param unlessIn the values of that field that hide it
     */
    public record DeclaredAction(String key, String label, Map<String, Object> set, String unless,
            List<String> unlessIn) {

        /** Copies what is given. */
        public DeclaredAction {
            set = Map.copyOf(set);
            unlessIn = List.copyOf(unlessIn);
        }
    }
}
