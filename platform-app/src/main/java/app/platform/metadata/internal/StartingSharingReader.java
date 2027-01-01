package app.platform.metadata.internal;

import app.platform.metadata.DefinitionKind;
import app.platform.metadata.FieldConfiguration.ReferenceConfiguration;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.FieldType;
import app.platform.security.CurrentUserCriterion;
import app.platform.security.StartingSharing;
import app.platformapi.QueryFilterNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads the {@code startingSharing} block of a shipped object's file (ADR-0324) and checks it when the application
 * starts, so that a shipped policy that could not work never reaches an organization. A policy is always for everyone
 * who may use the object, so it names no role or group.
 *
 * <pre>
 * startingSharing:
 *   default: PRIVATE
 *   policies:
 *     - key: assigned
 *       name: Assigned to me
 *       access: READ_WRITE
 *       criterion:
 *         op: AND
 *         items:
 *           - { field: assigneeId, op: IS_CURRENT_USER }
 *           - { field: status, op: NE, values: [Closed] }
 * </pre>
 */
final class StartingSharingReader {

    private static final Set<String> BLOCK_KEYS = Set.of("default", "policies");
    private static final Set<String> POLICY_KEYS = Set.of("key", "name", "access", "criterion");
    private static final Set<String> CRITERION_KEYS = Set.of("op", "field", "values", "items");
    private static final Set<String> DEFAULTS = Set.of("PRIVATE", "PUBLIC_READ");
    private static final Set<String> LEVELS = Set.of("READ", "READ_WRITE", "READ_WRITE_DELETE");
    private static final Set<String> GROUPS = Set.of("AND", "OR");
    private static final Set<String> POINTED = Set.of("EQ", "IN", CurrentUserCriterion.OP);
    private static final Set<String> NO_VALUE = Set.of("IS_EMPTY", "IS_NOT_EMPTY", CurrentUserCriterion.OP);
    private static final Set<String> COMPARISONS = Set.of("EQ", "NE", "GT", "GTE", "LT", "LTE", "BETWEEN", "IN",
            "IS_EMPTY", "IS_NOT_EMPTY", CurrentUserCriterion.OP);
    /** The comparisons an index answers (the query planner's own list, with "current user" as an equals). */
    private static final Set<String> INDEXABLE = Set.of("EQ", "GT", "GTE", "LT", "LTE", "BETWEEN", "IN",
            "IS_NOT_EMPTY", CurrentUserCriterion.OP);
    private static final Pattern KEY = Pattern.compile("[a-z][a-z0-9-]{0,39}");
    private static final int MAX_NAME = 80;
    private static final int MAX_POLICIES = 10;

    private StartingSharingReader() {
    }

    /**
     * The block of an object file.
     *
     * @param where the file, for messages
     * @param file the object's node
     * @param fields every field of the object
     * @param retainRecords whether records of the object are kept: then no policy may give delete
     * @param noChoice whether the object has no sharing to choose (a fixed default, or records the platform owns)
     */
    static StartingSharing read(String where, YamlNode file, List<FieldDefinition> fields, boolean retainRecords,
            boolean noChoice) {
        YamlNode block = file.node("startingSharing", BLOCK_KEYS);
        if (block == null) {
            return StartingSharing.none();
        }
        if (noChoice) {
            throw new IllegalStateException(where + ": 'startingSharing' is what an administrator may change, so it "
                    + "does not go with 'sharingDefault' or 'managedBy'");
        }
        String defaultAccess = block.optionalText("default");
        if (defaultAccess != null && !DEFAULTS.contains(defaultAccess)) {
            throw new IllegalStateException(block.where() + ": 'default' is PRIVATE, PUBLIC_READ or left out");
        }
        List<StartingSharing.Policy> policies = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (YamlNode node : block.nodes("policies", POLICY_KEYS)) {
            String key = node.text("key");
            String name = node.text("name").strip();
            String access = node.text("access");
            if (!KEY.matcher(key).matches() || !keys.add(key)) {
                throw new IllegalStateException(node.where() + ": 'key' is lower case letters, digits and hyphens, "
                        + "used once");
            }
            if (name.isEmpty() || name.length() > MAX_NAME || !names.add(name.toLowerCase(Locale.ROOT))) {
                throw new IllegalStateException(node.where() + ": 'name' is 1 to " + MAX_NAME
                        + " characters, used once");
            }
            if (!LEVELS.contains(access) || retainRecords && "READ_WRITE_DELETE".equals(access)) {
                throw new IllegalStateException(node.where() + ": 'access' is READ, READ_WRITE or "
                        + "READ_WRITE_DELETE (not the last one for an object that keeps its records)");
            }
            YamlNode criterion = node.node("criterion", CRITERION_KEYS);
            if (criterion == null) {
                throw new IllegalStateException(node.where() + ": 'criterion' is missing");
            }
            QueryFilterNode condition = condition(criterion, fields);
            if (!answerable(condition)) {
                throw new IllegalStateException(node.where() + ": the condition cannot be answered from indexes");
            }
            policies.add(new StartingSharing.Policy(key, name, condition, access));
        }
        if (policies.size() > MAX_POLICIES) {
            throw new IllegalStateException(block.where() + ": at most " + MAX_POLICIES + " policies");
        }
        return new StartingSharing(defaultAccess, policies);
    }

