package app.platform.metadata.internal;

import app.platform.metadata.FieldConfiguration.PicklistConfiguration;
import app.platform.metadata.FieldConfiguration.ReferenceConfiguration;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.FieldType;
import app.platform.metadata.ObjectDefinition;
import app.platform.metadata.RecordScreens;
import app.platform.metadata.RecordScreens.ChildReaders;
import app.platform.metadata.RecordScreens.FillTab;
import app.platform.metadata.RecordScreens.LinkOffer;
import app.platform.metadata.RecordScreens.RowEditing;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads what a shipped object's file declares about the screens of its records (AP2, ADR-0333) and checks it when the
 * application starts:
 *
 * <pre>
 * fillTabs:
 *   - { key: plan, label: Audit plan, template: planTemplateId, fill: planFillId, filledBy: ownerId,
 *       readers: [leadId], childReaders: [{ object: Row, link: parentId, fields: [personId] }],
 *       plant: plant, period: startDate, status: status, closedIn: [Closed], submitByPerson: false }
 * offers:
 *   - { field: planTemplateId, rule: published-forms, by: plant, choose: Choose the plant first., none: None. }
 * rowEditing: { link: parentId, order: sortOrder, columns: [process], words: What the rows are for. }
 * printView: true
 * </pre>
 */
final class ScreenReader {

    private static final Set<String> TAB_KEYS = Set.of("key", "label", "template", "fill", "filledBy", "readers",
            "childReaders", "plant", "period", "status", "closedIn", "submitByPerson");
    private static final Set<String> CHILD_KEYS = Set.of("object", "link", "fields");
    private static final Set<String> OFFER_KEYS = Set.of("field", "rule", "by", "from", "optional", "choose", "none");
    private static final Set<String> ROW_KEYS = Set.of("link", "order", "columns", "words");
    private static final Pattern KEY = Pattern.compile("[a-z][a-z0-9-]{0,39}");
    private static final int MAX_LABEL = 40;
    private static final int MAX_WORDS = 200;

    private ScreenReader() {
    }

    static RecordScreens read(String where, YamlNode file, List<FieldDefinition> fields) {
        return new RecordScreens(tabs(file, fields), offers(file, fields), rowEditing(file, fields),
                file.flag("printView", false));
    }

    /** What needs the other objects: the records below whose people read a fill-in, and an offer asked from above. */
    static void checkAcross(ObjectDefinition object, Map<String, ObjectDefinition> byName) {
        String where = object.apiName() + ".yml";
        RecordScreens screens = object.behaviour().screens();
        for (FillTab tab : screens.fillTabs()) {
            for (ChildReaders child : tab.childReaders()) {
                ObjectDefinition below = byName.get(child.object());
                boolean linked = below != null && below.field(child.link())
                        .filter(field -> field.type() == FieldType.MASTER_DETAIL && pointsAt(field, object.apiName()))
                        .isPresent();
                if (!linked || !child.fields().stream().allMatch(name -> below.field(name)
                        .filter(ScreenReader::linksToUser).isPresent())) {
                    throw new IllegalStateException(where + ": 'childReaders' names an object below this one, its "
                            + "master-detail to it and its links to users");
                }
            }
        }
        for (LinkOffer offer : screens.offers().values()) {
            ObjectDefinition holder = object;
            if (offer.from() != null) {
                ReferenceConfiguration up = (ReferenceConfiguration) object.field(offer.from()).orElseThrow()
                        .configuration();
                holder = byName.get(up.firstTarget());
            }
            if (holder == null || holder.field(offer.by()).isEmpty()) {
                throw new IllegalStateException(where + ": 'offers' " + offer.field() + ": 'by' is a field of this "
                        + "record, or of the record 'from' points at");
            }
        }
    }

