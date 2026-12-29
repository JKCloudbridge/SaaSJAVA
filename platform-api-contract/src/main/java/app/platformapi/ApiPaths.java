package app.platformapi;

/** Path conventions of the published HTTP API (ADR-0011). */
public final class ApiPaths {

    /** Prefix of every versioned platform endpoint. A breaking change would introduce {@code /api/v2}. */
    public static final String V1 = "/api/v1";

    /** The generated OpenAPI document of version 1. */
    public static final String OPENAPI = V1 + "/openapi";

    /** Platform-level information that needs no tenant. */
    public static final String PLATFORM = V1 + "/platform";

    /** Reports that the API is up and can reach its database. */
    public static final String PLATFORM_STATUS = PLATFORM + "/status";

    /** Information about the organization (tenant) that the host name addresses. */
    public static final String TENANT = V1 + "/tenant";

    /** The organization the request's host name resolves to. */
    public static final String TENANT_CURRENT = TENANT + "/current";

    /** Sign-in, sign-out and the signed-in user (Sprint 3). */
    public static final String AUTH = V1 + "/auth";

    /** Reads the cookie token that protects state-changing browser requests against forgery (sets the cookie). */
    public static final String AUTH_CSRF = AUTH + "/csrf";

    /** Checks an address and a password and starts the sign-in of the browser. */
    public static final String AUTH_SIGN_IN = AUTH + "/sign-in";

    /** Browser navigation: begins the authorization-code step of the sign-in. Not in the OpenAPI document. */
    public static final String AUTH_START = AUTH + "/start";

    /** Browser navigation: the redirect target that completes the sign-in and sets the session cookies. */
    public static final String AUTH_CALLBACK = AUTH + "/callback";

    /** Replaces the session tokens using the refresh cookie. */
    public static final String AUTH_REFRESH = AUTH + "/refresh";

    /** Ends the current sign-in. */
    public static final String AUTH_SIGN_OUT = AUTH + "/sign-out";

    /** Ends every sign-in of the user, on every device. */
    public static final String AUTH_SIGN_OUT_ALL = AUTH + "/sign-out-all";

    /** Changes the password of the signed-in user. */
    public static final String AUTH_PASSWORD = AUTH + "/password";

    /** Who the caller is. */
    public static final String AUTH_ME = AUTH + "/me";

    /** Starts a sign-up: an e-mail with a link is sent when the address may sign up (Sprint 4). */
    public static final String AUTH_SIGN_UP = AUTH + "/sign-up";

    /** Completes a sign-up with the token from the mailed link: creates the account. */
    public static final String AUTH_SIGN_UP_COMPLETE = AUTH + "/sign-up/complete";

    /** Asks for a password-reset link. */
    public static final String AUTH_PASSWORD_FORGOT = AUTH_PASSWORD + "/forgot";

    /** Completes a password reset with the token from the mailed link. */
    public static final String AUTH_PASSWORD_RESET = AUTH_PASSWORD + "/reset";

    /** Organizations: a signed-in person founds one (Sprint 4). */
    public static final String ORGANIZATIONS = V1 + "/organizations";

    /** Invitations of the organization the host names: invite, list, send again, revoke (Sprint 5). */
    public static final String INVITATIONS = V1 + "/invitations";

    /** The members of the organization the host names: list, deactivate, reactivate, administrators (Sprint 5). */
    public static final String MEMBERS = V1 + "/members";

    /** Reads what an invitation link is for, before the person decides (public: the token is the proof). */
    public static final String AUTH_INVITATION_PREVIEW = AUTH + "/invitations/preview";

    /** Accepts an invitation by a person who has no account yet: chooses a name and a password. */
    public static final String AUTH_INVITATION_ACCEPT_NEW = AUTH + "/invitations/accept-new";

    /** Accepts an invitation by a signed-in person who already has an account. */
    public static final String AUTH_INVITATION_ACCEPT = AUTH + "/invitations/accept";

    /** Asks to continue in another organization of the signed-in person (Sprint 5). */
    public static final String AUTH_SWITCH = AUTH + "/switch";

    /** Completes a switch on the target host with the one-time handoff (public: the token is the proof). */
    public static final String AUTH_SWITCH_COMPLETE = AUTH_SWITCH + "/complete";

    /** The licence pools of the organization the host names: numbers per licence type (Sprint 6). */
    public static final String LICENCES = V1 + "/licences";

    /** Signs everyone else of the organization the host names out (Sprint 6). */
    public static final String ORGANIZATION_SIGN_OUT_ALL = V1 + "/organization/sign-out-all";

    /** The abilities the platform knows, for building profiles and policies (Sprint 7). */
    public static final String ABILITIES = V1 + "/abilities";

