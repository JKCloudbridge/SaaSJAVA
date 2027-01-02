package app.platform.metadata.internal;

import app.platform.metadata.FieldConfiguration.PicklistConfiguration;
import app.platform.metadata.FieldConfiguration.ReferenceConfiguration;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.FieldType;
import app.platform.metadata.ObjectBehaviour;
import app.platform.metadata.ObjectBehaviour.DeclaredAction;
import app.platform.metadata.ObjectBehaviour.DeletableWhile;
import app.platform.metadata.ObjectBehaviour.FixedWhile;
import app.platform.metadata.ObjectBehaviour.FormSection;
import app.platform.metadata.ObjectBehaviour.Part;
import app.platform.metadata.ObjectBehaviour.PlatformValue;
import app.platform.metadata.ObjectBehaviour.ShippedView;
import app.platform.metadata.ObjectBehaviour.Writes;
import app.platform.metadata.RecordType;
import app.platform.security.ObjectCatalog;
import app.platformapi.ListViewDefinition;
import app.platformapi.QueryFilterNode;
import app.platformapi.QuerySortKey;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads what a shipped object's file declares about its records (ADR-0327) and checks it when the application starts.
 *
 * <pre>
 * platformValues:
 *   - { field: assignedById, writes: SAVER, when: assignedToId }
 *   - { field: completedOn, writes: TODAY, when: status, is: Completed }
 *   - { field: stage, writes: VALUE, is: Draft }
 * deleteOnlyWhile: { field: stage, values: [Draft], words: Only a draft can be deleted. }
 * sections:
 *   - { label: People, fields: [leadId, secondId] }
 * offForm: [chosenFormId]
 * creatorDefaults: [assignedToId]
 * notifyOnAssign: assignedToId
 * recordActions:
 *   - { key: complete, label: Mark complete, set: { status: Completed }, unless: status,
 *       unlessIn: [Completed, Cancelled] }
 * listViews:
 *   - key: mine
 *     name: My tasks
 *     opensFirst: true
 *     columns: [subject, dueDate]
 *     sort: [{ field: dueDate }]
 *     filter: { op: IS_CURRENT_USER, field: assignedToId }
 * </pre>
 *
 * Three declarations stand on a field itself and are read by the loader: {@code valuesFrom},
 * {@code ownerFollowsParent} (ADR-0331) and {@code readFollowsParent} (ADR-0330).
 */
final class BehaviourReader {

    private static final Set<String> VALUE_KEYS = Set.of("field", "writes", "when", "is");
    private static final Set<String> ACTION_KEYS = Set.of("key", "label", "set", "unless", "unlessIn");
    private static final Set<String> VIEW_KEYS = Set.of("key", "name", "opensFirst", "columns", "sort", "filter");
    private static final Set<String> SORT_KEYS = Set.of("field", "descending");
    private static final Set<String> SECTION_KEYS = Set.of("label", "columns", "fields");
    private static final Set<String> DELETE_KEYS = Set.of("field", "values", "words");
    private static final Set<String> PART_KEYS = Set.of("fields", "person", "status", "while");
    private static final Set<String> FIXED_KEYS = Set.of("field", "values", "words", "override");
    private static final Set<String> RECORD_TYPE_KEYS = Set.of("key", "label", "active", "default", "values");
    private static final Pattern TYPE_KEY = Pattern.compile("[A-Z][A-Za-z0-9]{0,39}");
    private static final int MAX_WORDS = 200;
    private static final Set<String> CONDITION_KEYS = Set.of("op", "field", "values", "items");
    private static final Set<String> ON_A_USER = Set.of("IS_CURRENT_USER", "IS_NOT_CURRENT_USER");
    private static final Set<String> ON_A_DAY = Set.of("BEFORE_TODAY", "IS_TODAY", "AFTER_TODAY",
            "IS_THIS_MONTH", "IS_IN_NEXT_7_DAYS");
    private static final Set<String> NO_VALUE = Set.of("IS_EMPTY", "IS_NOT_EMPTY");
    private static final Set<String> ONE_VALUE = Set.of("EQ", "NE", "GT", "GTE", "LT", "LTE", "STARTS_WITH",
            "CONTAINS");
    private static final Pattern KEY = Pattern.compile("[a-z][a-z0-9-]{0,39}");
    private static final int MAX_LABEL = 40;
    private static final int MAX_VIEWS = 10;

