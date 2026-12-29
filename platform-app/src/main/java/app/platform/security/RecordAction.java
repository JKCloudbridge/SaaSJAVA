package app.platform.security;

/**
 * What a member may do with one record, as record-level security sees it (ADR-0116, ADR-0324). It is asked after the
 * member holds the matching permission on the object ({@link ObjectAction}); the two are separate mechanisms.
 *
 * <p>The levels contain each other: a member who may remove a record for good may delete it, one who may delete it may
 * edit it, and one who may edit it may read it. An explicit share gives {@link #READ} or {@link #EDIT} and never
 * {@link #DELETE}; a record level policy may give {@link #DELETE} and never {@link #PURGE}.
 */
public enum RecordAction {

    /** See the record. */
    READ,

    /** Change the record. */
    EDIT,

    /** Move the record to the recycle bin (and take it out again). */
    DELETE,

    /** Remove the record for good from the recycle bin. */
    PURGE,

    /**
     * Give the record to another owner, or share it by hand: what a member may change for a reason other than being
     * named in the record by a policy that reaches them through "the current user".
     */
    MANAGE;

    /** The record-level action that goes with an action on the object, or null for one that has none. */
    public static RecordAction of(ObjectAction action) {
        return switch (action) {
            case READ -> READ;
            case UPDATE -> EDIT;
            case DELETE -> DELETE;
            default -> null;
        };
    }
}