    private static List<FillTab> tabs(YamlNode file, List<FieldDefinition> fields) {
        List<FillTab> tabs = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        for (YamlNode node : file.nodes("fillTabs", TAB_KEYS)) {
            String key = node.text("key");
            String label = node.text("label").strip();
            if (!KEY.matcher(key).matches() || !keys.add(key) || label.isEmpty() || label.length() > MAX_LABEL) {
                throw new IllegalStateException(node.where() + ": 'key' is lower case letters, digits and hyphens "
                        + "used once, 'label' 1 to " + MAX_LABEL + " characters");
            }
            FieldDefinition template = field(node, fields, "template");
            FieldDefinition fill = field(node, fields, "fill");
            FieldDefinition plant = field(node, fields, "plant");
            FieldDefinition period = field(node, fields, "period");
            FieldDefinition status = field(node, fields, "status");
            String filledBy = node.text("filledBy");
            if (template.type() != FieldType.LOOKUP || template.platformWritten() || fill.type() != FieldType.LOOKUP
                    || !fill.platformWritten() || plant.type() != FieldType.PICKLIST || period.type() != FieldType.DATE
                    || status.type() != FieldType.PICKLIST) {
                throw new IllegalStateException(node.where() + ": 'template' is a link people choose, 'fill' a link "
                        + "only the platform writes, 'plant' and 'status' picklists, 'period' a date");
            }
            if (!"ownerId".equals(filledBy) && !linksToUser(named(node, fields, filledBy))) {
                throw new IllegalStateException(node.where() + ": 'filledBy' is ownerId or a link to a user");
            }
            List<String> readers = node.textList("readers");
            if (!readers.stream().allMatch(name -> linksToUser(named(node, fields, name)))) {
                throw new IllegalStateException(node.where() + ": 'readers' names links to users");
            }
            List<String> closedIn = node.textList("closedIn");
            if (!closedIn.stream().allMatch(value -> offers(status, value))) {
                throw new IllegalStateException(node.where() + ": 'closedIn' lists values of 'status'");
            }
            List<ChildReaders> below = node.nodes("childReaders", CHILD_KEYS).stream()
                    .map(child -> new ChildReaders(child.text("object"), child.text("link"), child.textList("fields")))
                    .toList();
            tabs.add(new FillTab(key, label, template.apiName(), fill.apiName(), filledBy, readers, below,
                    plant.apiName(), period.apiName(), status.apiName(), closedIn,
                    node.flag("submitByPerson", false)));
        }
        return tabs;
    }

    private static Map<String, LinkOffer> offers(YamlNode file, List<FieldDefinition> fields) {
        Map<String, LinkOffer> offers = new LinkedHashMap<>();
        for (YamlNode node : file.nodes("offers", OFFER_KEYS)) {
            FieldDefinition link = field(node, fields, "field");
            String from = node.optionalText("from");
            String choose = node.text("choose").strip();
            String none = node.text("none").strip();
            if (link.type() != FieldType.LOOKUP || !KEY.matcher(node.text("rule")).matches() || choose.isEmpty()
                    || choose.length() > MAX_WORDS || none.isEmpty() || none.length() > MAX_WORDS
                    || from != null && !(named(node, fields, from).configuration() instanceof ReferenceConfiguration)) {
                throw new IllegalStateException(node.where() + ": 'field' is a lookup, 'rule' names a rule, 'from' a "
                        + "link, 'choose' and 'none' are 1 to " + MAX_WORDS + " characters");
            }
            if (offers.put(link.apiName(), new LinkOffer(link.apiName(), node.text("rule"), node.text("by"), from,
                    node.flag("optional", false), choose, none)) != null) {
                throw new IllegalStateException(node.where() + ": a field has one offer");
            }
        }
        return offers;
    }

    private static Optional<RowEditing> rowEditing(YamlNode file, List<FieldDefinition> fields) {
        YamlNode node = file.node("rowEditing", ROW_KEYS);
        if (node == null) {
            return Optional.empty();
        }
        FieldDefinition link = field(node, fields, "link");
        FieldDefinition order = field(node, fields, "order");
        List<String> columns = node.textList("columns");
        columns.forEach(column -> named(node, fields, column));
        String words = node.text("words").strip();
        if (link.type() != FieldType.MASTER_DETAIL || order.type() != FieldType.NUMBER || columns.isEmpty()
                || words.isEmpty() || words.length() > MAX_WORDS) {
            throw new IllegalStateException(node.where() + ": 'link' is a master-detail, 'order' a number, 'columns' "
                    + "names fields and 'words' is 1 to " + MAX_WORDS + " characters");
        }
        return Optional.of(new RowEditing(link.apiName(), order.apiName(), columns, words));
    }

    private static FieldDefinition field(YamlNode node, List<FieldDefinition> fields, String key) {
        return named(node, fields, node.text(key));
    }

    private static FieldDefinition named(YamlNode node, List<FieldDefinition> fields, String name) {
        return fields.stream().filter(candidate -> candidate.apiName().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalStateException(node.where() + ": '" + name + "' is not a field"));
    }

    private static boolean offers(FieldDefinition field, String value) {
        return field.configuration() instanceof PicklistConfiguration list
                && list.values().stream().anyMatch(one -> one.value().equals(value));
    }

    private static boolean linksToUser(FieldDefinition field) {
        return field.configuration() instanceof ReferenceConfiguration link && link.pointsOnlyTo("User");
    }

    private static boolean pointsAt(FieldDefinition field, String object) {
        return field.configuration() instanceof ReferenceConfiguration link && link.pointsTo(object);
    }
}
