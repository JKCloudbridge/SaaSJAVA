package app.platform.metadata;

import app.platform.security.ObjectCatalog;
import app.platformapi.ListViewDefinition;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What a shipped object's file declares the platform does with its records (ADR-0327). The data module carries it out
 * and knows nothing of which object it is.
 *
 * @param values the fields only the platform writes and when it writes them
 * @param creatorDefaults the links to a user that start as the person who creates the record
 * @param actions the buttons of a record's page that set values through the ordinary save
 * @param listViews the list views that come with the object: everyone who may read it has them, nobody changes them
 * @param assigneeField the link to a user whose change tells that person the record is theirs, or null
 * @param sections the named sections of the form the platform lays out itself (ADR-0331); a page layout wins
 * @param offForm fields the form the platform lays out itself leaves out
 * @param deletableWhile the only values of a field with which a record may be removed, or empty
 * @param borrowedValues for a picklist that shows another picklist's values: the field and {@code Object.field}
 * @param ownerFrom the master-detail whose master's owner owns the record, or null
 * @param parent the master-detail through which whoever reads the parent reads the record (ADR-0330), or null
 * @param startingTypes the record types every organization starts with (ADR-0331): each applies until the
 *        organization has a row of its own for it, which it may then change, switch off or remove
 * @param newBox the picklist New asks for, after the record type, before it shows the form; or null
 * @param parts the parts of a record that belong to one person at a time (ADR-0337), or empty
 * @param fixedWhile the values of a field with which a record can no longer be changed (ADR-0338), or empty
 */
public record ObjectBehaviour(List<PlatformValue> values, List<String> creatorDefaults, List<DeclaredAction> actions,
        List<ShippedView> listViews, String assigneeField, List<FormSection> sections, List<String> offForm,
        Optional<DeletableWhile> deletableWhile, Map<String, String> borrowedValues, String ownerFrom,
        ObjectCatalog.ParentLink parent, List<RecordType> startingTypes, String newBox, RecordScreens screens,
        List<Part> parts, Optional<FixedWhile> fixedWhile) {

    private static final ObjectBehaviour NONE = new ObjectBehaviour(List.of(), List.of(), List.of(), List.of(),
            null);

    /** Copies what is given. */
    public ObjectBehaviour {
        values = List.copyOf(values);
        creatorDefaults = List.copyOf(creatorDefaults);
        actions = List.copyOf(actions);
        listViews = List.copyOf(listViews);
        sections = List.copyOf(sections);
        offForm = List.copyOf(offForm);
        borrowedValues = Map.copyOf(borrowedValues);
        startingTypes = List.copyOf(startingTypes);
        parts = List.copyOf(parts);
    }

    /** What an object declares about its records' values, buttons and lists alone. */
    public ObjectBehaviour(List<PlatformValue> values, List<String> creatorDefaults, List<DeclaredAction> actions,
            List<ShippedView> listViews, String assigneeField) {
        this(values, creatorDefaults, actions, listViews, assigneeField, List.of(), List.of(), Optional.empty(),
                Map.of(), null, null, List.of(), null, RecordScreens.none(), List.of(), Optional.empty());
    }

    /**
     * One part of a record: fields that only one person writes, and only at some moments.
     *
     * @param fields the fields of the part
     * @param person the link to a user naming who writes them
     * @param status the picklist that says when
     * @param during the values of it in which they are written
     */
    public record Part(List<String> fields, String person, String status, List<String> during) {

        /** Copies what is given. */
        public Part {
            fields = List.copyOf(fields);
            during = List.copyOf(during);
        }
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
        TODAY,
        /** A fixed value, when the record is made (ADR-0331). */
        VALUE
    }

    /**
     * One value the platform writes.
     *
     * @param field the field it writes, flagged as written by the platform only
     * @param writes what it writes
     * @param when the field whose change writes it; null for {@code VALUE}
     * @param is the value the watched field becomes, for {@code TODAY}; the value written, for {@code VALUE}; null for
     *        {@code SAVER}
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

    /**
     * One section of the form the platform lays out itself.
     *
     * @param label the words above it
     * @param columns one or two
     * @param fields the fields in it, in order
     */
    public record FormSection(String label, int columns, List<String> fields) {

        /** Copies what is given. */
        public FormSection {
            fields = List.copyOf(fields);
        }
    }

    /**
     * When a record may be removed.
     *
     * @param field the field that decides
     * @param values the values with which the record may be removed
     * @param words what a person is told otherwise
     */
    public record DeletableWhile(String field, List<String> values, String words) {

        /** Copies what is given. */
        public DeletableWhile {
            values = List.copyOf(values);
        }
    }

    /**
     * When a record can no longer be changed (ADR-0338): by nobody but the solution's own acts, and by a person who may
     * override an approval's lock where the file says so.
     *
     * @param field the field that decides
     * @param values the values with which the record is fixed
     * @param words what a person is told
     * @param override whether a person who may override the lock still corrects it
     */
    public record FixedWhile(String field, List<String> values, String words, boolean override) {

        /** Copies what is given. */
        public FixedWhile {
            values = List.copyOf(values);
        }

        /** Whether a record holding these values is fixed. */
        public boolean holds(Map<String, Object> fields) {
            return fields.get(field) instanceof String now && values.contains(now);
        }
    }
}
