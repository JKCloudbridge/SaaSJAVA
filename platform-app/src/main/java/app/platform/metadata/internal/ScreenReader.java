package app.platform.metadata.internal;

import app.platform.metadata.FieldConfiguration.PicklistConfiguration;
import app.platform.metadata.FieldConfiguration.ReferenceConfiguration;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.FieldType;
import app.platform.metadata.ObjectDefinition;
import app.platform.metadata.RecordScreens;
import app.platform.metadata.RecordScreens.BelowList;
import app.platform.metadata.RecordScreens.ChildReaders;
import app.platform.metadata.RecordScreens.FillRows;
import app.platform.metadata.RecordScreens.FillTab;
import app.platform.metadata.RecordScreens.LinkOffer;
import app.platform.metadata.RecordScreens.Progress;
import app.platform.metadata.RecordScreens.RowEditing;
import app.platform.metadata.RecordScreens.Tally;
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
 *   - { key: check, ..., openIn: [Open], rows: { object: Row, link: parentId, order: sortOrder, number: serial,
 *       title: name, date: day, except: otherId, handOverTo: [leadId],
 *       progress: { field: status, started: Working, done: Done } } }
 * offers:
 *   - { field: planTemplateId, rule: published-forms, by: plant, choose: Choose the plant first., none: None. }
 * rowEditing: { link: parentId, order: sortOrder, columns: [process], words: What the rows are for. }
 * printView: true
 * relatedList: { link: parentId, columns: [number, status] }
 * </pre>
 *
 * <p>A tab may also say {@code note}, a {@code list: { object, link, label, columns }} of records below shown above
 * the form, and a {@code tally: { label, object, link, status, except, noun }} (AP5).
 */
final class ScreenReader {