    /** The profiles of the organization the host names: list, create, change, remove, make default (Sprint 7). */
    public static final String PROFILES = V1 + "/profiles";

    /** The access policies of the organization the host names: list, create, change, remove (Sprint 7). */
    public static final String ACCESS_POLICIES = V1 + "/access-policies";

    /** The role hierarchy of the organization the host names: list, create, change, remove (Sprint 7). */
    public static final String ROLES = V1 + "/roles";

    /** The licence types a profile or access policy can use (the platform catalogue), for the setup screens. */
    public static final String LICENCE_TYPES = V1 + "/licence-types";

    /** The public groups of the organization the host names: list, create, change, remove, members, policies (S8). */
    public static final String GROUPS = V1 + "/groups";

    /**
     * Record-level security setup (Sprint 17): the organization-wide defaults {@code /sharing/objects} and the sharing
     * rules {@code /sharing/rules}.
     */
    public static final String SHARING = V1 + "/sharing";

    /** What a permission matrix can be about: the objects with their fields and the actions (Sprint 8). */
    public static final String DATA_CATALOGUE = V1 + "/data-catalogue";

    /** What the signed-in member may do with data: their own permission matrix (Sprint 8). */
    public static final String DATA_ACCESS_MINE = V1 + "/data-access/mine";

    /** The audit events of the organization the host names, for members who may view them (Sprint 9). */
    public static final String AUDIT_EVENTS = V1 + "/audit-events";

    /** The audit events of the platform, for platform administrators (Sprint 9). */
    public static final String PLATFORM_AUDIT_EVENTS = PLATFORM + "/audit-events";

    /** The object and field definitions of the organization the host names: standard and custom (Sprint 10). */
    public static final String METADATA_OBJECTS = V1 + "/metadata/objects";

    /** The field types an organization can choose from, with the settings each takes (Sprint 10). */
    public static final String METADATA_FIELD_TYPES = V1 + "/metadata/field-types";
    /** Change sets: named groups of metadata changes that are published together (Sprint 11). */
    public static final String METADATA_CHANGE_SETS = V1 + "/metadata/change-sets";

    /** The releases of the organization's metadata: its history and rollback (Sprint 11). */
    public static final String METADATA_RELEASES = V1 + "/metadata/releases";

    /** The applications of the organization: definitions for those who manage metadata (Sprint 12). */
    public static final String METADATA_APPLICATIONS = V1 + "/metadata/applications";

    /** The tabs applications can list: definitions for those who manage metadata (Sprint 18). */
    public static final String METADATA_TABS = V1 + "/metadata/tabs";

    /** The custom pages of the organization: definitions for those who manage metadata (Sprint 18). */
    public static final String METADATA_CUSTOM_PAGES = V1 + "/metadata/custom-pages";

    /** The scripts of custom pages, uploaded for those who manage metadata (Sprint 18, ADR-0127). */
    public static final String METADATA_CUSTOM_PAGE_ASSETS = V1 + "/metadata/custom-page-assets";

    /** The workflows of the organization: definitions for those who manage them (Sprint 22). */
    public static final String METADATA_WORKFLOWS = V1 + "/metadata/workflows";

    /** The executions of workflows: the history of what ran, for those who may view workflows (Sprint 22). */
    public static final String WORKFLOW_EXECUTIONS = V1 + "/workflows/executions";

    /** What a workflow can be made of: action types, trigger kinds and limits, as the server says it (Sprint 23). */
    public static final String METADATA_WORKFLOW_CATALOGUE = V1 + "/metadata/workflows/action-types";

    /** The events the relay gave up on that workflows depend on, and the way to put one back (Sprint 23, ADR-0143). */
    public static final String WORKFLOW_PARKED_EVENTS = V1 + "/workflows/parked-events";

    /** The approval processes of the organization: definitions for those who manage them (Sprint 24). */
    public static final String METADATA_APPROVALS = V1 + "/metadata/approvals";

    /** What an approval process can be made of: approver kinds, completion rules, states and limits (Sprint 24). */
    public static final String METADATA_APPROVAL_CATALOGUE = V1 + "/metadata/approvals/catalogue";

    /** The member's side of approvals: inbox, requests, decisions and delegations (Sprint 24). */
    public static final String APPROVALS = V1 + "/approvals";

    /** The in-app notices of the signed-in member (Sprint 25, ADR-0154). */
    public static final String NOTIFICATIONS = V1 + "/notifications";

    /** The signed-in member's choices of which notices and mails they want (Sprint 25, ADR-0156). */
    public static final String NOTIFICATION_PREFERENCES = V1 + "/notification-preferences";