    /**
     * The condition a child must meet to be read through its parent ({@code readFollowsParent}, ADR-0330), or null
     * without one. It is written like a policy's and cannot name the current user.
     */
    static QueryFilterNode childCondition(YamlNode follows, List<FieldDefinition> fields) {
        YamlNode when = follows.node("when", CRITERION_KEYS);
        if (when == null) {
            return null;
        }
        QueryFilterNode condition = condition(when, fields);
        if (CurrentUserCriterion.uses(condition)) {
            throw new IllegalStateException(when.where() + ": the condition of a child cannot name the current user");
        }
        return condition;
    }

    private static QueryFilterNode condition(YamlNode node, List<FieldDefinition> fields) {
        String op = node.text("op");
        if (GROUPS.contains(op)) {
            List<QueryFilterNode> items = node.nodes("items", CRITERION_KEYS).stream()
                    .map(item -> condition(item, fields)).toList();
            if (items.isEmpty() || node.has("field") || node.has("values")) {
                throw new IllegalStateException(node.where() + ": " + op + " has 'items' and nothing else");
            }
            return new QueryFilterNode(op, items, null, null);
        }
        if (!COMPARISONS.contains(op) || node.has("items")) {
            throw new IllegalStateException(node.where() + ": 'op' is AND, OR or one of " + COMPARISONS);
        }
        String name = node.text("field");
        FieldDefinition field = fields.stream().filter(candidate -> candidate.apiName().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalStateException(node.where() + ": '" + name + "' is not a field"));
        // A link to a user is also found without a slot, by the table of pointers (ADR-0332).
        boolean userLink = field.type() == FieldType.LOOKUP
                && field.configuration() instanceof ReferenceConfiguration link && link.pointsOnlyTo("User");
        boolean indexed = field.indexed() || field.unique();
        if (field.kind() == DefinitionKind.SYSTEM || field.retired()
                || !(indexed || userLink && POINTED.contains(op))) {
            throw new IllegalStateException(node.where() + ": '" + name + "' must be an indexed field of the object, "
                    + "or a link to a user compared with one of " + POINTED);
        }
        List<Object> values = node.scalarList("values");
        boolean counted = NO_VALUE.contains(op) ? values.isEmpty()
                : "BETWEEN".equals(op) ? values.size() == 2
                : "IN".equals(op) ? !values.isEmpty() : values.size() == 1;
        if (!counted) {
            throw new IllegalStateException(node.where() + ": the number of 'values' does not fit " + op);
        }
        if (CurrentUserCriterion.OP.equals(op) && !userLink) {
            throw new IllegalStateException(node.where() + ": " + op + " needs a field that links to a user");
        }
        return new QueryFilterNode(op, null, name, values.isEmpty() ? null : values);
    }

    private static boolean answerable(QueryFilterNode node) {
        if ("AND".equals(node.op())) {
            return node.items().stream().anyMatch(StartingSharingReader::answerable);
        }
        if ("OR".equals(node.op())) {
            return node.items().stream().allMatch(StartingSharingReader::answerable);
        }
        return INDEXABLE.contains(node.op());
    }
}