    private BehaviourReader() {
    }

    /**
     * Reads the declarations of one object.
     *
     * @param borrowed the picklists that show another picklist's values, as the loader found them on the fields
     * @param ownerFrom the master-detail the record's owner follows, as the loader found it, or null
     * @param parent the master-detail read access follows, as the loader found it, or null
     */
    static ObjectBehaviour read(String where, YamlNode file, List<FieldDefinition> fields,
            Map<String, String> borrowed, String ownerFrom, ObjectCatalog.ParentLink parent) {
        List<PlatformValue> values = values(file, fields);
        List<String> defaults = file.textList("creatorDefaults");
        for (String name : defaults) {
            FieldDefinition field = field(where + ": 'creatorDefaults'", fields, name);
            if (!linksToUser(field) || field.platformWritten()) {
                throw new IllegalStateException(where + ": 'creatorDefaults' names links to a user that people set");
            }
        }
        List<DeclaredAction> actions = actions(file, fields);
        String assignee = file.optionalText("notifyOnAssign");
        if (assignee != null && !linksToUser(field(where + ": 'notifyOnAssign'", fields, assignee))) {
            throw new IllegalStateException(where + ": 'notifyOnAssign' names a link to a user");
        }
        return new ObjectBehaviour(values, defaults, actions, views(file, fields), assignee, sections(file, fields),
                offForm(where, file, fields), deletableWhile(file, fields), borrowed, ownerFrom, parent,
                startingTypes(file, fields), newBox(where, file, fields), ScreenReader.read(where, file, fields),
                parts(file, fields), fixedWhile(file, fields));
    }

    /** The parts of a record (ADR-0337): each field stands in one part only. */
    private static List<Part> parts(YamlNode file, List<FieldDefinition> fields) {
        List<Part> parts = new ArrayList<>();
        Set<String> taken = new HashSet<>();
        for (YamlNode node : file.nodes("parts", PART_KEYS)) {
            FieldDefinition person = field(node.where(), fields, node.text("person"));
            FieldDefinition status = field(node.where(), fields, node.text("status"));
            List<String> during = node.textList("while");
            List<String> names = node.textList("fields");
            if (!linksToUser(person) || status.type() != FieldType.PICKLIST || during.isEmpty() || names.isEmpty()
                    || !during.stream().allMatch(value -> offers(status, value))) {
                throw new IllegalStateException(node.where() + ": 'person' links to a user, 'status' is a picklist, "
                        + "'while' lists values of it and 'fields' names fields");
            }
            for (String name : names) {
                if (field(node.where(), fields, name).platformWritten() || !taken.add(name)) {
                    throw new IllegalStateException(node.where() + ": '" + name + "' is a field people write, in one "
                            + "part only");
                }
            }
            parts.add(new Part(names, person.apiName(), status.apiName(), during));
        }
        return parts;
    }

    private static Optional<FixedWhile> fixedWhile(YamlNode file, List<FieldDefinition> fields) {
        YamlNode node = file.node("fixedWhile", FIXED_KEYS);
        if (node == null) {
            return Optional.empty();
        }
        FieldDefinition field = field(node.where(), fields, node.text("field"));
        List<String> values = node.textList("values");
        String words = node.text("words").strip();
        if (values.isEmpty() || !values.stream().allMatch(value -> offers(field, value)) || words.isEmpty()
                || words.length() > MAX_WORDS) {
            throw new IllegalStateException(node.where() + ": 'values' lists values of the field and 'words' is 1 "
                    + "to " + MAX_WORDS + " characters");
        }
        return Optional.of(new FixedWhile(field.apiName(), values, words, node.flag("override", false)));
    }

