package app.platform.sharedkernel.mail;

/**
 * The kinds of e-mail the platform sends (ADR-0024). A kind says what happened, not what the message looks like: the
 * notification module decides at send time what, if anything, goes out, and builds the text itself.
 */
public enum MailTemplate {

    /**
     * Somebody asked to sign up with this address. Sends a link that creates the account, or, when the address already
     * has an account, a message saying so, or nothing (see ADR-0023).
     */
    SIGN_UP_REQUEST,

    /** Somebody asked to reset the password of this address. Sends a link, or nothing when no active account exists. */
    PASSWORD_RESET_REQUEST,

    /** The password of the account was changed by a reset: tells the owner, so a takeover does not go unnoticed. */
    PASSWORD_CHANGED,

    /** The account was locked after repeated failed sign-ins: tells the owner and points to the reset. */
    ACCOUNT_LOCKED,

    /**
     * An organization invited this address (Sprint 5, ADR-0028). The request names the organization and the invitation
     * (facts, no secret); at send time the relay sends a link to a new account or to an existing one, or nothing when
     * the invitation is no longer open or the address is already a member.
     */
    INVITATION,

    /**
     * A workflow of an organization asks that a record needs the recipient's attention (Sprint 23, ADR-0138). The
     * request names the organization, the object and the record (facts, no value of the record, no link); at send time
     * the relay builds the link to the record on the organization's own host.
     */
    RECORD_NOTICE,

    /**
     * A record needs the recipient's decision (Sprint 24, ADR-0152). The request names the organization, the object
     * (its
     * API name and label), the record and the label of the process: facts, no value and no title of the record. At send
     * time the relay builds the link to the recipient's inbox on the organization's own host. A decision is never made
     * from a link: it only opens the inbox.
     */
    APPROVAL_REQUEST,

    /**
     * A task the recipient still has open has waited longer than the process allows (Sprint 25, ADR-0159). The request
     * names the organization, the object and the label of the process: facts only, like {@link #APPROVAL_REQUEST}.
     */
    APPROVAL_REMINDER,

    /**
     * The trial of an organization is ending or has ended (Sprint 25, ADR-0162). The request names the organization and
     * the stage ({@code ending_7d}, {@code ending_1d} or {@code suspended}); it goes to the people who administer the
     * organization and cannot be switched off.
     */
    TRIAL_NOTICE,

    /**
     * A document the recipient made was published (MC1.1, ADR-0259). The request names the organization, the object,
     * the record and the address parts of the page that opens it (facts, no title, no number, no value); at send time
     * the relay builds the link on the organization's own host. A decision is never made from a link: it only opens
     * the document. It is queued together with the in-app notice of the same kind and follows the same category
     * switch.
     */
    DOCUMENT_PUBLISHED,

    /**
     * A document was made available to the recipient's plant (MC2A, ADR-0260). Built like {@link #DOCUMENT_PUBLISHED}:
     * facts only (the organization, the object, the record and the address parts of the page that opens it), the link
     * built at send time on the organization's own host, queued with the in-app notice of the same kind and following
     * the same category switch.
     */
    DOCUMENT_AT_PLANT,

    /**
     * A fill-in scored below the limit, so its plant head must fill the Action plan (MC2B, ADR-0261). Built like
     * {@link #DOCUMENT_AT_PLANT}: facts only, the link built at send time on the organization's own host, queued with
     * the in-app notice of the same kind and following the same category switch. No score, no limit and no plant: the
     * words say only that the fill-in is below the limit.
     */
    ACTION_PLAN_NEEDED,

    /**
     * A record was assigned to the recipient (TM1, ADR-0327). The request names the organization, the object and the
     * record: facts only, no title and no value. The link is built at send time on the organization's own host. It is
     * queued together with the in-app notice of the same kind and follows the same category switch.
     */
    RECORD_ASSIGNED,

    /**
     * An import or a bulk change assigned records to the recipient (TM1, ADR-0327). Like {@link #RECORD_ASSIGNED},
     * but it names no record and leads to the list of the object.
     */
    RECORDS_ASSIGNED,

    /**
     * The recipient was named on something scheduled (AP2, ADR-0334). The request names the organization, the object
     * and the record; lines the application adds are made when the mail is sent.
     */
    RECORD_SCHEDULED,

    /** The day or time of the recipient's part changed. */
    RECORD_SCHEDULE_CHANGED,

    /** The recipient was taken off something scheduled. */
    RECORD_TAKEN_OFF,

    /** Something the recipient was named on was cancelled. */
    RECORD_UNSCHEDULED,

    /** Every form of a record the recipient leads was sent. */
    RECORD_WORK_DONE,

    /** A record was given to the recipient to answer or to verify (AP5). */
    RECORD_GIVEN,

    /** The report of a record the recipient is part of is ready (AP5). */
    RECORD_REPORTED,

    /**
     * Records of a month are waiting for the recipient (AP6, ADR-0338): the platform's words and the link to the
     * list of the object.
     */
    RECORD_CHECKS_DUE
}
