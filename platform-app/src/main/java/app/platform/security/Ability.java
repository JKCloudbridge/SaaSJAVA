package app.platform.security;

import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * Something a person may be allowed to do in an organization (ADR-0039). The catalogue is fixed by the code, so that
 * every ability has exactly one place that checks it; organizations only choose which abilities go into profiles,
 * access policies and individual grants.
 *
 * <p>Before objects exist the abilities are the administrative actions an organization's administrators had since
 * Sprint 5; Sprint 8 adds object and field permissions next to them and Milestone 4 adds record visibility, without
 * changing how abilities are stored or combined. The stored form is the {@linkplain #key() key}: a key that a later
 * release no longer knows is ignored when permissions are computed, never an error, so removing an ability from this
 * list cannot break an organization.
 *
 * <p>{@link #ACCESS_MANAGE} is special: whoever holds it can give every other ability to anybody, so the database
 * guarantees an organization always has an active member who holds it (ADR-0044).
 */
public enum Ability {

    /** See the members of the organization with their profile, role and licence. */
    MEMBERS_VIEW("members.view", "See members",
            "See the list of members with their profile, role, access policies and licence."),

    /** Create new members and manage their invitations. */
    MEMBERS_INVITE("members.invite", "Invite members",
            "Create a new member: choose their profile and role, send the link, send it again or withdraw it."),

    /** Deactivate members and let them back in. */
    MEMBERS_DEACTIVATE("members.deactivate", "Deactivate members",
            "Deactivate a member and let a deactivated member back in."),

    /** See the licence pools and give or take back licences. */
    LICENCES_MANAGE("licences.manage", "Manage licences",
            "See how many licences the organization has and give or take back a member's licence."),

    /** Sign the other members out. */
    SESSIONS_MANAGE("sessions.manage", "Sign people out",
            "Sign everyone else out of the organization."),

    /** Decide on the platform's requests to look into the organization. */
    SUPPORT_ACCESS_MANAGE("support-access.manage", "Manage support access",
            "Approve, deny or end the platform support team's request to look into the organization."),

    /** Manage profiles, access policies, roles and who holds them. */
    ACCESS_MANAGE("access.manage", "Manage access",
            "Create and change profiles, access policies and roles, give them to members and give abilities directly."),

    /** Read the audit trail of the organization. */
    AUDIT_VIEW("audit.view", "View the audit trail",
            "See who changed what in the organization and when: access changes, invitations, sign-ins and support "
                    + "access."),

    /** See the objects and fields of the organization (standard and custom). */
    METADATA_VIEW("metadata.view", "View objects and fields",
            "See the objects and fields of the organization with their types, settings and picklist values."),

    /** Create, change and remove the organization's own objects and fields. */
    METADATA_MANAGE("metadata.manage", "Manage objects and fields",
            "Create, change and remove the organization's own objects and fields, and add its own fields to "
                    + "standard objects. Needs the ability to view objects and fields as well."),

    /**
     * Put draft changes of objects, fields and record types live and roll the latest publication back. A change made
     * at once also needs it, because it is a publication of one change (ADR-0068).
     */
    METADATA_PUBLISH("metadata.publish", "Publish metadata changes",
            "Publish a change set, make a single change live at once and roll the latest publication back. "
                    + "Needs the ability to view objects and fields as well; a change made at once needs the "
                    + "ability to manage them too."),

    /**
     * Set how the records of each object are shared: the organization-wide defaults, the hierarchy switch and the
     * sharing rules (Sprint 17, ADR-0116). Sharing one record is decided by owning it or being allowed to change it.
     */
    SHARING_MANAGE("sharing.manage", "Manage sharing",
            "Set whether each object is private or public, what managers get of what the people below them own, and "
                    + "create, change and remove record level policies."),

    /**
     * Save a list view for everyone in the organization who may read the object, and change or remove the shared views
     * that other members made (Sprint 19, ADR-0130). Saving a personal view and changing one's own needs no ability.
     */
    VIEWS_SHARE("views.share", "Share list views",
            "Save a list view for everyone who may read the object, and change or remove the shared list views that "
                    + "other members made."),

    /**
     * Save, change and remove one's own dataset definitions of the report engine (R1C, ADR-0309). Running a definition
     * or a question needs no ability: every number counts only what the person may already read.
     */
    REPORTS_BUILD("reports.build", "Build report definitions",
            "Save, change and remove personal dataset definitions for reports: which labels are measures, how they "
                    + "are totalled and the conditions a report starts with."),

    /**
     * Save a dataset definition for everyone who may read the template, and change or remove the shared definitions
     * that other members made (R1C, ADR-0309). Needs {@link #REPORTS_BUILD} as well.
     */
    REPORTS_SHARE("reports.share", "Share report definitions",
            "Save a dataset definition for everyone who may read the template, and change or remove the shared "
                    + "definitions that other members made."),

    /**
     * Save, change and remove one's own dashboards of saved reports (R3, ADR-0316). Apart from the ability to build
     * reports: a dashboard is a different thing to grant. Opening a dashboard needs no ability; every tile counts only
     * what the person looking may already read.
     */
    DASHBOARDS_BUILD("dashboards.build", "Build dashboards",
            "Save, change and remove personal dashboards: which saved reports are placed where, the text on them and "
                    + "the plant and period filters they start with."),

    /**
     * Save a dashboard for everyone in the application, and change or remove the shared dashboards that other members
     * made (R3, ADR-0316). Needs {@link #DASHBOARDS_BUILD} as well.
     */
    DASHBOARDS_SHARE("dashboards.share", "Share dashboards",
            "Save a dashboard for everyone in the application, and change or remove the shared dashboards that other "
                    + "members made."),

    /** See the workflows of the organization and the history of their executions (Sprint 22, ADR-0136). */
    WORKFLOWS_VIEW("workflows.view", "View workflows",
            "See the workflows of the organization and the history of what they ran, with the reason an execution "
                    + "was skipped or failed."),

    /**
     * Create, change, switch on or off and remove workflows (Sprint 22). Making a workflow live also needs the ability
     * to publish metadata changes, as every definition does (ADR-0068).
     */
    WORKFLOWS_MANAGE("workflows.manage", "Manage workflows",
            "Create, change, switch on or off and remove workflows, try a condition and actions on sample values, and "
                    + "cancel an execution that has not started. Making a change live needs the ability to publish "
                    + "metadata changes as well."),

    /**
     * Run a dead-lettered execution again, one or many, and put back an event the platform gave up on (Sprint 23,
     * ADR-0141, ADR-0143). Separate from managing workflows: replaying makes the platform act again on records.
     */
    WORKFLOWS_REPLAY("workflows.replay", "Replay workflow executions",
            "Run an execution that ended as a dead letter again from the step that failed, one or many at once, and "
                    + "put back an event the platform gave up on so that workflows see it."),

    /** See the approval processes of the organization (Sprint 24, ADR-0152). */
    APPROVALS_VIEW("approvals.view", "View approval processes",
            "See the approval processes of the organization: their steps, who is asked and what an outcome sets."),

    /**
     * Create, change, switch on or off and remove approval processes, try them on a record, make delegations for other
     * people, assign a person to a step nobody can decide and apply an outcome again (Sprint 24, ADR-0152). Making a
     * definition live also needs the ability to publish metadata changes, as every definition does (ADR-0068).
     */
    APPROVALS_MANAGE("approvals.manage", "Manage approvals",
            "Create, change, switch on or off and remove approval processes, try one on a record, make a delegation "
                    + "for somebody else, assign a person to a step that nobody can decide and apply an outcome again. "
                    + "Making a change live needs the ability to publish metadata changes as well."),

    /** See every approval request and its history for the records the member can read (Sprint 24, ADR-0152). */
    APPROVALS_VIEW_ALL("approvals.view-all", "View every approval",
            "See every approval request, its steps and its history, for the records you can read. Without it you see "
                    + "the requests you submitted or were asked to decide."),

    /**
     * Change a record that is locked by a pending approval, recall or cancel a request that is not yours (Sprint 24,
     * ADR-0148). Every use is audited with the reason.
     */
    APPROVALS_OVERRIDE_LOCK("approvals.override-lock", "Override the lock of an approval",
            "Change a record while it is being approved, and recall or cancel an approval request that is not yours. "
                    + "Every use is recorded in the audit trail and in the history of the approval."),

    /**
     * See the health of automation: what waits, what failed, what is overdue (Sprint 25, ADR-0163). Counts only; the
     * lists behind them need the abilities of workflows and approvals.
     */
    AUTOMATION_VIEW("automation.view", "View the health of automation",
            "See how many workflow executions wait or failed, how many events and mails are stuck, and how many "
                    + "approvals are overdue or have nobody to decide them."),

    /**
     * Add a value to a picklist the organization owns, from the form where a record is written (FA2A, ADR-0182). It
     * only adds: a value is never removed or renamed this way, and setting the list up stays with the ability to manage
     * objects and fields. The member must also be allowed to edit the field.
     */
    FIELD_VALUES_ADD("field-values.add", "Add values to picklists",
            "Add a new value, and the pair it belongs to, to a picklist whose list the organization owns, while "
                    + "filling in a record. It never removes or renames a value."),

    /**
     * Make an approved version of a record's sheet the one in use, and take it back from the people it was published to
     * (FA4, ADR-0189). Separate from approving: a person can approve without publishing and the other way round.
     */
    SHEETS_PUBLISH("sheets.publish", "Publish and unpublish sheets",
            "Make an approved version of a sheet the one in use, choose who it is published to, and take it back "
                    + "from them. Approving a version does not need it."),

    /**
     * Retire a record that has a sheet, for good: its active version is retired and it is no longer used, but nothing
     * is deleted and its number is never given again (FA4, ADR-0189).
     */
    SHEETS_RETIRE("sheets.retire", "Retire sheets",
            "Retire a record that has a sheet. It stays stored and readable to those who had access, and its number "
                    + "is never given to another record."),

    /**
     * Publish a template to any location, whatever the approval step suggested (FA15, ADR-0265). Without it a person
     * who holds {@link #SHEETS_PUBLISH} may publish only to the locations the step of the review chose, when it chose
     * some. It adds to {@link #SHEETS_PUBLISH} and does not replace it: the act still needs both.
     */
    SHEETS_PUBLISH_ANY_LOCATION("sheets.publish-any-location", "Publish to any location",
            "Publish a template to any location and department, also to a location the approval did not choose. "
                    + "It works together with the ability to publish; without it, a publisher is limited to the "
                    + "locations chosen in the approval."),

    /**
     * Start a fill-in of a published sheet (FF1, ADR-0192): type into the cells the sheet marks as input, in a fill-in
     * of one's own. It is an ability and not the right to create records because a fill-in's header is made by the
     * platform together with its cells; nobody makes one through the record screens. The sheet must be visible to the
     * person and have a version in use.
     */
    SHEETS_FILL("sheets.fill", "Start fill-ins of sheets",
            "Start a fill-in of a sheet that is published to you and work on it: type into the cells the sheet marks "
                    + "as input, add rows where the sheet allows it, and send the fill-in for review."),

    /**
     * Publish a document of an application that publishes to plants to those plants and choose its reviewers for each
     * (MC2A, ADR-0260), whoever made the document. The person who made a document may do it without this ability; it
     * is what lets the Organization administrator act for a document they did not make. It is not the ability to
     * publish in Document Management ({@link #SHEETS_PUBLISH}).
     */
    SHEETS_PUBLISH_PLANTS("sheets.publish-plants", "Publish documents to plants",
            "Make a document available to the plants of an application that publishes to plants, choose the "
                    + "reviewers of each plant, and withdraw a plant. The person who made the document can do it "
                    + "without this."),

    /** Change organization-specific numbering formats and raise counters (FA6B, ADR-0197). */
    NUMBERING_MANAGE("numbering.manage", "Manage numbering",
            "Set the organization's document number formats, preview a number, and raise a pair's next count. "
                    + "Numbers already given never change."),

    /**
     * Change what an application lets an organization choose, such as the limit of the score (MC2B, ADR-0261). Apart
     * from {@link #NUMBERING_MANAGE}: that one is about document numbers, and the choices of an application will grow
     * beyond numbering.
     */
    APPLICATION_SETTINGS_MANAGE("application-settings.manage", "Manage application settings",
            "See and change the settings an application offers the organization, such as the limit of the score "
                    + "below which a fill-in needs an Action plan. A change applies to reviews that end afterwards."),

    /** See the connections to external systems and the connector types (Sprint 26, ADR-0209). */
    INTEGRATIONS_VIEW("integrations.view", "View integrations",
            "See the organization's connections to external systems, their state and the result of their last test."),

    /**
     * Create, change, switch on or off and remove connections to external systems (Sprint 26, ADR-0209). It decides
     * where the platform connects and what a connection may touch, so it is not part of the right to see them.
     */
    INTEGRATIONS_MANAGE("integrations.manage", "Manage integrations",
            "Create, change, switch on or off and remove connections to external systems, choose which credential "
                    + "a connection uses and what it may touch. Needs the ability to view integrations as well."),

    /** Test a connection (Sprint 26, ADR-0210). A test makes a call to the external system, so it is its own right. */
    INTEGRATIONS_TEST("integrations.test", "Test integrations",
            "Test a connection: the platform calls the external system once and reports whether it answered. "
                    + "Needs the ability to view integrations as well."),

    /**
     * Send dead letters again (Sprint 29, ADR-0231). A replay sends a record to an outside system a second time, so it
     * is its own right and apart from seeing the flows.
     */
    INTEGRATIONS_REPLAY("integrations.replay", "Send failed deliveries again",
            "Send a delivery that was set aside after its attempts again, one at a time or the oldest ones in bulk. "
                    + "Needs the ability to view integrations as well."),

    /**
     * Operate the flows of a connection (Sprint 29, ADR-0229, ADR-0232): force the circuit breaker open or closed and
     * set how fast the connection sends. It decides whether records reach an outside system, so it is apart from
     * managing the connection and from seeing it.
     */
    INTEGRATIONS_OPERATE("integrations.operate", "Operate integration flows",
            "Pause sending to a connection by forcing its circuit open, force it closed, return it to automatic, and "
                    + "set how fast the connection sends. Needs the ability to view integrations as well."),

    /**
     * See the organization's credentials: their names, versions and dates, and how many connections use each
     * (Sprint 27, ADR-0213). Never the value: no ability can show it.
     */
    CREDENTIALS_VIEW("credentials.view", "View credentials",
            "See the names, versions and dates of the organization's credentials and which connections use them. "
                    + "A credential's value can never be seen by anyone."),

    /**
     * Write, rotate, go back and remove credentials (Sprint 27, ADR-0213). Separate from managing integrations: a
     * person who decides where the platform connects does not thereby decide which secret it uses.
     */
    CREDENTIALS_MANAGE("credentials.manage", "Manage credentials",
            "Add a credential, replace its value with a new version, go back to the version before, or remove it. "
                    + "The value is written once and is never shown again. Needs the ability to view credentials as "
                    + "well."),

    /** See the field mappings between an object and a connection (Sprint 28, ADR-0217). */
    MAPPINGS_VIEW("mappings.view", "View mappings",
            "See how the fields of an object are mapped to and from an external system, the versions of each mapping "
                    + "and the result of each send. Never a record value. Needs the ability to view integrations as "
                    + "well."),

    /**
     * Write, try, publish and stop mappings (Sprint 28, ADR-0217). A mapping decides which fields leave the platform
     * and which fields an outside change may write, so it is apart from managing the connection itself.
     */
    MAPPINGS_MANAGE("mappings.manage", "Manage mappings",
            "Draft, try with a sample, publish and stop the mapping of an object to a connection. Needs the "
                    + "abilities to view integrations and to view mappings as well."),

    /**
     * See the connected applications of the organization: their names, states, scopes and the dates of their secrets
     * (Sprint 31, ADR-0267). Never a secret: no ability can show one.
     */
    CLIENTS_VIEW("clients.view", "View connected applications",
            "See the connected applications of the organization, what each may do, whom it acts as, and when its "
                    + "secrets were made and last used. A secret can never be seen by anyone."),

    /**
     * Register, change, switch on and off, rotate the secret of and remove connected applications (Sprint 31,
     * ADR-0267). A new application acts as the person who registers it; nobody can change whom an application acts as.
     */
    CLIENTS_MANAGE("clients.manage", "Manage connected applications",
            "Register a connected application (it acts as you), change what it may do, switch it off and on, make "
                    + "a new secret for it, end a secret, or remove it. Applies to every connected application of "
                    + "the organization. Needs the ability to view connected applications as well."),

    /**
     * See the webhook subscriptions of the organization and their delivery log (Sprint 32, ADR-0274). Never a secret
     * and never a record value: a delivery names a record only by its identifier.
     */
    WEBHOOKS_VIEW("webhooks.view", "View webhooks",
            "See the webhook subscriptions of the organization, whom each acts as, their state, and the log of what "
                    + "was sent to them and how each attempt ended. A signing secret can never be seen by anyone."),

    /**
     * Make, change, switch, test, remove webhook subscriptions and replace their signing secret (Sprint 32,
     * ADR-0274). A new subscription acts as the person who makes it; nobody can change whom it acts as.
     */
    WEBHOOKS_MANAGE("webhooks.manage", "Manage webhooks",
            "Make a webhook subscription (it acts as you), change it while it is switched off, switch it on and off, "
                    + "send it a test, replace its signing secret, or remove it. Needs the ability to view "
                    + "webhooks as well."),

    /**
     * Send deliveries that were set aside again (Sprint 32, ADR-0278). Apart from managing, because a replay sends the
     * identifier of a record to an outside address a second time.
     */
    WEBHOOKS_REPLAY("webhooks.replay", "Replay webhook deliveries",
            "Put the deliveries a webhook could not make back in the queue, one or all of them, so that they are "
                    + "sent again. Needs the ability to view webhooks as well."),

    /**
     * See the page service of the organization: its state, the pages that may use it and when it last failed (CP1,
     * ADR-0323). Never a secret and never what a call carried.
     */
    PAGE_SERVICE_VIEW("page-service.view", "View the page service",
            "See the page service of the organization, the one address its custom pages call through the platform: "
                    + "whether it is switched on, which pages may use it and when it last failed. The signing secret "
                    + "can never be seen by anyone."),

    /**
     * Register, test, switch on and off, and replace the signing secret of the page service, and choose the pages that
     * may use it (CP1, ADR-0323).
     */
    PAGE_SERVICE_MANAGE("page-service.manage", "Manage the page service",
            "Register the address of the organization's page service, send it a test, switch it on and off, replace "
                    + "its signing secret, choose which custom pages may use it, or remove it. Needs the ability to "
                    + "view the page service as well."),

    /** See how much of the limits on the public API the organization and its connected applications have used. */
    USAGE_VIEW("usage.view", "View API usage",
            "See the limits on the public API that apply to the organization and to each connected application, and "
                    + "how much of each has been used. Numbers only.");

    private final String key;
    private final String title;
    private final String description;

    Ability(String key, String title, String description) {
        this.key = key;
        this.title = title;
        this.description = description;
    }

    /** The stable key stored in the database and sent through the API, for example {@code members.invite}. */
    public String key() {
        return key;
    }

    /** The name for people. */
    public String title() {
        return title;
    }

    /** What the ability allows, in plain words. */
    public String description() {
        return description;
    }

    /** The ability with the key, or empty for a key this release does not know. */
    public static Optional<Ability> fromKey(String key) {
        if (key == null) {
            return Optional.empty();
        }
        String wanted = key.strip().toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(ability -> ability.key.equals(wanted)).findFirst();
    }

    /** Every ability the platform knows. */
    public static Set<Ability> all() {
        return EnumSet.allOf(Ability.class);
    }

    /** The abilities among the keys; keys this release does not know are left out. */
    public static Set<Ability> knownAmong(Collection<String> keys) {
        Set<Ability> result = EnumSet.noneOf(Ability.class);
        keys.forEach(key -> fromKey(key).ifPresent(result::add));
        return result;
    }

    /** The keys of the abilities, sorted, for storage and for the API. */
    public static java.util.List<String> keysOf(Collection<Ability> abilities) {
        Set<String> sorted = new TreeSet<>();
        abilities.forEach(ability -> sorted.add(ability.key));
        return java.util.List.copyOf(sorted);
    }
}