    private static List<RecordType> startingTypes(YamlNode file, List<FieldDefinition> fields) {
        List<RecordType> types = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (YamlNode node : file.nodes("recordTypes", RECORD_TYPE_KEYS)) {
            String key = node.text("key");
            String label = node.text("label").strip();
            boolean active = node.flag("active", true);
            boolean byDefault = node.flag("default", false);
            if (!TYPE_KEY.matcher(key).matches() || !used.add(key.toLowerCase(Locale.ROOT)) || label.isEmpty()
                    || label.length() > MAX_LABEL) {
                throw new IllegalStateException(node.where() + ": 'key' is a capital letter followed by letters and "
                        + "digits, used once, 'label' 1 to " + MAX_LABEL + " characters");
            }
            if (byDefault && (!active || types.stream().anyMatch(RecordType::defaultType))) {
                throw new IllegalStateException(node.where() + ": one record type is the default, and it is active");
            }
            Map<String, List<String>> values = new LinkedHashMap<>();
            Map<?, ?> table = node.table("values");
            if (table != null) {
                table.forEach((name, allowed) -> {
                    FieldDefinition field = field(node.where(), fields, String.valueOf(name));
                    if (!(allowed instanceof List<?> list) || list.isEmpty()
                            || !list.stream().allMatch(value -> offers(field, value))) {
                        throw new IllegalStateException(node.where() + ": 'values' lists values of a picklist");
                    }
                    values.put(field.apiName(), list.stream().map(String::valueOf).toList());
                });
            }
            types.add(new RecordType(file.text("apiName"), key + "__c", label, "", active, byDefault, "", true,
                    List.of(), values, 0));
        }
        return types;
    }

    private static String newBox(String where, YamlNode file, List<FieldDefinition> fields) {
        String name = file.optionalText("newBox");
        if (name != null && field(where + ": 'newBox'", fields, name).type() != FieldType.PICKLIST) {
            throw new IllegalStateException(where + ": 'newBox' names a picklist");
        }
        return name;
    }

    private static List<FormSection> sections(YamlNode file, List<FieldDefinition> fields) {
        List<FormSection> sections = new ArrayList<>();
        Set<String> placed = new HashSet<>();
        for (YamlNode node : file.nodes("sections", SECTION_KEYS)) {
            String label = node.text("label").strip();
            Integer columns = node.optionalInteger("columns");
            List<String> names = node.textList("fields");
            if (label.isEmpty() || label.length() > MAX_LABEL || names.isEmpty()
                    || columns != null && columns != 1 && columns != 2) {
                throw new IllegalStateException(node.where() + ": 'label' is 1 to " + MAX_LABEL + " characters, "
                        + "'fields' names at least one field, 'columns' is 1, 2 or left out");
            }
            for (String name : names) {
                field(node.where(), fields, name);
                if (!placed.add(name)) {
                    throw new IllegalStateException(node.where() + ": '" + name + "' stands in two places");
                }
            }
            sections.add(new FormSection(label, columns == null ? 2 : columns, names));
        }
        return sections;
    }

    private static List<String> offForm(String where, YamlNode file, List<FieldDefinition> fields) {
        List<String> names = file.textList("offForm");
        for (String name : names) {
            if (field(where + ": 'offForm'", fields, name).required()) {
                throw new IllegalStateException(where + ": 'offForm' cannot leave out a required field");
            }
        }
        return names;
    }