    private static final Set<String> TAB_KEYS = Set.of("key", "label", "template", "fill", "filledBy", "readers",
            "childReaders", "plant", "period", "status", "closedIn", "submitByPerson", "openIn", "rows", "note",
            "list", "tally");
    private static final Set<String> LIST_KEYS = Set.of("object", "link", "label", "columns");
    private static final Set<String> TALLY_KEYS = Set.of("label", "object", "link", "status", "except", "noun");
    private static final Set<String> RELATED_KEYS = Set.of("link", "columns");
    private static final Set<String> ROWS_KEYS = Set.of("object", "link", "order", "number", "title", "date",
            "except", "handOverTo", "progress");
    private static final Set<String> PROGRESS_KEYS = Set.of("field", "started", "done");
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
                file.flag("printView", false), relatedColumns(file, fields));
    }

    private static Map<String, List<String>> relatedColumns(YamlNode file, List<FieldDefinition> fields) {
        YamlNode node = file.node("relatedList", RELATED_KEYS);
        if (node == null) {
            return Map.of();
        }
        FieldDefinition link = field(node, fields, "link");
        List<String> columns = node.textList("columns");
        columns.forEach(column -> named(node, fields, column));
        if (!(link.configuration() instanceof ReferenceConfiguration) || columns.isEmpty()) {
            throw new IllegalStateException(node.where() + ": 'link' is a link and 'columns' names fields");
        }
        return Map.of(link.apiName(), columns);
    }

    /** What needs the other objects: the records below whose people read a fill-in, and an offer asked from above. */
    static void checkAcross(ObjectDefinition object, Map<String, ObjectDefinition> byName) {
        String where = object.apiName() + ".yml";
        RecordScreens screens = object.behaviour().screens();
        for (FillTab tab : screens.fillTabs()) {
            tab.rows().ifPresent(rows -> checkRows(where, object, tab, rows, byName.get(rows.object())));
            tab.list().ifPresent(list -> checkBelow(where, object, byName.get(list.object()), list.link(),
                    list.columns()));
            tab.tally().ifPresent(tally -> checkBelow(where, object, byName.get(tally.object()), tally.link(),
                    tally.status() == null ? List.of() : List.of(tally.status())));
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
            Optional<FillRows> rows = rows(node, fields);
            FieldDefinition plant = field(node, fields, "plant");
            FieldDefinition period = field(node, fields, "period");
            FieldDefinition status = field(node, fields, "status");
            String filledBy = node.text("filledBy");
            if (plant.type() != FieldType.PICKLIST || period.type() != FieldType.DATE
                    || status.type() != FieldType.PICKLIST) {
                throw new IllegalStateException(node.where() + ": 'plant' and 'status' are picklists, 'period' a date");
            }
            // The fields of a tab with rows are those of the rows' object, which is checked once all are read.
            if (rows.isEmpty()) {
                fillFields(node.where(), fields, node.text("template"), node.text("fill"), filledBy);
            }
            List<String> readers = node.textList("readers");
            if (!readers.stream().allMatch(name -> linksToUser(named(node, fields, name)))) {
                throw new IllegalStateException(node.where() + ": 'readers' names links to users");
            }
            List<String> closedIn = node.textList("closedIn");
            if (!closedIn.stream().allMatch(value -> offers(status, value))) {
                throw new IllegalStateException(node.where() + ": 'closedIn' lists values of 'status'");
            }
            List<String> openIn = node.textList("openIn");
            if (!openIn.stream().allMatch(value -> offers(status, value))) {
                throw new IllegalStateException(node.where() + ": 'openIn' lists values of 'status'");
            }
            List<ChildReaders> below = node.nodes("childReaders", CHILD_KEYS).stream()
                    .map(child -> new ChildReaders(child.text("object"), child.text("link"), child.textList("fields")))
                    .toList();
            String note = node.optionalText("note");
            if (note != null && (note.isBlank() || note.length() > MAX_WORDS)) {
                throw new IllegalStateException(node.where() + ": 'note' is 1 to " + MAX_WORDS + " characters");
            }
            tabs.add(new FillTab(key, label, node.text("template"), node.text("fill"), filledBy, readers, below,
                    plant.apiName(), period.apiName(), status.apiName(), closedIn,
                    node.flag("submitByPerson", false), openIn, rows, note, belowList(node), tally(node)));
        }
        return tabs;
    }

    private static Optional<BelowList> belowList(YamlNode tab) {
        YamlNode node = tab.node("list", LIST_KEYS);
        return node == null ? Optional.empty() : Optional.of(new BelowList(node.text("object"), node.text("link"),
                node.text("label"), node.textList("columns")));
    }

    private static Optional<Tally> tally(YamlNode tab) {
        YamlNode node = tab.node("tally", TALLY_KEYS);
        return node == null ? Optional.empty() : Optional.of(new Tally(node.text("label"), node.text("object"),
                node.text("link"), node.optionalText("status"), node.textList("except"), node.text("noun")));
    }

    /** A declaration about records below names an object that links here, and fields it has. */
    private static void checkBelow(String where, ObjectDefinition object, ObjectDefinition below, String link,
            List<String> fields) {
        boolean linked = below != null && below.field(link).filter(field -> pointsAt(field, object.apiName()))
                .isPresent();
        if (!linked || !fields.stream().allMatch(name -> below.field(name).isPresent())) {
            throw new IllegalStateException(where + ": a list or tally names an object below this one, its link to "
                    + "it and its fields");
        }
    }

    private static Optional<FillRows> rows(YamlNode tab, List<FieldDefinition> fields) {
        YamlNode node = tab.node("rows", ROWS_KEYS);
        if (node == null) {
            return Optional.empty();
        }
        List<String> handOverTo = node.textList("handOverTo");
        if (!handOverTo.stream().allMatch(name -> linksToUser(named(node, fields, name)))) {
            throw new IllegalStateException(node.where() + ": 'handOverTo' names links to users of this record");
        }
        return Optional.of(new FillRows(node.text("object"), node.text("link"), node.text("order"),
                node.optionalText("number"), node.text("title"), node.optionalText("date"),
                node.optionalText("except"), handOverTo, progress(node)));
    }

    private static Progress progress(YamlNode rows) {
        YamlNode node = rows.node("progress", PROGRESS_KEYS);
        return node == null ? null
                : new Progress(node.text("field"), node.text("started"), node.text("done"));
    }

    /** The three fields of a tab that holds a fill-in, on whichever object has them. */
    private static void fillFields(String where, List<FieldDefinition> fields, String templateName, String fillName,
            String filledBy) {
        FieldDefinition template = required(where, fields, templateName);
        FieldDefinition fill = required(where, fields, fillName);
        if (template.type() != FieldType.LOOKUP || template.platformWritten() || fill.type() != FieldType.LOOKUP
                || !fill.platformWritten()) {
            throw new IllegalStateException(where + ": 'template' is a link people choose, 'fill' a link only the "
                    + "platform writes");
        }
        if (!"ownerId".equals(filledBy) && !linksToUser(required(where, fields, filledBy))) {
            throw new IllegalStateException(where + ": 'filledBy' is ownerId or a link to a user");
        }
    }

    /** What the declaration of a tab's rows needs from the object of the rows. */
    private static void checkRows(String where, ObjectDefinition object, FillTab tab, FillRows rows,
            ObjectDefinition below) {
        boolean linked = below != null && below.field(rows.link())
                .filter(field -> field.type() == FieldType.MASTER_DETAIL && pointsAt(field, object.apiName()))
                .isPresent();
        if (!linked) {
            throw new IllegalStateException(where + ": 'rows' names an object below this one and its master-detail "
                    + "to it");
        }
        fillFields(where, below.fields(), tab.templateField(), tab.fillField(), tab.filledBy());
        required(where, below.fields(), rows.titleField());
        if (required(where, below.fields(), rows.orderField()).type() != FieldType.NUMBER
                || rows.dateField() != null
                        && required(where, below.fields(), rows.dateField()).type() != FieldType.DATE
                || rows.except() != null && !linksToUser(required(where, below.fields(), rows.except()))) {
            throw new IllegalStateException(where + ": 'rows' has a number 'order', a date 'date' and a link to a "
                    + "user 'except'");
        }
        if (rows.numberField() != null) {
            required(where, below.fields(), rows.numberField());
        }
        if (rows.progress() != null) {
            FieldDefinition field = required(where, below.fields(), rows.progress().field());
            if (field.type() != FieldType.PICKLIST || !field.platformWritten()
                    || !offers(field, rows.progress().started()) || !offers(field, rows.progress().done())) {
                throw new IllegalStateException(where + ": 'progress' is a picklist only the platform writes, with "
                        + "the values 'started' and 'done'");
            }
        }
    }

    private static FieldDefinition required(String where, List<FieldDefinition> fields, String name) {
        return fields.stream().filter(candidate -> candidate.apiName().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalStateException(where + ": '" + name + "' is not a field"));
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
        return required(node.where(), fields, name);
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
