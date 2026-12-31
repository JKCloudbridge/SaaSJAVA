package app.platform.metadata.internal;

import app.platform.metadata.FieldConfiguration.PicklistConfiguration;
import app.platform.metadata.FieldConfiguration.ReferenceConfiguration;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.FieldType;
import app.platform.metadata.ObjectBehaviour;
import app.platform.metadata.ObjectBehaviour.DeclaredAction;
import app.platform.metadata.ObjectBehaviour.PlatformValue;
import app.platform.metadata.ObjectBehaviour.ShippedView;
import app.platform.metadata.ObjectBehaviour.Writes;
import app.platformapi.ListViewDefinition;
import app.platformapi.QueryFilterNode;
import app.platformapi.QuerySortKey;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads what a shipped object's file declares about its records (ADR-0327) and checks it when the application starts.
 *
 * <pre>
 * platformValues:
 *   - { field: assignedById, writes: SAVER, when: assignedToId }
 *   - { field: completedOn, writes: TODAY, when: status, is: Completed }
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
 */
final class BehaviourReader {

    private static final Set<String> VALUE_KEYS = Set.of("field", "writes", "when", "is");
    private static final Set<String> ACTION_KEYS = Set.of("key", "label", "set", "unless", "unlessIn");
    private static final Set<String> VIEW_KEYS = Set.of("key", "name", "opensFirst", "columns", "sort", "filter");
    private static final Set<String> SORT_KEYS = Set.of("field", "descending");
    private static final Set<String> CONDITION_KEYS = Set.of("op", "field", "values", "items");
    private static final Set<String> ON_A_USER = Set.of("IS_CURRENT_USER", "IS_NOT_CURRENT_USER");
    private static final Set<String> ON_A_DAY = Set.of("BEFORE_TODAY", "IS_TODAY", "AFTER_TODAY");
    private static final Set<String> NO_VALUE = Set.of("IS_EMPTY", "IS_NOT_EMPTY");
    private static final Set<String> ONE_VALUE = Set.of("EQ", "NE", "GT", "GTE", "LT", "LTE", "STARTS_WITH",
            "CONTAINS");
    private static final Pattern KEY = Pattern.compile("[a-z][a-z0-9-]{0,39}");
    private static final int MAX_LABEL = 40;
    private static final int MAX_VIEWS = 10;

    private BehaviourReader() {
    }

    static ObjectBehaviour read(String where, YamlNode file, List<FieldDefinition> fields) {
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
        return new ObjectBehaviour(values, defaults, actions, views(file, fields), assignee);
    }

    private static List<PlatformValue> values(YamlNode file, List<FieldDefinition> fields) {
        List<PlatformValue> values = new ArrayList<>();
        Set<String> written = new HashSet<>();
        for (YamlNode node : file.nodes("platformValues", VALUE_KEYS)) {
            FieldDefinition target = field(node.where(), fields, node.text("field"));
            String watched = node.text("when");
            field(node.where(), fields, watched);
            String is = node.optionalScalar("is");
            Writes writes = switch (node.text("writes")) {
                case "SAVER" -> Writes.SAVER;
                case "TODAY" -> Writes.TODAY;
                default -> throw new IllegalStateException(node.where() + ": 'writes' is SAVER or TODAY");
            };
            boolean fits = writes == Writes.SAVER ? linksToUser(target) && is == null
                    : target.type() == FieldType.DATE && is != null;
            if (!target.platformWritten() || !fits || !written.add(target.apiName())) {
                throw new IllegalStateException(node.where() + ": SAVER writes a user link and TODAY a date (with "
                        + "'is'), each a field only the platform writes, once");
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