    private static Optional<DeletableWhile> deletableWhile(YamlNode file, List<FieldDefinition> fields) {
        YamlNode node = file.node("deleteOnlyWhile", DELETE_KEYS);
        if (node == null) {
            return Optional.empty();
        }
        FieldDefinition field = field(node.where(), fields, node.text("field"));
        List<String> values = node.textList("values");
        String words = node.text("words").strip();
        if (values.isEmpty() || !values.stream().allMatch(value -> offers(field, value)) || words.isEmpty()
                || words.length() > MAX_WORDS) {
            throw new IllegalStateException(node.where() + ": 'values' lists values of the field and 'words' is 1 "
                    + "to " + MAX_WORDS + " characters");
        }
        return Optional.of(new DeletableWhile(field.apiName(), values, words));
    }

    private static List<PlatformValue> values(YamlNode file, List<FieldDefinition> fields) {
        List<PlatformValue> values = new ArrayList<>();
        Set<String> written = new HashSet<>();
        for (YamlNode node : file.nodes("platformValues", VALUE_KEYS)) {
            FieldDefinition target = field(node.where(), fields, node.text("field"));
            String watched = node.optionalText("when");
            String is = node.optionalScalar("is");
            Writes writes = switch (node.text("writes")) {
                case "SAVER" -> Writes.SAVER;
                case "TODAY" -> Writes.TODAY;
                case "VALUE" -> Writes.VALUE;
                default -> throw new IllegalStateException(node.where() + ": 'writes' is SAVER, TODAY or VALUE");
            };
            if (watched != null) {
                field(node.where(), fields, watched);
            }
            boolean fits = switch (writes) {
                case SAVER -> watched != null && linksToUser(target) && is == null;
                case TODAY -> watched != null && target.type() == FieldType.DATE && is != null;
                case VALUE -> watched == null && target.type() == FieldType.PICKLIST && is != null
                        && offers(target, is);
            };
            if (!target.platformWritten() || !fits || !written.add(target.apiName())) {
                throw new IllegalStateException(node.where() + ": SAVER writes a user link and TODAY a date (with "
                        + "'is'), both 'when' a field changes; VALUE writes a picklist value ('is', no 'when'); each "
                        + "a field only the platform writes, once");
            }
            values.add(new PlatformValue(target.apiName(), writes, watched, is));
        }
        return values;
    }

    private static List<DeclaredAction> actions(YamlNode file, List<FieldDefinition> fields) {
        List<DeclaredAction> actions = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        for (YamlNode node : file.nodes("recordActions", ACTION_KEYS)) {
            String key = node.text("key");
            String label = node.text("label").strip();
            if (!KEY.matcher(key).matches() || !keys.add(key) || label.isEmpty() || label.length() > MAX_LABEL) {
                throw new IllegalStateException(node.where() + ": 'key' is lower case letters, digits and hyphens "
                        + "used once, 'label' 1 to " + MAX_LABEL + " characters");
            }
            Map<?, ?> table = node.table("set");
            if (table == null || table.isEmpty()) {
                throw new IllegalStateException(node.where() + ": 'set' names at least one field and its value");
            }
            Map<String, Object> set = new LinkedHashMap<>();
            table.forEach((name, value) -> {
                FieldDefinition field = field(node.where(), fields, String.valueOf(name));
                if (field.platformWritten() || !(value instanceof String || value instanceof Boolean)
                        || !offers(field, value)) {
                    throw new IllegalStateException(node.where() + ": 'set' gives a field people write a value it "
                            + "takes");
                }
                set.put(field.apiName(), value);
            });
            String unless = node.optionalText("unless");
            List<String> unlessIn = node.textList("unlessIn");
            if (unless == null && !unlessIn.isEmpty() || unless != null && unlessIn.isEmpty()) {
                throw new IllegalStateException(node.where() + ": 'unless' and 'unlessIn' go together");
            }
            if (unless != null) {
                FieldDefinition field = field(node.where(), fields, unless);
                if (!unlessIn.stream().allMatch(value -> offers(field, value))) {
                    throw new IllegalStateException(node.where() + ": 'unlessIn' lists values of the field");
                }
            }
            actions.add(new DeclaredAction(key, label, set, unless, unlessIn));
        }
        return actions;
    }