    /** The text an administrator writes for notices and mails: definitions for those who manage them (Sprint 25). */
    public static final String METADATA_NOTIFICATION_TEMPLATES = V1 + "/metadata/notification-templates";

    /** The health of automation in the organization: counts of what is waiting or failed (Sprint 25, ADR-0163). */
    public static final String AUTOMATION_HEALTH = V1 + "/automation/health";

    /** The health of automation across organizations, without any name or value (Sprint 25, ADR-0163). */
    public static final String PLATFORM_AUTOMATION_HEALTH = PLATFORM + "/automation/health";

    /** Checking and trying expressions, and the list of functions of the expression language (Sprint 13). */
    public static final String METADATA_EXPRESSIONS = V1 + "/metadata/expressions";

    /** The stored formulas that do not pass the expression language (Sprint 13). */
    public static final String METADATA_FORMULA_REPORT = V1 + "/metadata/formula-report";

    /**
     * The records of an object: {@code /objects/{objectApiName}/records} and its recycle bin
     * {@code /objects/{objectApiName}/recycle-bin} (Sprint 14).
     */
    public static final String OBJECTS = V1 + "/objects";

    /**
     * The versions of a sheet: {@code /sheets/{ownerObject}/{ownerId}/versions} (Functional track FA3, ADR-0186). A
     * sheet belongs to one record of one object; the address names that record, never the organization.
     */
    public static final String SHEETS = V1 + "/sheets";

    /**
     * The cells of a fill-in: {@code /sheet-fills/{fillObject}/{fillId}} (Functional track FF1, ADR-0192). A fill-in
     * belongs to one header record of one object; the address names that record, never the organization.
     */
    public static final String SHEET_FILLS = V1 + "/sheet-fills";

    /** The applications the signed-in member may use, with their navigation (Sprint 12). */
    public static final String MY_APPLICATIONS = V1 + "/applications";

    /** The script of a custom page, for a member who may open it (Sprint 18, ADR-0127). */
    public static final String MY_CUSTOM_PAGES = MY_APPLICATIONS + "/custom-pages";

    /** The access token of a custom page's script, asked for by the page around it (Sprint 18, ADR-0127). */
    public static final String EMBEDDED_TOKENS = V1 + "/embedded-tokens";

    /** The caller leaves the organization the host names (Sprint 7). */
    public static final String ORGANIZATION_LEAVE = V1 + "/organization/leave";

    /** Requests for support access to the organization the host names: list, approve, deny, revoke (Sprint 6). */
    public static final String SUPPORT_ACCESS = V1 + "/support-access";

    /** The platform console: platform roles held by people. */
    public static final String PLATFORM_PEOPLE = PLATFORM + "/people";

    /** The platform console: organizations, their lifecycle, subscription, pools and entitlements. */
    public static final String PLATFORM_ORGANIZATIONS = PLATFORM + "/organizations";

    /** The platform console: plans. */
    public static final String PLATFORM_PLANS = PLATFORM + "/plans";

    /** The platform console: licence types. */
    public static final String PLATFORM_LICENCE_TYPES = PLATFORM + "/licence-types";

    /** The platform console: feature keys. */
    public static final String PLATFORM_FEATURES = PLATFORM + "/features";

    /** The platform console: sessions of a person (lookup and sign-out everywhere). */
    public static final String PLATFORM_SESSIONS = PLATFORM + "/sessions";

    /** The authorization server's endpoints (Sprint 3). */
    public static final String OAUTH2 = V1 + "/oauth2";

    /** Authorization endpoint (authorization code with PKCE). */
    public static final String OAUTH2_AUTHORIZE = OAUTH2 + "/authorize";

    /** Token endpoint. */
    public static final String OAUTH2_TOKEN = OAUTH2 + "/token";

    /** Token revocation endpoint. */
    public static final String OAUTH2_REVOKE = OAUTH2 + "/revoke";

    /** The public keys that verify ID tokens. */
    public static final String OAUTH2_JWKS = OAUTH2 + "/jwks";

    /** Organization-specific number formats, previews and starting counts (FA6B). */
    public static final String NUMBERING = V1 + "/numbering";

    /** Connections to external systems and the catalogue of connector types (Sprint 26, ADR-0207). */
    public static final String INTEGRATIONS = V1 + "/integrations";

    /** Credentials of an organization: written, listed by name and removed, never read back (Sprint 27, ADR-0212). */
    public static final String CREDENTIALS = V1 + "/credentials";

    /** The field mappings of a connection (Sprint 28, ADR-0217). */
    public static final String MAPPINGS = INTEGRATIONS + "/{name}/mappings";

