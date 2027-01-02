package app.platform.metadata;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What a shipped object's file declares about the screens of its records (AP2, ADR-0333): the tabs that hold a fill-in,
 * the links that offer only some records, how a list of rows is kept on the record above it, and whether a record has
 * a print view. Every part is data for any shipped object; no module learns what the records are about.
 *
 * @param fillTabs the tabs of a record of this object that hold a fill-in, in the order they are shown
 * @param offers the links of this object that offer only some records, by the field's API name
 * @param rowEditing set on an object whose records are kept as rows on the record above them, or empty
 * @param printView whether a record of this object has the View page with Print
 * @param relatedColumns the columns of the list of records of this object on the record above it, by the link
 */
public record RecordScreens(List<FillTab> fillTabs, Map<String, LinkOffer> offers, Optional<RowEditing> rowEditing,
        boolean printView, Map<String, List<String>> relatedColumns) {

    private static final RecordScreens NONE = new RecordScreens(List.of(), Map.of(), Optional.empty(), false,
            Map.of());

    public RecordScreens {
        fillTabs = List.copyOf(fillTabs);
        offers = Map.copyOf(offers);
        relatedColumns = Map.copyOf(relatedColumns);
    }

    public static RecordScreens none() {
        return NONE;
    }

    /** The tab with this key. */
    public Optional<FillTab> fillTab(String key) {
        return fillTabs.stream().filter(tab -> tab.key().equals(key)).findFirst();
    }

    /**
     * One tab that holds a fill-in of a document a person chose.
     *
     * @param key the identity of the tab, in its address
     * @param label the words of the tab
     * @param templateField the link to the document, chosen by a person
     * @param fillField the link to the fill-in, written only by the platform
     * @param filledBy the field naming the person who may start it ({@code ownerId} or a link to a user)
     * @param readers the links to users of the record whose people may read the fill-in
     * @param childReaders the people of the records below that may read it too
     * @param plantField the picklist of the record that gives the fill-in its plant
     * @param periodField the date of the record whose month the fill-in is for
     * @param statusField the picklist that says when the record is closed
     * @param closedIn the values of the status in which nothing more is typed
     * @param submitByPerson whether the person who fills it in also submits it
     * @param openIn the values of the status in which a fill-in may be started; empty means any that is not closed
     * @param rows set when the tab holds one fill-in for each record below this one: then {@code templateField},
     *        {@code fillField} and {@code filledBy} are fields of those records (AP3)
     * @param note words that stand above the form while it can still change, or null
     * @param list records below this one that are listed above the form, or empty
     * @param tally a count compared with a number the form holds, or empty
     */
    public record FillTab(String key, String label, String templateField, String fillField, String filledBy,
            List<String> readers, List<ChildReaders> childReaders, String plantField, String periodField,
            String statusField, List<String> closedIn, boolean submitByPerson, List<String> openIn,
            Optional<FillRows> rows, String note, Optional<BelowList> list, Optional<Tally> tally) {

        public FillTab {
            readers = List.copyOf(readers);
            childReaders = List.copyOf(childReaders);
            closedIn = List.copyOf(closedIn);
            openIn = List.copyOf(openIn);
        }

        /** The object that holds the link to the document and to the fill-in: the rows', or the record's own. */
        public String holder(String recordObject) {
            return rows.map(FillRows::object).orElse(recordObject);
        }
    }

    /**
     * The records below a record that each hold a fill-in of one tab (AP3).
     *
     * @param object the object of those records
     * @param link its master-detail to this object
     * @param orderField the number that gives the lines their order
     * @param numberField the short number people know a line by, or null
     * @param titleField what a line is about
     * @param dateField the day of a line, or null
     * @param except a link to a user of the line who can never fill its form in, or null
     * @param handOverTo the links to users of the record whose people a draft may be handed to, besides the people who
     *        fill in the other lines
     * @param progress the field of the line that the platform moves as its form is started and sent, or null
     */
    public record FillRows(String object, String link, String orderField, String numberField, String titleField,
            String dateField, String except, List<String> handOverTo, Progress progress) {

        public FillRows {
            handOverTo = List.copyOf(handOverTo);
        }
    }

    /**
     * Records below a record that are listed above the form of a tab, to copy from (AP5).
     *
     * @param object the object of those records
     * @param link its link to this object
     * @param label the words above the list
     * @param columns the fields shown
     */
    public record BelowList(String object, String link, String label, List<String> columns) {

        public BelowList {
            columns = List.copyOf(columns);
        }
    }

    /**
     * The records below that count, compared with the number a cell label of the form holds (AP5). It only warns.
     *
     * @param label the name of the label
     * @param object the object of the counted records
     * @param link its link to this object
     * @param status a picklist of those records, or null to count all
     * @param except the values of it that do not count
     * @param noun what one of the counted records is called in the warning
     */
    public record Tally(String label, String object, String link, String status, List<String> except, String noun) {

        public Tally {
            except = List.copyOf(except);
        }
    }

    /**
     * How far a line is, written on the line by the platform (AP3).
     *
     * @param field a picklist of the line that only the platform writes
     * @param started its value once the line's form exists and can still change
     * @param done its value once the form was sent
     */
    public record Progress(String field, String started, String done) {
    }

    /**
     * People of the records below a record.
     *
     * @param object the object of those records
     * @param link its master-detail to this object
     * @param fields its links to users
     */
    public record ChildReaders(String object, String link, List<String> fields) {

        public ChildReaders {
            fields = List.copyOf(fields);
        }
    }

    /**
     * A link that offers only the records a rule admits for the value of another field.
     *
     * @param field the link
     * @param rule the rule, answered by the module that knows the records
     * @param by the field whose value the rule is asked with
     * @param from the link of this object to the record that holds {@code by}, or null when this record holds it
     * @param optional whether the link offers everything while {@code by} is empty (else nothing)
     * @param chooseWords what the picker says while {@code by} is empty
     * @param noneWords what the picker says when nothing is admitted
     */
    public record LinkOffer(String field, String rule, String by, String from, boolean optional, String chooseWords,
            String noneWords) {
    }

    /**
     * How the records of an object are added, changed and moved on the record above them.
     *
     * @param link the master-detail to the record above
     * @param orderField the number that gives the rows their order
     * @param columns the fields a row shows
     * @param words what the rows are for, shown above them
     */
    public record RowEditing(String link, String orderField, List<String> columns, String words) {

        public RowEditing {
            columns = List.copyOf(columns);
        }
    }
}