    private static List<ShippedView> views(YamlNode file, List<FieldDefinition> fields) {
        List<ShippedView> views = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        boolean first = false;
        for (YamlNode node : file.nodes("listViews", VIEW_KEYS)) {
            String key = node.text("key");
            String name = node.text("name").strip();
            if (!KEY.matcher(key).matches() || !keys.add(key) || name.isEmpty() || name.length() > MAX_LABEL) {
                throw new IllegalStateException(node.where() + ": 'key' is lower case letters, digits and hyphens "
                        + "used once, 'name' 1 to " + MAX_LABEL + " characters");
            }
            boolean opensFirst = node.flag("opensFirst", false);
            if (opensFirst && first) {
                throw new IllegalStateException(node.where() + ": only one view opens first");
            }
            first |= opensFirst;
            List<String> columns = node.textList("columns");
            columns.forEach(column -> field(node.where(), fields, column));
            List<QuerySortKey> sort = new ArrayList<>();
            for (YamlNode order : node.nodes("sort", SORT_KEYS)) {
                sort.add(new QuerySortKey(field(order.where(), fields, order.text("field")).apiName(),
                        order.flag("descending", false)));
            }
            if (sort.size() > 2) {
                throw new IllegalStateException(node.where() + ": 'sort' has at most two fields");
            }
            YamlNode filter = node.node("filter", CONDITION_KEYS);
            views.add(new ShippedView(key, name, opensFirst, new ListViewDefinition(
                    filter == null ? null : condition(filter, fields), sort, columns)));
        }
        if (views.size() > MAX_VIEWS) {
            throw new IllegalStateException(file.where() + ": at most " + MAX_VIEWS + " list views");
        }
        return views;
    }

    private static QueryFilterNode condition(YamlNode node, List<FieldDefinition> fields) {
        String op = node.text("op");
        if ("AND".equals(op) || "OR".equals(op)) {
            List<QueryFilterNode> items = node.nodes("items", CONDITION_KEYS).stream()
                    .map(item -> condition(item, fields)).toList();
            if (items.isEmpty() || node.has("field") || node.has("values")) {
                throw new IllegalStateException(node.where() + ": " + op + " has 'items' and nothing else");
            }
            return new QueryFilterNode(op, items, null, null);
        }
        FieldDefinition field = field(node.where(), fields, node.text("field"));
        List<Object> values = node.scalarList("values");
        boolean fits;
        if (ON_A_USER.contains(op)) {
            fits = values.isEmpty() && linksToUser(field);
        } else if (ON_A_DAY.contains(op)) {
            fits = values.isEmpty() && field.type() == FieldType.DATE;
        } else if (NO_VALUE.contains(op)) {
            fits = values.isEmpty();
        } else if (ONE_VALUE.contains(op)) {
            fits = values.size() == 1;
        } else {
            fits = "BETWEEN".equals(op) ? values.size() == 2 : "IN".equals(op) && !values.isEmpty();
        }
        if (!fits || node.has("items") || !values.stream().allMatch(value -> offers(field, value))) {
            throw new IllegalStateException(node.where() + ": '" + op + "' does not fit the field or its 'values'");
        }
        return new QueryFilterNode(op, null, field.apiName(), values.isEmpty() ? null : values);
    }

    private static boolean offers(FieldDefinition field, Object value) {
        return !(field.configuration() instanceof PicklistConfiguration list)
                || list.values().stream().anyMatch(one -> one.value().equals(value));
    }

    private static boolean linksToUser(FieldDefinition field) {
        return field.configuration() instanceof ReferenceConfiguration link && link.pointsOnlyTo("User");
    }

    private static FieldDefinition field(String where, List<FieldDefinition> fields, String name) {
        return fields.stream().filter(candidate -> candidate.apiName().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalStateException(where + ": '" + name + "' is not a field"));
    }
}