    /** The sends of a connection and how each ended (Sprint 28, ADR-0220). */
    public static final String DELIVERIES = INTEGRATIONS + "/{name}/deliveries";

    /** The attempts made to send one delivery (Sprint 29, ADR-0234). */
    public static final String DELIVERY_ATTEMPTS = DELIVERIES + "/{delivery}/attempts";

    /** Sends one dead letter again (Sprint 29, ADR-0231). */
    public static final String DELIVERY_REPLAY = DELIVERIES + "/{delivery}/replay";

    /** Sends the oldest dead letters of a connection again, a bounded number (Sprint 29, ADR-0231). */
    public static final String DELIVERIES_REPLAY = DELIVERIES + "/replay";

    /** The circuit breaker of a connection: read, force open, force closed, back to automatic (Sprint 29, ADR-0229). */
    public static final String CIRCUIT = INTEGRATIONS + "/{name}/circuit";

    /** The limits on how fast a connection sends (Sprint 29, ADR-0232). */
    public static final String FLOW_LIMITS = INTEGRATIONS + "/{name}/limits";

    /** How the flows of one connection stand (Sprint 29, ADR-0235). */
    public static final String CONNECTION_HEALTH = INTEGRATIONS + "/{name}/health";

    /** How the flows of every connection of the organization stand (Sprint 29, ADR-0235). */
    public static final String INTEGRATION_HEALTH = V1 + "/integration-health";

    /**
     * The one public receiver of changes from an external system (Sprint 28, ADR-0221): the address ends with the
     * connection’s unguessable inbound identity and the name of the entity. The organization is found from the
     * connection, never from the host or the caller.
     */
    public static final String INBOUND = V1 + "/inbound";

    /**
     * Prefix of every operation of the public API (Sprint 30, ADR-0244): a small, stable interface beside the internal
     * one, with its own version. A breaking change would introduce {@code /api/public/v2} beside it.
     */
    public static final String PUBLIC_V1 = "/api/public/v1";

    /** The published description of the public API: no sign-in, served in every profile (Sprint 30, ADR-0248). */
    public static final String PUBLIC_OPENAPI = PUBLIC_V1 + "/openapi";

    /** The objects of the public API. */
    public static final String PUBLIC_OBJECTS = PUBLIC_V1 + "/objects";

    /**
     * The connected applications of the organization the host names: register, list, change, switch off and on, make
     * and end secrets, remove (Sprint 31, ADR-0267). Internal; a token of a connected application never reaches it.
     */
    public static final String CONNECTED_APPS = V1 + "/connected-apps";

    /**
     * The authorization requests of user applications that wait for the person to answer (Sprint 31A, ADR-0300): read
     * what is asked, and decide. Internal, for the person's own session only: a token of any application never reaches
     * it. Both steps are POST so that the request identifier travels in a body and reaches no log.
     */
    public static final String OAUTH_REQUESTS = V1 + "/oauth-requests";

    /**
     * The applications the signed-in person has authorised, and taking that back (Sprint 31A, ADR-0299). Internal, for
     * the person's own session only.
     */
    public static final String AUTHORISED_APPS = V1 + "/authorised-applications";

    /**
     * The webhook subscriptions of the organization the host names (Sprint 32, ADR-0274): list, make, change, switch,
     * rotate the signing secret, test, remove, and the delivery log with replay. Internal; a token of a connected
     * application never reaches it.
     */
    public static final String WEBHOOKS = V1 + "/webhooks";

    /**
     * The page service of the organization the host names (CP1, ADR-0323): the setup of its one service, and, under
     * {@code /calls}, the one call a custom page's script makes through the platform with the token it was given.
     */
    public static final String PAGE_SERVICE = V1 + "/page-service";

    /** The one call a custom page's script makes to the organization's page service (CP1, ADR-0323). */
    public static final String PAGE_SERVICE_CALLS = PAGE_SERVICE + "/calls";

    /** What an organization may use of the public API now and what it has used (Sprint 32, ADR-0280). */
    public static final String USAGE = V1 + "/usage";

    /**
     * Whether the path belongs to an API of the platform that resolves the organization from the host and takes part
     * in the limits of an organization: the internal API and the public API. Every rule that used to look for the
     * internal prefix alone asks this, so a new prefix cannot be forgotten in one of them (Sprint 30, ADR-0244).
     */
    public static boolean isApiPath(String path) {
        return path != null && (path.startsWith(V1 + "/") || path.startsWith(PUBLIC_V1 + "/"));
    }

    /** Whether the path belongs to the public API. */
    public static boolean isPublicApiPath(String path) {
        return path != null && path.startsWith(PUBLIC_V1 + "/");
    }

    private ApiPaths() {
    }
}
