/**
 * Types of the platform API, generated from platform-api-contract/src/main/resources/openapi/platform-api-v1.json.
 * Do not edit by hand: change the API, regenerate the document, then run `npm run api:generate`.
 */

export interface paths {
    "/api/v1/abilities": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The abilities the platform knows
         * @description What a profile, an access policy or an individual grant can hold. For members who manage access, invite members or see members. NOT_FOUND on the platform host, FORBIDDEN without one of those abilities.
         */
        get: operations["listAbilities"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/access-policies": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * List the access policies of the organization
         * @description With the number of members who hold each. For members who manage access. NOT_FOUND on the platform host, FORBIDDEN without the ability.
         */
        get: operations["listAccessPolicies"];
        put?: never;
        /**
         * Create an access policy
         * @description Abilities added to the members it is assigned to; optionally it uses a licence of one type from the organization's pool when assigned. VALIDATION_ERROR for a name in use, an unknown ability or an unknown licence type. Audited.
         */
        post: operations["createAccessPolicy"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/access-policies/{policyId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Change an access policy
         * @description Takes effect for its members at once. CONFLICT for a licence type change while members hold the policy, or when the change would leave nobody who can manage access. NOT_FOUND for a policy of another organization. Audited.
         */
        put: operations["updateAccessPolicy"];
        post?: never;
        /**
         * Remove an access policy
         * @description CONFLICT while members still hold it. Audited.
         */
        delete: operations["deleteAccessPolicy"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/access-policies/{policyId}/data-access": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The permission matrix of an access policy
         * @description For members who manage access. NOT_FOUND for a policy of another organization.
         */
        get: operations["getAccessPolicyDataAccess"];
        /**
         * Replace the permission matrix of an access policy
         * @description What is not listed is not allowed. Takes effect at once for everyone who holds the policy, also through a group. VALIDATION_ERROR for an unknown object, field or action. Audited.
         */
        put: operations["replaceAccessPolicyDataAccess"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/application-settings": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The settings each application offers
         * @description Needs application-settings.manage. Every setting of every application the organization has that offers one: its words, the value in force, the default, the range and the version to send when changing it. The settings are declared by the application's solution file; nothing is listed for an application the organization does not have.
         */
        get: operations["listApplicationSettings"];
        /**
         * Choose a value for a setting
         * @description Needs application-settings.manage. Without a version it makes the organization's first choice for the setting (CONFLICT when it already has one); with the version read it changes that choice. The value must be one the setting's kind takes. A change applies from the next question: a review that ends afterwards uses it. Audited by the application and the setting, never the value.
         */
        put: operations["saveApplicationSetting"];
        post?: never;
        /**
         * Take a choice back
         * @description Needs application-settings.manage and the version read. The application's own default applies again.
         */
        delete: operations["resetApplicationSetting"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/applications": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The applications the signed-in member may use, with their navigation
         * @description An application is listed when it names the profile of the member or names no profile. Inside it only what the member may open is listed (Sprint 18): an object or record page entry needs the permission to read the object, a tab entry needs the tab and its custom page to exist; a heading that leads nowhere and an application with nothing left are left out. Items that point to something that no longer exists are left out. Presentation only: every page a link opens is decided again by the server. NOT_FOUND on the platform host.
         */
        get: operations["getMyApplications"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/applications/custom-pages/{customPageApiName}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The script of a custom page the signed-in member may open
         * @description For a member of an application that lists a tab showing the page. The script is the organization's own text, checked against the hash that was published; the platform never runs it. NOT_FOUND for a page that does not exist or that the member may not open (the same answer), SERVICE_UNAVAILABLE (with Retry-After) when the object store cannot give it.
         */
        get: operations["getCustomPageScript"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/approvals/delegations": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Delegations
         * @description The caller's own by default. Name a delegator, or ask for all, only with approvals.manage (FORBIDDEN otherwise).
         */
        get: operations["listApprovalDelegations"];
        put?: never;
        /**
         * Name a delegate for a range of days
         * @description The delegate is asked beside the delegator (the delegator keeps the task) whenever a step becomes active within the range; tasks already assigned are not moved. No chains and none to oneself; the range is at most 366 days, both days count, in the time zone of the delegation. The delegate must be an active member who holds a licence. A member makes one for themselves; approvals.manage is needed for another person. Audited.
         */
        post: operations["createApprovalDelegation"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/approvals/delegations/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * End a delegation
         * @description The delegator, or a member who holds approvals.manage. Tasks the delegate already holds stay. NOT_FOUND for a delegation that does not exist.
         */
        delete: operations["revokeApprovalDelegation"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/approvals/inbox": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The caller's tasks
         * @description Three tabs: TO_APPROVE (open tasks), DELEGATED (open tasks that came through a delegation) and DECIDED (approved, rejected or handed on). Open tasks are oldest first, decided ones newest first; cursor paging. Each task names its record by the title only when the caller can read the record, and says so when they cannot: an approval grants no access. Narrow by object and process.
         */
        get: operations["listApprovalTasks"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/approvals/inbox/summary": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * How many tasks wait for the caller, and whether to show the link
         * @description For the header: the number of open tasks and whether the member has anything to do with approvals (the plan has the feature, or they were asked or submitted something).
         */
        get: operations["getApprovalInboxSummary"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/approvals/instances": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Approval requests the caller may see
         * @description Newest first, cursor paging. A member sees the requests they submitted or were asked to decide; a member who holds approvals.view-all or approvals.manage sees every request for the records they can read. Narrow by status, object, process, record, or attention (requests that nobody can decide right now).
         */
        get: operations["listApprovals"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/approvals/instances/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One approval request
         * @description The steps with the people asked, what the caller may do now, and the history for those who may see it (the submitter, anyone who was asked, and members with approvals.view-all for a record they can read). The history never shows a value of the record. NOT_FOUND for what the caller may not see.
         */
        get: operations["getApproval"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/approvals/instances/{id}/approve": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Approve the caller's task
         * @description Allowed to a person who holds an open task of the active step, whatever their abilities; the task is checked in the transaction, with their standing (an active member who holds the licence their profile needs). On a step that needs any one approver the first approval completes it and the second approver's call is CONCURRENT_MODIFICATION. The comment is text of a person: at most 2000 characters, kept in the history and shown only to those who may see it; it is never logged and never sent in an event or a mail. The version is the one the caller read; a request that changed since is answered CONCURRENT_MODIFICATION and names nothing. NOT_FOUND for what the caller may not see.
         */
        post: operations["approveApproval"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/approvals/instances/{id}/assign": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Ask one more person to decide the active step
         * @description For a member who holds approvals.manage: the way out of a step that nobody can decide (its attention is cleared). The person must be an active member with a licence and hold no task of the step yet. The comment is text of a person: at most 2000 characters, kept in the history and shown only to those who may see it; it is never logged and never sent in an event or a mail. The version is the one the caller read; a request that changed since is answered CONCURRENT_MODIFICATION and names nothing. NOT_FOUND for what the caller may not see.
         */
        post: operations["assignApproval"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/approvals/instances/{id}/cancel": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * End a request as an administrator
         * @description A member who holds approvals.override-lock; FORBIDDEN otherwise. The record is unlocked. This is the only way a request becomes CANCELLED. The comment is text of a person: at most 2000 characters, kept in the history and shown only to those who may see it; it is never logged and never sent in an event or a mail. The version is the one the caller read; a request that changed since is answered CONCURRENT_MODIFICATION and names nothing. NOT_FOUND for what the caller may not see.
         */
        post: operations["cancelApproval"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/approvals/instances/{id}/outcome": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Make the outcome updates again after they were refused
         * @description For a member who holds approvals.manage, when the request ended but a rule refused what the process sets on the record (the request shows the stable reason). It writes the same updates to the record as it is now, so the record version the caller read is sent back; it is refused while a newer request of the record is pending. Audited. The version is the one the caller read; a request that changed since is answered CONCURRENT_MODIFICATION and names nothing. NOT_FOUND for what the caller may not see.
         */
        post: operations["reapplyApprovalOutcome"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/approvals/instances/{id}/reassign": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Hand the caller's task to one other person
         * @description To one person who is an active member with a licence and holds no task of the step yet (so a task never goes back or loops); the submitter is excluded unless the process allows it. Recorded with both names. The comment is text of a person: at most 2000 characters, kept in the history and shown only to those who may see it; it is never logged and never sent in an event or a mail. The version is the one the caller read; a request that changed since is answered CONCURRENT_MODIFICATION and names nothing. NOT_FOUND for what the caller may not see.
         */
        post: operations["reassignApproval"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/approvals/instances/{id}/recall": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Withdraw a request
         * @description The person who submitted it, or a member who holds approvals.override-lock. The record is unlocked and the outcome updates for RECALLED are made in the same transaction. The comment is text of a person: at most 2000 characters, kept in the history and shown only to those who may see it; it is never logged and never sent in an event or a mail. The version is the one the caller read; a request that changed since is answered CONCURRENT_MODIFICATION and names nothing. NOT_FOUND for what the caller may not see.
         */
        post: operations["recallApproval"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/approvals/instances/{id}/reject": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Reject the caller's task
         * @description Ends the step and the request as REJECTED, whatever the completion rule. The comment is required (VALIDATION_ERROR otherwise). The comment is text of a person: at most 2000 characters, kept in the history and shown only to those who may see it; it is never logged and never sent in an event or a mail. The version is the one the caller read; a request that changed since is answered CONCURRENT_MODIFICATION and names nothing. NOT_FOUND for what the caller may not see.
         */
        post: operations["rejectApproval"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/approvals/people": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * People who can be asked to decide
         * @description Active members who hold the licence their profile needs, found by a part of their name, at most 50 at a time; the text must match, so the list of members cannot be read page by page. For the pickers of a reassignment, a delegation and an approver rule. Names and identifiers only.
         */
        get: operations["searchApprovalPeople"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/audit-events": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The audit events of the organization
         * @description Newest first, one page at a time, with filters for time, person, kind and target. For members who may view the audit trail. NOT_FOUND on the platform host, FORBIDDEN without the ability, VALIDATION_ERROR for a filter that is malformed.
         */
        get: operations["listAuditEvents"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/auth/csrf": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Receive the forgery-protection cookie
         * @description Answers 204 and sets the XSRF-TOKEN cookie. A browser page reads that cookie and sends its value in the X-XSRF-TOKEN header with every state-changing request, which the server compares with the cookie.
         */
        get: operations["getCsrfToken"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/auth/invitations/accept": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Accept an invitation as a signed-in person
         * @description For a person who already has an account and is signed in as the invited address. Creates the membership and answers the organization. Anybody else, and any unusable link, gets the same VALIDATION_ERROR on the field token, and the link stays usable for the right person.
         */
        post: operations["acceptInvitation"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/auth/invitations/accept-new": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Accept an invitation by choosing a name and a password
         * @description Public: the token from the mailed link is the proof. Creates the account and the membership. Answers the organization to sign in at. An unusable link, or an address that has an account by now, is a VALIDATION_ERROR on the field token; a password that breaks the policy is one on password and leaves the link usable.
         */
        post: operations["acceptInvitationAsNewPerson"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/auth/invitations/preview": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Read what an invitation link is for
         * @description Public: the token from the mailed link is the proof. Answers the organization's name, the invited address and whether that address already has an account (which decides whether the person chooses a password or signs in). A link that is unknown, used, replaced, revoked or expired is a VALIDATION_ERROR on the field token, always with the same message.
         */
        post: operations["previewInvitation"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/auth/me": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Who the caller is
         * @description The signed-in user. 401 UNAUTHENTICATED without a valid token. Says nothing about what the user may do in an organization: permissions are decided elsewhere, per organization. On the platform host it also lists the platform roles, for presentation only.
         */
        get: operations["getCurrentUser"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/auth/password": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Change the password of the signed-in user
         * @description Needs the current password and a new one that meets the password policy. Ends every session of the user, including this one: sign in again afterwards.
         */
        post: operations["changePassword"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/auth/password/forgot": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Ask for a password-reset link
         * @description Always answers 202 with the same text, whether or not the address has an account: if it has an active one, an e-mail with a link follows. Only on the platform host. A locked account can be reset. Too many requests answer 429 RATE_LIMITED.
         */
        post: operations["requestPasswordReset"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/auth/password/reset": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Set a new password with the token from the e-mailed link
         * @description Answers 204 and ends every session of the user, on every device; the person signs in again. A link that is unknown, used, replaced or expired is a VALIDATION_ERROR on the field token. A password that breaks the policy is a VALIDATION_ERROR on the field newPassword and leaves the link usable.
         */
        post: operations["completePasswordReset"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/auth/refresh": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Replace the session tokens
         * @description Uses the refresh cookie. Answers 204 with new cookies, or 401 UNAUTHENTICATED with the cookies removed when the refresh token is unknown, expired, revoked or was already used.
         */
        post: operations["refreshSession"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/auth/sign-in": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Check an email address and a password
         * @description On success answers 204 and sets the short-lived login cookie; the browser then continues with the sign-in page navigation (/api/v1/auth/start) to receive its session cookies. Every kind of failure (unknown address, wrong password, locked, disabled, not yet verified) answers the same 401 UNAUTHENTICATED; too many attempts answer 429 RATE_LIMITED.
         */
        post: operations["signIn"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/auth/sign-out": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * End the current sign-in
         * @description Revokes the tokens the browser presents and removes the cookies. Always answers 204: signing out when not signed in is not an error.
         */
        post: operations["signOut"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/auth/sign-out-all": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * End every sign-in of the user
         * @description Revokes every session and token of the signed-in user, on every device and instance, at once.
         */
        post: operations["signOutEverywhere"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/auth/sign-up": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Start a sign-up with an e-mail address
         * @description Always answers 202 with the same text, whether or not the address already has an account: if it may sign up, an e-mail with a link follows. Only on the platform host. Asking again is the way to have the e-mail sent again; a newer link replaces the older one. Too many requests answer 429 RATE_LIMITED.
         */
        post: operations["requestSignUp"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/auth/sign-up/complete": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Create the account with the token from the e-mailed link
         * @description Answers 204 when the account was created; the person then signs in. A link that is unknown, used, replaced or expired is a VALIDATION_ERROR on the field token, always with the same message. A password that breaks the policy is a VALIDATION_ERROR on the field password and leaves the link usable.
         */
        post: operations["completeSignUp"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/auth/switch": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Ask to continue in another of your organizations
         * @description Answers the destination host and a one-time proof, valid for a minute. The browser opens the destination's switch page with the proof after the #. An organization that does not exist and one the caller does not belong to give the same NOT_FOUND.
         */
        post: operations["switchOrganization"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/auth/switch/complete": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Continue in this organization with the one-time proof
         * @description Public, on an organization host: the proof from the previous host is the credential. On success answers 204 and sets the short-lived login cookie; the browser then continues with the sign-in navigation (/api/v1/auth/start). A proof that is unknown, used, expired, made for another organization, or whose person is not a member here is a VALIDATION_ERROR on the field token, always with the same message.
         */
        post: operations["completeSwitch"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/authorised-applications": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The applications the person has authorised
         * @description For the signed-in member's own session. Name, description, hosts, what was agreed to, when and when last used. Never a token. NOT_FOUND on the platform host, for a request that is unknown, ended, answered or made on another host, and when user applications are switched off.
         */
        get: operations["listAuthorisedApplications"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/authorised-applications/{id}/revoke": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Take an authorisation back
         * @description For the signed-in member's own session, with the forgery token. The consent ends and every access token and refresh token the application holds for the person ends now. Another person's, an ended and an unknown authorisation answer alike. NOT_FOUND on the platform host, for a request that is unknown, ended, answered or made on another host, and when user applications are switched off.
         */
        post: operations["revokeAuthorisedApplication"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/automation/health": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The health of automation in the organization
         * @description Counts of what waits, what retries, what was set aside, which events were given up on, which approvals have nobody to decide them or are overdue, and which mails are stuck, each with the place to look. Counts only: never a value of a record. Needs automation.view. Organization hosts only.
         */
        get: operations["getAutomationHealth"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/change-requests/by-review/{reviewId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One change request by the identifier of the record its approval reviews
         * @description For the choice a step of the approval asks for, which knows the record under review and not the request or its template. NOT_FOUND for a template the caller cannot read, for one that does not exist and on the platform host (all alike), and for a request the caller may not see. A person sees their own requests; a person who may change the template sees all of them.
         */
        get: operations["getChangeRequestByReview"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/change-requests/query": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * The change requests of every template that the caller may see
         * @description One page for the tab of change requests: search (a text matched against the title and the name of the person who asked), an order (date, version or status, with date newest first by default), a narrowing to one template or status, and a cursor. A person sees their own requests, and every request of the templates they may change; they reach a template's requests only while they can read the template, and the platform host and another organization's requests are never in the answer. A page may be short and still have a cursor because requests the caller may not see are skipped; only a missing cursor is the end. A post, because the text does not belong in an address. Nothing typed is logged.
         */
        post: operations["queryChangeRequests"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/change-requests/{requestId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One change request by its identifier
         * @description For a page that was given the request and not its template (the bell, the approval inbox). reviewId names the record whose approval panel decides it. NOT_FOUND for a template the caller cannot read, for one that does not exist and on the platform host (all alike), and for a request the caller may not see. A person sees their own requests; a person who may change the template sees all of them.
         */
        get: operations["getChangeRequestById"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/connected-apps": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The organization's connected applications
         * @description Needs clients.view. Name, state, scopes, whom each acts as, whether it runs, and when it was last used. Never a secret. NOT_FOUND on the platform host, for an application of another organization, and when connected applications are switched off.
         */
        get: operations["listConnectedApps"];
        put?: never;
        /**
         * Register a connected application
         * @description Needs clients.manage and clients.view. The application acts as the member who asks, and that can never be changed. The answer carries the client secret, this once: it is kept only as a hash and cannot be shown again. CONFLICT when the organization has the most applications it may have or the plan lacks the feature. NOT_FOUND on the platform host, for an application of another organization, and when connected applications are switched off.
         */
        post: operations["registerConnectedApp"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/connected-apps/catalogue": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * What a connected application can be given
         * @description Needs clients.view. The scopes with what each allows, the lifetimes a token may have, the address software asks for a token at, a worked request, and the words that explain whom an application acts as. NOT_FOUND on the platform host, for an application of another organization, and when connected applications are switched off.
         */
        get: operations["getConnectedAppCatalogue"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/connected-apps/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One connected application with its secrets
         * @description Needs clients.view. The secrets are described (number, state, when made, when last used, when they end); no answer ever carries one. NOT_FOUND on the platform host, for an application of another organization, and when connected applications are switched off.
         */
        get: operations["getConnectedApp"];
        /**
         * Change what a connected application may do
         * @description Needs clients.manage and clients.view. Carries the version read. The member it acts as cannot be changed. A change that narrows the scopes, the objects or the token life ends the tokens already issued. CONCURRENT_MODIFICATION when the version is not current. NOT_FOUND on the platform host, for an application of another organization, and when connected applications are switched off.
         */
        put: operations["updateConnectedApp"];
        post?: never;
        /**
         * Remove a connected application
         * @description Needs clients.manage and clients.view. Its secrets end and its tokens end now; it cannot be brought back. NOT_FOUND on the platform host, for an application of another organization, and when connected applications are switched off.
         */
        delete: operations["removeConnectedApp"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/connected-apps/{id}/disable": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Switch a connected application off
         * @description Needs clients.manage and clients.view. Its tokens end now and it cannot ask for another until it is switched on. NOT_FOUND on the platform host, for an application of another organization, and when connected applications are switched off.
         */
        post: operations["disableConnectedApp"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/connected-apps/{id}/enable": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Switch a connected application on
         * @description Needs clients.manage and clients.view. Its secrets that still work work again. NOT_FOUND on the platform host, for an application of another organization, and when connected applications are switched off.
         */
        post: operations["enableConnectedApp"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/connected-apps/{id}/secrets/rotate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Make a new secret and end the older ones
         * @description Needs clients.manage and clients.view. The older secrets stop working at once, or after an overlap of up to 24 hours chosen in the request. Tokens already issued live until they end unless the request says to end them now. The answer carries the new secret, this once. CONFLICT when the application would have more secrets at once than it may. NOT_FOUND on the platform host, for an application of another organization, and when connected applications are switched off.
         */
        post: operations["rotateConnectedAppSecret"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/connected-apps/{id}/secrets/{secretId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * End one secret now
         * @description Needs clients.manage and clients.view. The secret stops working at once and the tokens it made end now. Ending a secret that has ended changes nothing. NOT_FOUND on the platform host, for an application of another organization, and when connected applications are switched off.
         */
        delete: operations["revokeConnectedAppSecret"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/credentials": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The organization's credentials
         * @description Needs credentials.view. Names, versions, dates and how many connections use each. Never a value, and never whether a value is valid.
         */
        get: operations["listCredentials"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/credentials/{name}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Add a credential or replace its value
         * @description Needs credentials.view and credentials.manage. The value is in the body and is sealed at once; it is never returned, shown, logged or audited. Writing to a name that exists makes a new version and marks the last test of every connection that uses it as void.
         */
        put: operations["writeCredential"];
        post?: never;
        /**
         * Remove a credential and all its versions
         * @description Needs credentials.view and credentials.manage. Refused while a connection that is switched on uses it.
         */
        delete: operations["removeCredential"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/credentials/{name}/rollback": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Go back to the version before
         * @description Needs credentials.view and credentials.manage. The version before the current one becomes the current value again, as a new version. No one is shown a value.
         */
        post: operations["rollBackCredential"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/data-access/mine": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * What the signed-in member may do with data
         * @description Their effective permissions on objects and fields (profile while licensed, access policies, the access policies of their groups, individual grants), with implied actions written out. Presentation only: every request is decided again by the server. NOT_FOUND on the platform host.
         */
        get: operations["getMyDataAccess"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/data-catalogue": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The objects and fields a permission matrix can be about, and the actions
         * @description Objects arrive with the metadata engine (Sprint 10); until then a deployment lists none. For members who manage access. NOT_FOUND on the platform host, FORBIDDEN without the ability.
         */
        get: operations["getDataCatalogue"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/document-routing": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The rules that route a document to an application
         * @description Needs numbering.manage. Every rule of the organization, the applications a rule can name (only those the organization has whose documents come from Document Management) and the Identification values. A rule names an Identification and, optionally, a Part A (empty means every Part A); the rule of the exact pair wins. A rule decides the application of documents numbered afterwards: it never moves a document that has its number.
         */
        get: operations["listDocumentRouting"];
        /**
         * Make a rule, or change the application of one
         * @description Needs numbering.manage. Without a version it makes the rule of the combination and is refused (CONFLICT) when one exists; with the version read it changes that rule's application. Audited by the application's key only.
         */
        put: operations["saveDocumentRouting"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/document-routing/{ruleId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * Remove a rule
         * @description Needs numbering.manage and the version read. Documents already numbered keep their application. Audited by the application's key only.
         */
        delete: operations["removeDocumentRouting"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/embedded-tokens": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * An access token for the script of a custom page
         * @description For a member of the organization of the host, with their own token. The new token is the member's own, narrowed: it ends with the sign-in it came from, lives a few minutes, works only as a bearer token, and reaches the data interface only (records, files, searches, reading definitions); everything else answers FORBIDDEN. Every call it makes is decided by the member's own permissions. It is shown once and stored only as a hash. A token of this kind cannot ask for another (FORBIDDEN). NOT_FOUND on the platform host; RATE_LIMITED past the hourly allowance. Audited.
         */
        post: operations["issueEmbeddedToken"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fill-ins": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The fill-ins the caller may see, newest first
         * @description One page, without the cells (a list never reads them), paged by the key of the last one seen and never by an offset, so a page is as cheap at the thousandth as at the first. The page is read through the record store, so a caller sees exactly the fill-ins they may see: their own, and all of them for a caller who may view every fill-in. Filters: templateId and status (DRAFT, SUBMITTED, RETURNED or APPROVED). A fill-in stays in the list after its template is unpublished or retired. size is at most 200 (50 when left out).
         */
        get: operations["listFillIns"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fill-ins/query": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * The fill-ins the caller may see, for a search, a filter and an order
         * @description The same page as the list, for a question a list view holds: search (a name, or the whole word of a status), a filter and up to two sort keys in the closed query model of the record store, and the narrowing to one template or status. A post, because the filter does not belong in an address. The page is read through the record store, so the caller sees exactly the fill-ins they may see. Nothing typed is logged.
         */
        post: operations["queryFillIns"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fill-ins/report": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * The fill-ins of a template version that hold a value in a reportable column
         * @description One condition on one reportable column: EQUALS one value, ONE_OF up to 100 values, or BETWEEN two bounds (either may be left out) for a number or a date. The answer is a page of fill-ins in the form of the list, newest first, without the cells, paged by the key of the last one looked at and never by an offset. A caller sees exactly the fill-ins they see in the list: the same visibility, decided by the same code. Because a caller who sees few of many matches makes the search look through more of them, a page can be short and still carry a nextCursor: only a missing nextCursor means the end. The value travels in the body and is never logged or audited. VALIDATION_ERROR names the field that is wrong, with fixed words. NOT_FOUND for a template the caller cannot see, for one that does not exist and on the platform host (all alike). A template is visible by the rules of every record: the object permission, the private default of a template, and the shares.
         */
        post: operations["reportFillIns"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fill-ins/report/columns": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The columns of a template version that can be reported on
         * @description The columns the author flagged reportable in the version (the version in use when versionNo is left out), in the order of the sheet, with their type and, for a list column, its values. A version still being written or reviewed has none to show. Only to draw the report's choices: the report decides again. NOT_FOUND for a template the caller cannot see, for one that does not exist and on the platform host (all alike). A template is visible by the rules of every record: the object permission, the private default of a template, and the shares.
         */
        get: operations["getFillInReportColumns"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fill-ins/{fillId}/action-plan": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Whether a fill-in needs an Action plan and whether the caller may start it
         * @description needed: the fill-in scored below the limit. canStart: the caller is a plant head of its plant, may fill in, no Action plan was started and the form its document names is ready; the flag only hides a button. actionPlanId: the Action plan, when the caller can read it. NOT_FOUND for a fill-in the caller cannot see. No score and no limit is ever told.
         */
        get: operations["getFillInActionPlan"];
        put?: never;
        /**
         * Start the Action plan of a fill-in that scored below the limit
         * @description For a plant head of the fill-in's plant who may fill in, whether or not the Action plan form was published to them. Starts a fill-in of the form the fill-in's document names, for the same plant and month, pinned to the Revision in use, linked to this fill-in (one Action plan for each, CONFLICT when one exists) and shared read only with the plant's plant heads. Its reviewers are those of this fill-in's plant. NOT_FOUND for a fill-in the caller cannot see, FORBIDDEN without the right to fill in, CONFLICT with fixed words otherwise. Audited by identifiers.
         */
        post: operations["startFillInActionPlan"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fill-ins/{fillId}/submit": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Send the caller's own fill-in
         * @description For the person who started the fill-in (and may read and change its record). When an approval process applies to the fill-in, nothing is changed and the outcome is REVIEW_NEEDED: send it for review through the approval endpoint. When none applies, the cells are checked as they are for a review (every required value, at least one row where the sheet needs it) and the fill-in becomes SUBMITTED for good: read-only, with no review after it, and its status on the record follows. NOT_FOUND for a fill-in the caller cannot see, FORBIDDEN for one they may see but not change, CONFLICT with fixed words for a check that fails (the place is named by identifiers, never by what was typed). Audited by identifiers.
         */
        post: operations["submitFillIn"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/groups": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * List the public groups of the organization
         * @description With their people, nested groups and access policies. For members who manage access. NOT_FOUND on the platform host, FORBIDDEN without the ability.
         */
        get: operations["listGroups"];
        put?: never;
        /**
         * Create a public group
         * @description A named set of people and groups. VALIDATION_ERROR for a name in use. Audited.
         */
        post: operations["createGroup"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/groups/{groupId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Read one public group
         * @description NOT_FOUND for a group of another organization.
         */
        get: operations["getGroup"];
        /**
         * Rename a public group
         * @description VALIDATION_ERROR for a name in use. NOT_FOUND for a group of another organization. Audited.
         */
        put: operations["updateGroup"];
        post?: never;
        /**
         * Remove a public group
         * @description Everyone who held something through the group loses it at once. CONFLICT when that would leave nobody who can manage access. Audited.
         */
        delete: operations["deleteGroup"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/groups/{groupId}/members": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Put a person or another group into a group
         * @description Name exactly one of membershipId and groupId. CONFLICT when the group would contain itself, directly or through other groups, or when the person is not an active member. Audited.
         */
        post: operations["addGroupMember"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/groups/{groupId}/members/groups/{innerGroupId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * Take a nested group out of a group
         * @description Takes effect at once. CONFLICT when that would leave nobody who can manage access. Audited.
         */
        delete: operations["removeGroupGroup"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/groups/{groupId}/members/people/{membershipId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * Take a person out of a group
         * @description Takes effect at once. CONFLICT when that would leave nobody who can manage access. Audited.
         */
        delete: operations["removeGroupPerson"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/groups/{groupId}/policies": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Give an access policy to a group
         * @description Everyone in the group, directly or through nested groups, holds what the policy gives. CONFLICT for a policy that needs a licence (a licence belongs to a person). Audited.
         */
        post: operations["giveGroupPolicy"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/groups/{groupId}/policies/{policyId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * Take an access policy from a group
         * @description Takes effect at once. CONFLICT when that would leave nobody who can manage access. Audited.
         */
        delete: operations["takeGroupPolicy"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/inbound/{inboundId}/{entity}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Receive a signed change from an external system
         * @description Public: no sign-in. The caller proves itself with the headers X-Platform-Timestamp, X-Platform-Nonce and X-Platform-Signature (see the integrations runbook). An unknown connection, a connection that is off, a stale time, a replay and a wrong signature all get the same answer. Raw bytes in, at most the configured size.
         */
        post: operations["receiveChange"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integration-health": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * How the flows of every connection stand
         * @description Needs integrations.view. One entry per connection of the organization.
         */
        get: operations["listIntegrationHealth"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integrations": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The organization's connections
         * @description Needs integrations.view. Never holds a secret: a credential is shown only as its name.
         */
        get: operations["listIntegrations"];
        put?: never;
        /**
         * Make a connection
         * @description Needs integrations.view and integrations.manage. Starts untested. The address, the settings, the events and the scope are checked on the server; nothing typed is logged.
         */
        post: operations["createIntegration"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integrations/connector-types": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The kinds of external system that can be connected
         * @description Needs integrations.view. Each kind describes its own settings, ways of signing in and events; the screens draw their forms from this and hold no list of their own.
         */
        get: operations["listConnectorTypes"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integrations/mapping-catalogue": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * What a mapping can be made of
         * @description Needs integrations.view and mappings.view. The rules, directions, types and conversions the screens draw their choices from.
         */
        get: operations["getMappingCatalogue"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integrations/{name}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One connection
         * @description Needs integrations.view.
         */
        get: operations["getIntegration"];
        /**
         * Change a connection that is switched off
         * @description Needs integrations.view, integrations.manage and the version read. A change of the address, the sign-in or the settings makes the last test void. A connection that is switched on is switched off first.
         */
        put: operations["updateIntegration"];
        post?: never;
        /**
         * Remove a connection that is switched off
         * @description Needs integrations.view and integrations.manage.
         */
        delete: operations["removeIntegration"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integrations/{name}/circuit": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The circuit breaker of a connection
         * @description Needs integrations.view. Where the circuit stands and what the caller may do about it.
         */
        get: operations["getCircuit"];
        put?: never;
        /**
         * Force the circuit open or closed, or back to automatic
         * @description Needs integrations.view and integrations.operate. The action is one the circuit's own answer offers. Forcing it open sends nothing and loses nothing: changes wait in the queue.
         */
        post: operations["actOnCircuit"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integrations/{name}/deliveries": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * What was sent and received
         * @description Needs integrations.view and mappings.view. The newest first, at most 100; the optional state parameter (repeatable) keeps only deliveries in those states. Identifiers, a stable reason and the platform's own sentence for it: never a record value or a payload.
         */
        get: operations["listDeliveries"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integrations/{name}/deliveries/replay": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Send the oldest dead letters again
         * @description Needs integrations.view and integrations.replay. At most the limit (1 to 500, 100 when absent), the oldest first.
         */
        post: operations["replayDeliveries"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integrations/{name}/deliveries/{delivery}/attempts": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The attempts made to send one delivery
         * @description Needs integrations.view and mappings.view. When each attempt began, how long it took, how it ended, a stable reason and a class of status. Never a payload, a header, an address or an identifier of the other system.
         */
        get: operations["listDeliveryAttempts"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integrations/{name}/deliveries/{delivery}/replay": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Send one dead letter again
         * @description Needs integrations.view and integrations.replay. Only a delivery that was set aside: it becomes a new attempt series that reads the record as it is now and never repeats what the link says was done. Two clicks make one.
         */
        post: operations["replayDelivery"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integrations/{name}/disable": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Switch a connection off
         * @description Needs integrations.view and integrations.manage. Takes effect at once: the next question about the connection is answered as for a connection that is off.
         */
        post: operations["disableIntegration"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integrations/{name}/enable": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Switch a tested connection on
         * @description Needs integrations.view, integrations.manage and the version read. Only after a successful test of exactly the current settings.
         */
        post: operations["enableIntegration"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integrations/{name}/health": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * How the flows of one connection stand
         * @description Needs integrations.view. The circuit, the queue by state, the limits and the last signs of life: counts and times only.
         */
        get: operations["getIntegrationHealth"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integrations/{name}/limits": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Set how fast a connection sends
         * @description Needs integrations.view and integrations.operate. A number above the platform's ceiling is refused; an absent one leaves the platform's default in force.
         */
        put: operations["setFlowLimits"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integrations/{name}/mappings": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The mappings of a connection
         * @description Needs integrations.view and mappings.view. One mapping for each object, with its live version, its draft and the versions that were live before.
         */
        get: operations["listMappings"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integrations/{name}/mappings/{object}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The mapping of one object
         * @description Needs integrations.view and mappings.view.
         */
        get: operations["getMapping"];
        /**
         * Save the draft of a mapping
         * @description Needs integrations.view, mappings.view and mappings.manage. Checks the definition against the object as it is now and stores it as the draft; nothing is sent or received until it is published. The first save for an object makes the mapping and names its entity.
         */
        put: operations["saveMappingDraft"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integrations/{name}/mappings/{object}/draft": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * Discard the draft of a mapping
         * @description Needs integrations.view, mappings.view and mappings.manage and the version of the draft read.
         */
        delete: operations["discardMappingDraft"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integrations/{name}/mappings/{object}/dry-run": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Try a definition on a sample
         * @description Needs integrations.view, mappings.view and mappings.manage. The real mapper works on the sample the person typed; nothing is stored, sent, logged or audited.
         */
        post: operations["tryMapping"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integrations/{name}/mappings/{object}/publish": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Make the draft live
         * @description Needs integrations.view, mappings.view and mappings.manage and the version of the draft read. Checked again against the object as it is now and against the scope of the connection. The version that was live ends; events already under way finish under the version they began with.
         */
        post: operations["publishMapping"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integrations/{name}/mappings/{object}/stop": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Stop the live version
         * @description Needs integrations.view, mappings.view and mappings.manage. Nothing is sent or received for the object until a draft is published again.
         */
        post: operations["stopMapping"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integrations/{name}/test": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Call the external system once
         * @description Needs integrations.view and integrations.test. One bounded call outside any transaction; at most one test per connection every few seconds. The answer is a stable reason and the platform's own sentence, never anything the other system said.
         */
        post: operations["testIntegration"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/invitations": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * List the invitations of the organization
         * @description Newest first, with their state: OPEN, EXPIRED, ACCEPTED or REVOKED. For administrators.
         */
        get: operations["listInvitations"];
        put?: never;
        /**
         * Create a new member by inviting an address
         * @description Always answers 202 with the same text, whether or not the address has an account or is already a member: if it can be invited, an e-mail with a link follows. Inviting an address that has an open invitation updates and sends it again. The administrator chooses the profile and role; the person only sets a password. Active=false saves it without sending. Nothing is granted until accepted. For members who may invite. VALIDATION_ERROR for a profile or role of another organization, FORBIDDEN for a profile with abilities the caller lacks, 429 RATE_LIMITED.
         */
        post: operations["inviteMember"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/invitations/{invitationId}/resend": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Send an open invitation again
         * @description A new link replaces the old one and the time starts again. Answers 202 like the invitation. CONFLICT when the invitation is no longer open; NOT_FOUND for an invitation of another organization.
         */
        post: operations["resendInvitation"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/invitations/{invitationId}/revoke": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Withdraw an open invitation
         * @description Its link stops working at once. CONFLICT when the invitation is no longer open; NOT_FOUND for an invitation of another organization.
         */
        post: operations["revokeInvitation"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/licence-types": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The licence types a profile or access policy can use
         * @description The platform's catalogue of licence types, for the setup screens. For members who manage access, invite members or see members. NOT_FOUND on the platform host, FORBIDDEN without one of those abilities.
         */
        get: operations["listLicenceTypes_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/licences": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The licence pools of the organization
         * @description Per licence type: how many licences the organization holds, how many are assigned (for profiles and for licence-bound access policies) and how many are free. For members who manage licences. NOT_FOUND on the platform host.
         */
        get: operations["listLicencePools"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/members": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * List the members of the organization
         * @description With each member's profile, role, access policies and licence. For members who may see members. NOT_FOUND on the platform host, FORBIDDEN without the ability.
         */
        get: operations["listMembers"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/members/{membershipId}/access": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Everything that decides what one member may do
         * @description Their profile, role, access policies, individual grants (with the notes) and the resulting abilities. For members who manage access. NOT_FOUND for a member of another organization.
         */
        get: operations["getMemberAccess"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/members/{membershipId}/data-access": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The permissions on data granted to one member directly
         * @description For members who manage access. NOT_FOUND for a member of another organization.
         */
        get: operations["getMemberDataAccess"];
        /**
         * Replace the permissions on data granted to one member directly
         * @description What is not listed is not granted. VALIDATION_ERROR for an unknown object, field or action; CONFLICT for a member who is not active. Audited.
         */
        put: operations["replaceMemberDataAccess"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/members/{membershipId}/deactivate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Deactivate a member
         * @description The member is signed out of this organization at once, their licences go back to the pool, and they cannot get back in until reactivated; their other organizations are untouched. CONFLICT when already deactivated or when this is the last member who can manage access. NOT_FOUND for a member of another organization.
         */
        post: operations["deactivateMember"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/members/{membershipId}/grants": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Give one member one ability directly
         * @description With an optional short note why, shown only to members who manage access. VALIDATION_ERROR for an unknown ability. Audited.
         */
        post: operations["grantMemberAbility"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/members/{membershipId}/grants/{ability}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * Take a directly given ability back
         * @description Nothing happens when the member does not hold it. CONFLICT when the change would leave nobody who can manage access.
         */
        delete: operations["revokeMemberAbility"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/members/{membershipId}/licence": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Give a member the licence their profile needs
         * @description For a member who has none (for example one who joined when none was free). CONFLICT when none is free of that type, the member is not active or has no profile; two administrators asking for the last free licence have one winner. A licence counts assignments only: it grants no permission.
         */
        put: operations["giveMemberLicence"];
        post?: never;
        /**
         * Take a member licence back
         * @description The licence for their profile returns to the pool and the profile gives no abilities until one is held again. Nothing happens when the member holds none. CONFLICT when the change would leave nobody who can manage access.
         */
        delete: operations["releaseMemberLicence"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/members/{membershipId}/policies": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Give a member an access policy
         * @description A policy that needs a licence uses one from the pool: CONFLICT when none is free, two administrators asking for the last one have one winner. For members who manage access; audited.
         */
        post: operations["assignMemberPolicy"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/members/{membershipId}/policies/{policyId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * Take an access policy from a member
         * @description Its licence goes back to the pool. Nothing happens when the member does not hold it. CONFLICT when the change would leave nobody who can manage access.
         */
        delete: operations["unassignMemberPolicy"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/members/{membershipId}/profile": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Give a member a profile
         * @description The member then holds a licence of the profile's type, taken from the pool (the one they held for the old profile goes back). CONFLICT when none is free, the member is not active, or the change would leave nobody who can manage access. For members who manage access; audited.
         */
        put: operations["setMemberProfile"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/members/{membershipId}/reactivate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Reactivate a deactivated member
         * @description The person can sign in again with the organization's default profile and nothing else (what they held ended with their membership), and a licence if one is free; sessions that ended do not come back. CONFLICT when the member is not deactivated.
         */
        post: operations["reactivateMember"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/members/{membershipId}/role": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Place a member in the role hierarchy, or take them out of it
         * @description A role decides which records the member may see once records exist; it gives no ability. For members who manage access; audited.
         */
        put: operations["setMemberRole"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/applications": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The applications of the organization, as defined
         * @description For members who may view objects and fields: the whole definition, including the profiles that see each application. A member's own menu is GET /api/v1/applications.
         */
        get: operations["listApplicationDefinitions"];
        put?: never;
        /**
         * Add an application
         * @description Live at once, as a release of one change. The definition is checked against the schema of the same name in components.schemas of this document; VALIDATION_ERROR names every place that is wrong, for example definition.sections[1].fields[0].behaviour. A navigation item opens an object, a record page or a path inside the organization, never an arbitrary address. CONFLICT when an object or record page it opens does not exist, or at the limit. Audited.
         */
        post: operations["createApplication"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/applications/{applicationApiName}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One application, as defined
         * @description NOT_FOUND for an application the organization does not have.
         */
        get: operations["getApplicationDefinition"];
        /**
         * Change an application
         * @description Live at once, as a release of one change. The API name never changes. The definition is checked against the schema of the same name in components.schemas of this document; VALIDATION_ERROR names every place that is wrong, for example definition.sections[1].fields[0].behaviour. CONCURRENT_MODIFICATION when someone changed it since it was read. Audited.
         */
        put: operations["updateApplication"];
        post?: never;
        /**
         * Remove an application
         * @description Live at once, as a release of one change. NOT_FOUND for an application the organization does not have. Audited.
         */
        delete: operations["deleteApplication"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/approvals": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The approval processes of the organization
         * @description For members who may view approvals. Name an object to list only its processes. NOT_FOUND for an object the organization does not have.
         */
        get: operations["listApprovalProcesses"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/approvals/catalogue": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * What an approval process can be made of
         * @description The kinds of approver rule with what each one's value names, the completion rules, the outcomes, the states of a request and of a step, and the limits the platform enforces. The screens build their forms and filters from this and hold no list of their own. For members who may view approvals.
         */
        get: operations["getApprovalCatalogue"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/approvals/choices": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The profiles, roles and public groups an approver rule can name
         * @description For the builder of approval processes. Needs approvals.manage.
         */
        get: operations["getApprovalChoices"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/approvals/{objectApiName}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Add an approval process to an object
         * @description Live at once, as a release of one change. The name is turned into the permanent API name with the ending __c. The entry criteria are in the expression language (true or false, they may use TODAY() and NOW()); the steps name who is asked by closed kinds of rule; the outcomes set fields of the record to literals. The request is checked here (a VALIDATION_ERROR names every place); whether the fields it names exist is checked after the change and a CONFLICT names what is wrong. A request that is already pending keeps the definition it started under. CONFLICT for an object whose records belong to the platform, at the limit, when the plan has no approvals, or when the result would break a dependency. Audited by name and counts, never by the text.
         */
        post: operations["createApprovalProcess"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/approvals/{objectApiName}/check": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Try entry criteria on sample values, and the steps and outcomes on the object
         * @description Answers what would happen to a record with these values: RUNS (the criteria are true, or there are none), SKIPPED (false or no value: the record could not be submitted) or ERROR with the place when the evaluation itself fails. Criteria that are not valid are a VALIDATION_ERROR naming the place. There are no records yet, so the values are typed as text for the type of each field. Name steps and outcomes to learn, by place, which fields they name do not exist or cannot be used and which literals do not fit. Nothing is stored and nothing is logged. Needs approvals.manage. Who would be asked for a real record is another question: see resolve.
         */
        post: operations["checkApprovalProcess"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/approvals/{objectApiName}/resolve": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Who would each step ask for a record?
         * @description Works out, for a record the caller can read, the people each of the given steps would ask, the people left out and why (inactive, unlicensed, the submitter), and whether the fallback approver would be used or nobody could be asked. The very resolution a real request uses; nothing is stored, locked or sent. Needs approvals.manage.
         */
        post: operations["resolveApprovalProcess"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/approvals/{objectApiName}/{processApiName}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One approval process
         * @description NOT_FOUND for a process the object does not have.
         */
        get: operations["getApprovalProcess"];
        /**
         * Change an approval process
         * @description Live at once, as a release of one change. The API name and the object never change. A change of the entry criteria, the steps, the outcomes, the fallback or the self-approval rule makes a new version of the definition; requests already pending keep the version they started under. The entry criteria are in the expression language (true or false, they may use TODAY() and NOW()); the steps name who is asked by closed kinds of rule; the outcomes set fields of the record to literals. The request is checked here (a VALIDATION_ERROR names every place); whether the fields it names exist is checked after the change and a CONFLICT names what is wrong. A request that is already pending keeps the definition it started under. CONCURRENT_MODIFICATION when someone changed it since it was read.
         */
        put: operations["updateApprovalProcess"];
        post?: never;
        /**
         * Remove an approval process
         * @description Live at once, as a release of one change. CONFLICT while the process has a request waiting for a decision: switch it off and remove it when they have ended. The undo of the release makes it again, as a new process.
         */
        delete: operations["deleteApprovalProcess"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/approvals/{objectApiName}/{processApiName}/activation": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Switch an approval process on or off
         * @description Live at once, as a release of one change, and without a new version of the definition. A process that is switched off starts no new request; requests already pending finish and keep their lock. CONFLICT when the plan has no approvals and the process is being switched on. CONCURRENT_MODIFICATION when someone changed it since it was read.
         */
        post: operations["activateApprovalProcess"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/change-sets": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The change sets of the organization
         * @description Open drafts first, then published and discarded ones. For members who may view objects and fields. NOT_FOUND on the platform host.
         */
        get: operations["listChangeSets"];
        put?: never;
        /**
         * Start a change set
         * @description A named group of intended changes that is published all together or not at all. A draft is invisible to everything that reads the organization's metadata until it is published. VALIDATION_ERROR for a name in use, CONFLICT at the limit of open change sets. Audited.
         */
        post: operations["createChangeSet"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/change-sets/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One change set with its changes
         * @description NOT_FOUND for a change set the organization does not have.
         */
        get: operations["getChangeSet"];
        put?: never;
        post?: never;
        /**
         * Discard an open change set
         * @description Nothing it holds was ever live. CONFLICT for one that was published or discarded. Audited.
         */
        delete: operations["discardChangeSet"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/change-sets/{id}/changes": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Add a change to an open change set
         * @description The change carries the request the live endpoint takes. It is not applied: nothing is checked beyond its shape until the set is checked or published. VALIDATION_ERROR for a change that does not say what it needs, CONFLICT for a set that is no longer open or full. Audited.
         */
        post: operations["addChange"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/change-sets/{id}/changes/{changeId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * Take a change out of an open change set
         * @description NOT_FOUND for a change the set does not have. Audited.
         */
        delete: operations["removeChange"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/change-sets/{id}/preview": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Show what a change set would make, without keeping anything
         * @description The same check as validate, and in addition the affected objects as they would be after publishing. Needs the ability to view and either to manage or to publish.
         */
        post: operations["previewChangeSet"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/change-sets/{id}/publish": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Publish a change set
         * @description Puts all of it live or none of it, as one release. CONFLICT with every problem (each naming what depends on it) when it cannot be published, or when it is no longer open. Needs the abilities to publish and to view. Audited.
         */
        post: operations["publishChangeSet"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/change-sets/{id}/validate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Check a change set without keeping anything
         * @description Applies the changes by the real rules, checks what depends on what, and rolls everything back. The answer lists every problem (each naming what depends on it) and what would be added, changed or removed. Needs the ability to view and either to manage or to publish.
         */
        post: operations["validateChangeSet"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/custom-page-assets": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Upload the script of a custom page
         * @description The body is the text of the script, as it is (UTF-8, not a form), with the length announced (Content-Length; chunked bodies are refused), at most the limit of the organization (PAYLOAD_TOO_LARGE above it). The answer names the asset: put its identifier, hash and size in the content of a custom page. The same script uploaded twice is one asset (200 instead of 201). The platform stores the text and never runs it. CONFLICT at the most scripts an organization may keep; SERVICE_UNAVAILABLE (with Retry-After) when the object store does not answer, and nothing is stored then. Needs the abilities to manage and to publish metadata. Audited by identifier and size, never by content.
         */
        post: operations["uploadCustomPageScript"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/custom-pages": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The custom pages of the organization, as defined
         * @description For members who may view objects and fields.
         */
        get: operations["listCustomPageDefinitions"];
        put?: never;
        /**
         * Add a custom page
         * @description Live at once, as a release of one change. The definition is checked against the schema of the same name in components.schemas of this document; VALIDATION_ERROR names every place that is wrong, for example definition.sections[1].fields[0].behaviour. The content names the uploaded script (upload it first, see uploadCustomPageScript) with its hash and size; VALIDATION_ERROR when the script is not in this organization or the hash or size is not its own. The reference for the server is stored and never read or run. CONFLICT at the limit. Audited.
         */
        post: operations["createCustomPage"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/custom-pages/{apiName}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One custom page, as defined
         * @description NOT_FOUND for a custom page the organization does not have.
         */
        get: operations["getCustomPageDefinition"];
        /**
         * Change a custom page
         * @description Live at once, as a release of one change. The API name never changes. The definition is checked against the schema of the same name in components.schemas of this document; VALIDATION_ERROR names every place that is wrong, for example definition.sections[1].fields[0].behaviour. CONCURRENT_MODIFICATION when someone changed it since it was read. Audited.
         */
        put: operations["updateCustomPage"];
        post?: never;
        /**
         * Remove a custom page
         * @description Live at once, as a release of one change. CONFLICT, naming what still uses it, when something depends on it. NOT_FOUND for a custom page the organization does not have. Audited.
         */
        delete: operations["deleteCustomPage"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/expressions/check": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Is this expression valid for an object?
         * @description Answers valid or not, and when not, where it is wrong (line and column) and what kind of problem it is; when valid, the type it gives and the fields it uses. A formula may also name the type it must give. Nothing is stored and nothing is logged. Needs metadata.view and either metadata.manage or metadata.publish.
         */
        post: operations["checkExpression"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/expressions/functions": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The functions of the expression language
         * @description The fixed list: no function can be added by an organization. For members who may view objects and fields.
         */
        get: operations["listExpressionFunctions"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/expressions/test": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Try an expression that is not stored yet on sample values
         * @description Answers what a formula would give (VALUE) or what a rule would do (REJECTED or PASSED), or ERROR with the place when the evaluation itself fails. There are no records yet, so the values are typed as text for the type of each field. Nothing is stored and nothing is logged. Needs metadata.view and either metadata.manage or metadata.publish.
         */
        post: operations["testExpression"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/field-types": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The field types an organization can choose from
         * @description With the settings each type takes and the constraints it allows. For members who may view objects and fields. NOT_FOUND on the platform host, FORBIDDEN without the ability.
         */
        get: operations["listFieldTypes"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/formula-report": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The stored formulas that do not pass the expression language
         * @description Formulas saved before formulas were checked keep their text and are listed here with the place that is wrong; nothing is removed and they cannot be saved again until fixed. For members who may view objects and fields.
         */
        get: operations["listInvalidStoredFormulas"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/notification-templates": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The text of every kind of notice an administrator may write
         * @description For each kind: the text in use (the platform's own until somebody writes one), the platform's own text to start from, the placeholders the kind allows and the version to send back. For members who may view metadata.
         */
        get: operations["listNotificationTemplates"];
        put?: never;
        /**
         * Write the text of a kind of notice
         * @description Live at once, as a release of one change. The text is plain: at most 80 characters of title on one line and 500 of body, no markup, no link and no address (the platform adds its own link). It may use the placeholders of its kind in braces; each stands for a label of the organization and never for a value of a record. Audited by kind, never by the text. VALIDATION_ERROR names every place that is wrong, also when the text has been written already for the kind.
         */
        post: operations["createNotificationTemplate"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/notification-templates/check": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Check a text and see it with sample labels
         * @description The real rules answer. Nothing is stored, audited or logged, and no part of the text is repeated in the answer. The preview uses sample labels and never a value of a record. Needs metadata.view and metadata.manage or metadata.publish.
         */
        post: operations["checkNotificationTemplate"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/notification-templates/{kind}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Change the text of a kind of notice
         * @description Live at once, as a release of one change. The text is plain: at most 80 characters of title on one line and 500 of body, no markup, no link and no address (the platform adds its own link). It may use the placeholders of its kind in braces; each stands for a label of the organization and never for a value of a record. Audited by kind, never by the text. CONCURRENT_MODIFICATION when someone changed it since it was read; NOT_FOUND when the platform's own text is in use.
         */
        put: operations["updateNotificationTemplate"];
        post?: never;
        /**
         * Go back to the platform's own text
         * @description Live at once, as a release of one change. Notices already created are not rewritten: their words are built when they are read, so they show the platform's text from now on. The undo of the release writes the text again.
         */
        delete: operations["resetNotificationTemplate"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The objects of the organization
         * @description The standard objects of the platform and the organization's own, with how many fields each has. For members who may view objects and fields. NOT_FOUND on the platform host, FORBIDDEN without the ability.
         */
        get: operations["listObjects"];
        put?: never;
        /**
         * Create a custom object
         * @description The name is turned into the permanent API name with the ending __c. VALIDATION_ERROR for a name in use or not allowed, CONFLICT at the limit of objects. Audited.
         */
        post: operations["createObject"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One object with all its fields
         * @description System fields first, then the standard ones, then the organization's own. NOT_FOUND for an object the organization does not have.
         */
        get: operations["getObject"];
        /**
         * Change the labels of a custom object
         * @description The API name never changes. FORBIDDEN for an object the platform defines, CONCURRENT_MODIFICATION when someone changed it since it was read. Audited.
         */
        put: operations["updateObject"];
        post?: never;
        /**
         * Remove a custom object with its fields
         * @description The permissions on the object and its fields end with it. CONFLICT while fields of other objects point to it or it has records. FORBIDDEN for an object the platform defines. Audited.
         */
        delete: operations["deleteObject"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/authorship": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Who made and who last changed each definition of an object
         * @description For the organization's own fields, record types, page layouts, record pages and validation rules, and the object itself when it is the organization's own: the display name of an active member or Platform, and when. A person who is no longer a member has no name. The platform's standard definitions have no entry. NOT_FOUND for an object the organization does not have, FORBIDDEN without the ability metadata.view.
         */
        get: operations["getObjectAuthorship"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/fields": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Add a custom field to an object
         * @description To a custom object, or to a standard object that allows it. The name is turned into the permanent API name with the ending __c. VALIDATION_ERROR lists every problem with the type, its settings and its constraints. Audited.
         */
        post: operations["createField"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/fields/{fieldApiName}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Change a custom field
         * @description The API name, the object and the type never change; a picklist keeps every value it had. FORBIDDEN for a field the platform defines, CONCURRENT_MODIFICATION when someone changed it since it was read. Audited.
         */
        put: operations["updateField"];
        post?: never;
        /**
         * Remove a custom field
         * @description The permissions on the field end with it. FORBIDDEN for a field the platform defines. Audited.
         */
        delete: operations["deleteField"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/fields/{fieldApiName}/test": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Try a formula field on sample values
         * @description Answers what the formula would give for a record with these values (VALUE), or ERROR with the place. VALIDATION_ERROR when the field is not a formula. Nothing is stored and nothing is logged. Needs metadata.view and either metadata.manage or metadata.publish.
         */
        post: operations["testFormulaField"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/fields/{fieldApiName}/values": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Add a value to a picklist the organization owns the list of
         * @description From the form where a record is written: adds one value, and for a dependent picklist the values of the other field it goes with. It only adds; a value that exists is never renamed, switched off or removed this way, and adding what is there already changes nothing. Needs the ability to add values to picklists, and the member must be allowed to edit the field. NOT_FOUND for a field that is not such a picklist or one the member cannot read, FORBIDDEN without the ability or the right to edit the field, VALIDATION_ERROR for a value the rules refuse. Audited by counts.
         */
        post: operations["addFieldValue"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/layout-assignments": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The layout assignments of an object
         * @description The default layout of the object and the layouts chosen for profiles, with or without a record type. A profile that no longer exists has no name here and is ignored when a layout is chosen. NOT_FOUND for an object the organization does not have.
         */
        get: operations["listLayoutAssignments"];
        put?: never;
        /**
         * Choose a layout for a profile (and a record type), or the default layout of the object
         * @description Live at once, as a release of one change. With no profile it is the default layout of the object. A record type needs a profile: a layout for a record type alone is set on the record type. CONFLICT when the layout or record type does not exist. Audited.
         */
        post: operations["createLayoutAssignment"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/layout-assignments/{key}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One layout assignment
         * @description The key is default, the identifier of the profile, or the identifier of the profile, a tilde and the API name of the record type. NOT_FOUND for an assignment the object does not have.
         */
        get: operations["getLayoutAssignment"];
        /**
         * Point a layout assignment at another layout
         * @description The key is default, the identifier of the profile, or the identifier of the profile, a tilde and the API name of the record type. Live at once, as a release of one change. CONCURRENT_MODIFICATION when someone changed it since it was read. Audited.
         */
        put: operations["updateLayoutAssignment"];
        post?: never;
        /**
         * Remove a layout assignment
         * @description The key is default, the identifier of the profile, or the identifier of the profile, a tilde and the API name of the record type. Live at once, as a release of one change. Audited.
         */
        delete: operations["deleteLayoutAssignment"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/layout-resolution": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Which layout an object uses for a profile and a record type
         * @description The first rule of this order that applies: the profile together with the record type, the record type alone (the layout of the record type), the profile alone, the default layout of the object. The answer names the rule; NONE when the object has no layout.
         */
        get: operations["resolveLayout"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/layouts": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The page layouts of an object
         * @description For members who may view objects and fields. NOT_FOUND for an object the organization does not have.
         */
        get: operations["listLayouts"];
        put?: never;
        /**
         * Add a page layout to an object
         * @description Live at once, as a release of one change. The name is turned into the permanent API name with the ending __c. The definition is checked against the schema of the same name in components.schemas of this document; VALIDATION_ERROR names every place that is wrong, for example definition.sections[1].fields[0].behaviour. CONFLICT for an object whose records belong to the platform, at the limit, or when the result would break a dependency (a required field the layout does not show). Audited.
         */
        post: operations["createLayout"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/layouts/{layoutApiName}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One page layout
         * @description NOT_FOUND for a layout the object does not have.
         */
        get: operations["getLayout"];
        /**
         * Change a page layout
         * @description Live at once, as a release of one change. The API name and the object never change. The definition is checked against the schema of the same name in components.schemas of this document; VALIDATION_ERROR names every place that is wrong, for example definition.sections[1].fields[0].behaviour. CONCURRENT_MODIFICATION when someone changed it since it was read. Audited.
         */
        put: operations["updateLayout"];
        post?: never;
        /**
         * Remove a page layout
         * @description Live at once, as a release of one change. CONFLICT, naming what still uses it, when a record type, record page or assignment depends on it. Audited.
         */
        delete: operations["deleteLayout"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/record-page-assignments": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The record page assignments of an object
         * @description The default record page of the object and the record pages chosen for profiles and record types. A profile that no longer exists has no name here and is ignored when a record page is chosen. NOT_FOUND for an object the organization does not have.
         */
        get: operations["listRecordPageAssignments"];
        put?: never;
        /**
         * Choose a record page for a profile, a record type, or both, or the default of the object
         * @description Live at once, as a release of one change. With no profile and no record type it is the default record page of the object. CONFLICT when the record page or record type does not exist. Audited.
         */
        post: operations["createRecordPageAssignment"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/record-page-assignments/{key}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One record page assignment
         * @description The key is default, type and a tilde and the API name of a record type for the record-type-alone rule, the identifier of the profile, or the identifier of the profile, a tilde and the API name of the record type. NOT_FOUND for an assignment the object does not have.
         */
        get: operations["getRecordPageAssignment"];
        /**
         * Point a record page assignment at another record page
         * @description The key is default, type and a tilde and the API name of a record type for the record-type-alone rule, the identifier of the profile, or the identifier of the profile, a tilde and the API name of the record type. Live at once, as a release of one change. CONCURRENT_MODIFICATION when someone changed it since it was read. Audited.
         */
        put: operations["updateRecordPageAssignment"];
        post?: never;
        /**
         * Remove a record page assignment
         * @description The key is default, type and a tilde and the API name of a record type for the record-type-alone rule, the identifier of the profile, or the identifier of the profile, a tilde and the API name of the record type. Live at once, as a release of one change. Audited.
         */
        delete: operations["deleteRecordPageAssignment"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/record-page-resolution": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Which record page an object uses for a profile and a record type
         * @description The first rule of this order that applies: the profile together with the record type, the record type alone, the profile alone, the default record page of the object. The answer names the rule; NONE when the object has no record page.
         */
        get: operations["resolveRecordPage"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/record-pages": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The record pages of an object
         * @description For members who may view objects and fields. NOT_FOUND for an object the organization does not have.
         */
        get: operations["listRecordPages"];
        put?: never;
        /**
         * Add a record page to an object
         * @description Live at once, as a release of one change. The definition is checked against the schema of the same name in components.schemas of this document; VALIDATION_ERROR names every place that is wrong, for example definition.sections[1].fields[0].behaviour. Conditions that decide when a component or action is shown are closed data (a field compared with a value, or an ability, combined with all/any to two levels); there is no expression text. CONFLICT when the layout or a field it names does not exist or a related list does not follow a relationship. Audited.
         */
        post: operations["createRecordPage"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/record-pages/{pageApiName}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One record page
         * @description NOT_FOUND for a record page the object does not have.
         */
        get: operations["getRecordPage"];
        /**
         * Change a record page
         * @description Live at once, as a release of one change. The API name and the object never change. The definition is checked against the schema of the same name in components.schemas of this document; VALIDATION_ERROR names every place that is wrong, for example definition.sections[1].fields[0].behaviour. CONCURRENT_MODIFICATION when someone changed it since it was read. Audited.
         */
        put: operations["updateRecordPage"];
        post?: never;
        /**
         * Remove a record page
         * @description Live at once, as a release of one change. CONFLICT, naming the application, when a navigation item opens it. Audited.
         */
        delete: operations["deleteRecordPage"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/record-type-assignments": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Every record type assignment of an object
         * @description A record type with no profile assigned is open to every profile; with at least one it is open only to the profiles named. A profile that no longer exists has no name here; its assignment still restricts the record type until it is removed. NOT_FOUND for an object the organization does not have.
         */
        get: operations["listRecordTypeAssignmentsOfObject"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/record-types": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The record types of an object
         * @description For members who may view objects and fields. NOT_FOUND for an object the organization does not have, on the platform host.
         */
        get: operations["listRecordTypes"];
        put?: never;
        /**
         * Add a record type to an object
         * @description Live at once, as a release of one change. The name is turned into the permanent API name with the ending __c. VALIDATION_ERROR lists every problem with the fields and picklist values named; CONFLICT for an object whose records belong to the platform, at the limit, or when the result would break a dependency. Audited.
         */
        post: operations["createRecordType"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/record-types/{recordTypeApiName}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One record type
         * @description NOT_FOUND for a record type the object does not have.
         */
        get: operations["getRecordType"];
        /**
         * Change a record type
         * @description Live at once, as a release of one change. The API name and the object never change. CONCURRENT_MODIFICATION when someone changed it since it was read. Audited.
         */
        put: operations["updateRecordType"];
        post?: never;
        /**
         * Remove a record type
         * @description Live at once, as a release of one change. NOT_FOUND for a record type the object does not have. Audited.
         */
        delete: operations["deleteRecordType"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/record-types/{recordType}/profiles": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The profiles that may use a record type
         * @description A record type with no profile assigned is open to every profile; with at least one it is open only to the profiles named. An empty list means the record type is open to every profile. NOT_FOUND for an object the organization does not have.
         */
        get: operations["listRecordTypeAssignments"];
        put?: never;
        /**
         * Let a profile use a record type
         * @description A record type with no profile assigned is open to every profile; with at least one it is open only to the profiles named. Live at once, as a release of one change. The first assignment of a record type closes it to every other profile; the record type in the path is the one meant. With defaultForProfile the record type becomes the one a new record of the profile gets when it names none, and the profile's previous default of the object loses the mark. CONFLICT when the record type does not exist. VALIDATION_ERROR for a profile that does not exist or a default that is not in use. Audited.
         */
        post: operations["createRecordTypeAssignment"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/record-types/{recordType}/profiles/{profileId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One profile's use of a record type
         * @description NOT_FOUND for an assignment the record type does not have.
         */
        get: operations["getRecordTypeAssignment"];
        /**
         * Make a record type the default of a profile, or take the mark off
         * @description Live at once, as a release of one change. Making it the default takes the mark off the profile's previous default of the object. CONCURRENT_MODIFICATION when someone changed it since it was read. Audited.
         */
        put: operations["updateRecordTypeAssignment"];
        post?: never;
        /**
         * Stop a profile from using a record type
         * @description A record type with no profile assigned is open to every profile; with at least one it is open only to the profiles named. Removing the last assignment of a record type opens it to every profile again. Records that already have the type keep it. Live at once, as a release of one change. Audited.
         */
        delete: operations["deleteRecordTypeAssignment"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/relationships": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The relationships of an object, in both directions
         * @description The objects this one points at (parents), the lists of other objects that point at it (children), and the objects related through a junction object (many-to-many). Read from the lookup and master-detail fields, with what happens to a child when its parent is removed. NOT_FOUND for an object the organization does not have.
         */
        get: operations["getObjectRelationships"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/validation-rules": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The validation rules of an object
         * @description For members who may view objects and fields. NOT_FOUND for an object the organization does not have.
         */
        get: operations["listValidationRules"];
        put?: never;
        /**
         * Add a validation rule to an object
         * @description Live at once, as a release of one change. The name is turned into the permanent API name with the ending __c. The condition is in the expression language and is true when the record must be REJECTED; a blank answer does not reject. It is parsed here (a VALIDATION_ERROR names the place); whether its fields exist and whether it gives true or false is checked after the change, and a CONFLICT names what is wrong. CONFLICT for an object whose records belong to the platform, at the limit, or when the result would break a dependency. Audited by name and counts, never by the text.
         */
        post: operations["createValidationRule"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/validation-rules/{ruleApiName}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One validation rule
         * @description NOT_FOUND for a rule the object does not have.
         */
        get: operations["getValidationRule"];
        /**
         * Change a validation rule
         * @description Live at once, as a release of one change. The API name and the object never change. The condition is in the expression language and is true when the record must be REJECTED; a blank answer does not reject. It is parsed here (a VALIDATION_ERROR names the place); whether its fields exist and whether it gives true or false is checked after the change, and a CONFLICT names what is wrong. CONCURRENT_MODIFICATION when someone changed it since it was read.
         */
        put: operations["updateValidationRule"];
        post?: never;
        /**
         * Remove a validation rule
         * @description Live at once, as a release of one change. The undo of the release makes it again.
         */
        delete: operations["deleteValidationRule"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/objects/{objectApiName}/validation-rules/{ruleApiName}/test": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Try a validation rule on sample values
         * @description Answers what would happen to a record with these values: REJECTED with the message of the rule, PASSED, or ERROR with the place when the evaluation itself fails (for example a division by zero). There are no records yet, so the values are typed as text for the type of each field. Nothing is stored and nothing is logged. Needs metadata.view and either metadata.manage or metadata.publish.
         */
        post: operations["testValidationRule"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/releases": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The history of publications
         * @description Newest first: each release says what it added, changed or removed, whether it was rolled back, and whether it is the latest. For members who may view objects and fields.
         */
        get: operations["listReleases"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/releases/latest/rollback": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Roll back the latest release
         * @description Undoes the latest release as a new release. Only the latest can be rolled back; rolling back a rollback redoes it. CONFLICT with every problem when it cannot be undone. Needs the abilities to publish and to view. Audited.
         */
        post: operations["rollbackLatestRelease"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/releases/latest/rollback-check": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Check what rolling back the latest release would do
         * @description Applies the undo by the real rules and rolls everything back. The answer lists every problem, including records or values that would be lost, and what would be undone.
         */
        post: operations["checkRollback"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/tabs": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The tabs of the organization, as defined
         * @description For members who may view objects and fields.
         */
        get: operations["listTabDefinitions"];
        put?: never;
        /**
         * Add a tab
         * @description Live at once, as a release of one change. The definition is checked against the schema of the same name in components.schemas of this document; VALIDATION_ERROR names every place that is wrong, for example definition.sections[1].fields[0].behaviour. A tab of kind CUSTOM names the custom page it shows. CONFLICT when that page does not exist or at the limit. Audited.
         */
        post: operations["createTab"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/tabs/{apiName}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One tab, as defined
         * @description NOT_FOUND for a tab the organization does not have.
         */
        get: operations["getTabDefinition"];
        /**
         * Change a tab
         * @description Live at once, as a release of one change. The API name never changes. The definition is checked against the schema of the same name in components.schemas of this document; VALIDATION_ERROR names every place that is wrong, for example definition.sections[1].fields[0].behaviour. CONCURRENT_MODIFICATION when someone changed it since it was read. Audited.
         */
        put: operations["updateTab"];
        post?: never;
        /**
         * Remove a tab
         * @description Live at once, as a release of one change. CONFLICT, naming what still uses it, when something depends on it. NOT_FOUND for a tab the organization does not have. Audited.
         */
        delete: operations["deleteTab"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/workflows": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The workflows of the organization
         * @description For members who may view workflows. Name an object to list only its workflows. NOT_FOUND for an object the organization does not have.
         */
        get: operations["listWorkflows"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/workflows/action-types": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * What a workflow can be made of
         * @description The types of action with the settings each takes, the kinds of trigger with the properties each uses, and the limits the platform enforces. The screens build their palette and forms from this and hold no list of their own. For members who may view workflows.
         */
        get: operations["getWorkflowCatalogue"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/workflows/{objectApiName}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Add a workflow to an object
         * @description Live at once, as a release of one change. The name is turned into the permanent API name with the ending __c. The trigger, the condition and the actions are closed data: the condition is in the expression language (true or false, it may use TODAY() and NOW()), and the actions are of the types of this release. The request is checked here (a VALIDATION_ERROR names every place); whether the fields it names exist is checked after the change and a CONFLICT names what is wrong. Executions run after the commit of the record change, never inside it. CONFLICT for an object whose records belong to the platform, at the limit, when the plan has no workflows, or when the result would break a dependency. Audited by name and counts, never by the text.
         */
        post: operations["createWorkflow"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/workflows/{objectApiName}/check": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Try a condition on sample values, and the actions on the object
         * @description Answers what would happen to a record with these values: RUNS (the condition is true, or there is none), SKIPPED (false or no value) or ERROR with the place when the evaluation itself fails. A condition that is not valid is a VALIDATION_ERROR naming the place. There are no records yet, so the values are typed as text for the type of each field. Name actions to learn, by place, which fields they name do not exist or cannot be set, which literals do not fit and which required field of a created record is missing. Nothing is stored and nothing is logged. Needs workflows.manage.
         */
        post: operations["checkWorkflowCondition"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/workflows/{objectApiName}/{workflowApiName}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One workflow
         * @description NOT_FOUND for a workflow the object does not have.
         */
        get: operations["getWorkflow"];
        /**
         * Change a workflow
         * @description Live at once, as a release of one change. The API name and the object never change. A change of the trigger, the condition or the actions makes a new version of the definition; executions already queued keep the version they were created under. The trigger, the condition and the actions are closed data: the condition is in the expression language (true or false, it may use TODAY() and NOW()), and the actions are of the types of this release. The request is checked here (a VALIDATION_ERROR names every place); whether the fields it names exist is checked after the change and a CONFLICT names what is wrong. Executions run after the commit of the record change, never inside it. CONCURRENT_MODIFICATION when someone changed it since it was read.
         */
        put: operations["updateWorkflow"];
        post?: never;
        /**
         * Remove a workflow
         * @description Live at once, as a release of one change. Its queued executions end as CANCELLED with the reason workflow_removed; finished ones stay in the history until the clean-up. The undo of the release makes it again, as a new workflow.
         */
        delete: operations["deleteWorkflow"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/metadata/workflows/{objectApiName}/{workflowApiName}/activation": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Switch a workflow on or off
         * @description Live at once, as a release of one change, and without a new version of the definition. A workflow that is switched off starts no new execution and also stops the queued ones (they end as SKIPPED with the reason workflow_inactive). CONFLICT when the plan has no workflows and the workflow is being switched on. CONCURRENT_MODIFICATION when someone changed it since it was read.
         */
        post: operations["activateWorkflow"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/notification-preferences": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The caller's choices of which notices and mails they want
         * @description One entry per category and channel, with the words to show, whether it is on, and whether the platform fixes it on. A switch the caller never touched is on.
         */
        get: operations["getNotificationPreferences"];
        /**
         * Change some of the caller's choices
         * @description Only the switches named change. A switch the platform fixes on (the account category) is refused with VALIDATION_ERROR naming the place. A switch that is off creates no in-app notice from now on and sends no mail of that category; nothing already made is removed.
         */
        put: operations["updateNotificationPreferences"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/notifications": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The caller's notices
         * @description Newest first, cursor paging. Only the caller's own notices are ever returned. The words are built now from the template of the kind, so a change of text reaches old notices; they hold labels and never a value of a record. The href leads to the inbox or to a record; the page it opens decides what the caller may see. Narrow to the unread ones with unread=true.
         */
        get: operations["listNotifications"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/notifications/read-all": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Mark all of the caller's notices read
         * @description Only the caller's own.
         */
        post: operations["markAllNotificationsRead"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/notifications/summary": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * How many notices the caller has not read
         * @description For the bell in the header: one count, cheap to ask on focus.
         */
        get: operations["getNotificationSummary"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/notifications/{id}/open": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Read a notice and resolve its readable record
         * @description Only the caller's own notice. A missing or unsupported target stays on the notices list with fixed words. Target access is checked through the ordinary record read gate.
         */
        post: operations["openNotification"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/notifications/{id}/read": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Mark one of the caller's notices read
         * @description NOT_FOUND for a notice that is not the caller's, exactly like one that does not exist. Marking a read notice again changes nothing.
         */
        post: operations["markNotificationRead"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/numbering": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The organization's numbering settings
         * @description Needs numbering.manage. Lists shipped and organization formats and switched-off categories.
         */
        get: operations["listNumberingSettings"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/numbering/{seriesKey}/counter": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Raise a pair's next count
         * @description Needs numbering.manage. Uses the current effective format; never lowers a counter. Serialized against allocations and format changes. Numbers already given are unchanged.
         */
        post: operations["advanceNumberingCounter"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/numbering/{seriesKey}/counters": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The combinations that already have a counter
         * @description Needs numbering.manage. One page of the counters of a series in the order of the combinations, with the next count of each. Read only; counters only, no record. Pass the returned cursor for the next page.
         */
        get: operations["listNumberingCounters"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/numbering/{seriesKey}/formats": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Save a number format for this organization
         * @description Needs numbering.manage and the version read. Changes future numbers only; never resets a counter. The closed format is checked on the server. Audited by series, setting and count.
         */
        put: operations["saveNumberingFormat"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/numbering/{seriesKey}/formats/reset": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Go back to the platform's format
         * @description Needs numbering.manage and the version read. Ends this organization's override of one setting; future numbers use the platform's format again. Counters and numbers given are unchanged.
         */
        post: operations["resetNumberingFormat"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/numbering/{seriesKey}/preview": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Preview a number without reserving it
         * @description Needs numbering.manage. A candidate format is optional; without one, uses the current effective format. Reads the count without advancing it. No format, code or number is logged.
         */
        post: operations["previewNumbering"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/oauth-requests/decide": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Allow or deny an application
         * @description For the signed-in member's own session, with the forgery token. Allow records the consent and answers the address to send the person to, with the one-time code; Deny answers the address with access_denied. The first answer wins. NOT_FOUND on the platform host, for a request that is unknown, ended, answered or made on another host, and when user applications are switched off. CONFLICT when the code could not be made.
         */
        post: operations["decideAuthorizationRequest"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/oauth-requests/read": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * What an application is asking of the person
         * @description For the signed-in member's own session. The application's name and description, the host the person will be sent back to, and what is asked in plain words, all from the server's own record of the request. NOT_FOUND on the platform host, for a request that is unknown, ended, answered or made on another host, and when user applications are switched off.
         */
        post: operations["readAuthorizationRequest"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/form": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Describe an object for the signed-in member: fields, record types, layout, permissions
         * @description What a screen needs to draw the list, the create form and the edit form of the object for this member, in one answer. Only the fields the member may read are described (the others are absent, not masked), restricted to what the record type offers, with what they may type, the comparisons a filter accepts and whether a list can be ordered by each. The layout is the object's page layout for the member's profile and the record type, reduced to what they see, or one the platform makes when the object has none. recordType describes the object for one of the record types the member may use (VALIDATION_ERROR at recordType for any other, answered like a type that does not exist); without it, recordId (the record being edited) decides by the type that record holds, and without both the member's default type does. layout names the page layout to draw (a record page names one); a name that is not a layout of the object is ignored and the member's own resolution decides. Presentation only: every request that follows is decided again. NOT_FOUND for an object that does not exist, that a platform module owns or that the caller may not read (all three answer alike). Also NOT_FOUND for a record they cannot reach. Organization hosts only.
         */
        get: operations["getObjectForm"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/formula-recalculation": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Whether the stored formula results of an object are current
         * @description Editing a formula leaves the results stored in existing records as they were; a background pass rewrites the ones that differ, without a new version and without an audit record per record (one audit record per pass, with counts). The state says whether the results belong to the formulas as they are now (CURRENT) or not (NEEDED, PENDING, RUNNING, CLOSING), the progress of the pass in flight and the counts of the last one. While the results are not current a filter or an order on a formula field is refused. There is no screen for this yet. Needs the ability to view metadata. Organization hosts only. NOT_FOUND for an object that does not exist, that a platform module owns (a user, a profile ...) or that the caller may not read: all three answer alike.
         */
        get: operations["getFormulaRecalculation"];
        put?: never;
        /**
         * Start the recalculation of the stored formula results of an object
         * @description Starts a pass over the live records of the object even when the results are believed to be current, for example after records were changed by a path that does not calculate formulas. A pass that is already waiting or running does the work: asking again changes nothing. The answer is the state (the pass runs in the background, in batches). CONFLICT for an object without formulas. There is no screen for this yet. Needs the ability to publish metadata. Organization hosts only. NOT_FOUND for an object that does not exist, that a platform module owns (a user, a profile ...) or that the caller may not read: all three answer alike.
         */
        post: operations["startFormulaRecalculation"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/imports": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The caller's latest imports into an object
         * @description Newest first, at most twenty. NOT_FOUND for an object that does not exist, that a platform module owns or that the caller may not read, and for an import that is not the caller's. FORBIDDEN for a caller who may read the object but not create records in it.
         */
        get: operations["listImports"];
        put?: never;
        /**
         * Start a CSV import into an object
         * @description Checks the mapping against the object at once (VALIDATION_ERROR lists every problem). The import waits for its file: send it with the next request. Every row of the file will be written by the same steps as a record written through the API, as the caller, with the caller's permissions: a field the caller may not write, a formula or an auto-number cannot be mapped. CREATE makes a record for every row; UPSERT finds the record by the value of a field flagged as an external identifier (one indexed read) and updates it, or makes it. A link can be written as the other record's identifier or, with a mapping such as 'field:externalIdField', as its external identifier. An empty cell leaves a field as it is. A dry run checks every row by the real write and saves nothing. CONFLICT at the most imports an organization can run at once. NOT_FOUND for an object that does not exist, that a platform module owns or that the caller may not read, and for an import that is not the caller's. FORBIDDEN for a caller who may read the object but not create records in it.
         */
        post: operations["startImport"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/imports/{importId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * How far an import has got
         * @description The state, the rows read, made, changed and refused, and why it stopped when it failed. NOT_FOUND for an object that does not exist, that a platform module owns or that the caller may not read, and for an import that is not the caller's. FORBIDDEN for a caller who may read the object but not create records in it.
         */
        get: operations["getImport"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/imports/{importId}/cancel": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Stop an import
         * @description The import stops at the end of the batch it is in; what it already wrote stays (there is no undo). CONFLICT when it is not waiting or running. Audited. NOT_FOUND for an object that does not exist, that a platform module owns or that the caller may not read, and for an import that is not the caller's. FORBIDDEN for a caller who may read the object but not create records in it.
         */
        post: operations["cancelImport"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/imports/{importId}/errors": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The report of the rows of an import that failed
         * @description A CSV file: the number of the row (data rows, from 1), the reason, and the row as the file had it, so it can be corrected and sent again. A reason is a message of the write steps and never repeats a value. Removed some days after the import ended. NOT_FOUND when there is no report. NOT_FOUND for an object that does not exist, that a platform module owns or that the caller may not read, and for an import that is not the caller's. FORBIDDEN for a caller who may read the object but not create records in it.
         */
        get: operations["downloadImportErrors"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/imports/{importId}/file": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Send the file of an import
         * @description The body is the CSV file as it is (UTF-8, the delimiter chosen when the import was started, a header row first, values that hold the delimiter or a line break in double quotes), with its length announced (chunked bodies are refused), at most 20 MiB and 100,000 rows. A file that is not text is refused. CONFLICT when the file was already sent or when another import of the object is waiting or running. The import is queued and runs in the background; watch it with the import endpoint. SERVICE_UNAVAILABLE (503) when the object store does not answer. NOT_FOUND for an object that does not exist, that a platform module owns or that the caller may not read, and for an import that is not the caller's. FORBIDDEN for a caller who may read the object but not create records in it.
         */
        put: operations["sendImportFile"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/index-status": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Where the indexed fields of an object stand
         * @description For each field flagged as indexed (and each field whose index is being removed): waiting, filling with the number of records done, complete, or clearing. Queries use a field's index only when it is complete. Also, for each unique field and each junction: waiting for the copy of the field to be complete, enforcing (existing records are being checked in; new values are refused already), conflict (two existing records hold the same value: the count is given and the check resumes when the data is fixed) or enforced. Needs the ability to view metadata. Organization hosts only. NOT_FOUND for an object that does not exist, that a platform module owns (a user, a profile ...) or that the caller may not read: all three answer alike.
         */
        get: operations["getObjectIndexStatus"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/lookups/{fieldApiName}/labels": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * The names of the records a link field points to
         * @description For the identifiers a list or a form holds in a lookup or master-detail field (at most 100). Each record is named by the field that names a record of the target object for the caller (the first searchable text field, else the first required one, else the auto-number); a person is named by their display name while their membership is active. An identifier that is missing from the answer names a record the caller may not read, one that does not exist, one in the recycle bin, or a person who is no longer a member, and the answer does not say which. The target is judged by the caller's own permissions and record-level security. A POST only because the identifiers travel in the body. VALIDATION_ERROR for a value that is not an identifier. NOT_FOUND for an object that does not exist, that a platform module owns or that the caller may not read, and for a field that is not a link of the object or that the caller may not read (all answer alike).
         */
        post: operations["getLookupLabels"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/lookups/{fieldApiName}/options": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * The records a link field could point to, for a picker
         * @description Records of the target object the caller may read whose name contains the text, a few at a time (at most 25, 10 by default): a search over the searchable fields when the target has some, otherwise a match on the name field. Without text the first records in name order. People are offered while their membership is active. Nothing here lists a directory: the text must match. A POST only because the text travels in the body, never in the address, where every proxy on the way would log it. The write that follows is judged again (a link is accepted only to a record the caller can read). NOT_FOUND for an object that does not exist, that a platform module owns or that the caller may not read, and for a field that is not a link of the object or that the caller may not read (all answer alike).
         */
        post: operations["getLookupOptions"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/record-page": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The record page of an object, resolved for the signed-in member
         * @description The header, the tabs and the actions, each already filtered to what the caller may reach; a block or an action the caller may not use is left out, never shown as refused. With no recordType and no recordId the object's own default rule decides; with a recordId its own record type is used unless recordType overrides it. NOT_FOUND for an object the caller may not read or that does not exist, or a record they cannot reach.
         */
        get: operations["getRecordPage_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/records": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The live records of an object, in identifier order
         * @description One page at a time by the cursor of the previous page. For a filter, an order or links use the query endpoint. Only the records the caller may reach are listed: the ones they own, the ones below them in the role hierarchy, the ones a sharing rule or an explicit share gives them and, when the object is public, all of them. Fields the caller may not read are left out of every record. NOT_FOUND for an object that does not exist, that a platform module owns (a user, a profile ...) or that the caller may not read: all three answer alike.
         */
        get: operations["listRecords"];
        put?: never;
        /**
         * Create a record of an object
         * @description The write goes through these stages in this order, and the first stage that finds problems answers VALIDATION_ERROR with all of its problems, each with its place, and saves nothing: the record type (it exists, is in use and offers the fields written), the field permission (every field written must be one the caller may edit; a field the caller may not read is answered like a field that does not exist), the type of each value, the required fields (judged on the record as it will be), the linked records, the unique fields (no other live record may hold the same value; a record in the recycle bin does not count, and a text is compared exactly), the validation rules, then the formulas, which are calculated and stored. Defaults and auto-numbers are applied on create. Before any of this, a change of an existing record is judged like a read of it: NOT_FOUND when the caller cannot read the record, FORBIDDEN when they can read it but may not change it (the default of the object, the role hierarchy, sharing rules, shares, modify-all). A link is accepted only to a record the caller can read. A refusal of a duplicate says that the value is in use and never whose record holds it. NOT_FOUND for an object that does not exist, that a platform module owns (a user, a profile ...) or that the caller may not read: all three answer alike. FORBIDDEN for a caller who may read the object but not create in it. The caller owns the record. The answer leaves out the fields the caller may not read. Audited and announced by object, identifier, version and field names, never by values.
         */
        post: operations["createRecord"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/records/approval-history": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Every approval request of a few records, newest first
         * @description For a screen that draws the story of a record: up to 20 records of one object, and for each up to perRecord requests (5 when left out, at most 10) with their steps and, for a caller who may see it, their history. A record the caller cannot read is left out as if it did not exist. A post only because the list of records does not belong in an address. Nothing a person typed is logged.
         */
        post: operations["getRecordApprovalHistory"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/records/bulk": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Create, change or delete many records of an object in one call
         * @description Every record goes through exactly the steps the same single request goes through (the gate, field permissions, types, required fields, links, unique values, validation rules, formulas, auto-numbers) and is audited and announced like it, once for each record; there is no faster private path. The answer gives the outcome of each record at its position in the request: CREATED, UPDATED, DELETED, FAILED (with the code, message and problems a single request would have answered) or ROLLED_BACK. By default each record stands on its own: one that is refused is undone alone and the others are saved. With allOrNone one refusal undoes the whole call (committed is false, nothing is saved). A change carries the version that was read; a conflict is the outcome of that record. At most 200 records and 8 MiB per call (settings of the deployment): above that the call is refused before anything is read (400 VALIDATION_ERROR for the count, 413 PAYLOAD_TOO_LARGE for the size). One audit record per call counts what it did, never a value. NOT_FOUND for an object that does not exist, that a platform module owns or that the caller may not read; FORBIDDEN for a caller who may read the object but not do the operation in it (decided once for the whole call, by the same gate as a single request). Whether the caller may change or delete a particular record is judged for each record like a single request: its outcome is NOT_FOUND when the caller cannot read the record and FORBIDDEN when they can read it but may not do this to it.
         */
        post: operations["bulkRecords"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/records/query": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Ask a question of the records of an object: filter, order, fields, links, one page at a time
         * @description The body is a query model, never SQL: a tree of conditions (AND, OR, and comparisons by the kind of field), at most two sort keys, the fields to bring and the links to follow (one level). Names are looked up in the metadata and values are data. A field the caller may not read is answered like a field that does not exist, in a filter, an order, a field list or a link, so the answer never reveals what the caller may not see; records leave out such fields. The first stage that finds problems answers VALIDATION_ERROR with all its problems and their places, in the order: shape, fields, operators and values. A filter or an order on a field without a complete index is allowed only on an object with few records; on a larger one the answer is VALIDATION_ERROR at 'query' saying which field to flag as indexed (or which condition to add), never a slow request. A formula field can be used in a filter or an order (it is read from the stored result, without an index, so the same rule applies), but only while the stored results are current for the object's formulas: after a formula is edited the answer is VALIDATION_ERROR saying the results are being brought up to date, until the recalculation has finished (see the formula-recalculation endpoint). Records without a value come last in both directions; ties are broken by the identifier. There is no total: the page says whether another follows and gives a cursor that is good only for the same query. Only the records the caller may reach are searched. NOT_FOUND for an object that does not exist, that a platform module owns (a user, a profile ...) or that the caller may not read: all three answer alike.
         */
        post: operations["queryRecords"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/records/search": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Search the words of the searchable fields of an object
         * @description A record must have every word of the text (accents and case do not matter); the last word counts as the beginning of a word, so a search can be run while a person types. The best matches come first (a match in the first searchable field counts most), then by identifier, one page at a time. Only the fields flagged as searchable that the caller may read are searched (a record never matches on a field the caller cannot see), and only the records the caller may reach are found; what comes back is shaped like the answer of a query and nothing is highlighted. A field is searched once its words are complete (the index status of the object says when). VALIDATION_ERROR for a text with no word, for an object with no searchable field the caller may read, and for a search whose every word is very common (type more). Search across objects is not offered. NOT_FOUND for an object that does not exist, that a platform module owns (a user, a profile ...) or that the caller may not read: all three answer alike.
         */
        post: operations["searchRecords"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/records/validate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Ask what the server would say to a save, without saving
         * @description The create or the change of a record (the one with recordId) run through every stage of the write pipeline (record type, field permission, the type of each value, required fields, linked records, unique fields, validation rules, formulas) and then undone: nothing is stored, no auto-number is used up, nothing is audited or announced. A save that would be refused is refused here with the same VALIDATION_ERROR, the same places and the same words, because it is the same code; one that would work answers with the results its formulas would give (and the formula fields it would leave empty). A change of an existing record is judged first like a real one: NOT_FOUND for a record the caller cannot read, FORBIDDEN for one they may read and not change. FORBIDDEN for a caller who may read the object but not create (or change) in it. NOT_FOUND for an object that does not exist, that a platform module owns or that the caller may not read (all three answer alike).
         */
        post: operations["validateRecord"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/records/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One record
         * @description NOT_FOUND for an object that does not exist, that a platform module owns (a user, a profile ...) or that the caller may not read: all three answer alike. NOT_FOUND also for a record that does not exist in this organization, or that is in the recycle bin.
         */
        get: operations["getRecord"];
        put?: never;
        post?: never;
        /**
         * Move a record to the recycle bin
         * @description The record can be restored for the retention period, then it is removed for good. A second delete of the same record is a CONFLICT (409): it is already in the recycle bin. NOT_FOUND for an object that does not exist, that a platform module owns (a user, a profile ...) or that the caller may not read: all three answer alike. FORBIDDEN without permission to delete in the object, or for a record the caller can read but may not delete; NOT_FOUND for a record the caller cannot read. A master takes its details with it only when the caller may delete them too.
         */
        delete: operations["deleteRecord"];
        options?: never;
        head?: never;
        /**
         * Change some values of a record
         * @description The write goes through these stages in this order, and the first stage that finds problems answers VALIDATION_ERROR with all of its problems, each with its place, and saves nothing: the record type (it exists, is in use and offers the fields written), the field permission (every field written must be one the caller may edit; a field the caller may not read is answered like a field that does not exist), the type of each value, the required fields (judged on the record as it will be), the linked records, the unique fields (no other live record may hold the same value; a record in the recycle bin does not count, and a text is compared exactly), the validation rules, then the formulas, which are calculated and stored. Defaults and auto-numbers are applied on create. Before any of this, a change of an existing record is judged like a read of it: NOT_FOUND when the caller cannot read the record, FORBIDDEN when they can read it but may not change it (the default of the object, the role hierarchy, sharing rules, shares, modify-all). A link is accepted only to a record the caller can read. A refusal of a duplicate says that the value is in use and never whose record holds it. Only the fields named change; a null value or a name in clear removes a value. The request carries the version that was read: CONCURRENT_MODIFICATION (409) when the record has another version now, and nothing is changed. CONFLICT (409) when the record is in the recycle bin. NOT_FOUND for an object that does not exist, that a platform module owns (a user, a profile ...) or that the caller may not read: all three answer alike. FORBIDDEN without permission to update the object.
         */
        patch: operations["updateRecord"];
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/records/{id}/approval": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The approval panel of a record
         * @description Whether the record is locked, the pending request or the last one that ended, the processes the caller could submit it under, and what the caller may do now. The record must be readable by the caller; otherwise it does not exist. A field the caller may not read is never shown, and neither is any value of the record.
         */
        get: operations["getRecordApproval"];
        put?: never;
        /**
         * Submit a record for approval
         * @description For a member who may edit the record. The process is the one named, or the only active one whose entry criteria the record meets (none, or more than one, is a CONFLICT that says so). CONFLICT when the first step names nobody who can decide, when the plan has no approvals or when another person's request is pending; a request the caller submitted already is returned unchanged. The record is locked in the same transaction. The comment is text of a person: at most 2000 characters, kept in the history and shown only to those who may see it; it is never logged and never sent in an event or a mail.
         */
        post: operations["submitRecordForApproval"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/records/{id}/files": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The files of a record
         * @description In the order they were stored. Needs the right to read the record. NOT_FOUND for an object or record that does not exist, that the caller may not reach, or that is in the recycle bin: all answer alike. SERVICE_UNAVAILABLE (503, with Retry-After) when the object store does not answer; nothing is stored then.
         */
        get: operations["listRecordFiles"];
        put?: never;
        /**
         * Store a file on a record
         * @description The body is the bytes of the file, as they are (not a form), with the length announced (Content-Length; chunked bodies are refused). The name is the header 'X-File-Name', percent-encoded as a URI component (never a query parameter: a request's path and query string are the part of a request that a log at DEBUG prints, and a file's name is a value typed by a person), the type the Content-Type of the request. The server cleans the name (only its last part is kept), decides the type, refuses names and types on the denied list and files that start like a program or a page a browser would run (VALIDATION_ERROR), refuses a file above the largest size (PAYLOAD_TOO_LARGE, checked on the announced length and on the bytes that pass) and a record that has the most files (CONFLICT). The size and the SHA-256 in the answer are those of the bytes that were stored. A failed upload leaves nothing. Needs the right to change the record. Audited by identifiers and size, never by name or content. NOT_FOUND for an object or record that does not exist, that the caller may not reach, or that is in the recycle bin: all answer alike. SERVICE_UNAVAILABLE (503, with Retry-After) when the object store does not answer; nothing is stored then.
         */
        post: operations["uploadRecordFile"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/records/{id}/files/{fileId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * Remove a file from a record
         * @description The file is gone at once; its bytes are removed from the object store by a background pass. Needs the right to change the record. Audited. NOT_FOUND for an object or record that does not exist, that the caller may not reach, or that is in the recycle bin: all answer alike. SERVICE_UNAVAILABLE (503, with Retry-After) when the object store does not answer; nothing is stored then.
         */
        delete: operations["deleteRecordFile"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/records/{id}/files/{fileId}/content": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The bytes of a file
         * @description Sent as an attachment with the type the server decided, with nosniff and a sandbox policy, never to be shown in the page. Authorized on every request: needs the right to read the record. Audited by identifiers. NOT_FOUND for an object or record that does not exist, that the caller may not reach, or that is in the recycle bin: all answer alike. SERVICE_UNAVAILABLE (503, with Retry-After) when the object store does not answer; nothing is stored then.
         */
        get: operations["downloadRecordFile"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/records/{id}/owner": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Give a record to another owner
         * @description The new owner must be an active member. The request carries the version that was read: CONCURRENT_MODIFICATION (409) when the record has another version now. Needs the right to change the record. The record keeps its shares. Audited and announced like a change of the record. NOT_FOUND for an object that does not exist, that a platform module owns (a user, a profile ...) or that the caller may not read: all three answer alike.
         */
        post: operations["changeRecordOwner"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/records/{id}/share-targets": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The roles or public groups a record can be shared with
         * @description For whoever may share the record (the right to change it): the names and identifiers of the live roles (kind ROLE) or public groups (kind GROUP) of the organization whose name contains the search text, at most 25, by name. It says nothing about the people in them. VALIDATION_ERROR for another kind or a search text over 80 characters. NOT_FOUND for an object that does not exist, that a platform module owns (a user, a profile ...) or that the caller may not read: all three answer alike. NOT_FOUND also for a record the caller cannot reach; FORBIDDEN for a caller who can read the record but not change it.
         */
        get: operations["listRecordShareTargets"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/records/{id}/shares": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Who a record is shared with
         * @description For whoever may change the record. NOT_FOUND for an object that does not exist, that a platform module owns (a user, a profile ...) or that the caller may not read: all three answer alike. NOT_FOUND also for a record the caller cannot reach; FORBIDDEN for a caller who can read the record but not change it.
         */
        get: operations["listRecordShares"];
        /**
         * Share a record with a user, a public group or a role
         * @description ROLE reaches the members whose own role it is; ROLE_AND_SUBORDINATES reaches the members of that role and of every role below it. Sharing again with the same user, group or role changes the level (and for a role the kind). READ lets them read the record, READ_WRITE lets them read and change it; a share never gives the right to delete. Visible at the next question on every instance, and allowed while an approval has the record locked. Needs the right to change the record. VALIDATION_ERROR for the owner, for someone who is not a member, for a group or role that does not exist; CONFLICT at the most shares a record can have. Audited by kind and level, never by a name or a value. NOT_FOUND for an object that does not exist, that a platform module owns (a user, a profile ...) or that the caller may not read: all three answer alike.
         */
        put: operations["shareRecord"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/records/{id}/shares/{granteeId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * Take a share back
         * @description NOT_FOUND when the record is not shared with that user, group or role (the identifier is the grantee's, whatever its kind). Needs the right to change the record. Audited. NOT_FOUND for an object that does not exist, that a platform module owns (a user, a profile ...) or that the caller may not read: all three answer alike.
         */
        delete: operations["unshareRecord"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/recycle-bin": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The records of an object that are in the recycle bin
         * @description In identifier order, one page at a time. Needs permission to delete in the object. Shows the records the caller may bring back (those they may delete). NOT_FOUND for an object that does not exist, that a platform module owns (a user, a profile ...) or that the caller may not read: all three answer alike.
         */
        get: operations["listDeletedRecords"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/recycle-bin/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * Remove a record in the recycle bin for good
         * @description Needs permission to delete in the object and the right to delete the record: NOT_FOUND for a record the caller cannot read, FORBIDDEN for one they can read but may not delete. CONFLICT (409) for a live record: delete it first. This cannot be undone. NOT_FOUND for an object that does not exist, that a platform module owns (a user, a profile ...) or that the caller may not read: all three answer alike.
         */
        delete: operations["purgeRecord"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/recycle-bin/{id}/restore": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Take a record out of the recycle bin
         * @description Needs permission to delete in the object and the right to delete the record: NOT_FOUND for a record the caller cannot read, FORBIDDEN for one they can read but may not delete. CONFLICT (409) for a record that is not in the recycle bin, or whose value in a unique field is in use now. NOT_FOUND for an object that does not exist, that a platform module owns (a user, a profile ...) or that the caller may not read: all three answer alike.
         */
        post: operations["restoreRecord"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/views": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The saved list views of an object that the caller sees
         * @description The shared views of the object, then the caller's own personal ones, each with the filter, the order and the columns it was saved with. A view is not a permission: running it is an ordinary query, decided by the caller's own permissions and record-level security. NOT_FOUND for an object that does not exist, that a platform module owns or that the caller may not read (all three answer alike).
         */
        get: operations["listListViews"];
        put?: never;
        /**
         * Save a list view
         * @description PERSONAL is for the caller only; SHARED is for everyone who may read the object and needs the ability to share list views (FORBIDDEN without it). The definition is checked by the first three stages of the query engine (shape, fields, operators and values) against what the caller may read: VALIDATION_ERROR lists the places that are wrong under definition. CONFLICT for a name already used among the views the caller sees in the object, and at the most views allowed. Nothing is run and no record is read. Audited by identifier and scope. NOT_FOUND for an object that does not exist, that a platform module owns or that the caller may not read (all three answer alike).
         */
        post: operations["createListView"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/objects/{objectApiName}/views/{viewId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Change a saved list view
         * @description The request carries the version that was read: CONCURRENT_MODIFICATION (409) when the view has changed since, and nothing is changed. A personal view is changed only by the person who made it; a shared view needs the ability to share list views, whoever made it, and only its maker can make it personal again. NOT_FOUND for a view that does not exist or that is another person's personal view. NOT_FOUND for an object that does not exist, that a platform module owns or that the caller may not read (all three answer alike).
         */
        put: operations["updateListView"];
        post?: never;
        /**
         * Remove a saved list view
         * @description The version that was read must be given: CONCURRENT_MODIFICATION (409) when the view has changed since. The same rights as changing it. NOT_FOUND for a view that does not exist or that is another person's personal view. NOT_FOUND for an object that does not exist, that a platform module owns or that the caller may not read (all three answer alike).
         */
        delete: operations["deleteListView"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/organization/leave": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Leave the organization
         * @description The caller's membership ends: they are signed out of this organization, their licences go back to the pool, and an administrator can let them back in. Their other organizations are untouched. CONFLICT for the last member who can manage access. Any active member may leave.
         */
        post: operations["leaveOrganization"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/organization/sign-out-all": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Sign everybody else out of the organization
         * @description Ends every session and token bound to this organization host except the caller own. For members who may sign people out; audited.
         */
        post: operations["signOutEveryoneElse"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/organizations": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The organizations the signed-in person is an active member of
         * @description For the organization switcher, on any host: the answer is the caller's own memberships, not the organization the host names. Each entry carries the host the server built for it.
         */
        get: operations["listMyOrganizations"];
        put?: never;
        /**
         * Found an organization
         * @description The signed-in person creates an organization and becomes its founding administrator. The short name (slug) becomes the first label of the organization's host name. Answers 201 with the host to sign in at. A name or slug that is not acceptable or not free is a VALIDATION_ERROR on its field; a person who already founded as many organizations as allowed is FORBIDDEN. Only on the platform host.
         */
        post: operations["createOrganization"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/audit-events": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The audit events of the platform (platform console)
         * @description Newest first, one page at a time, with filters for time, person, kind and target. For platform administrators. Shows platform events only, never an organization's own administration or data. Platform host only.
         */
        get: operations["listPlatformAuditEvents"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/automation/health": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The health of automation across organizations (platform console)
         * @description Counts of what waits, what is set aside, what is overdue and what is stuck, across all organizations, without any name or value. For platform administrators and support. Platform host only.
         */
        get: operations["getPlatformAutomationHealth"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/features": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The feature keys
         * @description For platform administrators, billing and support.
         */
        get: operations["listFeatures"];
        put?: never;
        /**
         * Add a feature key
         * @description CONFLICT when the key exists. For platform administrators and billing.
         */
        post: operations["addFeature"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/licence-types": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The licence types
         * @description For platform administrators, billing and support.
         */
        get: operations["listLicenceTypes"];
        put?: never;
        /**
         * Add a licence type
         * @description A SEAT (the right to occupy a seat; profiles belong to one) or an ADD_ON (sold on top, for example the licence of a standard access policy); SEAT when not given. CONFLICT when the key exists. For platform administrators and billing.
         */
        post: operations["addLicenceType"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/organizations": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * List the organizations (platform console)
         * @description By short name, one page at a time. For platform administrators, support and billing. Never shows members or business data. Platform host only.
         */
        get: operations["listPlatformOrganizations"];
        put?: never;
        /**
         * Set up an organization for a client
         * @description Creates the organization on a plan and invites its first administrator. The organization stays closed (its host answers not available) until that person accepts, which opens it. The answer is the same whether or not the address has an account. For platform administrators.
         */
        post: operations["provisionOrganization"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/organizations/{organizationId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One organization (platform console)
         * @description Status, subscription, licence pools, features and the state of the first-administrator invitation (never its address). For platform administrators, support and billing.
         */
        get: operations["getPlatformOrganization"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/organizations/{organizationId}/deactivate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Close an organization for good
         * @description Final. Needs a reason and the short name of the organization typed again as confirmation. Open invitations are withdrawn and sessions end. Also cancels an organization that was still being set up. For platform administrators.
         */
        post: operations["deactivateOrganization"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/organizations/{organizationId}/entitlements/{feature}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Switch a feature on or off for an organization
         * @description Over the plan default; an absent value removes the override. For platform administrators.
         */
        put: operations["setOrganizationEntitlement"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/organizations/{organizationId}/first-administrator": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Invite a new first administrator
         * @description For an organization that is being set up, or that lost every administrator. Always answers 202 with the same text whether or not the address has an account. For platform administrators.
         */
        post: operations["inviteFirstAdministrator"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/organizations/{organizationId}/first-administrator/resend": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Send the first-administrator invitation again
         * @description A new link replaces the old one and the time starts again. CONFLICT when it is no longer open. For platform administrators and support.
         */
        post: operations["resendFirstAdministratorInvitation"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/organizations/{organizationId}/limits": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The limits on the public API of an organization (platform console)
         * @description The numbers in force and the defaults beside them. Numbers only. For platform administrators and support. Platform host only.
         */
        get: operations["getOrganizationLimits"];
        /**
         * Set the limits on the public API of an organization (platform console)
         * @description Replaces the override of the organization; a number left out keeps its default and every number stays inside the ceilings of the platform's settings. Needs a reason, kept in the audit trail only. Other organizations are not touched. For platform administrators. Platform host only.
         */
        put: operations["setOrganizationLimits"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/organizations/{organizationId}/limits/reset": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Return the limits of an organization to the defaults (platform console)
         * @description Removes the override. Needs a reason, kept in the audit trail only. For platform administrators. Platform host only.
         */
        post: operations["resetOrganizationLimits"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/organizations/{organizationId}/pools/{licenceType}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Set the size of a licence pool of an organization
         * @description Not below the licences in use (CONFLICT). For platform administrators.
         */
        put: operations["setOrganizationLicencePool"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/organizations/{organizationId}/reinstate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Reinstate a suspended organization
         * @description People sign in again; sessions that ended do not come back. Needs a reason. For platform administrators.
         */
        post: operations["reinstateOrganization"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/organizations/{organizationId}/sign-out-all": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Sign everybody out of an organization
         * @description Ends every session and token bound to the organization host. Needs a reason. For platform administrators and support.
         */
        post: operations["signOutOrganizationEverywhere"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/organizations/{organizationId}/subscription": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Change the subscription of an organization
         * @description Plan, status and dates; also puts an organization without a plan on one. A plan that would leave a licence pool below the licences in use is refused (CONFLICT). No payment is involved. For platform administrators and billing.
         */
        put: operations["changeOrganizationSubscription"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/organizations/{organizationId}/support-access": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The support-access requests of an organization
         * @description For platform administrators and support.
         */
        get: operations["listOrganizationSupportAccess"];
        put?: never;
        /**
         * Ask an organization for support access
         * @description A reason and 15 to 240 minutes. Nothing is granted until an administrator of the organization approves it. One open request per person and organization (CONFLICT). For platform administrators and support.
         */
        post: operations["requestSupportAccess"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/organizations/{organizationId}/support-access/{grantId}/cancel": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Withdraw your own open request
         * @description Only the person who asked can. CONFLICT when it is no longer open.
         */
        post: operations["cancelSupportAccessRequest"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/organizations/{organizationId}/suspend": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Suspend an organization
         * @description Its host answers not available at once and everybody signed in loses access. Needs a reason (kept in the audit trail only). For platform administrators.
         */
        post: operations["suspendOrganization"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/people": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Who holds a platform role
         * @description For platform administrators. Platform host only.
         */
        get: operations["listPlatformPeople"];
        put?: never;
        /**
         * Give a platform role to a person
         * @description The person must already have an active account. VALIDATION_ERROR when no active account has the address, CONFLICT when the person holds the role. Audited. For platform administrators.
         */
        post: operations["grantPlatformRole"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/people/{assignmentId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * Take a platform role away
         * @description CONFLICT for the last platform administrator. Audited. For platform administrators.
         */
        delete: operations["revokePlatformRole"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/plans": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The plans
         * @description Default licence quantities and included features. For platform administrators, billing and support.
         */
        get: operations["listPlans"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/plans/{key}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Create a plan, or replace the one with this key
         * @description Organizations keep their pools until their subscription changes plan. For platform administrators and billing.
         */
        put: operations["savePlan"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/sessions/lookup": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * The live sign-ins of a person
         * @description When each began and ends and which host it works on; never a token or a secret. An unknown address gives an empty list. For platform administrators and support.
         */
        post: operations["lookUpSessions"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/sessions/sign-out": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Sign a person out everywhere
         * @description Ends every session and token of the person on every host. Answers 204 whether or not the address has an account. For platform administrators and support.
         */
        post: operations["signOutPersonEverywhere"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/platform/status": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Platform status
         * @description Succeeds when the API is running and its database answered a query.
         */
        get: operations["getPlatformStatus"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/profiles": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * List the profiles of the organization
         * @description With the number of members who hold each. For members who manage access, invite members or see members. NOT_FOUND on the platform host, FORBIDDEN without one of those abilities.
         */
        get: operations["listProfiles"];
        put?: never;
        /**
         * Create a profile
         * @description A named base set of abilities that belongs to one licence type. VALIDATION_ERROR for a name in use, an unknown ability or an unknown licence type. For members who manage access; audited.
         */
        post: operations["createProfile"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/profiles/{profileId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Change a profile
         * @description Takes effect for its members at once. CONFLICT for the administrator profile, for a licence type change while members hold the profile, or when the change would leave nobody who can manage access. NOT_FOUND for a profile of another organization. Audited.
         */
        put: operations["updateProfile"];
        post?: never;
        /**
         * Remove a profile
         * @description CONFLICT for a system profile, the default profile or a profile members still hold. Audited.
         */
        delete: operations["deleteProfile"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/profiles/{profileId}/data-access": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The permission matrix of a profile
         * @description For members who manage access. The administrator profile answers everything. NOT_FOUND for a profile of another organization.
         */
        get: operations["getProfileDataAccess"];
        /**
         * Replace the permission matrix of a profile
         * @description What is not listed is not allowed. Counts for its members while they hold the licence of the profile. VALIDATION_ERROR for an unknown object, field or action; CONFLICT for the administrator profile. Audited.
         */
        put: operations["replaceProfileDataAccess"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/profiles/{profileId}/default": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Make a profile the default for new members
         * @description CONFLICT for the administrator profile. Audited.
         */
        post: operations["makeProfileDefault"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reports/approvals/dataset": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * What the approval requests offer a report: what to group by and what to total
         * @description The closed lists of keys (process, status, the step a request waits at, why nobody can decide, the month sent, the month decided) and totals (requests, records, average and most days waiting, average days to decide), the states and the bounds. The same for everyone: what a person may see is decided when a question is asked. NOT_FOUND for the platform host and an application the organization does not have. Needs no ability.
         */
        get: operations["reportApprovalDataset"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reports/approvals/{object}/query": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Counts and averages the approval requests of an object by group
         * @description A closed question over the requests of the records of one object: up to three keys, at least one total and optionally the states wanted. A request is counted only for the person who submitted it, who holds a task of it, or who may view every approval and can read the record: the approval module's own rule, the same as the inbox shows. An approval grants no access to a record, so no count names or reveals one. For the objects several applications share, only requests whose record the caller can read and that belongs to the application are counted. A number is text; a group with no value for a total has none (null), never a zero. VALIDATION_ERROR names each problem by place and its stable code under fields.code; nothing typed is repeated. An object with no request the caller may see answers with no groups, alike for an object that does not exist. Needs no ability. Nothing typed is logged or audited.
         */
        post: operations["reportApprovalQuery"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reports/chart-kinds": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The kinds of chart a report can be drawn as, with what each needs
         * @description The closed registry of chart kinds (actual against target, bar, line, stacked bar, number tile, table): for each its key, the fewest and most things to group by and to total, and which parts of a chart description it uses; and the bounds of a description (the longest text, the number of series colours, the most decimals). A screen holds the drawing of each kind by its key and nothing else about it. The same for everyone. NOT_FOUND for the platform host and an application the organization does not have. Needs no ability.
         */
        get: operations["reportChartKinds"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reports/dashboards": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The dashboards of an application that the caller sees
         * @description The shared dashboards, then the caller's own personal ones, a page at a time. Each says whether the caller made it, whether they may change it and how many tiles it holds. Needs no ability. NOT_FOUND for a dashboard that does not exist, one of another application and another person's personal dashboard (all answer alike), and for the platform host.
         */
        get: operations["listReportDashboards"];
        put?: never;
        /**
         * Save a dashboard
         * @description PERSONAL is for the caller only and needs the ability to build dashboards; SHARED is for everyone in the application and needs the ability to share dashboards as well (FORBIDDEN without them). The dashboard passes its own closed shape (a grid of 12 columns, tiles that do not cover one another, bounded texts, filters from the server's list, each once): VALIDATION_ERROR names each problem by place under definition, with the stable codes under fields.code, and repeats nothing typed. A report tile must name a saved report the caller can open, and a shared dashboard holds shared reports only. CONFLICT for a name already used among the dashboards the caller sees and at the most dashboards allowed. Nothing is run. Audited by identifier, scope and counts. NOT_FOUND for a dashboard that does not exist, one of another application and another person's personal dashboard (all answer alike), and for the platform host.
         */
        post: operations["createReportDashboard"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reports/dashboards/filters": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The filters a dashboard may offer, with the values the caller can choose
         * @description The plant filter (the plants of the fill-ins the caller may read, counted under their own access, so a plant they have nothing to look at in is not offered), the period filter (a first and a last month) and the bounds of a dashboard (the most months of a period, the most tiles, the columns of the grid and the most rows of a tile). A screen holds no list of its own. Needs no ability. NOT_FOUND for the platform host and an application the organization does not have.
         */
        get: operations["reportDashboardFilters"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reports/dashboards/home": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The dashboard that is the Home page of an application, if there is one
         * @description The dashboard an administrator chose, else the shipped dashboard whose file flags it as Home, else none (the application keeps the page it always had). A choice that no longer stands (the dashboard was removed or made personal) is ignored. Says whether the caller may choose the Home and the version of the choice. It grants nothing: the dashboard is opened, and every tile run, for the person who looks. Needs no ability. NOT_FOUND for the platform host and an application the organization does not have.
         */
        get: operations["reportDashboardHome"];
        /**
         * Choose the Home page of an application, or go back to the default
         * @description Needs the ability to manage application settings (FORBIDDEN without it). Only a shipped dashboard of the application or a shared one can be chosen: NOT_FOUND for any other, in the same words. Naming no dashboard goes back to the default. The request carries the version read when a choice exists: CONFLICT when it changed since, and nothing is changed. Audited by application and dashboard identifier.
         */
        put: operations["chooseReportDashboardHome"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reports/dashboards/{dashboardId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One dashboard, as the caller sees it
         * @description The tiles in the order they were saved, each judged for the caller: a text, or a saved report the caller can open with its name, chart and status (a report that no longer passes is BROKEN with its reasons). A tile whose report was removed or that the caller cannot open is left out, in the same way for both, unless the caller may change the dashboard: they get it as UNAVAILABLE so that saving never drops it. The filters the dashboard offers and their starting values, and the version a change must carry. Nothing is run: a tile is run by the report endpoint, with the dashboard's filters in its body. Needs no ability. NOT_FOUND for a dashboard that does not exist, one of another application and another person's personal dashboard (all answer alike), and for the platform host.
         */
        get: operations["readReportDashboard"];
        /**
         * Change a dashboard
         * @description The request carries the version that was read: CONCURRENT_MODIFICATION (409) when the dashboard has changed since, and nothing is changed. Needs the ability to build dashboards; a shared dashboard (or a change to shared) needs the ability to share them, whoever made it, and only its maker can make it personal again. A report already on the dashboard is not asked about again, so a person who cannot open it can still save the rest. The same checks as making one. NOT_FOUND for a dashboard that does not exist, one of another application and another person's personal dashboard (all answer alike), and for the platform host.
         */
        put: operations["updateReportDashboard"];
        post?: never;
        /**
         * Remove a dashboard
         * @description The version that was read must be given: CONCURRENT_MODIFICATION (409) when the dashboard has changed since. The same rights as changing it. The reports on it are not touched. NOT_FOUND for a dashboard that does not exist, one of another application and another person's personal dashboard (all answer alike), and for the platform host.
         */
        delete: operations["deleteReportDashboard"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reports/datasets": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The datasets a report can be built on: one for the values of a template's labels, one for each object the caller may read, the approval requests and the system tables
         * @description The closed registry of dataset kinds, each with where its description is read and where its questions are asked, so a screen that builds a report holds no list. It decides no access: each endpoint it points at does. NOT_FOUND for the platform host and an application the organization does not have. Needs no ability.
         */
        get: operations["reportDatasets"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reports/definitions": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The saved report definitions of an application that the caller sees, of one template or of every dataset
         * @description The shared definitions, then the caller's own personal ones, a page at a time. With a template named: the definitions of that template. Without: every definition of the application whatever it stands on (a template, the records of an object, the approval requests of an object), leaving out those whose template or object the caller cannot read (they answer as if they did not exist). Each says what it stands on (definition.dataset), whether it still passes the stages of a question for this caller (status OK or BROKEN, with the reasons; a report on an object or on approval requests is judged when it is opened or run, not in a list), and which of a template report's measures read a label that the Revision in use no longer has. A definition is not a permission: running it counts only what the caller may read. Needs no ability. NOT_FOUND for a template the caller cannot see, a definition that does not exist, one of another application and another person's personal definition (all answer alike), and for the platform host.
         */
        get: operations["listReportDefinitions"];
        put?: never;
        /**
         * Save a report definition
         * @description PERSONAL is for the caller only and needs the ability to build reports; SHARED is for everyone who may read the template and needs the ability to share reports as well (FORBIDDEN without them). A template report names its template (templateId); a report on the records or approval requests of an object names none, its object is in the definition. A label is named by its permanent identifier, never by its name. The definition passes its own shape and then the stages of a question against what the caller may read: VALIDATION_ERROR names each problem by place under definition, with the stable codes under fields.code, and repeats nothing typed. CONFLICT for a name already used among the definitions the caller sees for the template, and at the most definitions allowed. Nothing is run and no value is read. Audited by identifier, scope and counts. NOT_FOUND for a template the caller cannot see, a definition that does not exist, one of another application and another person's personal definition (all answer alike), and for the platform host.
         */
        post: operations["createReportDefinition"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reports/definitions/preview": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Look at a report that is not saved
         * @description Takes the choices a builder is holding, in the shape a saved definition has, and answers them by the very code that runs a saved definition, for the caller: the same stages, the same answer, the same refusals in the words of the definition. Anyone who may read the dataset may explore; nothing is stored and no ability is needed. A template report names its template; an object or approval report names none (its object is in the definition). A post, because the question does not belong in an address. Nothing typed is logged or audited. NOT_FOUND for a template the caller cannot see, a definition that does not exist, one of another application and another person's personal definition (all answer alike), and for the platform host.
         */
        post: operations["previewReportDefinition"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reports/definitions/{definitionId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One saved report definition
         * @description The choices, the status for this caller (OK or BROKEN, with the reasons) and the measures whose label the Revision in use no longer has. Needs no ability. NOT_FOUND for a template the caller cannot see, a definition that does not exist, one of another application and another person's personal definition (all answer alike), and for the platform host.
         */
        get: operations["readReportDefinition"];
        /**
         * Change a saved report definition
         * @description The request carries the version that was read: CONCURRENT_MODIFICATION (409) when the definition has changed since, and nothing is changed. Needs the ability to build reports; a shared definition (or a change to shared) needs the ability to share reports, whoever made it, and only its maker can make it personal again. The same checks as making one. NOT_FOUND for a template the caller cannot see, a definition that does not exist, one of another application and another person's personal definition (all answer alike), and for the platform host.
         */
        put: operations["updateReportDefinition"];
        post?: never;
        /**
         * Remove a saved report definition
         * @description The version that was read must be given: CONCURRENT_MODIFICATION (409) when the definition has changed since. The same rights as changing it. NOT_FOUND for a template the caller cannot see, a definition that does not exist, one of another application and another person's personal definition (all answer alike), and for the platform host.
         */
        delete: operations["deleteReportDefinition"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reports/definitions/{definitionId}/run": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Run a saved report definition
         * @description Gives the table the definition's choices ask for, exactly as the same question written out to the report endpoint would, counted only over the fill-ins the caller may read. The body may replace the conditions (condition by condition) and the grouping for this run, and carries the page and the place to continue from. A definition that no longer passes the stages is refused with VALIDATION_ERROR in the words of the definition and is never run. missingLabels lists the measures whose label the Revision in use no longer has: their values are still counted, and a screen says so. A post, because the question does not belong in an address. Needs no ability. NOT_FOUND for a template the caller cannot see, a definition that does not exist, one of another application and another person's personal definition (all answer alike), and for the platform host.
         */
        post: operations["runReportDefinition"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reports/objects/{object}/dataset": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * What an object offers a report: its fields, with the role each plays
         * @description The fields of the object the caller may read, each with its type, a role by the type (DIMENSION to group by, MEASURE for a number to total, NONE for a field no report can use), the comparisons a condition on it accepts, the grains of a day or a time and the ways of totalling it is offered for, and the bounds of a question. A field the caller may not read is not offered. NOT_FOUND, in the same words, for an object that does not exist, one the caller may not read, one a platform module owns, the platform host and an application the organization does not have. Needs no ability.
         */
        get: operations["reportObjectDataset"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reports/objects/{object}/query": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Counts and totals the records of an object by group
         * @description A closed question: one to three keys (a field, a day or a time optionally cut by day, month or year), one to eight totals (COUNT, SUM, AVERAGE, SMALLEST, LARGEST, COUNT_DISTINCT), the filter of a list of records, an order of up to three terms and a page. Every number is counted only over the records the caller may read, by the statement the lists use. A post, because the question does not belong in an address. A number is text, the digits as kept; a group with no value for a total has none (null), never a zero; a group with no records does not exist; the group with no value comes last. A question that reached the bound of one question says atLeast and gives no cursor. VALIDATION_ERROR names each problem by place and its stable code under fields.code; nothing typed is repeated. An object with too many records to read whole without an index is refused with the fields to flag. NOT_FOUND as for the dataset. Needs no ability. No field, filter value, cursor or number is logged or audited.
         */
        post: operations["reportObjectQuery"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reports/system/{dataset}/dataset": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * What a system dataset offers a report: its tables, in words, and the columns each has
         * @description A system dataset is a set of tables the platform works out itself of the records the caller may read (the plant comparison, the Quality page). A report built on one names a table and draws it; what a person sees of it is decided at every run, exactly as on the page the table came from, so this answer is the same for everyone. NOT_FOUND for the platform host, an application the organization does not have, a dataset the application has not and a name that is not one, in the same words. Needs no ability.
         */
        get: operations["reportSystemDataset"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reports/templates/{templateId}/dataset": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * What a template offers a report: its fields, its labels with their details, the conditions
         * @description The dimensions, totals and conditions a question may name, the comparisons each takes, the ways of totalling, the labels of the template (a chain of labels that continue each other is one; a label the Revision in use no longer has is marked removed) with their unit, way of totalling and direction, and the statuses counted when none is named (approved only). All of it comes from the server, so no screen holds a list. A field of the fill-in's header the caller may not read is not offered. NOT_FOUND for a template the caller cannot see, for the platform host and for an application the organization does not have; the same words for each. Needs no ability. Nothing typed is logged or audited.
         */
        get: operations["reportTemplateDataset"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reports/templates/{templateId}/query": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Totals of the labels of a template's fill-ins by plant, month, label or point, or its values
         * @description A closed question: TOTALS (dimensions, totals, conditions, at most two order keys) or ROWS (the values one by one in the order of their month). Every number is counted only over the fill-ins the caller may read, by the statement the lists use, and only those with the status asked for (approved when none is named). A post, because the question does not belong in an address. The page is bounded and says whether another follows; a question that reached the bound of one question says atLeast and never cuts in silence. A number is text, the digits as kept; a group with no value for a total has none (null), never a zero. VALIDATION_ERROR names each problem by place and its stable code under fields.code; the first stage that finds problems answers alone and nothing typed is repeated. NOT_FOUND for a template the caller cannot see, an object they cannot read and the platform host. Needs no ability. No filter value, label, plant, month, cursor or number is logged or audited.
         */
        post: operations["reportTemplateQuery"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/roles": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * List the roles of the organization
         * @description The hierarchy as a flat list with each role's parent. For members who manage access, invite members or see members. NOT_FOUND on the platform host, FORBIDDEN without one of those abilities.
         */
        get: operations["listRoles"];
        put?: never;
        /**
         * Create a role
         * @description VALIDATION_ERROR for a name in use or a parent of another organization. For members who manage access; audited.
         */
        post: operations["createRole"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/roles/{roleId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Change or move a role
         * @description CONFLICT when the move would put the role below itself or one of its sub-roles (a loop). NOT_FOUND for a role of another organization. Audited.
         */
        put: operations["updateRole"];
        post?: never;
        /**
         * Remove a role
         * @description CONFLICT while the role has sub-roles or members hold it. Audited.
         */
        delete: operations["deleteRole"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/sharing/objects": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * How the records of every object are shared by default
         * @description One entry per object of the organization: the organization-wide default and the hierarchy switch, and whether an administrator has set the object up (an object nobody set up is PUBLIC_READ_WRITE with the hierarchy on: every member who may read the object reads every record). NOT_FOUND on the platform host, FORBIDDEN without the ability to manage sharing.
         */
        get: operations["listObjectSharing"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/sharing/objects/{objectApiName}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * How the records of one object are shared by default
         * @description NOT_FOUND for an object that does not exist. NOT_FOUND on the platform host, FORBIDDEN without the ability to manage sharing.
         */
        get: operations["getObjectSharing"];
        /**
         * Set the organization-wide default of an object
         * @description PRIVATE: members reach only the records they own, the records of the people below them (when the hierarchy switch is on), the records a rule gives them and the records shared with them or with a group they are in. PUBLIC_READ: every member reads every record, changes need the same mechanisms. PUBLIC_READ_WRITE: every member reads and changes every record. Members who hold view-all or modify-all on the object are not held by the default. The change is immediate on every instance and no record is rewritten. The request carries the version that was read once the object has been set up (CONCURRENT_MODIFICATION otherwise). Audited. NOT_FOUND on the platform host, FORBIDDEN without the ability to manage sharing.
         */
        put: operations["setObjectSharing"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/sharing/rules": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The sharing rules of the organization
         * @description All of them, or those of one object. NOT_FOUND on the platform host, FORBIDDEN without the ability to manage sharing.
         */
        get: operations["listSharingRules"];
        put?: never;
        /**
         * Create a sharing rule
         * @description OWNER: the records owned by the members of a role (or of a role and its subordinates) are given to a role, a role and its subordinates or a public group. GROUP: the same for the records owned by the members of a public group. CRITERIA: the records that meet a condition on their fields (the model of the record query, on fields flagged as indexed) are given. The level is READ or READ_WRITE; a rule never gives the right to delete. VALIDATION_ERROR lists every problem with its place. CONFLICT at the most rules per object. Audited by names, never by the condition. NOT_FOUND on the platform host, FORBIDDEN without the ability to manage sharing.
         */
        post: operations["createSharingRule"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/sharing/rules/{ruleId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One sharing rule
         * @description NOT_FOUND for a rule of another organization. NOT_FOUND on the platform host, FORBIDDEN without the ability to manage sharing.
         */
        get: operations["getSharingRule"];
        /**
         * Change a sharing rule
         * @description The object and the kind of a rule do not change. The request carries the version that was read (CONCURRENT_MODIFICATION otherwise). Takes effect at the next question on every instance. Audited. NOT_FOUND on the platform host, FORBIDDEN without the ability to manage sharing.
         */
        put: operations["updateSharingRule"];
        post?: never;
        /**
         * Remove a sharing rule
         * @description What the rule gave is taken back at the next question. Audited. NOT_FOUND on the platform host, FORBIDDEN without the ability to manage sharing.
         */
        delete: operations["deleteSharingRule"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/sheet-fills/{fillObject}/{fillId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One fill-in with the sheet version it was made on and its cells
         * @description The call that reads the cells. The sheet is the version the fill-in is pinned to for ever (versionStatus says whether it is still the one in use), so the fill-in shows against the structure it was made on whatever happened to the sheet since. canEdit says whether the screen may offer to type; correction says that typing would be a counted correction of a fill-in that was sent. A person asked to review the fill-in reads it even without the right to read the header. NOT_FOUND for an object that has no fill-ins, for a fill-in that does not exist and for a header record the caller may not read (all three answer alike). A fill-in has no permission of its own: reading it needs the right to read the header record and changing it the right to update the header record.
         */
        get: operations["getSheetFill"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/sheet-fills/{fillObject}/{fillId}/calculation": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The answers of the formulas of a fill-in
         * @description Calculated now, by the server, from the sheet version the fill-in is pinned to and its cells; nothing calculated is stored, so every read is the answer of today's rules. A calculated column has one answer for each row of a sheet where the filler adds the rows. The browser's own calculation is only a preview while a person types. The sheets of the template are calculated together, so a formula that reads another sheet has its answer; the sheet parameter names the sheet whose answers are wanted (the first one that is filled in when it is left out). Readable by whoever may read the fill-in. NOT_FOUND for an object that has no fill-ins, for a fill-in that does not exist and for a header record the caller may not read (all three answer alike). A fill-in has no permission of its own: reading it needs the right to read the header record and changing it the right to update the header record.
         */
        get: operations["getSheetFillCalculation"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/sheet-fills/{fillObject}/{fillId}/cells": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Save the cells of a fill-in
         * @description The body is the cells document itself in fill format 3: formatVersion 3 and one entry in sheets, named by the key of the sheet, with rows that have an id and cells keyed by column identifier. The retired fill formats 1 and 2 are refused with fill_format_retired. The row version that was read goes in the version parameter. The size is checked before anything is parsed, from the length the client announces and again on the bytes read: PAYLOAD_TOO_LARGE above the limit. Then the cells are checked in a fixed order and the first stage with a problem answers alone, with every place of that stage under cells: VALIDATION_ERROR. Only input cells accept a value, each value must fit the type of its column, and rows can be added only where the sheet allows it. A draft may be saved half done. CONCURRENT_MODIFICATION (409) when the fill-in has changed since it was read, and nothing changes. A fill-in that was sent for review can be changed only as a counted correction by a caller who may correct it (FORBIDDEN otherwise), and stays complete. CONFLICT when the sheet was retired. Audited by the size, the hash and counts, never by content. NOT_FOUND for an object that has no fill-ins, for a fill-in that does not exist and for a header record the caller may not read (all three answer alike). A fill-in has no permission of its own: reading it needs the right to read the header record and changing it the right to update the header record.
         */
        put: operations["saveSheetFillCells"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/sheet-fills/{fillObject}/{fillId}/tabs": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * What the server says about each tab of a fill-in
         * @description Every tab of the sheet version the fill-in is pinned to, in its order: the key, the title, whether the tab takes a fill-in (an information tab does not), how many required values it still lacks (the ones Submit would ask for, counted from the cells as they are stored now), whether the reviewer types in it, and whether the caller may type in it now with the reason when the reason is the tab's own. The screen shows these on the tab strip and decides nothing; every save is decided again. Readable by whoever may read the fill-in. NOT_FOUND for an object that has no fill-ins, for a fill-in that does not exist and for a header record the caller may not read (all three answer alike). A fill-in has no permission of its own: reading it needs the right to read the header record and changing it the right to update the header record.
         */
        get: operations["getSheetFillTabs"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/sheets/{ownerObject}/{ownerId}/versions": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The versions of a sheet the caller may see
         * @description Newest first, without their grids (a list never reads a grid). A caller who may only read the record sees the versions that are in use or were (ACTIVE, SUPERSEDED, RETIRED); a caller who may change it sees every version, drafts included. canChange says whether the screen may offer to start or save a draft; every request that follows is decided again. NOT_FOUND for an object that cannot own a sheet, for a record that does not exist and for a record the caller may not read (all three answer alike). A sheet has no permission of its own: reading it needs the right to read the record and changing it the right to update the record.
         */
        get: operations["listSheetVersions"];
        put?: never;
        /**
         * Start a new draft version of a sheet
         * @description The first version is blank and names the shape of the sheet (dimension, and optionally rowsMode); every later one is a copy of the version named by basedOn, or of the active version (the latest when none is active), and keeps the shape: another shape is VALIDATION_ERROR. Versions are numbered automatically and a number is never reused. There is at most one draft at a time: CONFLICT names the number of the existing one, and two requests that arrive together get one draft and one answer. CONFLICT also at the most versions a sheet may have. FORBIDDEN for a caller who may read the record but not update it. Audited by the number of the version and the shape, never by content. NOT_FOUND for an object that cannot own a sheet, for a record that does not exist and for a record the caller may not read (all three answer alike). A sheet has no permission of its own: reading it needs the right to read the record and changing it the right to update the record.
         */
        post: operations["createSheetVersion"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/sheets/{ownerObject}/{ownerId}/versions/import": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Make a new draft version from an uploaded spreadsheet file
         * @description The body is the file itself (an .xlsx workbook or a UTF-8 text file with comma, semicolon or tab separated values) and nothing else; format says which. The file is read on the server and kept nowhere. Every visible worksheet of a workbook that holds anything becomes a sheet (tab) of the template, in the order of the tabs, up to the most a template may have: the first has the key main, the others t2, t3 and so on, and the title of each is the name of its worksheet. Hidden worksheets and visible worksheets that hold nothing are skipped and counted, and the report says how many formulas and lists read a hidden worksheet. A formula that reads another worksheet that came in becomes a formula across the two sheets. worksheet takes one worksheet only, by its number among the visible worksheets counted from zero (the report lists them by title so a person can choose); a text file is always one sheet. fillerAddsRows lists the worksheets, by the same number, whose sheet is made so that the person who fills it in adds the rows; a sheet the template already has keeps its shape. Text becomes fixed text of the sheet, a cell with no text is left to be typed into, and column widths, row heights, bold, italic, underline, alignment and merged areas come with it, and so does the look of the file: fonts mapped to a closed list, sizes, text and fill colours, borders, number formats, wrapping, frozen panes, the page set-up, conditional colours that compare a value with a number, links to secure web addresses and check boxes turned into yes/no cells. The sheet is always made in format version 2; a text file has no look and becomes one sheet of its rows and columns. A formula comes in as a formula when its functions are supported and every cell it points at can be named (in a sheet where the filler adds the rows, a formula in the first row that points only at cells of its own row becomes the formula of its column); any other formula comes in as its last value and is counted in the report. Dates come in as text written year-month-day. Images, charts, the other worksheets when one was chosen, embedded files, shapes and links to other files are left out and counted in the report, which says what was left out in plain words and where embedded files stood. firstRowLabels makes the first row of the table the names of the columns; when it is left out the server decides: no when that row is a title (one merged area across the whole width of the table), yes otherwise, and the report says which it applied. A cell with a border on any side is part of the table even when it holds no text, and becomes a cell to be filled in; a blank cell with no border does not extend the table. A sheet that has no version yet is made in the shape where the sheet names its rows; a sheet that has versions keeps its shape (where the filler adds the rows, only the names of the columns come in). preview=true answers with the report and saves nothing. The size is checked before anything is read, from the announced length and again on the bytes read: PAYLOAD_TOO_LARGE (also for a file that unpacks to more than is allowed). VALIDATION_ERROR for a file that is not what its format says, a workbook with macros, a limit of the sheet that the file goes over (it is named, with the row and column when a cell is the reason) or a text that holds markup; nothing is cut. CONFLICT names the number of the draft when one exists, or when the sheet has the most versions it can have. RATE_LIMITED when other files are being read at the same moment. FORBIDDEN for a caller who may read the record but not update it. replace=true puts the grid in the draft that is held for a change request, in place, instead of making a draft: only for the people asked to decide that request. Audited by the format, the sizes and the counts, never by what the file held. NOT_FOUND for an object that cannot own a sheet, for a record that does not exist and for a record the caller may not read (all three answer alike). A sheet has no permission of its own: reading it needs the right to read the record and changing it the right to update the record.
         */
        post: operations["importSheetVersion"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/sheets/{ownerObject}/{ownerId}/versions/{versionNo}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One version of a sheet with its grid
         * @description The only call that reads a grid. NOT_FOUND also for a version that does not exist and for a version the caller may not see (a caller who may only read the record sees ACTIVE, SUPERSEDED and RETIRED versions; a draft or a version in review answers like a version that does not exist). NOT_FOUND for an object that cannot own a sheet, for a record that does not exist and for a record the caller may not read (all three answer alike). A sheet has no permission of its own: reading it needs the right to read the record and changing it the right to update the record.
         */
        get: operations["getSheetVersion"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/sheets/{ownerObject}/{ownerId}/versions/{versionNo}/calculation": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The answers of the formulas of one version of a sheet
         * @description The server calculates every formula of the version from the sheet alone: every input cell is empty, and a sheet where the filler adds all the rows is calculated for one row. The answer of each formula is its kind (number, text, boolean or error) and its value as text; an error is its code, such as #DIV/0!, and is never hidden. Answers are computed when asked and are not stored. The sheets of the template are calculated together, so a formula that reads another sheet has its answer; the sheet parameter names the sheet whose answers are wanted (the first one when it is left out). Who may read it is the rule of getSheetVersion: NOT_FOUND for a version the caller may not see. NOT_FOUND for an object that cannot own a sheet, for a record that does not exist and for a record the caller may not read (all three answer alike). A sheet has no permission of its own: reading it needs the right to read the record and changing it the right to update the record.
         */
        get: operations["calculateSheetVersion"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/sheets/{ownerObject}/{ownerId}/versions/{versionNo}/grid": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Save the grid of a draft version
         * @description The body is the sheet itself (the schema SheetDocument of this document, format version 2; a document of the retired format version 1 is refused with format_retired), as JSON, and nothing else; the row version that was read goes in the version parameter. The size is checked before anything is parsed, from the length the client announces and again on the bytes read (so a body without a length is bounded too): PAYLOAD_TOO_LARGE above the limit of the organization. Then the grid is checked in a fixed order and the first stage with a problem answers alone, with every place of that stage under grid: VALIDATION_ERROR. A grid is stored in a canonical form, so the same grid always has the same hash. CONCURRENT_MODIFICATION (409) when the draft has changed since it was read, and nothing changes; CONFLICT for a version that is no longer a draft. FORBIDDEN for a caller who may read the record but not update it. Audited by the number, the size, the hash and counts, never by content. NOT_FOUND for an object that cannot own a sheet, for a record that does not exist and for a record the caller may not read (all three answer alike). A sheet has no permission of its own: reading it needs the right to read the record and changing it the right to update the record.
         */
        put: operations["saveSheetGrid"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/support-access": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Support-access requests of the organization
         * @description Who asked, why, and what became of it. For the administrators of the organization of the host. NOT_FOUND on the platform host.
         */
        get: operations["listSupportAccess"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/support-access/{grantId}/approve": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Approve a support-access request
         * @description Opens a window of at most the minutes asked for and four hours; it ends by itself. CONFLICT when the request is no longer open.
         */
        post: operations["approveSupportAccess"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/support-access/{grantId}/deny": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Deny a support-access request
         * @description CONFLICT when the request is no longer open.
         */
        post: operations["denySupportAccess"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/support-access/{grantId}/revoke": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * End an approved support access now
         * @description CONFLICT when the access is not approved.
         */
        post: operations["revokeSupportAccess"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The templates the caller may see, with the lifecycle of each
         * @description One page of templates, each with the numbers of its active, approved, in-review and draft versions and the state of the template as one word. The page is read through the record store, so a caller sees exactly the templates they may see: their own, all of them for a caller who may view every template, and those published to a group they are in. Filters: search (part of a name or a number), category (the identification), partA, retired and state. The state filter is applied to the page after it is read: a page can hold fewer rows than asked while nextCursor still goes on (filtered is true then). Sort: name, number or newest. canCreate says whether the screen may offer New; the request is decided again.
         */
        get: operations["listTemplates"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/audience-options": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The locations and departments a template can be published to
         * @description Every location of the organization's list with the departments that go with it, and for each department whether an administrator has set up a group for it. Needs the ability to publish sheets (FORBIDDEN otherwise).
         */
        get: operations["templateAudienceOptions"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/numbering-info": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * What the number of a template is made of, for the form while a person types
         * @description Takes the identification and the parts typed so far (all optional) and answers which of Part A and Part B the format of that identification reads, whether it ends in a serial, the number written so far, whether this combination already has numbers and, only for a caller who may set the identification, the next serial and the whole number. Advice only: nothing is reserved and the Save decides. NOT_FOUND for a caller who cannot read templates and on the platform host. A post, because what is typed does not belong in an address; nothing typed is logged.
         */
        post: operations["templateNumberingInfo"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/query": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * The templates the caller may see, for a search, a filter and an order
         * @description The same page as the list, for a question a list view holds: search (a name or a number, or a whole identification code or Part A), a filter (the closed query model of the record store, conditions combined with AND or OR), up to two sort keys, and a lifecycle state. A post, because the filter does not belong in an address. A field the caller may not read is answered like a field that does not exist, and an order or a filter that cannot use an index is bounded by the query engine's scan limit (and refused above it, naming the field). The page is read through the record store, so the caller sees exactly the templates they may see. Nothing typed is logged.
         */
        post: operations["queryTemplates"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/action-plan-rule": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Set the Action plan rule of a template
         * @description Needs the right to change the template (FORBIDDEN otherwise). enabled false switches the rule off: no score and no result are written for the template. enabled true with a labelId uses that cell label of the revision in use as the score (VALIDATION_ERROR for any other); without one the sheet's score marker is used. limit is the template's own limit in percent points, left out for the application's. actionTemplateId names the Action plan form, a document of the same application the caller can read. Audited by identifiers and yes or no values, never by a label, a limit or a document. NOT_FOUND for a template the caller cannot see, for one that does not exist and on the platform host (all alike). A template is visible by the rules of every record: the object permission, the private default of a template, and the shares.
         */
        put: operations["setTemplateActionPlanRule"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/change-requests": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The change requests of a template that the caller may see
         * @description Each request with its comments, newest first. canReview says whether the caller may see all requests and canRequest whether the screen may offer to ask for a change (a revision is in use, the template is not retired and no other change is in progress); inProgress says that one is. The flags only hide buttons. status narrows the list (OPEN, DECLINED or DONE). A comment says whether its place is still in the revision in use. NOT_FOUND for a template the caller cannot read, for one that does not exist and on the platform host (all alike), and for a request the caller may not see. A person sees their own requests; a person who may change the template sees all of them.
         */
        get: operations["listChangeRequests"];
        put?: never;
        /**
         * Ask for a change to a revision of a template
         * @description Needs only the right to read the template. The body is the register form (the request number the person types, what is asked, the basis, the horizontal deployment and the format that stops being used), the revision that was read and, if the person likes, places on the sheet; each place may name a row, a column, both (a cell) or neither (the template as a whole), and a row or column must be in that revision. The platform fills the rest of the register (document, revision, who and when, department). Nothing of the template changes. VALIDATION_ERROR names the box that is wrong. CONFLICT for a retired template, when no revision is in use, when another change is in progress on the template, when the organization has no approval process for change requests, and when a limit is reached. NOT_FOUND for a template the caller cannot read, for one that does not exist and on the platform host (all alike), and for a request the caller may not see. A person sees their own requests; a person who may change the template sees all of them.
         */
        post: operations["createChangeRequest"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/change-requests/register/file": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * The register form for a request about the template as an Excel file, to fill there
         * @description The typed parts the body carries (all may be empty) are written with the parts the platform fills. Every cell is text, never a formula. Nothing is stored or logged. NOT_FOUND for a template the caller cannot read.
         */
        post: operations["downloadChangeRequestRegisterDraft"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/change-requests/register/page": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Draw the register form for a request about the template, without making the request
         * @description For the screen that shows the Excel view while a person types: the typed parts are drawn with the parts the platform fills (the document, the revision in use, who asks and the department). Nothing is stored or logged. CONFLICT when no revision is in use. NOT_FOUND for a template the caller cannot read.
         */
        post: operations["drawChangeRequestRegister"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/change-requests/register/read": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Take the typed parts out of a filled register file
         * @description The body is the .xlsx file itself and nothing else. Only the parts a requester types are taken, from their places on the page; text anywhere else on the page is refused in plain words that name the place. The file is read under the limits of the spreadsheet upload and kept nowhere; the form is filled with the answer and the person raises the request from it. VALIDATION_ERROR for a file that is not a register, PAYLOAD_TOO_LARGE for a file over the limit, RATE_LIMITED when other files are being read. NOT_FOUND for a template the caller cannot read.
         */
        post: operations["readChangeRequestRegisterFile"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/change-requests/{requestId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One change request with its comments
         * @description NOT_FOUND for a template the caller cannot read, for one that does not exist and on the platform host (all alike), and for a request the caller may not see. A person sees their own requests; a person who may change the template sees all of them.
         */
        get: operations["getChangeRequest"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/change-requests/{requestId}/comments": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Add a comment to a change request
         * @description By the person who asked or by a person who may change the template, while the request is in progress. The place is checked against the revision the request read. CONFLICT when the request is closed or has the most comments. NOT_FOUND for a template the caller cannot read, for one that does not exist and on the platform host (all alike), and for a request the caller may not see. A person sees their own requests; a person who may change the template sees all of them.
         */
        post: operations["addChangeComment"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/change-requests/{requestId}/register": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The register form of a change request
         * @description The values of the Document Change Register form, one set of values for both views, with the form drawn as a sheet page for the Excel view. canComplete says whether the caller may complete the bottom of it now. NOT_FOUND for a template the caller cannot read, for one that does not exist and on the platform host (all alike), and for a request the caller may not see. A person sees their own requests; a person who may change the template sees all of them.
         */
        get: operations["getChangeRequestRegister"];
        /**
         * Complete the bottom of the register form of a change request
         * @description For the people asked to decide the request now (and the administrator), while it is in progress: the department, the format or document obsoleted with its day, who approved, the signature words, the effective day and the two answers. The new revision and the day it was published are stamped by the publish and cannot be written. The register is changed in place and is final once the request is answered. FORBIDDEN for anybody else, CONFLICT when the request is answered, CONCURRENT_MODIFICATION when the register changed since it was read. Audited by the names of the boxes that changed, never by what was written. NOT_FOUND for a template the caller cannot read, for one that does not exist and on the platform host (all alike), and for a request the caller may not see. A person sees their own requests; a person who may change the template sees all of them.
         */
        put: operations["completeChangeRequestRegister"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/change-requests/{requestId}/register/file": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The register form of a change request as an Excel file
         * @description The same values as the form, drawn on the page of the register. Every cell is text, never a formula. NOT_FOUND for a template the caller cannot read, for one that does not exist and on the platform host (all alike), and for a request the caller may not see. A person sees their own requests; a person who may change the template sees all of them.
         */
        get: operations["downloadChangeRequestRegister"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/change-requests/{requestId}/revised-copy": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Make the revised copy of the sheet for a change request
         * @description A draft that is a copy of the revision in use now, held for the request: people who only read the template never see it, and the revision in use is not edited. Only a person asked to decide the request now (and the administrator) may. It is made on demand and only once. FORBIDDEN for anybody else. CONFLICT when the request is answered or not waiting for an approval, when a copy or another draft already exists, or when no revision is in use. NOT_FOUND for a template the caller cannot read, for one that does not exist and on the platform host (all alike), and for a request the caller may not see. A person sees their own requests; a person who may change the template sees all of them.
         */
        post: operations["createRevisedCopy"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/context": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The context of a template: what identifies one fill-in of it and its period
         * @description dimension (NONE or PLANT) and grain (NONE, MONTH or YEAR) say how a fill-in of the template is identified and for which period; fromApplication says the template still has the default of its application; locked says the first fill-in was started, so the context never changes. canChange is true for a person who may change the template while it is not locked. NOT_FOUND for a template the caller cannot see, for one that does not exist and on the platform host (all alike). A template is visible by the rules of every record: the object permission, the private default of a template, and the shares.
         */
        get: operations["getTemplateContext"];
        /**
         * Set the context of a template
         * @description Needs the right to change the template. FORBIDDEN, in fixed words, without it. CONFLICT once a fill-in exists on the template (the context is fixed for good). Audited by the template's identifier and the two words, never by a name. NOT_FOUND for a template the caller cannot see, for one that does not exist and on the platform host (all alike). A template is visible by the rules of every record: the object permission, the private default of a template, and the shares.
         */
        put: operations["setTemplateContext"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/download": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The sheet of a template as an Excel file
         * @description The revision in use, or the one named by versionNo (a stored number) when the caller may read it, as an .xlsx file named after the template number and the revision. The file holds the sheet as people read it with the input cells empty and a footer row with the template number and the revision at its right. Every cell is text, never a formula. FORBIDDEN, in fixed words, when download is not allowed for the template and the caller may not publish: the option is checked here and a hidden button is not the rule. Audited by the template's identifier, the revision number and the size. NOT_FOUND for a template the caller cannot see, for one that does not exist and on the platform host (all alike). A template is visible by the rules of every record: the object permission, the private default of a template, and the shares.
         */
        get: operations["downloadTemplateSheet"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/fill-in-options": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Whether the caller may start a fill-in on a template
         * @description canStart is true when the caller holds the right to create fill-ins, the template is not retired and a version is in use; activeVersion is the version a fill-in started now would be made on. When canStart is false, reason says why in words for a person. The flag only hides a button: starting is decided again. NOT_FOUND for a template the caller cannot see, for one that does not exist and on the platform host (all alike). A template is visible by the rules of every record: the object permission, the private default of a template, and the shares.
         */
        get: operations["getFillInOptions"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/fill-ins": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Start a fill-in on the version of a template that is in use
         * @description Needs the right to create fill-ins (FORBIDDEN otherwise). The fill-in is pinned to the version in use at that moment for ever; the template and every other fill-in are untouched. The caller owns the new fill-in, and by the private default of the object nobody else sees it, apart from the people who may view every fill-in. CONFLICT for a retired template, when no version is in use and when the version moved while the request ran. Audited by the identifiers and the version number. For an application that asks for monthly fill-ins (MC2A) the body names the plant and the month (both may be left out: a person of one plant gets their plant, the month is this month); the caller must be plant head of a plant the document is published to, a month that has not begun is refused and one fill-in exists for a document, a plant and a month (CONFLICT otherwise). Any other application takes no body. NOT_FOUND for a template the caller cannot see, for one that does not exist and on the platform host (all alike). A template is visible by the rules of every record: the object permission, the private default of a template, and the shares.
         */
        post: operations["startFillIn"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/labels/{labelId}/details": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Set the reporting details of one label of a template
         * @description Needs the right to change the template (FORBIDDEN otherwise). The label is one the template had in a revision that was in use (NOT_FOUND otherwise). Every part may be left out and a part left out is cleared. No new revision is made. Audited by the template's and the label's identifiers and the number of parts set, never by a value. NOT_FOUND for a template the caller cannot see, for one that does not exist and on the platform host (all alike). A template is visible by the rules of every record: the object permission, the private default of a template, and the shares.
         */
        put: operations["setTemplateLabelDetails"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/lifecycle": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The lifecycle of one template and what the caller may do next
         * @description The numbers of its versions by status, the groups it is published to, and the flags canPublish, canUnpublish and canRetire. The flags only hide buttons: each act is decided again. NOT_FOUND for a template the caller cannot see, for one that does not exist and on the platform host (all alike). A template is visible by the rules of every record: the object permission, the private default of a template, and the shares.
         */
        get: operations["getTemplateLifecycle"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/options": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Set view only and allow download for a template
         * @description Needs the ability to publish sheets. viewOnly: nobody can start a fill-in from the template (the template can still be read). allowDownload: the sheet may be given as an Excel file to everybody who can read it; the people who may publish can always download. The options belong to the template, not to a revision, and may be changed while a revision is waiting for approval. Audited by the template's identifier and the two values, never by a name. NOT_FOUND for a template the caller cannot see, for one that does not exist and on the platform host (all alike). A template is visible by the rules of every record: the object permission, the private default of a template, and the shares.
         */
        put: operations["setTemplateSheetOptions"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/plants": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The plants a document is published to and whether the caller may change them
         * @description available: the document belongs to an application that publishes to plants. canPublish: the caller made it (or holds the ability), a Revision is in use and it is not retired; the flag only hides a button, each act is decided again. The plants with their reviewers are told only to a caller who may publish. NOT_FOUND for a document the caller cannot see, for one that does not exist and on the platform host (all alike).
         */
        get: operations["getTemplatePlants"];
        /**
         * Publish a document to its plants and choose the reviewers of each
         * @description Sets the whole: a plant listed and not published to yet is added (its plant heads can read the document and are told), a plant listed with other reviewers has them changed, and a plant published to and not listed is taken back (an empty list takes the document back from every plant). Every plant must have a group of plant heads with members and at least one reviewer; a reviewer is an active member or a public group. Every plant is checked before anything is shared: VALIDATION_ERROR with plants[i] or plants[i].reviewers[j] naming the place. A change of reviewers never reaches a review that is running. CONFLICT for a retired document and for one with no Revision in use. Audited by counts, never by a name. Allowed to the person who made the document and to a member who holds the ability to publish documents to plants (FORBIDDEN otherwise); CONFLICT for a document that does not belong to an application that publishes to plants. NOT_FOUND for a document the caller cannot see, for one that does not exist and on the platform host (all alike).
         */
        put: operations["publishTemplateToPlants"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/plants/action-plan-form": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The Action plan form of a document and the documents it can be chosen from
         * @description The document a plant head fills when a fill-in of this document scores below the limit. The choices are the documents of the same application the caller can read (the record store decides), told only to a caller who may change it. NOT_FOUND for a document the caller cannot see, for one that does not exist and on the platform host (all alike).
         */
        get: operations["getTemplateActionPlanForm"];
        /**
         * Name the Action plan form of a document, or take it back
         * @description Names another document of the same application that the caller can read; with no document it takes the form back. It changes no fill-in that exists. Audited by the identifier of the document. Allowed to the person who made the document and to a member who holds the ability to publish documents to plants (FORBIDDEN otherwise); CONFLICT for a document that does not belong to an application that publishes to plants. NOT_FOUND for a document the caller cannot see, for one that does not exist and on the platform host (all alike).
         */
        put: operations["setTemplateActionPlanForm"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/plants/options": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The plants a document can be published to
         * @description Every location of the organization's list with whether a group of plant heads is set up for it; a location without one cannot be published to. Allowed to the person who made the document and to a member who holds the ability to publish documents to plants (FORBIDDEN otherwise); CONFLICT for a document that does not belong to an application that publishes to plants. NOT_FOUND for a document the caller cannot see, for one that does not exist and on the platform host (all alike).
         */
        get: operations["templatePlantOptions"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/plants/reviewer-choices": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * The people and groups a reviewer can be chosen from
         * @description At most 20 active members and 20 public groups whose name contains the text; a person needs the text to match, so the answer cannot be used to list the directory. The text is typed by a person, so it travels in the body and is never logged. Allowed to the person who made the document and to a member who holds the ability to publish documents to plants (FORBIDDEN otherwise); CONFLICT for a document that does not belong to an application that publishes to plants. NOT_FOUND for a document the caller cannot see, for one that does not exist and on the platform host (all alike).
         */
        post: operations["templatePlantReviewerChoices"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/publish": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Publish an approved version to the people of departments
         * @description Needs the ability to publish sheets. Makes the approved version (the latest one when versionNo is left out) the one in use, replacing the one that was, and shares the template, read only, with the group an administrator set up for each location and department asked for. A group published to and not asked for again is taken back. Every pair is checked before anything is shared and a pair that cannot be published to refuses the whole request: VALIDATION_ERROR with audiences[i] naming it (no group is set up, several are, the group was removed or has no members). CONFLICT for a retired template or when there is nothing approved to publish. Allowed while another version is in review. Audited by counts and version numbers, never by a name. NOT_FOUND for a template the caller cannot see, for one that does not exist and on the platform host (all alike). A template is visible by the rules of every record: the object permission, the private default of a template, and the shares.
         */
        post: operations["publishTemplate"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/reporting": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The labels of a template with their reporting details, and its Action plan rule
         * @description The labels of the revision in use with what the template says about each for a report (unit, how to total, which way is better, a target label, two thresholds), and the Action plan rule: chosen is false for a template that keeps the sheet's score marker and the application's limit. The details and the rule belong to the template, not to a revision. canChange is true for a person who may change the template. NOT_FOUND for a template the caller cannot see, for one that does not exist and on the platform host (all alike). A template is visible by the rules of every record: the object permission, the private default of a template, and the shares.
         */
        get: operations["getTemplateReporting"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/retire": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Retire a template for good
         * @description Needs the ability to retire sheets. The template is marked retired and its version in use ends as retired; nothing is deleted, the number is never given again and the people it was published to still read it. CONFLICT while a version waits for approval (recall it or let it finish first) and for a template that is already retired. NOT_FOUND for a template the caller cannot see, for one that does not exist and on the platform host (all alike). A template is visible by the rules of every record: the object permission, the private default of a template, and the shares.
         */
        post: operations["retireTemplate"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/suggestion-options": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The locations and departments an approver may suggest for a template
         * @description The same lists as the publish dialog, for the popup of an approval step that asks for an audience. Needs only that the caller can see the template (NOT_FOUND otherwise), not the ability to publish: a suggestion shares nothing. The lists are the organization's own words.
         */
        get: operations["templateSuggestionOptions"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/templates/{templateId}/unpublish": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Take a template back from the people it was published to
         * @description Needs the ability to publish sheets. The version in use is approved again (not in use) and exactly the shares the publish made are removed; a share somebody gave by hand stays. CONFLICT when the template is not published. NOT_FOUND for a template the caller cannot see, for one that does not exist and on the platform host (all alike). A template is visible by the rules of every record: the object permission, the private default of a template, and the shares.
         */
        post: operations["unpublishTemplate"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/tenant/current": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The organization of this host name
         * @description Answers with the organization the request's host name addresses. A host that addresses no organization, or an unknown one, is NOT_FOUND; a suspended, deactivated or not yet open one is TENANT_UNAVAILABLE. The organization can never be chosen by a header, parameter or body.
         */
        get: operations["getCurrentTenant"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/usage": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The limits on the public API and how much is used
         * @description Needs usage.view. The organization's limits and the limit of each connected application, with what has been used in the current window: numbers only. Reading it costs nothing against the limits. NOT_FOUND on the platform host.
         */
        get: operations["getApiUsage"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The organization's webhooks
         * @description Needs webhooks.view. Never holds a secret. NOT_FOUND on the platform host and for a webhook of another organization.
         */
        get: operations["listWebhooks"];
        put?: never;
        /**
         * Make a webhook
         * @description Needs webhooks.view and webhooks.manage. The webhook acts as the person who makes it, for ever, and starts switched off until its address answers a test. The answer carries the signing secret once and is never cached; the platform cannot show it again. Nothing typed is logged.
         */
        post: operations["createWebhook"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks/catalogue": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * What a webhook can ask for and how it works
         * @description Needs webhooks.view. The events, the version of the message, the words about whom a webhook acts as and about duplicates. The screens draw their choices from this and hold no list of their own.
         */
        get: operations["getWebhookCatalogue"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One webhook
         * @description Needs webhooks.view. NOT_FOUND on the platform host and for a webhook of another organization.
         */
        get: operations["getWebhook"];
        /**
         * Change a webhook that is switched off
         * @description Needs webhooks.view, webhooks.manage and the version read. A change of the address, the events or the objects makes the last test void. A webhook that is switched on is switched off first. It cannot change whom the webhook acts as.
         */
        put: operations["updateWebhook"];
        post?: never;
        /**
         * Remove a webhook
         * @description Needs webhooks.view and webhooks.manage. What was waiting is set aside as skipped and the signing secrets are removed; the delivery log is kept for its retention.
         */
        delete: operations["removeWebhook"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks/{id}/deliveries": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The delivery log of a webhook, newest first
         * @description Needs webhooks.view. Identifiers, a state and a stable reason: never a payload, a header or an answer. Filter by one or more states; pass the next value back as before to read on.
         */
        get: operations["listWebhookDeliveries"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks/{id}/deliveries/replay": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Send the deliveries that were set aside again
         * @description Needs webhooks.view and webhooks.replay. At most 500 a call, oldest first; the answer says whether more remain.
         */
        post: operations["replayWebhookDeliveries"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks/{id}/deliveries/{delivery}/attempts": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The attempts of one delivery
         * @description Needs webhooks.view. When, how long, how it ended, a stable reason and the class of the answer.
         */
        get: operations["listWebhookAttempts"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks/{id}/deliveries/{delivery}/replay": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Send one delivery that was set aside again
         * @description Needs webhooks.view and webhooks.replay. A new generation of the same delivery, with the same delivery identifier; two clicks make one. Only a delivery that was set aside can be sent again.
         */
        post: operations["replayWebhookDelivery"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks/{id}/disable": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Switch a webhook off
         * @description Needs webhooks.view and webhooks.manage. Takes effect at once: what is waiting stays in the queue, which is bounded, until the webhook is switched on again.
         */
        post: operations["disableWebhook"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks/{id}/enable": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Switch a verified webhook on
         * @description Needs webhooks.view, webhooks.manage and the version read. Only after a successful test of exactly the current address, and only while the member it acts as can act.
         */
        post: operations["enableWebhook"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks/{id}/secret/end-overlap": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Stop the old signing secret now
         * @description Needs webhooks.view and webhooks.manage. Ends the overlap of a replaced secret at once.
         */
        post: operations["endWebhookSecretOverlap"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks/{id}/secret/rotate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Replace the signing secret
         * @description Needs webhooks.view and webhooks.manage. The new secret is current at once and is shown once, never cached. The old one keeps signing too for the hours asked (0 to 24) so a receiver can change over; 0 ends it at once, which is the answer to a leaked secret.
         */
        post: operations["rotateWebhookSecret"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks/{id}/test": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Send a signed test message to the address
         * @description Needs webhooks.view and webhooks.manage. One bounded call outside any transaction; at most one test of a webhook every few seconds. The answer is a stable reason and the platform's own sentence, never anything the receiver said. A success verifies the address as it stands.
         */
        post: operations["testWebhook"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/workflows/executions": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The executions of workflows
         * @description Newest first, one page at a time, with filters for the workflow, the object, the status, the trigger, the record and the time the execution was queued. dead=true lists the dead letters (the same as status=DEAD_LETTERED). For members who may view workflows. NOT_FOUND on the platform host, FORBIDDEN without the ability, VALIDATION_ERROR for a filter that is malformed.
         */
        get: operations["listWorkflowExecutions"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/workflows/executions/dead-letters/summary": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * How many dead letters wait for a person
         * @description Counted by workflow and stable reason, the largest group first. A dead letter that has been replayed is not counted. For members who may view workflows.
         */
        get: operations["getWorkflowDeadLetterSummary"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/workflows/executions/replay": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Run several dead letters again
         * @description At most 200. One result per execution, each in a savepoint of its own: one that cannot be replayed does not stop the others, and there is no all-or-nothing form. Needs workflows.replay.
         */
        post: operations["replayWorkflowExecutions"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/workflows/executions/{executionId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One execution with its steps
         * @description Each step shows its status, how many attempts ended, when the next one is due and the stable reason and failure type of the last failure; never a value. NOT_FOUND for an execution the organization does not have.
         */
        get: operations["getWorkflowExecution"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/workflows/executions/{executionId}/cancel": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Cancel an execution that has not started
         * @description For an execution that is queued, including one that waits for its next attempt. CONFLICT when it is running or finished. Needs workflows.manage.
         */
        post: operations["cancelWorkflowExecution"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/workflows/executions/{executionId}/replay": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Run a dead letter again
         * @description Makes a new execution that resumes at the step that failed, or a later one named in fromStep (a step that completed is never run again), against the record as it is now. The condition is not judged again. Replaying twice, or at the same moment, makes one new execution: the answer is then ALREADY_REPLAYED with the one that exists. Only a dead letter is replayed (NOT_REPLAYABLE). A switched-off or removed workflow, a missing plan feature and a record that is gone end the replay as for any execution. Needs workflows.replay. NOT_FOUND for an execution the organization does not have.
         */
        post: operations["replayWorkflowExecution"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/workflows/parked-events": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Events the platform gave up on that workflows depend on
         * @description The record events and releases whose handlers kept failing and were set aside (at most 200, newest first). Never the payload. For members who may view workflows.
         */
        get: operations["listWorkflowParkedEvents"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/workflows/parked-events/{eventId}/redrive": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Put a parked event back
         * @description The event is delivered again as if it were new. Handlers that already handled it skip it, so nothing is done twice; one that did not handles it now (a release whose schedules were never made makes them). Redriving twice changes nothing the second time (NOT_FOUND). Needs workflows.replay.
         */
        post: operations["redriveWorkflowParkedEvent"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
}
export type webhooks = Record<string, never>;
export interface components {
    schemas: {
        AbilityInfo: {
            description: string;
            key: string;
            name: string;
        };
        AcceptInvitationRequest: {
            displayName?: string;
            password: string;
            token: string;
        };
        AccessPolicyRef: {
            /** Format: uuid */
            id: string;
            licenceType?: string;
            name: string;
        };
        AccessPolicyView: {
            abilities: string[];
            description: string;
            /** Format: int32 */
            groups?: number;
            /** Format: uuid */
            id: string;
            managed: boolean;
            /** Format: int32 */
            members?: number;
            name: string;
            requiredLicenceType?: string;
        };
        ActionPlanChoice: {
            /** Format: uuid */
            id: string;
            name?: string;
            number?: string;
        };
        ActionPlanFormView: {
            actionName?: string;
            /** Format: uuid */
            actionTemplateId?: string;
            available: boolean;
            canChange: boolean;
            choices: components["schemas"]["ActionPlanChoice"][];
        };
        ActionPlanRuleView: {
            /** Format: uuid */
            actionTemplateId?: string;
            /** Format: int32 */
            applicationLimit?: number;
            chosen: boolean;
            enabled: boolean;
            labelId?: string;
            limit?: string;
        };
        ActionPlanStateView: {
            /** Format: uuid */
            actionPlanId?: string;
            canStart: boolean;
            needed: boolean;
            reason?: string;
            started: boolean;
        };
        AddCatalogueItemRequest: {
            key: string;
            name: string;
        };
        AddFieldValueRequest: {
            controllingValues?: string[];
            label?: string;
            value: string;
        };
        AddGroupMemberRequest: {
            /** Format: uuid */
            groupId?: string;
            /** Format: uuid */
            membershipId?: string;
        };
        AddLicenceTypeRequest: {
            key: string;
            kind?: string;
            name: string;
        };
        AddedFieldValueView: {
            added: boolean;
            controllingValues: string[];
            label: string;
            value: string;
        };
        AdvanceNumberingCounterRequest: {
            /** Format: int64 */
            nextValue: number;
            values: {
                [key: string]: string;
            };
        };
        ApiError: {
            code: components["schemas"]["ErrorCode"];
            fields?: {
                [key: string]: string[];
            };
            message: string;
            requestId: string;
            traceId?: string;
        };
        ApiErrorResponse: {
            error: components["schemas"]["ApiError"];
        };
        /** @description The permanent name of a layout, a record page, an application, a tab or a custom page. It ends with __c. */
        ApiNameShape: string;
        ApiPageResponseApprovalInstanceSummaryView: {
            data: components["schemas"]["ApprovalInstanceSummaryView"][];
            pagination: components["schemas"]["Pagination"];
        };
        ApiPageResponseApprovalTaskView: {
            data: components["schemas"]["ApprovalTaskView"][];
            pagination: components["schemas"]["Pagination"];
        };
        ApiPageResponseAuditEventView: {
            data: components["schemas"]["AuditEventView"][];
            pagination: components["schemas"]["Pagination"];
        };
        ApiPageResponseNotificationView: {
            data: components["schemas"]["NotificationView"][];
            pagination: components["schemas"]["Pagination"];
        };
        ApiPageResponsePlatformOrganizationSummary: {
            data: components["schemas"]["PlatformOrganizationSummary"][];
            pagination: components["schemas"]["Pagination"];
        };
        ApiPageResponseQueriedRecordView: {
            data: components["schemas"]["QueriedRecordView"][];
            pagination: components["schemas"]["Pagination"];
        };
        ApiPageResponseRecordView: {
            data: components["schemas"]["RecordView"][];
            pagination: components["schemas"]["Pagination"];
        };
        ApiPageResponseReportDashboardListView: {
            data: components["schemas"]["ReportDashboardListView"][];
            pagination: components["schemas"]["Pagination"];
        };
        ApiPageResponseReportDefinitionView: {
            data: components["schemas"]["ReportDefinitionView"][];
            pagination: components["schemas"]["Pagination"];
        };
        ApiPageResponseWorkflowExecutionView: {
            data: components["schemas"]["WorkflowExecutionView"][];
            pagination: components["schemas"]["Pagination"];
        };
        ApiResponseAccessPolicyView: {
            data: components["schemas"]["AccessPolicyView"];
        };
        ApiResponseActionPlanFormView: {
            data: components["schemas"]["ActionPlanFormView"];
        };
        ApiResponseActionPlanStateView: {
            data: components["schemas"]["ActionPlanStateView"];
        };
        ApiResponseAddedFieldValueView: {
            data: components["schemas"]["AddedFieldValueView"];
        };
        ApiResponseApplicationSettingsView: {
            data: components["schemas"]["ApplicationSettingsView"];
        };
        ApiResponseApplicationView: {
            data: components["schemas"]["ApplicationView"];
        };
        ApiResponseApprovalCatalogueView: {
            data: components["schemas"]["ApprovalCatalogueView"];
        };
        ApiResponseApprovalChoicesView: {
            data: components["schemas"]["ApprovalChoicesView"];
        };
        ApiResponseApprovalDelegationView: {
            data: components["schemas"]["ApprovalDelegationView"];
        };
        ApiResponseApprovalInboxSummaryView: {
            data: components["schemas"]["ApprovalInboxSummaryView"];
        };
        ApiResponseApprovalInstanceView: {
            data: components["schemas"]["ApprovalInstanceView"];
        };
        ApiResponseApprovalProcessCheckView: {
            data: components["schemas"]["ApprovalProcessCheckView"];
        };
        ApiResponseApprovalProcessView: {
            data: components["schemas"]["ApprovalProcessView"];
        };
        ApiResponseApprovalReportDatasetView: {
            data: components["schemas"]["ApprovalReportDatasetView"];
        };
        ApiResponseApprovalReportResultView: {
            data: components["schemas"]["ApprovalReportResultView"];
        };
        ApiResponseApprovalResolutionView: {
            data: components["schemas"]["ApprovalResolutionView"];
        };
        ApiResponseAudienceOptionsView: {
            data: components["schemas"]["AudienceOptionsView"];
        };
        ApiResponseAuthorizationDecisionView: {
            data: components["schemas"]["AuthorizationDecisionView"];
        };
        ApiResponseAuthorizationRequestView: {
            data: components["schemas"]["AuthorizationRequestView"];
        };
        ApiResponseAutomationHealthView: {
            data: components["schemas"]["AutomationHealthView"];
        };
        ApiResponseBoolean: {
            data: boolean;
        };
        ApiResponseBulkRecordsResponse: {
            data: components["schemas"]["BulkRecordsResponse"];
        };
        ApiResponseCatalogueItem: {
            data: components["schemas"]["CatalogueItem"];
        };
        ApiResponseChangeRequestPage: {
            data: components["schemas"]["ChangeRequestPage"];
        };
        ApiResponseChangeRequestView: {
            data: components["schemas"]["ChangeRequestView"];
        };
        ApiResponseChangeRequestsView: {
            data: components["schemas"]["ChangeRequestsView"];
        };
        ApiResponseChangeSetReportView: {
            data: components["schemas"]["ChangeSetReportView"];
        };
        ApiResponseChangeSetView: {
            data: components["schemas"]["ChangeSetView"];
        };
        ApiResponseCircuitView: {
            data: components["schemas"]["CircuitView"];
        };
        ApiResponseConnectedAppCatalogue: {
            data: components["schemas"]["ConnectedAppCatalogue"];
        };
        ApiResponseConnectedAppDetail: {
            data: components["schemas"]["ConnectedAppDetail"];
        };
        ApiResponseCredentialView: {
            data: components["schemas"]["CredentialView"];
        };
        ApiResponseCurrentUser: {
            data: components["schemas"]["CurrentUser"];
        };
        ApiResponseCustomPageAssetView: {
            data: components["schemas"]["CustomPageAssetView"];
        };
        ApiResponseCustomPageScriptView: {
            data: components["schemas"]["CustomPageScriptView"];
        };
        ApiResponseCustomPageView: {
            data: components["schemas"]["CustomPageView"];
        };
        ApiResponseDataAccessView: {
            data: components["schemas"]["DataAccessView"];
        };
        ApiResponseDataCatalogue: {
            data: components["schemas"]["DataCatalogue"];
        };
        ApiResponseDeliveryView: {
            data: components["schemas"]["DeliveryView"];
        };
        ApiResponseEmbeddedTokenView: {
            data: components["schemas"]["EmbeddedTokenView"];
        };
        ApiResponseExpressionCheckView: {
            data: components["schemas"]["ExpressionCheckView"];
        };
        ApiResponseExpressionTestView: {
            data: components["schemas"]["ExpressionTestView"];
        };
        ApiResponseFieldView: {
            data: components["schemas"]["FieldView"];
        };
        ApiResponseFillInOptionsView: {
            data: components["schemas"]["FillInOptionsView"];
        };
        ApiResponseFillInPage: {
            data: components["schemas"]["FillInPage"];
        };
        ApiResponseFillInStartedView: {
            data: components["schemas"]["FillInStartedView"];
        };
        ApiResponseFillInSubmittedView: {
            data: components["schemas"]["FillInSubmittedView"];
        };
        ApiResponseFlowLimitsView: {
            data: components["schemas"]["FlowLimitsView"];
        };
        ApiResponseFormulaRecalculationView: {
            data: components["schemas"]["FormulaRecalculationView"];
        };
        ApiResponseGroupView: {
            data: components["schemas"]["GroupView"];
        };
        ApiResponseImportJobView: {
            data: components["schemas"]["ImportJobView"];
        };
        ApiResponseInboundResultView: {
            data: components["schemas"]["InboundResultView"];
        };
        ApiResponseIntegrationHealthView: {
            data: components["schemas"]["IntegrationHealthView"];
        };
        ApiResponseIntegrationTestView: {
            data: components["schemas"]["IntegrationTestView"];
        };
        ApiResponseIntegrationView: {
            data: components["schemas"]["IntegrationView"];
        };
        ApiResponseInvitationAccepted: {
            data: components["schemas"]["InvitationAccepted"];
        };
        ApiResponseInvitationPreview: {
            data: components["schemas"]["InvitationPreview"];
        };
        ApiResponseLayoutAssignmentView: {
            data: components["schemas"]["LayoutAssignmentView"];
        };
        ApiResponseLayoutResolutionView: {
            data: components["schemas"]["LayoutResolutionView"];
        };
        ApiResponseLayoutView: {
            data: components["schemas"]["LayoutView"];
        };
        ApiResponseLicenceTypeItem: {
            data: components["schemas"]["LicenceTypeItem"];
        };
        ApiResponseListAbilityInfo: {
            data: components["schemas"]["AbilityInfo"][];
        };
        ApiResponseListAccessPolicyView: {
            data: components["schemas"]["AccessPolicyView"][];
        };
        ApiResponseListApplicationView: {
            data: components["schemas"]["ApplicationView"][];
        };
        ApiResponseListApprovalDelegationView: {
            data: components["schemas"]["ApprovalDelegationView"][];
        };
        ApiResponseListApprovalPersonView: {
            data: components["schemas"]["ApprovalPersonView"][];
        };
        ApiResponseListApprovalProcessView: {
            data: components["schemas"]["ApprovalProcessView"][];
        };
        ApiResponseListAttemptView: {
            data: components["schemas"]["AttemptView"][];
        };
        ApiResponseListAuthorisedApplicationView: {
            data: components["schemas"]["AuthorisedApplicationView"][];
        };
        ApiResponseListAuthorshipView: {
            data: components["schemas"]["AuthorshipView"][];
        };
        ApiResponseListCatalogueItem: {
            data: components["schemas"]["CatalogueItem"][];
        };
        ApiResponseListChangeSetView: {
            data: components["schemas"]["ChangeSetView"][];
        };
        ApiResponseListConnectedAppView: {
            data: components["schemas"]["ConnectedAppView"][];
        };
        ApiResponseListConnectorTypeView: {
            data: components["schemas"]["ConnectorTypeView"][];
        };
        ApiResponseListCredentialView: {
            data: components["schemas"]["CredentialView"][];
        };
        ApiResponseListCustomPageView: {
            data: components["schemas"]["CustomPageView"][];
        };
        ApiResponseListDeliveryView: {
            data: components["schemas"]["DeliveryView"][];
        };
        ApiResponseListFieldTypeView: {
            data: components["schemas"]["FieldTypeView"][];
        };
        ApiResponseListFormulaReportItemView: {
            data: components["schemas"]["FormulaReportItemView"][];
        };
        ApiResponseListFunctionView: {
            data: components["schemas"]["FunctionView"][];
        };
        ApiResponseListGroupView: {
            data: components["schemas"]["GroupView"][];
        };
        ApiResponseListImportJobView: {
            data: components["schemas"]["ImportJobView"][];
        };
        ApiResponseListIntegrationHealthView: {
            data: components["schemas"]["IntegrationHealthView"][];
        };
        ApiResponseListIntegrationView: {
            data: components["schemas"]["IntegrationView"][];
        };
        ApiResponseListInvitationView: {
            data: components["schemas"]["InvitationView"][];
        };
        ApiResponseListLayoutAssignmentView: {
            data: components["schemas"]["LayoutAssignmentView"][];
        };
        ApiResponseListLayoutView: {
            data: components["schemas"]["LayoutView"][];
        };
        ApiResponseListLicencePoolView: {
            data: components["schemas"]["LicencePoolView"][];
        };
        ApiResponseListLicenceTypeItem: {
            data: components["schemas"]["LicenceTypeItem"][];
        };
        ApiResponseListListViewView: {
            data: components["schemas"]["ListViewView"][];
        };
        ApiResponseListLookupOptionView: {
            data: components["schemas"]["LookupOptionView"][];
        };
        ApiResponseListMappingView: {
            data: components["schemas"]["MappingView"][];
        };
        ApiResponseListMemberView: {
            data: components["schemas"]["MemberView"][];
        };
        ApiResponseListMyApplicationView: {
            data: components["schemas"]["MyApplicationView"][];
        };
        ApiResponseListObjectSharingView: {
            data: components["schemas"]["ObjectSharingView"][];
        };
        ApiResponseListObjectSummaryView: {
            data: components["schemas"]["ObjectSummaryView"][];
        };
        ApiResponseListOrganizationSummary: {
            data: components["schemas"]["OrganizationSummary"][];
        };
        ApiResponseListParkedEventView: {
            data: components["schemas"]["ParkedEventView"][];
        };
        ApiResponseListPlanInfo: {
            data: components["schemas"]["PlanInfo"][];
        };
        ApiResponseListPlatformPersonView: {
            data: components["schemas"]["PlatformPersonView"][];
        };
        ApiResponseListProfileView: {
            data: components["schemas"]["ProfileView"][];
        };
        ApiResponseListRecordApprovalHistoryView: {
            data: components["schemas"]["RecordApprovalHistoryView"][];
        };
        ApiResponseListRecordFileView: {
            data: components["schemas"]["RecordFileView"][];
        };
        ApiResponseListRecordPageAssignmentView: {
            data: components["schemas"]["RecordPageAssignmentView"][];
        };
        ApiResponseListRecordPageView: {
            data: components["schemas"]["RecordPageView"][];
        };
        ApiResponseListRecordShareView: {
            data: components["schemas"]["RecordShareView"][];
        };
        ApiResponseListRecordTypeAssignmentView: {
            data: components["schemas"]["RecordTypeAssignmentView"][];
        };
        ApiResponseListRecordTypeView: {
            data: components["schemas"]["RecordTypeView"][];
        };
        ApiResponseListReleaseView: {
            data: components["schemas"]["ReleaseView"][];
        };
        ApiResponseListReportDatasetEntryView: {
            data: components["schemas"]["ReportDatasetEntryView"][];
        };
        ApiResponseListRoleView: {
            data: components["schemas"]["RoleView"][];
        };
        ApiResponseListSessionInfo: {
            data: components["schemas"]["SessionInfo"][];
        };
        ApiResponseListShareTargetView: {
            data: components["schemas"]["ShareTargetView"][];
        };
        ApiResponseListSharingRuleView: {
            data: components["schemas"]["SharingRuleView"][];
        };
        ApiResponseListSupportAccessView: {
            data: components["schemas"]["SupportAccessView"][];
        };
        ApiResponseListTabView: {
            data: components["schemas"]["TabView"][];
        };
        ApiResponseListValidationRuleView: {
            data: components["schemas"]["ValidationRuleView"][];
        };
        ApiResponseListViewView: {
            data: components["schemas"]["ListViewView"];
        };
        ApiResponseListWebhookAttemptView: {
            data: components["schemas"]["WebhookAttemptView"][];
        };
        ApiResponseListWebhookView: {
            data: components["schemas"]["WebhookView"][];
        };
        ApiResponseListWorkflowView: {
            data: components["schemas"]["WorkflowView"][];
        };
        ApiResponseLookupLabelsView: {
            data: components["schemas"]["LookupLabelsView"];
        };
        ApiResponseMappingCatalogueView: {
            data: components["schemas"]["MappingCatalogueView"];
        };
        ApiResponseMappingDryRunView: {
            data: components["schemas"]["MappingDryRunView"];
        };
        ApiResponseMappingView: {
            data: components["schemas"]["MappingView"];
        };
        ApiResponseMemberAccessView: {
            data: components["schemas"]["MemberAccessView"];
        };
        ApiResponseNewClientSecret: {
            data: components["schemas"]["NewClientSecret"];
        };
        ApiResponseNewWebhookSecret: {
            data: components["schemas"]["NewWebhookSecret"];
        };
        ApiResponseNotificationOpenView: {
            data: components["schemas"]["NotificationOpenView"];
        };
        ApiResponseNotificationPreferencesView: {
            data: components["schemas"]["NotificationPreferencesView"];
        };
        ApiResponseNotificationSummaryView: {
            data: components["schemas"]["NotificationSummaryView"];
        };
        ApiResponseNotificationTemplateCheckView: {
            data: components["schemas"]["NotificationTemplateCheckView"];
        };
        ApiResponseNotificationTemplateView: {
            data: components["schemas"]["NotificationTemplateView"];
        };
        ApiResponseNotificationTemplatesView: {
            data: components["schemas"]["NotificationTemplatesView"];
        };
        ApiResponseNumberingCountersView: {
            data: components["schemas"]["NumberingCountersView"];
        };
        ApiResponseNumberingInfoView: {
            data: components["schemas"]["NumberingInfoView"];
        };
        ApiResponseNumberingPreviewView: {
            data: components["schemas"]["NumberingPreviewView"];
        };
        ApiResponseNumberingSettingView: {
            data: components["schemas"]["NumberingSettingView"];
        };
        ApiResponseNumberingSettingsView: {
            data: components["schemas"]["NumberingSettingsView"];
        };
        ApiResponseObjectFormView: {
            data: components["schemas"]["ObjectFormView"];
        };
        ApiResponseObjectIndexStatusView: {
            data: components["schemas"]["ObjectIndexStatusView"];
        };
        ApiResponseObjectRelationshipsView: {
            data: components["schemas"]["ObjectRelationshipsView"];
        };
        ApiResponseObjectReportDatasetView: {
            data: components["schemas"]["ObjectReportDatasetView"];
        };
        ApiResponseObjectReportResultView: {
            data: components["schemas"]["ObjectReportResultView"];
        };
        ApiResponseObjectSharingView: {
            data: components["schemas"]["ObjectSharingView"];
        };
        ApiResponseObjectView: {
            data: components["schemas"]["ObjectView"];
        };
        ApiResponseOrganizationCreated: {
            data: components["schemas"]["OrganizationCreated"];
        };
        ApiResponseOrganizationLimitsView: {
            data: components["schemas"]["OrganizationLimitsView"];
        };
        ApiResponsePlanInfo: {
            data: components["schemas"]["PlanInfo"];
        };
        ApiResponsePlantPublicationState: {
            data: components["schemas"]["PlantPublicationState"];
        };
        ApiResponsePlatformOrganizationDetail: {
            data: components["schemas"]["PlatformOrganizationDetail"];
        };
        ApiResponsePlatformOrganizationSummary: {
            data: components["schemas"]["PlatformOrganizationSummary"];
        };
        ApiResponsePlatformPersonView: {
            data: components["schemas"]["PlatformPersonView"];
        };
        ApiResponsePlatformStatus: {
            data: components["schemas"]["PlatformStatus"];
        };
        ApiResponseProfileView: {
            data: components["schemas"]["ProfileView"];
        };
        ApiResponseRecordApprovalView: {
            data: components["schemas"]["RecordApprovalView"];
        };
        ApiResponseRecordCheckView: {
            data: components["schemas"]["RecordCheckView"];
        };
        ApiResponseRecordFileView: {
            data: components["schemas"]["RecordFileView"];
        };
        ApiResponseRecordPageAssignmentView: {
            data: components["schemas"]["RecordPageAssignmentView"];
        };
        ApiResponseRecordPageDescriptorView: {
            data: components["schemas"]["RecordPageDescriptorView"];
        };
        ApiResponseRecordPageResolutionView: {
            data: components["schemas"]["RecordPageResolutionView"];
        };
        ApiResponseRecordPageView: {
            data: components["schemas"]["RecordPageView"];
        };
        ApiResponseRecordShareView: {
            data: components["schemas"]["RecordShareView"];
        };
        ApiResponseRecordTypeAssignmentView: {
            data: components["schemas"]["RecordTypeAssignmentView"];
        };
        ApiResponseRecordTypeView: {
            data: components["schemas"]["RecordTypeView"];
        };
        ApiResponseRecordView: {
            data: components["schemas"]["RecordView"];
        };
        ApiResponseRegisterFileView: {
            data: components["schemas"]["RegisterFileView"];
        };
        ApiResponseRegisterView: {
            data: components["schemas"]["RegisterView"];
        };
        ApiResponseReleaseView: {
            data: components["schemas"]["ReleaseView"];
        };
        ApiResponseReplayView: {
            data: components["schemas"]["ReplayView"];
        };
        ApiResponseReportChartKindsView: {
            data: components["schemas"]["ReportChartKindsView"];
        };
        ApiResponseReportColumnsView: {
            data: components["schemas"]["ReportColumnsView"];
        };
        ApiResponseReportDashboardFiltersView: {
            data: components["schemas"]["ReportDashboardFiltersView"];
        };
        ApiResponseReportDashboardHomeView: {
            data: components["schemas"]["ReportDashboardHomeView"];
        };
        ApiResponseReportDashboardOpenView: {
            data: components["schemas"]["ReportDashboardOpenView"];
        };
        ApiResponseReportDatasetView: {
            data: components["schemas"]["ReportDatasetView"];
        };
        ApiResponseReportDefinitionRunView: {
            data: components["schemas"]["ReportDefinitionRunView"];
        };
        ApiResponseReportDefinitionView: {
            data: components["schemas"]["ReportDefinitionView"];
        };
        ApiResponseReportResultView: {
            data: components["schemas"]["ReportResultView"];
        };
        ApiResponseRequestAccepted: {
            data: components["schemas"]["RequestAccepted"];
        };
        ApiResponseReviewerChoices: {
            data: components["schemas"]["ReviewerChoices"];
        };
        ApiResponseRoleView: {
            data: components["schemas"]["RoleView"];
        };
        ApiResponseRoutingView: {
            data: components["schemas"]["RoutingView"];
        };
        ApiResponseSharingRuleView: {
            data: components["schemas"]["SharingRuleView"];
        };
        ApiResponseSheetCalculationView: {
            data: components["schemas"]["SheetCalculationView"];
        };
        ApiResponseSheetFillSummaryView: {
            data: components["schemas"]["SheetFillSummaryView"];
        };
        ApiResponseSheetFillTabsView: {
            data: components["schemas"]["SheetFillTabsView"];
        };
        ApiResponseSheetFillView: {
            data: components["schemas"]["SheetFillView"];
        };
        ApiResponseSheetImportResultView: {
            data: components["schemas"]["SheetImportResultView"];
        };
        ApiResponseSheetVersionSummaryView: {
            data: components["schemas"]["SheetVersionSummaryView"];
        };
        ApiResponseSheetVersionView: {
            data: components["schemas"]["SheetVersionView"];
        };
        ApiResponseSheetVersionsView: {
            data: components["schemas"]["SheetVersionsView"];
        };
        ApiResponseSwitchTarget: {
            data: components["schemas"]["SwitchTarget"];
        };
        ApiResponseSystemReportDatasetView: {
            data: components["schemas"]["SystemReportDatasetView"];
        };
        ApiResponseTabView: {
            data: components["schemas"]["TabView"];
        };
        ApiResponseTemplateContextView: {
            data: components["schemas"]["TemplateContextView"];
        };
        ApiResponseTemplateLifecycleView: {
            data: components["schemas"]["TemplateLifecycleView"];
        };
        ApiResponseTemplatePage: {
            data: components["schemas"]["TemplatePage"];
        };
        ApiResponseTemplateReportingView: {
            data: components["schemas"]["TemplateReportingView"];
        };
        ApiResponseTenantSummary: {
            data: components["schemas"]["TenantSummary"];
        };
        ApiResponseUsageView: {
            data: components["schemas"]["UsageView"];
        };
        ApiResponseValidationRuleView: {
            data: components["schemas"]["ValidationRuleView"];
        };
        ApiResponseWebhookCatalogue: {
            data: components["schemas"]["WebhookCatalogue"];
        };
        ApiResponseWebhookDeliveryPage: {
            data: components["schemas"]["WebhookDeliveryPage"];
        };
        ApiResponseWebhookReplayView: {
            data: components["schemas"]["WebhookReplayView"];
        };
        ApiResponseWebhookTestView: {
            data: components["schemas"]["WebhookTestView"];
        };
        ApiResponseWebhookView: {
            data: components["schemas"]["WebhookView"];
        };
        ApiResponseWorkflowBulkReplayView: {
            data: components["schemas"]["WorkflowBulkReplayView"];
        };
        ApiResponseWorkflowCatalogueView: {
            data: components["schemas"]["WorkflowCatalogueView"];
        };
        ApiResponseWorkflowConditionCheckView: {
            data: components["schemas"]["WorkflowConditionCheckView"];
        };
        ApiResponseWorkflowDeadLetterSummaryView: {
            data: components["schemas"]["WorkflowDeadLetterSummaryView"];
        };
        ApiResponseWorkflowExecutionView: {
            data: components["schemas"]["WorkflowExecutionView"];
        };
        ApiResponseWorkflowReplayResultView: {
            data: components["schemas"]["WorkflowReplayResultView"];
        };
        ApiResponseWorkflowView: {
            data: components["schemas"]["WorkflowView"];
        };
        /** @description What an application contains beyond its name: an icon, the profiles that see it, and its navigation in order. */
        ApplicationDefinition: {
            iconKey?: string;
            items: components["schemas"]["NavigationItem"][];
            /** @description The profiles whose members see the application. Empty or left out: every member. */
            profiles?: string[];
        };
        ApplicationSettingView: {
            changed: boolean;
            /** Format: int32 */
            defaultValue: number;
            description: string;
            key: string;
            kind: string;
            label: string;
            /** Format: int32 */
            least: number;
            /** Format: int32 */
            most: number;
            /** Format: int32 */
            value: number;
            /** Format: int64 */
            version?: number;
        };
        ApplicationSettingsGroupView: {
            application: string;
            label: string;
            settings: components["schemas"]["ApplicationSettingView"][];
        };
        ApplicationSettingsView: {
            applications: components["schemas"]["ApplicationSettingsGroupView"][];
        };
        ApplicationUsageView: {
            limits: components["schemas"]["LimitUsageView"][];
            name: string;
        };
        ApplicationView: {
            apiName: string;
            definition: components["schemas"]["ApplicationDefinition"];
            description: string;
            label: string;
            /** Format: int64 */
            version: number;
        };
        ApprovalActionsView: {
            canApprove: boolean;
            canAssign: boolean;
            canCancel: boolean;
            canReapply: boolean;
            canReassign: boolean;
            canRecall: boolean;
            canReject: boolean;
            canSubmit: boolean;
        };
        ApprovalApproverSpec: {
            kind: string;
            value?: string;
        };
        ApprovalAssignmentView: {
            assignee: components["schemas"]["ApprovalPersonView"];
            /** Format: date-time */
            decidedAt?: string;
            forPerson?: components["schemas"]["ApprovalPersonView"];
            /** Format: uuid */
            id: string;
            status: string;
            via: string;
        };
        ApprovalCatalogueView: {
            approverKinds: components["schemas"]["ApproverKind"][];
            completions: components["schemas"]["Choice"][];
            limits: components["schemas"]["Limits"];
            outcomes: components["schemas"]["Choice"][];
            states: components["schemas"]["Choice"][];
            stepStates: components["schemas"]["Choice"][];
        };
        ApprovalChoiceView: {
            apiName: string;
            label: string;
        };
        ApprovalChoicesView: {
            groups: components["schemas"]["Named"][];
            profiles: components["schemas"]["Named"][];
            roles: components["schemas"]["Named"][];
        };
        ApprovalDecisionRequest: {
            choices?: components["schemas"]["DecisionChoice"][];
            comment?: string;
            /** Format: int64 */
            version: number;
        };
        ApprovalDelegationView: {
            delegate: components["schemas"]["ApprovalPersonView"];
            delegator: components["schemas"]["ApprovalPersonView"];
            /** Format: date */
            endsOn: string;
            /** Format: uuid */
            id: string;
            inForce: boolean;
            objectApiName?: string;
            processApiName?: string;
            /** Format: date */
            startsOn: string;
            timeZone: string;
        };
        ApprovalFieldSpec: {
            field: string;
            value: string;
        };
        ApprovalHistoryRequest: {
            /** Format: int32 */
            perRecord?: number;
            recordIds: string[];
        };
        ApprovalHistoryView: {
            actor?: components["schemas"]["ApprovalPersonView"];
            /** Format: date-time */
            at: string;
            comment?: string;
            /** Format: uuid */
            id: string;
            kind: string;
            onBehalfOf?: components["schemas"]["ApprovalPersonView"];
            reason?: string;
            /** Format: int32 */
            stepPosition?: number;
            target?: components["schemas"]["ApprovalPersonView"];
        };
        ApprovalInboxSummaryView: {
            available: boolean;
            /** Format: int32 */
            openTasks: number;
        };
        ApprovalInstanceSummaryView: {
            attention?: string;
            /** Format: int32 */
            currentStep?: number;
            currentStepAsksForChoice: boolean;
            currentStepLabel?: string;
            /** Format: date-time */
            finishedAt?: string;
            /** Format: uuid */
            id: string;
            objectApiName: string;
            outcomeFailure?: string;
            processApiName: string;
            processLabel: string;
            /** Format: int32 */
            processVersion: number;
            /** Format: uuid */
            recordId: string;
            /** Format: date-time */
            startedAt: string;
            status: string;
            /** Format: int32 */
            stepCount: number;
            submittedBy?: components["schemas"]["ApprovalPersonView"];
            /** Format: int64 */
            version: number;
        };
        ApprovalInstanceView: {
            actions: components["schemas"]["ApprovalActionsView"];
            history: components["schemas"]["ApprovalHistoryView"][];
            historyVisible: boolean;
            steps: components["schemas"]["ApprovalStepView"][];
            summary: components["schemas"]["ApprovalInstanceSummaryView"];
        };
        ApprovalOutcomesSpec: {
            approved?: components["schemas"]["ApprovalFieldSpec"][];
            recalled?: components["schemas"]["ApprovalFieldSpec"][];
            rejected?: components["schemas"]["ApprovalFieldSpec"][];
        };
        ApprovalPersonView: {
            name?: string;
            /** Format: uuid */
            userId: string;
        };
        ApprovalProcessActivationRequest: {
            active: boolean;
            /** Format: int64 */
            version: number;
        };
        ApprovalProcessCheckView: {
            outcome: string;
            problem?: components["schemas"]["ExpressionProblemView"];
            problems: {
                [key: string]: string[];
            };
        };
        ApprovalProcessView: {
            active: boolean;
            allowSelfApproval: boolean;
            apiName: string;
            /** Format: int32 */
            definitionVersion: number;
            description: string;
            entryCriteria?: string;
            /** Format: int32 */
            escalateAfterHours?: number;
            fallback?: components["schemas"]["ApprovalApproverSpec"];
            label: string;
            objectApiName: string;
            outcomes: components["schemas"]["ApprovalOutcomesSpec"];
            /** Format: int32 */
            remindAfterHours?: number;
            steps: components["schemas"]["ApprovalStepSpec"][];
            /** Format: int64 */
            version: number;
        };
        ApprovalReapplyRequest: {
            /** Format: int64 */
            recordVersion: number;
            /** Format: int64 */
            version: number;
        };
        ApprovalReassignRequest: {
            comment?: string;
            /** Format: uuid */
            toUserId: string;
            /** Format: int64 */
            version: number;
        };
        ApprovalReportColumnView: {
            name?: string;
            role?: string;
            type?: string;
        };
        ApprovalReportDatasetView: {
            keys?: components["schemas"]["ApprovalReportPartView"][];
            /** Format: int32 */
            maxKeys?: number;
            statuses?: string[];
            totals?: components["schemas"]["ApprovalReportPartView"][];
        };
        ApprovalReportPartView: {
            label?: string;
            name?: string;
            type?: string;
        };
        ApprovalReportRequest: {
            keys?: string[];
            statuses?: string[];
            totals?: string[];
        };
        ApprovalReportResultView: {
            atLeast?: boolean;
            columns?: components["schemas"]["ApprovalReportColumnView"][];
            rows?: string[][];
        };
        ApprovalResolutionView: {
            steps: components["schemas"]["ResolvedStep"][];
        };
        ApprovalStepSpec: {
            approvers: components["schemas"]["ApprovalApproverSpec"][];
            asksForChoice?: boolean;
            completion: string;
            label: string;
            name: string;
            skipWhenNobody?: boolean;
        };
        ApprovalStepView: {
            /** Format: date-time */
            activatedAt?: string;
            asksForChoice: boolean;
            assignments: components["schemas"]["ApprovalAssignmentView"][];
            completion: string;
            /** Format: date-time */
            finishedAt?: string;
            label: string;
            name: string;
            /** Format: int32 */
            position: number;
            status: string;
        };
        ApprovalTaskView: {
            actions: components["schemas"]["ApprovalActionsView"];
            /** Format: uuid */
            assignmentId: string;
            /** Format: date-time */
            decidedAt?: string;
            forPerson?: components["schemas"]["ApprovalPersonView"];
            instance: components["schemas"]["ApprovalInstanceSummaryView"];
            objectLabel?: string;
            path?: string;
            recordReadable: boolean;
            recordTitle?: string;
            /** Format: date-time */
            since: string;
            status: string;
            stepLabel: string;
            via: string;
        };
        ApproveSupportAccessRequest: {
            /** Format: int32 */
            minutes?: number;
        };
        ApproverKind: {
            kind: string;
            summary: string;
            valueRefersTo: string;
        };
        AssignPolicyRequest: {
            /** Format: uuid */
            policyId: string;
        };
        AssignProfileRequest: {
            /** Format: uuid */
            profileId: string;
        };
        AssignRoleRequest: {
            /** Format: uuid */
            roleId?: string;
        };
        AttemptView: {
            /** Format: int32 */
            attempt: number;
            /** Format: int32 */
            durationMs: number;
            /** Format: int32 */
            generation: number;
            /** Format: int32 */
            httpStatus?: number;
            outcome: string;
            reason?: string;
            /** Format: date-time */
            startedAt: string;
            statusClass: string;
            words?: string;
        };
        AudienceDepartment: {
            configured: boolean;
            label: string;
            value: string;
        };
        AudienceLocation: {
            departments: components["schemas"]["AudienceDepartment"][];
            label: string;
            value: string;
        };
        AudienceOptionsView: {
            locations: components["schemas"]["AudienceLocation"][];
            placeDepartment?: string;
            placesOnly: boolean;
        };
        AudiencePick: {
            department: string;
            location: string;
        };
        AuditEventView: {
            /** Format: uuid */
            actorUserId?: string;
            attributes: {
                [key: string]: string;
            };
            /** Format: uuid */
            id: string;
            newValue?: string;
            objectKey?: string;
            /** Format: date-time */
            occurredAt: string;
            oldValue?: string;
            outcome: string;
            reason?: string;
            recordId?: string;
            source: string;
            type: string;
        };
        AuthorisedApplicationView: {
            /** Format: date-time */
            allowedAt: string;
            description: string;
            /** Format: uuid */
            id: string;
            /** Format: date-time */
            lastUsedAt?: string;
            name: string;
            redirectHosts: string[];
            scopes: components["schemas"]["ConsentScopeView"][];
        };
        AuthorizationDecisionView: {
            allowed?: boolean;
            redirectTo: string;
        };
        AuthorizationRequestView: {
            actingNote: string;
            alreadyAllowed?: boolean;
            applicationDescription: string;
            applicationName: string;
            redirectHost: string;
            redirectNote: string;
            scopes: components["schemas"]["ConsentScopeView"][];
        };
        AuthorshipView: {
            apiName: string;
            /** Format: date-time */
            createdAt: string;
            createdBy?: string;
            kind: string;
            /** Format: date-time */
            updatedAt: string;
            updatedBy?: string;
        };
        AutomationHealthItemView: {
            /** Format: int64 */
            count: number;
            href?: string;
            key: string;
            label: string;
            needsAttention: boolean;
        };
        AutomationHealthSectionView: {
            items: components["schemas"]["AutomationHealthItemView"][];
            key: string;
            title: string;
        };
        AutomationHealthView: {
            /** Format: date-time */
            generatedAt: string;
            sections: components["schemas"]["AutomationHealthSectionView"][];
        };
        BulkRecordItem: {
            clear?: string[];
            fields?: {
                [key: string]: unknown;
            };
            /** Format: uuid */
            id?: string;
            recordType?: string;
            /** Format: int64 */
            version?: number;
        };
        BulkRecordResult: {
            code?: string;
            fields?: {
                [key: string]: string[];
            };
            /** Format: uuid */
            id?: string;
            message?: string;
            /** Format: int32 */
            position?: number;
            status: string;
            /** Format: int64 */
            version?: number;
        };
        BulkRecordsRequest: {
            allOrNone?: boolean;
            operation: string;
            records: components["schemas"]["BulkRecordItem"][];
        };
        BulkRecordsResponse: {
            allOrNone?: boolean;
            committed?: boolean;
            /** Format: int32 */
            failed?: number;
            operation: string;
            results: components["schemas"]["BulkRecordResult"][];
            /** Format: int32 */
            succeeded?: number;
        };
        CatalogueActionType: {
            assignedObject?: string;
            assignments: string;
            phase: string;
            settings: components["schemas"]["CatalogueSetting"][];
            summary: string;
            type: string;
        };
        CatalogueItem: {
            key: string;
            name: string;
            removalNote?: string;
        };
        CatalogueLimits: {
            /** Format: int32 */
            maxActionsPerWorkflow: number;
            /** Format: int32 */
            maxAssignmentsPerAction: number;
            /** Format: int32 */
            maxAttempts: number;
            /** Format: int32 */
            maxChainDepth: number;
            /** Format: int32 */
            maxLiteralLength: number;
        };
        CatalogueSetting: {
            allowed: string[];
            help: string;
            key: string;
            refersTo: string;
            required: boolean;
        };
        CatalogueTriggerKind: {
            kind: string;
            phase: string;
            properties: string[];
            scheduled: boolean;
            summary: string;
        };
        ChangeActionPlanRuleRequest: {
            /** Format: uuid */
            actionTemplateId?: string;
            enabled: boolean;
            labelId?: string;
            limit?: string;
        };
        ChangeCommentView: {
            authorName?: string;
            columnId?: string;
            /** Format: date-time */
            createdAt: string;
            /** Format: uuid */
            id: string;
            inActiveVersion: boolean;
            kind: string;
            label: string;
            mine: boolean;
            rowId?: string;
            sheetKey?: string;
            text: string;
        };
        ChangeContextRequest: {
            dimension: string;
            grain: string;
        };
        ChangeLabelDetailRequest: {
            better?: string;
            targetLabelId?: string;
            thresholdHigh?: string;
            thresholdLow?: string;
            totalBy?: string;
            unit?: string;
        };
        ChangeOwnerRequest: {
            /** Format: uuid */
            ownerId: string;
            /** Format: int64 */
            version: number;
        };
        ChangePasswordRequest: {
            currentPassword: string;
            newPassword: string;
        };
        ChangeRequest: {
            createApplication?: components["schemas"]["CreateApplicationRequest"];
            createApprovalProcess?: components["schemas"]["CreateApprovalProcessRequest"];
            createCustomPage?: components["schemas"]["CreateCustomPageRequest"];
            createField?: components["schemas"]["CreateFieldRequest"];
            createLayout?: components["schemas"]["CreateLayoutRequest"];
            createLayoutAssignment?: components["schemas"]["CreateLayoutAssignmentRequest"];
            createNotificationTemplate?: components["schemas"]["CreateNotificationTemplateRequest"];
            createObject?: components["schemas"]["CreateObjectRequest"];
            createRecordPage?: components["schemas"]["CreateRecordPageRequest"];
            createRecordPageAssignment?: components["schemas"]["CreateRecordPageAssignmentRequest"];
            createRecordType?: components["schemas"]["CreateRecordTypeRequest"];
            createRecordTypeAssignment?: components["schemas"]["CreateRecordTypeAssignmentRequest"];
            createTab?: components["schemas"]["CreateTabRequest"];
            createValidationRule?: components["schemas"]["CreateValidationRuleRequest"];
            createWorkflow?: components["schemas"]["CreateWorkflowRequest"];
            itemApiName?: string;
            kind: string;
            objectApiName?: string;
            updateApplication?: components["schemas"]["UpdateApplicationRequest"];
            updateApprovalProcess?: components["schemas"]["UpdateApprovalProcessRequest"];
            updateCustomPage?: components["schemas"]["UpdateCustomPageRequest"];
            updateField?: components["schemas"]["UpdateFieldRequest"];
            updateLayout?: components["schemas"]["UpdateLayoutRequest"];
            updateLayoutAssignment?: components["schemas"]["UpdateLayoutAssignmentRequest"];
            updateNotificationTemplate?: components["schemas"]["UpdateNotificationTemplateRequest"];
            updateObject?: components["schemas"]["UpdateObjectRequest"];
            updateRecordPage?: components["schemas"]["UpdateRecordPageRequest"];
            updateRecordPageAssignment?: components["schemas"]["UpdateRecordPageAssignmentRequest"];
            updateRecordType?: components["schemas"]["UpdateRecordTypeRequest"];
            updateRecordTypeAssignment?: components["schemas"]["UpdateRecordTypeAssignmentRequest"];
            updateTab?: components["schemas"]["UpdateTabRequest"];
            updateValidationRule?: components["schemas"]["UpdateValidationRuleRequest"];
            updateWorkflow?: components["schemas"]["UpdateWorkflowRequest"];
        };
        ChangeRequestPage: {
            nextCursor?: string;
            rows: components["schemas"]["ChangeRequestRow"][];
        };
        ChangeRequestQuery: {
            cursor?: string;
            descending?: boolean;
            search?: string;
            /** Format: int32 */
            size?: number;
            sort?: string;
            status?: string;
            /** Format: uuid */
            templateId?: string;
        };
        ChangeRequestRow: {
            /** Format: date-time */
            createdAt: string;
            /** Format: uuid */
            id: string;
            mine: boolean;
            requesterDepartment?: string;
            requesterName?: string;
            /** Format: uuid */
            reviewId?: string;
            status: string;
            /** Format: uuid */
            templateId: string;
            templateName?: string;
            templateNumber?: string;
            title: string;
            /** Format: int32 */
            versionNo: number;
        };
        ChangeRequestView: {
            /** Format: date-time */
            answeredAt?: string;
            canChangeCopy: boolean;
            canComment: boolean;
            canCreateCopy: boolean;
            comments: components["schemas"]["ChangeCommentView"][];
            /** Format: date-time */
            createdAt: string;
            /** Format: uuid */
            id: string;
            mine: boolean;
            /** Format: int32 */
            placesInActive: number;
            /** Format: int32 */
            placesTotal: number;
            publishPrefill?: components["schemas"]["PublishPrefill"];
            requesterDepartment?: string;
            requesterName?: string;
            /** Format: int32 */
            resultingRevision?: number;
            /** Format: int32 */
            resultingVersion?: number;
            resultingVersionStatus?: string;
            /** Format: uuid */
            reviewId?: string;
            status: string;
            /** Format: uuid */
            templateId: string;
            templateName?: string;
            templateNumber?: string;
            title: string;
            /** Format: int32 */
            versionNo: number;
        };
        ChangeRequestsView: {
            /** Format: int32 */
            activeVersion: number;
            canRequest: boolean;
            canReview: boolean;
            /** Format: int32 */
            draftVersion: number;
            inProgress: boolean;
            /** Format: int32 */
            openCount: number;
            requests: components["schemas"]["ChangeRequestView"][];
        };
        ChangeSetReportView: {
            items: components["schemas"]["ReleaseItemView"][];
            notes: string[];
            objects: components["schemas"]["ObjectView"][];
            problems: components["schemas"]["ProblemView"][];
            valid: boolean;
        };
        ChangeSetView: {
            /** Format: int32 */
            changeCount: number;
            changes: components["schemas"]["ChangeView"][];
            /** Format: date-time */
            createdAt: string;
            description: string;
            id: string;
            name: string;
            /** Format: int64 */
            releaseNumber?: number;
            status: string;
            /** Format: int64 */
            version: number;
        };
        ChangeSubscriptionRequest: {
            /** Format: date-time */
            periodEndsAt?: string;
            planKey?: string;
            reason: string;
            status?: string;
            /** Format: date-time */
            trialEndsAt?: string;
        };
        ChangeView: {
            id: string;
            itemApiName?: string;
            kind: string;
            objectApiName: string;
            /** Format: int32 */
            position: number;
        };
        CheckApprovalProcessRequest: {
            entryCriteria?: string;
            outcomes?: components["schemas"]["ApprovalOutcomesSpec"];
            steps?: components["schemas"]["ApprovalStepSpec"][];
            values?: {
                [key: string]: string;
            };
        };
        CheckExpressionRequest: {
            expression: string;
            objectApiName: string;
            purpose: string;
            resultType?: string;
        };
        CheckNotificationTemplateRequest: {
            body?: string;
            kind: string;
            title?: string;
        };
        CheckWorkflowConditionRequest: {
            actions?: components["schemas"]["WorkflowActionSpec"][];
            condition?: string;
            values?: {
                [key: string]: string;
            };
        };
        Choice: {
            code: string;
            summary: string;
        };
        CircuitAction: {
            effect: string;
            key: string;
            label: string;
        };
        CircuitRequest: {
            action: string;
        };
        CircuitView: {
            actions: components["schemas"]["CircuitAction"][];
            /** Format: int32 */
            consecutiveFailures: number;
            forced?: string;
            /** Format: date-time */
            lastFailureAt?: string;
            lastFailureReason?: string;
            lastFailureWords?: string;
            /** Format: date-time */
            lastSuccessAt?: string;
            /** Format: date-time */
            openUntil?: string;
            /** Format: date-time */
            openedAt?: string;
            state: string;
            words: string;
        };
        ClientScopeView: {
            description: string;
            key: string;
            title: string;
        };
        ClientSecretView: {
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            endsAt?: string;
            /** Format: uuid */
            id: string;
            /** Format: date-time */
            lastUsedAt?: string;
            /** Format: int32 */
            number?: number;
            state: string;
        };
        CompleteSignUpRequest: {
            displayName: string;
            password: string;
            token: string;
        };
        CompleteSwitchRequest: {
            token: string;
        };
        ConnectedAppCatalogue: {
            actingNote: string;
            authorizationRequestExample: string;
            authorizePath: string;
            /** Format: int32 */
            defaultTokenMinutes?: number;
            /** Format: int32 */
            maxObjects?: number;
            /** Format: int32 */
            maxOverlapHours?: number;
            /** Format: int32 */
            maxRedirectUris?: number;
            /** Format: int32 */
            maxTokenMinutes?: number;
            /** Format: int32 */
            minTokenMinutes?: number;
            redirectNote: string;
            scopes: components["schemas"]["ClientScopeView"][];
            stoppedNote: string;
            tokenPath: string;
            tokenRequestExample: string;
            userAppNote: string;
            userApps?: boolean;
        };
        ConnectedAppDetail: {
            app: components["schemas"]["ConnectedAppView"];
            secrets: components["schemas"]["ClientSecretView"][];
        };
        ConnectedAppView: {
            /** Format: int32 */
            activeSecrets?: number;
            actsAs?: string;
            actsAsYou?: boolean;
            allowsRefresh?: boolean;
            /** Format: int32 */
            authorisedBy?: number;
            clientId: string;
            confidential?: boolean;
            /** Format: date-time */
            createdAt: string;
            description: string;
            /** Format: uuid */
            id: string;
            kind: string;
            /** Format: date-time */
            lastUsedAt?: string;
            name: string;
            objects?: string[];
            redirectUris: string[];
            running?: boolean;
            scopes: string[];
            state: string;
            stoppedReason?: string;
            /** Format: int32 */
            tokenMinutes?: number;
            /** Format: int64 */
            version?: number;
        };
        ConnectorChoice: {
            key: string;
            label: string;
        };
        ConnectorTypeView: {
            authKinds: components["schemas"]["ConnectorChoice"][];
            description: string;
            key: string;
            label: string;
            platformEvents: components["schemas"]["ConnectorChoice"][];
            settings: components["schemas"]["Setting"][];
            /** Format: int32 */
            version: number;
        };
        ConsentScopeView: {
            added?: boolean;
            description: string;
            key: string;
            title: string;
        };
        Counter: {
            combination: string;
            /** Format: int64 */
            lastIssued: number;
            /** Format: int64 */
            nextValue: number;
        };
        CreateApplicationRequest: {
            definition: components["schemas"]["ApplicationDefinition"];
            description?: string;
            label: string;
            name: string;
        };
        CreateApprovalDelegationRequest: {
            /** Format: uuid */
            delegateId: string;
            /** Format: uuid */
            delegatorId?: string;
            /** Format: date */
            endsOn: string;
            objectApiName?: string;
            processApiName?: string;
            /** Format: date */
            startsOn: string;
            timeZone: string;
        };
        CreateApprovalProcessRequest: {
            active?: boolean;
            allowSelfApproval?: boolean;
            description?: string;
            entryCriteria?: string;
            /** Format: int32 */
            escalateAfterHours?: number;
            fallback?: components["schemas"]["ApprovalApproverSpec"];
            label: string;
            name: string;
            outcomes?: components["schemas"]["ApprovalOutcomesSpec"];
            /** Format: int32 */
            remindAfterHours?: number;
            steps: components["schemas"]["ApprovalStepSpec"][];
        };
        CreateChangeRequest: {
            comments?: components["schemas"]["NewChangeComment"][];
            register: components["schemas"]["RegisterInput"];
            /** Format: int32 */
            versionNo: number;
        };
        CreateChangeSetRequest: {
            description?: string;
            name: string;
        };
        CreateConnectedAppRequest: {
            allowsRefresh?: boolean;
            confidential?: boolean;
            description?: string;
            kind?: string;
            name: string;
            objects?: string[];
            redirectUris?: string[];
            scopes: string[];
            /** Format: int32 */
            tokenMinutes?: number;
        };
        CreateCustomPageRequest: {
            definition: components["schemas"]["CustomPageDefinition"];
            description?: string;
            label: string;
            name: string;
        };
        CreateFieldRequest: {
            defaultValue?: string;
            description?: string;
            externalId?: boolean;
            indexed?: boolean;
            label: string;
            name: string;
            required?: boolean;
            searchable?: boolean;
            settings?: components["schemas"]["FieldSettings"];
            type: string;
            unique?: boolean;
        };
        CreateLayoutAssignmentRequest: {
            layout: string;
            /** Format: uuid */
            profileId?: string;
            recordType?: string;
        };
        CreateLayoutRequest: {
            definition: components["schemas"]["PageLayoutDefinition"];
            description?: string;
            label: string;
            name: string;
        };
        CreateListViewRequest: {
            definition: components["schemas"]["ListViewDefinition"];
            label: string;
            scope: string;
        };
        CreateNotificationTemplateRequest: {
            body: string;
            kind: string;
            title: string;
        };
        CreateObjectRequest: {
            description?: string;
            label: string;
            name: string;
            pluralLabel: string;
        };
        CreateOrganizationRequest: {
            displayName: string;
            slug: string;
        };
        CreateRecordPageAssignmentRequest: {
            /** Format: uuid */
            profileId?: string;
            recordPage: string;
            recordType?: string;
        };
        CreateRecordPageRequest: {
            definition: components["schemas"]["RecordPageDefinition"];
            description?: string;
            label: string;
            name: string;
        };
        CreateRecordRequest: {
            fields: {
                [key: string]: unknown;
            };
            recordType?: string;
        };
        CreateRecordTypeAssignmentRequest: {
            defaultForProfile?: boolean;
            /** Format: uuid */
            profileId: string;
            recordType?: string;
        };
        CreateRecordTypeRequest: {
            active?: boolean;
            availableFields?: string[];
            defaultType?: boolean;
            description?: string;
            label: string;
            layout?: string;
            name: string;
            picklistSubsets?: components["schemas"]["PicklistSubset"][];
        };
        CreateTabRequest: {
            definition: components["schemas"]["TabDefinition"];
            description?: string;
            label: string;
            name: string;
        };
        CreateValidationRuleRequest: {
            active?: boolean;
            description?: string;
            errorField?: string;
            errorMessage: string;
            expression: string;
            label: string;
            name: string;
        };
        CreateWorkflowRequest: {
            actions: components["schemas"]["WorkflowActionSpec"][];
            active?: boolean;
            condition?: string;
            description?: string;
            label: string;
            name: string;
            trigger: components["schemas"]["WorkflowTriggerSpec"];
        };
        CredentialView: {
            canRollBack?: boolean;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            lastUsedAt?: string;
            name: string;
            /** Format: date-time */
            updatedAt: string;
            /** Format: int32 */
            usedBy?: number;
            /** Format: int32 */
            version?: number;
        };
        CurrentUser: {
            abilities: string[];
            displayName: string;
            email: string;
            id: string;
            platformRoles: string[];
        };
        CustomPageAssetView: {
            created: boolean;
            /** Format: uuid */
            id: string;
            sha256: string;
            /** Format: int64 */
            size: number;
        };
        /** @description What a custom page is beyond its name (Sprint 18, ADR-0127): the script that draws it, by content, and a reference to code for the server. The script runs in the member's browser inside a sandbox and talks to the platform's data interface with the member's own permissions. The reference for the server is stored so that nothing about the shape changes when decision D6 is made; the platform never reads it and never runs anything because of it. */
        CustomPageDefinition: {
            /** @description A reference to code that would run on the server. Kept for later; never read, never executed (decision D6). */
            backend?: {
                reference: string;
            };
            /** @description The uploaded script. Upload it first (POST /api/v1/metadata/custom-page-assets) and name the asset it gives back; the hash and size must be the asset's own. */
            frontend: {
                /** Format: uuid */
                assetId: string;
                sha256: string;
                size: number;
            };
        };
        CustomPageScriptView: {
            apiName: string;
            /** Format: uuid */
            assetId: string;
            code: string;
            label: string;
            sha256: string;
        };
        CustomPageView: {
            apiName: string;
            definition: components["schemas"]["CustomPageDefinition"];
            description: string;
            label: string;
            /** Format: int64 */
            version: number;
        };
        DataAccessView: {
            everything?: boolean;
            fields: components["schemas"]["PermissionEntry"][];
            objects: components["schemas"]["PermissionEntry"][];
        };
        DataAction: {
            implies: string[];
            key: string;
            title: string;
        };
        DataCatalogue: {
            fieldActions: components["schemas"]["DataAction"][];
            objectActions: components["schemas"]["DataAction"][];
            objects: components["schemas"]["DataObject"][];
        };
        DataField: {
            key: string;
            label: string;
        };
        DataObject: {
            fields: components["schemas"]["DataField"][];
            key: string;
            label: string;
            retained: boolean;
        };
        DatasetColumnView: {
            aggregate?: string;
            label?: string;
            name?: string;
            part?: string;
            role?: string;
            type?: string;
        };
        DeadLetterGroup: {
            /** Format: int64 */
            count: number;
            objectApiName: string;
            reason: string;
            workflow: string;
        };
        DecideAuthorizationRequest: {
            allow?: boolean;
            request: string;
        };
        DecisionChoice: {
            key: string;
            value: string;
        };
        DeliveryView: {
            /** Format: int32 */
            attempts: number;
            canReplay: boolean;
            /** Format: date-time */
            createdAt: string;
            direction: string;
            /** Format: date-time */
            finishedAt?: string;
            /** Format: int32 */
            generation: number;
            /** Format: int32 */
            httpStatus?: number;
            /** Format: uuid */
            id: string;
            kind: string;
            /** Format: date-time */
            nextAttemptAt?: string;
            object: string;
            reason?: string;
            /** Format: uuid */
            recordId?: string;
            stale: boolean;
            state: string;
            statusClass?: string;
            waitingFor?: string;
            waitingWords?: string;
            words?: string;
        };
        EmbeddedTokenRequest: {
            customPage?: string;
        };
        EmbeddedTokenView: {
            /** Format: date-time */
            expiresAt: string;
            token: string;
        };
        EnableIntegrationRequest: {
            /** Format: int64 */
            version: number;
        };
        EnableWebhookRequest: {
            /** Format: int64 */
            version?: number;
        };
        EntitlementInfo: {
            enabled?: boolean;
            inPlan?: boolean;
            key: string;
            name: string;
            override?: boolean;
            removalNote?: string;
        };
        /**
         * @description Stable machine-readable error code. Branch on this, never on the message.
         * @enum {string}
         */
        ErrorCode: "VALIDATION_ERROR" | "MALFORMED_REQUEST" | "UNAUTHENTICATED" | "FORBIDDEN" | "NOT_FOUND" | "METHOD_NOT_ALLOWED" | "NOT_ACCEPTABLE" | "CONFLICT" | "CONCURRENT_MODIFICATION" | "PAYLOAD_TOO_LARGE" | "UNSUPPORTED_MEDIA_TYPE" | "RATE_LIMITED" | "INTERNAL_ERROR" | "SERVICE_UNAVAILABLE" | "TENANT_UNAVAILABLE" | "RECORD_LOCKED";
        ExpressionCheckView: {
            fields: string[];
            problem?: components["schemas"]["ExpressionProblemView"];
            type?: string;
            usesClock: boolean;
            valid: boolean;
        };
        ExpressionProblemView: {
            /** Format: int32 */
            column?: number;
            kind: string;
            /** Format: int32 */
            line?: number;
            message: string;
        };
        ExpressionTestView: {
            message?: string;
            outcome: string;
            problem?: components["schemas"]["ExpressionProblemView"];
            type?: string;
            value?: string;
        };
        FieldIndexStatusView: {
            field: string;
            flagged: boolean;
            /** Format: int64 */
            recordsDone: number;
            state: string;
        };
        /** @description The API name of a field. */
        FieldNameShape: string;
        FieldSearchStatusView: {
            field: string;
            /** Format: int64 */
            recordsDone?: number;
            state: string;
        };
        FieldSettings: {
            dependency?: components["schemas"]["PicklistDependency"];
            /** Format: int32 */
            digits?: number;
            expression?: string;
            listLabel?: string;
            /** Format: int32 */
            maxLength?: number;
            onDelete?: string;
            /** Format: int32 */
            precision?: number;
            prefix?: string;
            reparentable?: boolean;
            resultType?: string;
            /** Format: int32 */
            scale?: number;
            /** Format: int64 */
            startAt?: number;
            targetObject?: string;
            values?: components["schemas"]["PicklistOption"][];
            /** Format: int32 */
            width?: number;
        };
        FieldTypeView: {
            allowsDefault: boolean;
            allowsRequired: boolean;
            allowsUnique: boolean;
            calculated: boolean;
            description: string;
            formulaResult: boolean;
            label: string;
            settings: string[];
            type: string;
        };
        FieldUniquenessStatusView: {
            /** Format: int64 */
            collidingRecords: number;
            field: string;
            partner?: string;
            /** Format: int64 */
            recordsDone: number;
            state: string;
        };
        FieldView: {
            apiName: string;
            codeValues?: boolean;
            defaultValue?: string;
            description: string;
            editable: boolean;
            externalId?: boolean;
            indexed?: boolean;
            kind: string;
            label: string;
            organizationValues?: boolean;
            platformWritten?: boolean;
            problem?: string;
            required: boolean;
            retired: boolean;
            searchable?: boolean;
            settings: components["schemas"]["FieldSettings"];
            type: string;
            unique: boolean;
            /** Format: int64 */
            version: number;
        };
        FileFlowView: {
            /** Format: int64 */
            filesDone: number;
            /** Format: int64 */
            filesInProgress: number;
            /** Format: int64 */
            filesSetAside: number;
            /** Format: int64 */
            filesWaiting: number;
            /** Format: date-time */
            lastLookAt?: string;
            lastReason?: string;
            lastReasonWords?: string;
            lastResult?: string;
            /** Format: date-time */
            nextLookAt: string;
        };
        FillInOptionsView: {
            /** Format: int32 */
            activeVersion: number;
            canStart: boolean;
            currentPeriod?: string;
            currentPeriodLabel?: string;
            dimension: string;
            grain: string;
            monthly: boolean;
            plants: components["schemas"]["FillInPlantChoice"][];
            reason?: string;
        };
        FillInPage: {
            nextCursor?: string;
            rows: components["schemas"]["FillInRow"][];
        };
        FillInPlantChoice: {
            label: string;
            plant: string;
        };
        FillInQuery: {
            cursor?: string;
            filter?: components["schemas"]["QueryFilterNode"];
            search?: string;
            /** Format: int32 */
            size?: number;
            sort?: components["schemas"]["QuerySortKey"][];
            status?: string;
            /** Format: uuid */
            templateId?: string;
            waiting?: string;
        };
        FillInRow: {
            /** Format: uuid */
            answers?: string;
            /** Format: date-time */
            archivedAt?: string;
            /** Format: date-time */
            createdAt: string;
            /** Format: uuid */
            fillId: string;
            filledBy?: string;
            name?: string;
            period?: string;
            periodLabel?: string;
            plant?: string;
            plantLabel?: string;
            result?: string;
            /** Format: int32 */
            rowCount: number;
            score?: string;
            status: string;
            /** Format: date-time */
            submittedAt?: string;
            /** Format: uuid */
            templateId: string;
            templateNumber?: string;
            /** Format: date-time */
            updatedAt: string;
            versionInUse: boolean;
            /** Format: int32 */
            versionNo: number;
        };
        FillInStartedView: {
            /** Format: uuid */
            fillId: string;
            /** Format: uuid */
            templateId: string;
            /** Format: int32 */
            versionNo: number;
        };
        FillInSubmittedView: {
            outcome: string;
        };
        FillReportRequest: {
            columnId: string;
            cursor?: string;
            from?: string;
            operator: string;
            sheetKey?: string;
            /** Format: int32 */
            size?: number;
            status?: string;
            /** Format: uuid */
            templateId: string;
            to?: string;
            values?: string[];
            /** Format: int32 */
            versionNo?: number;
        };
        FirstAdministratorInfo: {
            /** Format: date-time */
            expiresAt: string;
            /** Format: uuid */
            id: string;
            /** Format: int32 */
            sentCount?: number;
            status: string;
        };
        FirstAdministratorRequest: {
            email: string;
        };
        FlowLimitsRequest: {
            /** Format: int32 */
            maxConcurrent?: number;
            /** Format: int32 */
            ratePerMinute?: number;
        };
        FlowLimitsView: {
            /** Format: int32 */
            maxConcurrent: number;
            /** Format: int32 */
            maxConcurrentCeiling: number;
            maxConcurrentIsDefault: boolean;
            /** Format: int32 */
            ratePerMinute: number;
            /** Format: int32 */
            ratePerMinuteCeiling: number;
            ratePerMinuteIsDefault: boolean;
        };
        ForgotPasswordRequest: {
            email: string;
        };
        FormActionsView: {
            create: boolean;
            delete: boolean;
            update: boolean;
        };
        FormFieldView: {
            apiName: string;
            calculated: boolean;
            canAddValues?: boolean;
            codeValues?: boolean;
            defaultValue?: string;
            dependency?: components["schemas"]["PicklistDependency"];
            description: string;
            /** Format: int32 */
            digits?: number;
            editable: boolean;
            externalId: boolean;
            filterOperators: string[];
            kind: string;
            label: string;
            /** Format: int32 */
            maxLength?: number;
            /** Format: int32 */
            precision?: number;
            prefix?: string;
            required: boolean;
            resultType?: string;
            /** Format: int32 */
            scale?: number;
            searchable: boolean;
            sortable: boolean;
            targetLabel?: string;
            targetObject?: string;
            targetOpenable: boolean;
            type: string;
            unique: boolean;
            values?: components["schemas"]["PicklistOption"][];
            /** Format: int32 */
            width?: number;
        };
        FormLayoutView: {
            layout?: string;
            sections: components["schemas"]["FormSectionView"][];
            source: string;
        };
        FormRecordTypeView: {
            apiName: string;
            defaultType: boolean;
            description: string;
            label: string;
            selectable: boolean;
        };
        FormSectionView: {
            /** Format: int32 */
            columns: number;
            fields: string[];
            label: string;
        };
        FormulaRecalculationView: {
            /** Format: int32 */
            formulaFields: number;
            /** Format: date-time */
            lastFinishedAt?: string;
            /** Format: int64 */
            lastRecordsChanged: number;
            /** Format: int64 */
            lastRecordsExamined: number;
            /** Format: int64 */
            lastRecordsUnavailable: number;
            objectApiName: string;
            /** Format: int64 */
            recordsChanged: number;
            /** Format: int64 */
            recordsExamined: number;
            /** Format: int64 */
            recordsUnavailable: number;
            /** Format: date-time */
            startedAt?: string;
            startedBy?: string;
            state: string;
        };
        FormulaReportItemView: {
            fieldApiName: string;
            objectApiName: string;
            problem: string;
        };
        FunctionView: {
            description: string;
            name: string;
            rulesOnly: boolean;
            signature: string;
        };
        GrantAbilityRequest: {
            ability: string;
            reason?: string;
        };
        GrantPlatformRoleRequest: {
            email: string;
            role: string;
        };
        GrantView: {
            ability: string;
            reason: string;
            /** Format: date-time */
            since: string;
        };
        GroupRef: {
            direct?: boolean;
            /** Format: uuid */
            id: string;
            name: string;
        };
        GroupView: {
            description: string;
            groups: components["schemas"]["GroupRef"][];
            /** Format: uuid */
            id: string;
            name: string;
            people: string[];
            policies: components["schemas"]["AccessPolicyRef"][];
        };
        ImportJobView: {
            /** Format: date-time */
            createdAt: string;
            /** Format: int32 */
            createdRows?: number;
            dryRun?: boolean;
            errorsAvailable?: boolean;
            /** Format: date-time */
            expiresAt?: string;
            externalIdField?: string;
            /** Format: int32 */
            failedRows?: number;
            failure?: string;
            /** Format: date-time */
            finishedAt?: string;
            /** Format: uuid */
            id: string;
            object: string;
            operation: string;
            /** Format: int32 */
            processedRows?: number;
            state: string;
            /** Format: int32 */
            totalRows?: number;
            /** Format: int32 */
            updatedRows?: number;
        };
        InboundResultView: {
            result: string;
        };
        IntegrationHealthView: {
            circuit: components["schemas"]["CircuitView"];
            connectionState: string;
            /** Format: int64 */
            deadLettered: number;
            /** Format: int64 */
            done: number;
            files?: components["schemas"]["FileFlowView"];
            label: string;
            /** Format: date-time */
            lastDeadLetterAt?: string;
            /** Format: date-time */
            lastDoneAt?: string;
            limits: components["schemas"]["FlowLimitsView"];
            name: string;
            /** Format: date-time */
            oldestOpenSince?: string;
            /** Format: int64 */
            sending: number;
            /** Format: int64 */
            waiting: number;
            /** Format: int64 */
            waitingRemote: number;
        };
        IntegrationTestView: {
            integration: components["schemas"]["IntegrationView"];
            reason: string;
            result: string;
            words: string;
        };
        IntegrationView: {
            authHeaderName?: string;
            authKind: string;
            baseUrl: string;
            canChange: boolean;
            canEnable: boolean;
            connectorType: string;
            connectorTypeLabel: string;
            /** Format: int32 */
            connectorVersion: number;
            credentialName?: string;
            /** Format: uuid */
            id: string;
            inboundId: string;
            label: string;
            lastTest?: components["schemas"]["LastTest"];
            name: string;
            scope: components["schemas"]["ScopeEntry"][];
            settings: {
                [key: string]: string;
            };
            state: string;
            stateLabel: string;
            subscriptions: components["schemas"]["Subscription"][];
            /** Format: int64 */
            version: number;
        };
        InvitationAccepted: {
            displayName: string;
            host: string;
            slug: string;
        };
        InvitationLinkRequest: {
            token: string;
        };
        InvitationPreview: {
            displayName?: string;
            email: string;
            existingAccount?: boolean;
            organizationName: string;
        };
        InvitationView: {
            /** Format: date-time */
            createdAt: string;
            displayName?: string;
            email: string;
            /** Format: date-time */
            expiresAt: string;
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            profileId?: string;
            profileName?: string;
            roleName?: string;
            /** Format: int32 */
            sentCount?: number;
            status: string;
        };
        InviteRequest: {
            active?: boolean;
            displayName?: string;
            email: string;
            /** Format: uuid */
            profileId?: string;
            /** Format: uuid */
            roleId?: string;
        };
        LabelDetailView: {
            better?: string;
            display: string;
            kind: string;
            labelId: string;
            name: string;
            sheetKey: string;
            targetLabelId?: string;
            thresholdHigh?: string;
            thresholdLow?: string;
            totalBy?: string;
            unit?: string;
        };
        LastTest: {
            /** Format: date-time */
            at: string;
            reason: string;
            result: string;
            words: string;
        };
        LayoutAssignmentView: {
            key: string;
            layout: string;
            /** Format: uuid */
            profileId?: string;
            profileName?: string;
            recordType?: string;
            /** Format: int64 */
            version: number;
        };
        LayoutField: {
            /**
             * @description EDITABLE: a person may change it. READ_ONLY: shown, never changed on this page. REQUIRED: must have a value on this page, whatever the field itself says. HIDDEN: kept in the layout but not shown. Left out: EDITABLE.
             * @enum {string}
             */
            behaviour?: "EDITABLE" | "READ_ONLY" | "REQUIRED" | "HIDDEN";
            field: components["schemas"]["FieldNameShape"];
        };
        LayoutResolutionView: {
            layout?: string;
            rule: string;
        };
        LayoutSection: {
            /**
             * @description Left out: 1.
             * @enum {integer}
             */
            columns?: 1 | 2;
            fields: components["schemas"]["LayoutField"][];
            label: string;
        };
        LayoutView: {
            apiName: string;
            definition: components["schemas"]["PageLayoutDefinition"];
            description: string;
            label: string;
            objectApiName: string;
            /** Format: int64 */
            version: number;
        };
        LicencePoolView: {
            /** Format: int32 */
            assigned?: number;
            /** Format: int32 */
            available?: number;
            licenceType: string;
            name: string;
            /** Format: int32 */
            quantity?: number;
        };
        LicenceTypeItem: {
            key: string;
            kind: string;
            name: string;
        };
        LifecycleRequest: {
            confirm?: string;
            reason: string;
        };
        LimitUsageView: {
            key: string;
            /** Format: int64 */
            limit?: number;
            overridden?: boolean;
            /** Format: int64 */
            remaining?: number;
            /** Format: date-time */
            resetsAt?: string;
            title: string;
            /** Format: int64 */
            used?: number;
        };
        Limits: {
            /** Format: int32 */
            maxApproversPerStep: number;
            /** Format: int32 */
            maxCommentLength: number;
            /** Format: int32 */
            maxDelegationDays: number;
            /** Format: int32 */
            maxOutcomeFields: number;
            /** Format: int32 */
            maxSteps: number;
        };
        LinkedRecordView: {
            fields: {
                [key: string]: unknown;
            };
            id: string;
        };
        ListViewDefinition: {
            columns?: string[];
            filter?: components["schemas"]["QueryFilterNode"];
            sort?: components["schemas"]["QuerySortKey"][];
        };
        ListViewView: {
            definition: components["schemas"]["ListViewDefinition"];
            id: string;
            label: string;
            mine: boolean;
            objectApiName: string;
            scope: string;
            /** Format: date-time */
            updatedAt: string;
            /** Format: int64 */
            version: number;
        };
        LookupLabelsRequest: {
            ids: string[];
        };
        LookupLabelsView: {
            labels: {
                [key: string]: string;
            };
        };
        LookupOptionView: {
            id: string;
            label: string;
        };
        LookupOptionsRequest: {
            /** Format: int32 */
            limit?: number;
            text?: string;
        };
        MappingCatalogueView: {
            conflicts: components["schemas"]["MappingChoice"][];
            conversions: components["schemas"]["MappingChoice"][];
            directions: components["schemas"]["MappingChoice"][];
            externalTypes: components["schemas"]["MappingChoice"][];
        };
        MappingChoice: {
            hint: string;
            input?: string;
            key: string;
            label: string;
        };
        MappingDryRunRequest: {
            definition: components["schemas"]["MappingSpec"];
            direction: string;
            entity: string;
            values: {
                [key: string]: string;
            };
        };
        MappingDryRunView: {
            direction: string;
            problems: {
                [key: string]: string[];
            };
            result: {
                [key: string]: string;
            };
            skipped: components["schemas"]["MappingSkippedField"][];
        };
        MappingFieldSpec: {
            conversion: string;
            defaultValue?: string;
            direction: string;
            external: string;
            externalType: string;
            inExpression?: string;
            outExpression?: string;
            platform: string;
            required: boolean;
            scale?: string;
            valueMap?: components["schemas"]["MappingValuePair"][];
        };
        MappingSkippedField: {
            field: string;
            reason: string;
            words: string;
        };
        MappingSpec: {
            changedAtField?: string;
            conflict: string;
            fields: components["schemas"]["MappingFieldSpec"][];
            inboundCreate: boolean;
            inboundUpdate: boolean;
        };
        MappingValuePair: {
            external: string;
            platform: string;
        };
        MappingVersionRequest: {
            /** Format: int64 */
            version: number;
        };
        MappingVersionView: {
            definition: components["schemas"]["MappingSpec"];
            hash: string;
            /** Format: uuid */
            id: string;
            /** Format: int32 */
            number: number;
            /** Format: date-time */
            publishedAt?: string;
            status: string;
            /** Format: int64 */
            version: number;
        };
        MappingView: {
            canPublish: boolean;
            connection: string;
            draft?: components["schemas"]["MappingVersionView"];
            entity: string;
            history: components["schemas"]["MappingVersionView"][];
            /** Format: uuid */
            id: string;
            live?: components["schemas"]["MappingVersionView"];
            object: string;
        };
        MemberAccessView: {
            abilities: string[];
            data: components["schemas"]["DataAccessView"];
            grants: components["schemas"]["GrantView"][];
            groups: components["schemas"]["GroupRef"][];
            licenceHeld?: boolean;
            /** Format: uuid */
            membershipId: string;
            policies: components["schemas"]["AccessPolicyRef"][];
            /** Format: uuid */
            profileId?: string;
            profileLicenceType?: string;
            profileName?: string;
            /** Format: uuid */
            roleId?: string;
            roleName?: string;
        };
        MemberView: {
            displayName: string;
            email: string;
            foundingAdministrator?: boolean;
            /** Format: uuid */
            id: string;
            licence?: string;
            licensed?: boolean;
            policies: components["schemas"]["AccessPolicyRef"][];
            /** Format: uuid */
            profileId?: string;
            profileName?: string;
            /** Format: uuid */
            roleId?: string;
            roleName?: string;
            /** Format: date-time */
            since: string;
            status: string;
            you?: boolean;
        };
        MyApplicationView: {
            apiName: string;
            group?: string;
            iconKey?: string;
            items: components["schemas"]["NavigationEntryView"][];
            label: string;
            objectRoles?: {
                [key: string]: string;
            };
            options?: {
                [key: string]: string;
            };
        };
        Named: {
            /** Format: uuid */
            id: string;
            name: string;
        };
        NavigationEntryView: {
            /** Format: uuid */
            assetId?: string;
            available: boolean;
            customPageApiName?: string;
            label: string;
            objectApiName?: string;
            pageApiName?: string;
            pageKey?: string;
            path?: string;
            placeholder?: boolean;
            tabApiName?: string;
            type: string;
        };
        /** @description One entry of an application's navigation. A TAB entry lists a tab of the organization (Sprint 18); its label is optional and replaces the label of the tab. */
        NavigationItem: {
            label?: string;
            object?: components["schemas"]["ObjectNameShape"];
            page?: components["schemas"]["ApiNameShape"];
            /** @description A page inside the organization: a path that starts with a slash. Never an address with a host. */
            path?: string;
            tab?: components["schemas"]["ApiNameShape"];
            /** @enum {string} */
            type: "OBJECT" | "RECORD_PAGE" | "LINK" | "HEADING" | "TAB";
        } & (unknown & unknown & unknown & unknown & unknown);
        NewChangeComment: {
            columnId?: string;
            rowId?: string;
            sheetKey?: string;
            text: string;
        };
        NewClientSecret: {
            clientSecret?: string;
            detail: components["schemas"]["ConnectedAppDetail"];
        };
        NewSheetVersionRequest: {
            /** Format: int32 */
            basedOn?: number;
            /** Format: int32 */
            dimension?: number;
            rowsMode?: string;
        };
        NewWebhookSecret: {
            detail: components["schemas"]["WebhookView"];
            secret: string;
        };
        NotificationOpenView: {
            explanation?: string;
            href: string;
        };
        NotificationPlaceholderView: {
            help: string;
            name: string;
        };
        NotificationPreferencesView: {
            choices: components["schemas"]["PreferenceChoiceView"][];
        };
        NotificationSummaryView: {
            /** Format: int32 */
            unread: number;
        };
        NotificationTemplateCheckView: {
            previewBody?: string;
            previewTitle?: string;
            problems: {
                [key: string]: string[];
            };
        };
        NotificationTemplateView: {
            body: string;
            category: string;
            custom: boolean;
            defaultBody: string;
            defaultTitle: string;
            kind: string;
            placeholders: components["schemas"]["NotificationPlaceholderView"][];
            summary: string;
            title: string;
            /** Format: int64 */
            version?: number;
        };
        NotificationTemplatesView: {
            /** Format: int32 */
            bodyMax: number;
            templates: components["schemas"]["NotificationTemplateView"][];
            /** Format: int32 */
            titleMax: number;
        };
        NotificationView: {
            body: string;
            category: string;
            /** Format: date-time */
            createdAt: string;
            href?: string;
            /** Format: uuid */
            id: string;
            kind: string;
            read: boolean;
            title: string;
        };
        NumberingCountersView: {
            counters: components["schemas"]["Counter"][];
            nextCursor?: string;
        };
        NumberingFieldView: {
            apiName: string;
            label: string;
            values: components["schemas"]["PicklistOption"][];
        };
        NumberingInfoRequest: {
            category?: string;
            partA?: string;
            partB?: string;
        };
        NumberingInfoView: {
            canStart: boolean;
            complete: boolean;
            known: boolean;
            /** Format: int64 */
            nextSerial?: number;
            number?: string;
            partA: boolean;
            partB: boolean;
            prefix: string;
            serial: boolean;
            started: boolean;
            /** Format: int32 */
            width: number;
        };
        NumberingPreviewView: {
            example?: string;
            fields: string[];
            message: string;
            missingFields: string[];
            /** Format: int64 */
            nextValue?: number;
            /** Format: int32 */
            width: number;
        };
        NumberingSeriesView: {
            fields: components["schemas"]["NumberingFieldView"][];
            key: string;
            label: string;
            objectApiName: string;
            optionalField: string;
            selector: string;
            settings: components["schemas"]["NumberingSettingView"][];
        };
        NumberingSettingView: {
            active: boolean;
            format: string;
            /** @enum {string} */
            kind: "CATEGORY" | "DEFAULT" | "WITHOUT_OPTIONAL";
            label: string;
            selectorValue: string;
            source: string;
            /** Format: int64 */
            version: number;
            /** Format: int32 */
            width: number;
        };
        NumberingSettingsView: {
            series: components["schemas"]["NumberingSeriesView"][];
        };
        ObjectFormView: {
            actions: components["schemas"]["FormActionsView"];
            fields: components["schemas"]["FormFieldView"][];
            label: string;
            layout: components["schemas"]["FormLayoutView"];
            objectApiName: string;
            pluralLabel: string;
            recordType?: string;
            recordTypes: components["schemas"]["FormRecordTypeView"][];
            searchEnabled: boolean;
            titleField?: string;
        };
        ObjectIndexStatusView: {
            fields: components["schemas"]["FieldIndexStatusView"][];
            objectApiName: string;
            search: components["schemas"]["FieldSearchStatusView"][];
            slots: {
                [key: string]: number;
            };
            uniqueness: components["schemas"]["FieldUniquenessStatusView"][];
        };
        /** @description The API name of an object. */
        ObjectNameShape: string;
        ObjectRelationshipsView: {
            children: components["schemas"]["RelationshipView"][];
            manyToMany: components["schemas"]["RelationshipView"][];
            parents: components["schemas"]["RelationshipView"][];
        };
        ObjectReportColumnView: {
            aggregate?: string;
            field?: string;
            grain?: string;
            name?: string;
            role?: string;
            type?: string;
        };
        ObjectReportDatasetView: {
            fields?: components["schemas"]["ObjectReportFieldView"][];
            label?: string;
            limits?: components["schemas"]["ObjectReportLimitsView"];
            narrowed?: boolean;
            object?: string;
            pluralLabel?: string;
        };
        ObjectReportFieldView: {
            comparisons?: string[];
            grains?: string[];
            label?: string;
            name?: string;
            role?: string;
            totals?: string[];
            type?: string;
        };
        ObjectReportKeyRequest: {
            field?: string;
            grain?: string;
        };
        ObjectReportLimitsView: {
            /** Format: int32 */
            maxKeys?: number;
            /** Format: int32 */
            maxOrder?: number;
            /** Format: int32 */
            maxTotals?: number;
        };
        ObjectReportOrderRequest: {
            descending?: boolean;
            /** Format: int32 */
            index?: number;
            total?: boolean;
        };
        ObjectReportRequest: {
            cursor?: string;
            filter?: components["schemas"]["QueryFilterNode"];
            keys?: components["schemas"]["ObjectReportKeyRequest"][];
            /** Format: int32 */
            limit?: number;
            order?: components["schemas"]["ObjectReportOrderRequest"][];
            totals?: components["schemas"]["ObjectReportTotalRequest"][];
        };
        ObjectReportResultView: {
            atLeast?: boolean;
            columns?: components["schemas"]["ObjectReportColumnView"][];
            more?: boolean;
            next?: string;
            rows?: string[][];
        };
        ObjectReportTotalRequest: {
            aggregate?: string;
            field?: string;
        };
        ObjectSharingView: {
            configured?: boolean;
            defaultAccess: string;
            fixed?: boolean;
            grantViaHierarchy?: boolean;
            object: string;
            /** Format: int64 */
            version?: number;
        };
        ObjectSummaryView: {
            apiName: string;
            /** Format: int32 */
            customFieldCount: number;
            /** Format: int32 */
            fieldCount: number;
            kind: string;
            label: string;
            managedBy?: string;
            pluralLabel: string;
        };
        ObjectView: {
            apiName: string;
            description: string;
            editable: boolean;
            extensible: boolean;
            fields: components["schemas"]["FieldView"][];
            kind: string;
            label: string;
            managedBy?: string;
            pluralLabel: string;
            /** Format: int64 */
            version: number;
        };
        OrganizationCreated: {
            displayName: string;
            host: string;
            slug: string;
        };
        OrganizationLimitsView: {
            /** Format: int32 */
            applicationPerMinute?: number;
            /** Format: int32 */
            defaultApplicationPerMinute?: number;
            /** Format: int64 */
            defaultOrganizationPerDay?: number;
            /** Format: int32 */
            defaultOrganizationPerMinute?: number;
            /** Format: uuid */
            organizationId: string;
            /** Format: int64 */
            organizationPerDay?: number;
            /** Format: int32 */
            organizationPerMinute?: number;
            overridden?: boolean;
        };
        OrganizationSummary: {
            displayName: string;
            host: string;
            slug: string;
        };
        PageAction: {
            /**
             * @description SHARE opens the record's own sharing (Sprint 17/17A: who it is shared with, and its owner); shown only to whoever may change the record, exactly like EDIT.
             * @enum {string}
             */
            action: "EDIT" | "DELETE" | "CLONE" | "SHARE";
            label?: string;
            visibleWhen?: components["schemas"]["VisibilityRule"];
        };
        /** @description One building block of a record page. Its type decides which other properties it takes. */
        PageComponent: {
            columns?: components["schemas"]["FieldNameShape"][];
            field?: components["schemas"]["FieldNameShape"];
            highlightFields?: components["schemas"]["FieldNameShape"][];
            /** @description Names the component inside the page; unique in the page. */
            key: string;
            label?: string;
            /** @description Left out: 5. */
            limit?: number;
            object?: components["schemas"]["ObjectNameShape"];
            /**
             * @description Left out: MAIN.
             * @enum {string}
             */
            region?: "MAIN" | "SIDEBAR";
            tabs?: components["schemas"]["PageTab"][];
            titleField?: components["schemas"]["FieldNameShape"];
            /** @enum {string} */
            type: "HEADER" | "DETAILS" | "RELATED_LIST" | "TABS" | "ACTIVITY" | "HISTORY";
            visibleWhen?: components["schemas"]["VisibilityRule"];
        } & (unknown & unknown & unknown & unknown);
        /** @description The structure of a record form: sections with the fields in them, and how each field behaves. */
        PageLayoutDefinition: {
            sections: components["schemas"]["LayoutSection"][];
        };
        PageRequest: {
            cursor?: string;
            /** Format: int32 */
            limit?: number;
        };
        PageTab: {
            components: components["schemas"]["TabComponent"][];
            label: string;
        };
        Pagination: {
            hasMore: boolean;
            /** Format: int32 */
            limit: number;
            nextCursor?: string;
        };
        ParkedEventView: {
            /** Format: int32 */
            attempts: number;
            /** Format: uuid */
            id: string;
            lastFailureType?: string;
            /** Format: date-time */
            occurredAt: string;
            type: string;
        };
        PermissionEntry: {
            actions: string[];
            key: string;
        };
        PicklistDependency: {
            allowed: {
                [key: string]: string[];
            };
            controllingField: string;
        };
        PicklistOption: {
            active: boolean;
            label: string;
            value: string;
        };
        PicklistSubset: {
            field: string;
            values: string[];
        };
        PlanInfo: {
            features: string[];
            key: string;
            licences: {
                [key: string]: number;
            };
            name: string;
            /** Format: int32 */
            trialDays?: number;
        };
        PlantPick: {
            plant: string;
            reviewers: components["schemas"]["PlantReviewerPick"][];
        };
        PlantPublicationState: {
            available: boolean;
            canPublish: boolean;
            plants: components["schemas"]["PlantPublicationView"][];
            reason?: string;
        };
        PlantPublicationView: {
            groupExists: boolean;
            label: string;
            plant: string;
            /** Format: date-time */
            publishedAt: string;
            reviewers: components["schemas"]["PlantReviewerView"][];
        };
        PlantReviewerPick: {
            /** Format: uuid */
            id: string;
            kind: string;
        };
        PlantReviewerView: {
            /** Format: uuid */
            id: string;
            kind: string;
            name?: string;
        };
        PlatformOrganizationDetail: {
            displayName: string;
            entitlements: components["schemas"]["EntitlementInfo"][];
            firstAdministrator?: components["schemas"]["FirstAdministratorInfo"];
            /** Format: uuid */
            id: string;
            pools: components["schemas"]["LicencePoolView"][];
            slug: string;
            status: string;
            /** Format: date-time */
            statusChangedAt: string;
            subscription?: components["schemas"]["SubscriptionInfo"];
        };
        PlatformOrganizationSummary: {
            displayName: string;
            /** Format: uuid */
            id: string;
            plan?: string;
            slug: string;
            status: string;
            subscriptionStatus?: string;
            /** Format: date-time */
            trialEndsAt?: string;
            trialExpired?: boolean;
        };
        PlatformPersonView: {
            displayName: string;
            email: string;
            /** Format: uuid */
            id: string;
            role: string;
            /** Format: date-time */
            since: string;
        };
        PlatformStatus: {
            apiVersion: string;
            /** Format: date-time */
            databaseTime: string;
            /** Format: date-time */
            serverTime: string;
            service: string;
        };
        PreferenceChoiceRequest: {
            category: string;
            channel: string;
            enabled: boolean;
        };
        PreferenceChoiceView: {
            category: string;
            categoryLabel: string;
            channel: string;
            channelLabel: string;
            description: string;
            enabled: boolean;
            locked: boolean;
        };
        PreviewNumberingRequest: {
            format?: string;
            /** @enum {string} */
            kind: "CATEGORY" | "DEFAULT" | "WITHOUT_OPTIONAL";
            selectorValue: string;
            values: {
                [key: string]: string;
            };
        };
        PrintSettings: {
            /** Format: double */
            marginBottom: number;
            /** Format: double */
            marginLeft: number;
            /** Format: double */
            marginRight: number;
            /** Format: double */
            marginTop: number;
            orientation: string;
            /** Format: int32 */
            pageHeightMm: number;
            /** Format: int32 */
            pageWidthMm: number;
            paper: string;
        };
        ProblemView: {
            dependent?: string;
            fields: string[];
            itemApiName?: string;
            kind: string;
            message: string;
            objectApiName?: string;
            /** Format: int32 */
            position?: number;
        };
        ProfileView: {
            abilities: string[];
            defaultProfile?: boolean;
            description: string;
            fullAccess?: boolean;
            /** Format: uuid */
            id: string;
            licenceType: string;
            /** Format: int32 */
            members?: number;
            name: string;
            system?: boolean;
        };
        ProvisionOrganizationRequest: {
            displayName: string;
            email: string;
            planKey: string;
            slug: string;
        };
        PublishPlantsRequest: {
            plants: components["schemas"]["PlantPick"][];
        };
        PublishPrefill: {
            allowDownload: boolean;
            suggested: components["schemas"]["SuggestedAudience"][];
            /** Format: int32 */
            suggestionDropped: number;
            viewOnly: boolean;
        };
        PublishTemplateRequest: {
            allowDownload?: boolean;
            audiences: components["schemas"]["AudiencePick"][];
            /** Format: int32 */
            versionNo?: number;
            viewOnly?: boolean;
        };
        QueriedRecordView: {
            linked: {
                [key: string]: components["schemas"]["LinkedRecordView"];
            };
            record: components["schemas"]["RecordView"];
        };
        QueryFilterNode: {
            field?: string;
            items?: components["schemas"]["QueryFilterNode"][];
            op: string;
            values?: unknown[];
        };
        QueryLinkRequest: {
            field: string;
            fields: string[];
        };
        QueryRequest: {
            cursor?: string;
            fields?: string[];
            filter?: components["schemas"]["QueryFilterNode"];
            /** Format: int32 */
            limit?: number;
            resolve?: components["schemas"]["QueryLinkRequest"][];
            sort?: components["schemas"]["QuerySortKey"][];
        };
        QuerySortKey: {
            descending?: boolean;
            field: string;
        };
        ReadAuthorizationRequest: {
            request: string;
        };
        ReasonRequest: {
            reason: string;
        };
        RecordApprovalHistoryView: {
            /** Format: uuid */
            recordId: string;
            requests: components["schemas"]["ApprovalInstanceView"][];
        };
        RecordApprovalView: {
            actions: components["schemas"]["ApprovalActionsView"];
            available: boolean;
            current?: components["schemas"]["ApprovalInstanceView"];
            locked: boolean;
            notSubmittableReason?: string;
            processes: components["schemas"]["ApprovalChoiceView"][];
        };
        RecordCheckView: {
            calculated: {
                [key: string]: unknown;
            };
            cleared: string[];
        };
        RecordFileView: {
            contentType: string;
            /** Format: date-time */
            createdAt: string;
            /** Format: uuid */
            createdBy: string;
            /** Format: uuid */
            id: string;
            name: string;
            sha256: string;
            /** Format: int64 */
            size?: number;
        };
        RecordPageActionView: {
            action: string;
            label: string;
        };
        RecordPageAssignmentView: {
            key: string;
            /** Format: uuid */
            profileId?: string;
            profileName?: string;
            recordPage: string;
            recordType?: string;
            /** Format: int64 */
            version: number;
        };
        RecordPageBlockView: {
            /** Format: uuid */
            assetId?: string;
            columns?: string[];
            customPageApiName?: string;
            field?: string;
            kind: string;
            label: string;
            /** Format: int32 */
            limit?: number;
            object?: string;
            tabApiName?: string;
        };
        /** @description The structure of a record page: which layout its details show, its components in order, and its actions. */
        RecordPageDefinition: {
            actions?: components["schemas"]["PageAction"][];
            components: components["schemas"]["PageComponent"][];
            layout: components["schemas"]["ApiNameShape"];
        };
        RecordPageDescriptorView: {
            above: components["schemas"]["RecordPageBlockView"][];
            actions: components["schemas"]["RecordPageActionView"][];
            apiName?: string;
            below: components["schemas"]["RecordPageBlockView"][];
            header: components["schemas"]["RecordPageHeaderView"];
            layout?: string;
            sidebar: components["schemas"]["RecordPageBlockView"][];
            tabs: components["schemas"]["RecordPageTabView"][];
        };
        RecordPageHeaderView: {
            highlightFields: string[];
            titleField?: string;
        };
        RecordPageResolutionView: {
            recordPage?: string;
            rule: string;
        };
        RecordPageTabView: {
            blocks: components["schemas"]["RecordPageBlockView"][];
            label: string;
        };
        RecordPageView: {
            apiName: string;
            definition: components["schemas"]["RecordPageDefinition"];
            description: string;
            label: string;
            objectApiName: string;
            /** Format: int64 */
            version: number;
        };
        RecordShareView: {
            accessLevel: string;
            /** Format: uuid */
            granteeId: string;
            granteeLabel?: string;
            granteeType: string;
            /** Format: uuid */
            id: string;
            /** Format: date-time */
            sharedAt: string;
            /** Format: uuid */
            sharedBy: string;
        };
        RecordTypeAssignmentView: {
            defaultForProfile?: boolean;
            key: string;
            /** Format: uuid */
            profileId: string;
            profileName?: string;
            recordType: string;
            /** Format: int64 */
            version: number;
        };
        RecordTypeView: {
            active: boolean;
            allFields: boolean;
            apiName: string;
            availableFields: string[];
            defaultType: boolean;
            description: string;
            label: string;
            layout?: string;
            picklistSubsets: components["schemas"]["PicklistSubset"][];
            /** Format: int64 */
            version: number;
        };
        RecordView: {
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            deletedAt?: string;
            fields: {
                [key: string]: unknown;
            };
            id: string;
            objectApiName: string;
            ownerId: string;
            recordType?: string;
            /** Format: date-time */
            updatedAt: string;
            /** Format: int64 */
            version: number;
        };
        RegisterCompletion: {
            approvedBy?: string;
            department?: string;
            effectiveOn?: string;
            masterListUpdated?: string;
            obsoletedEffectiveOn?: string;
            obsoletedFormat?: string;
            serverUpdated?: string;
            signatureNote?: string;
            /** Format: int64 */
            version: number;
        };
        RegisterFileView: {
            notes: string[];
            values: components["schemas"]["RegisterInput"];
        };
        RegisterInput: {
            basisForChange?: string;
            changeRequested: string;
            horizontalDeployment?: string;
            obsoletedEffectiveOn?: string;
            obsoletedFormat?: string;
            requestNo: string;
        };
        RegisterView: {
            approvedBy?: string;
            basisForChange?: string;
            canComplete: boolean;
            changeRequested: string;
            department?: string;
            documentName: string;
            documentNo?: string;
            effectiveOn?: string;
            grid: {
                [key: string]: unknown;
            };
            horizontalDeployment?: string;
            masterListUpdated?: string;
            newRevNo?: string;
            /** Format: date-time */
            newRevisionAt?: string;
            obsoletedEffectiveOn?: string;
            obsoletedFormat?: string;
            print: components["schemas"]["PrintSettings"];
            requestNo: string;
            requestedBy?: string;
            requestedOn: string;
            revNo: string;
            serverUpdated?: string;
            signatureNote?: string;
            /** Format: int64 */
            version: number;
        };
        RelationshipView: {
            childObject: string;
            field: string;
            fieldLabel: string;
            fieldType: string;
            listLabel: string;
            onDelete: string;
            otherObject: string;
            parentObject: string;
            reparentable: boolean;
            required: boolean;
            type: string;
            viaObject?: string;
        };
        ReleaseItemView: {
            action: string;
            itemApiName?: string;
            kind: string;
            objectApiName: string;
        };
        ReleaseView: {
            changeSetName?: string;
            /** Format: date-time */
            createdAt: string;
            items: components["schemas"]["ReleaseItemView"][];
            kind: string;
            latest: boolean;
            /** Format: int64 */
            number: number;
            /** Format: int64 */
            rolledBackBy?: number;
            /** Format: int64 */
            undoesRelease?: number;
        };
        ReplayRequest: {
            /** Format: int32 */
            limit?: number;
        };
        ReplayView: {
            /** Format: int64 */
            remaining: number;
            /** Format: int32 */
            replayed: number;
        };
        ReportChartKindView: {
            key?: string;
            label?: string;
            /** Format: int32 */
            maxDimensions?: number;
            /** Format: int32 */
            maxMeasures?: number;
            /** Format: int32 */
            minDimensions?: number;
            /** Format: int32 */
            minMeasures?: number;
            roles?: string[];
        };
        ReportChartKindsView: {
            kinds?: components["schemas"]["ReportChartKindView"][];
            /** Format: int32 */
            maxDecimals?: number;
            /** Format: int32 */
            maxTextChars?: number;
            /** Format: int32 */
            seriesColours?: number;
        };
        ReportColumnView: {
            id: string;
            label: string;
            sheetKey: string;
            sheetTitle?: string;
            type: string;
            values: string[];
        };
        ReportColumnsView: {
            columns: components["schemas"]["ReportColumnView"][];
            /** Format: int32 */
            versionNo: number;
        };
        ReportDashboardBody: {
            filters?: components["schemas"]["ReportDashboardFilter"][];
            /** Format: int32 */
            formatVersion?: number;
            tiles?: components["schemas"]["ReportDashboardTile"][];
        };
        ReportDashboardFilter: {
            dimension?: string;
            fromMonth?: string;
            plants?: string[];
            toMonth?: string;
        };
        ReportDashboardFilterView: {
            key?: string;
            kind?: string;
            label?: string;
            options?: components["schemas"]["ReportDashboardOption"][];
        };
        ReportDashboardFiltersView: {
            /** Format: int32 */
            columns?: number;
            filters?: components["schemas"]["ReportDashboardFilterView"][];
            /** Format: int32 */
            maxMonthSpan?: number;
            /** Format: int32 */
            maxTileRows?: number;
            /** Format: int32 */
            maxTiles?: number;
        };
        ReportDashboardHomeRequest: {
            dashboardId?: string;
            /** Format: int64 */
            version?: number;
        };
        ReportDashboardHomeView: {
            canChoose?: boolean;
            chosen?: boolean;
            dashboardId?: string;
            /** Format: int64 */
            version?: number;
        };
        ReportDashboardListView: {
            editable?: boolean;
            home?: boolean;
            id?: string;
            mine?: boolean;
            name?: string;
            scope?: string;
            shipped?: boolean;
            /** Format: int32 */
            tiles?: number;
            /** Format: date-time */
            updatedAt?: string;
            /** Format: int64 */
            version?: number;
        };
        ReportDashboardOpenView: {
            editable?: boolean;
            filters?: components["schemas"]["ReportDashboardFilter"][];
            /** Format: int32 */
            formatVersion?: number;
            id?: string;
            mine?: boolean;
            name?: string;
            scope?: string;
            shipped?: boolean;
            tiles?: components["schemas"]["ReportDashboardTileView"][];
            /** Format: date-time */
            updatedAt?: string;
            /** Format: int64 */
            version?: number;
        };
        ReportDashboardOption: {
            code?: string;
            label?: string;
        };
        ReportDashboardRequest: {
            definition?: components["schemas"]["ReportDashboardBody"];
            name?: string;
            scope?: string;
            /** Format: int64 */
            version?: number;
        };
        ReportDashboardTile: {
            /** Format: int32 */
            h?: number;
            key?: string;
            kind?: string;
            reportId?: string;
            style?: string;
            text?: string;
            title?: string;
            /** Format: int32 */
            w?: number;
            /** Format: int32 */
            x?: number;
            /** Format: int32 */
            y?: number;
        };
        ReportDashboardTileView: {
            report?: components["schemas"]["ReportDefinitionView"];
            state?: string;
            tile?: components["schemas"]["ReportDashboardTile"];
        };
        ReportDatasetEntryView: {
            datasetPath?: string;
            id?: string;
            kind?: string;
            label?: string;
            queryPath?: string;
        };
        ReportDatasetView: {
            aggregates?: string[];
            defaultStatuses?: string[];
            fields?: components["schemas"]["ReportFieldView"][];
            labels?: components["schemas"]["ReportLabelView"][];
            /** Format: int32 */
            maxGroups?: number;
            /** Format: int32 */
            maxPageSize?: number;
            /** Format: int32 */
            revision?: number;
            statuses?: string[];
        };
        ReportDefinitionApprovalQuestion: {
            keys?: string[];
            statuses?: string[];
            totals?: string[];
        };
        ReportDefinitionBody: {
            approvalQuestion?: components["schemas"]["ReportDefinitionApprovalQuestion"];
            calculated?: components["schemas"]["ReportDefinitionCalculated"][];
            chart?: components["schemas"]["ReportDefinitionChart"];
            conditions?: components["schemas"]["ReportFilters"];
            dataset?: components["schemas"]["ReportDefinitionDataset"];
            dimensions?: string[];
            /** Format: int32 */
            formatVersion?: number;
            measures?: components["schemas"]["ReportDefinitionMeasure"][];
            objectQuestion?: components["schemas"]["ReportDefinitionObjectQuestion"];
            sort?: components["schemas"]["ReportSort"][];
            systemQuestion?: components["schemas"]["ReportDefinitionSystemQuestion"];
        };
        ReportDefinitionCalculated: {
            formula?: string;
            title?: string;
        };
        ReportDefinitionChart: {
            axis?: string;
            bars?: string[];
            colours?: {
                [key: string]: number;
            };
            compare?: string;
            /** Format: int32 */
            decimals?: number;
            extra?: string;
            kind?: string;
            lines?: string[];
            split?: string;
            subtitle?: string;
            target?: string;
            title?: string;
            value?: string;
            whole?: string;
            xTitle?: string;
            yTitle?: string;
        };
        ReportDefinitionDataset: {
            kind?: string;
            object?: string;
        };
        ReportDefinitionMeasure: {
            aggregate?: string;
            label?: string;
            part?: string;
            /** Format: int32 */
            scale?: number;
            title?: string;
        };
        ReportDefinitionObjectQuestion: {
            filter?: components["schemas"]["QueryFilterNode"];
            keys?: components["schemas"]["ObjectReportKeyRequest"][];
            order?: components["schemas"]["ObjectReportOrderRequest"][];
            totals?: components["schemas"]["ObjectReportTotalRequest"][];
        };
        ReportDefinitionPreviewRequest: {
            definition?: components["schemas"]["ReportDefinitionBody"];
            run?: components["schemas"]["ReportDefinitionRun"];
            /** Format: uuid */
            templateId?: string;
        };
        ReportDefinitionProblem: {
            code?: string;
            place?: string;
            words?: string;
        };
        ReportDefinitionRequest: {
            definition?: components["schemas"]["ReportDefinitionBody"];
            name?: string;
            scope?: string;
            /** Format: int64 */
            version?: number;
        };
        ReportDefinitionRun: {
            conditions?: components["schemas"]["ReportFilters"];
            cursor?: string;
            dimensions?: string[];
            narrowing?: components["schemas"]["ReportNarrowing"];
            /** Format: int32 */
            pageSize?: number;
        };
        ReportDefinitionRunView: {
            missingLabels?: string[];
            narrowed?: components["schemas"]["ReportNarrowed"];
            result?: components["schemas"]["ReportResultView"];
        };
        ReportDefinitionSystemQuestion: {
            table?: string;
        };
        ReportDefinitionView: {
            definition?: components["schemas"]["ReportDefinitionBody"];
            id?: string;
            mine?: boolean;
            missingLabels?: string[];
            name?: string;
            problems?: components["schemas"]["ReportDefinitionProblem"][];
            scope?: string;
            shipped?: boolean;
            status?: string;
            templateId?: string;
            /** Format: date-time */
            updatedAt?: string;
            /** Format: int64 */
            version?: number;
        };
        ReportFieldView: {
            comparisons?: string[];
            name?: string;
            role?: string;
            type?: string;
        };
        ReportFilters: {
            financialYears?: string[];
            fromMonth?: string;
            labels?: string[];
            plants?: string[];
            points?: string[];
            revisions?: number[];
            statuses?: string[];
            toMonth?: string;
            valueFrom?: string;
            valueTo?: string;
        };
        ReportLabelView: {
            better?: string;
            display?: string;
            id?: string;
            kind?: string;
            name?: string;
            removed?: boolean;
            targetLabel?: string;
            totalBy?: string;
            unit?: string;
        };
        ReportMeasure: {
            aggregate?: string;
            label?: string;
            part?: string;
            /** Format: int32 */
            scale?: number;
        };
        ReportNarrowed: {
            applied?: string[];
            noData?: boolean;
            notApplied?: string[];
        };
        ReportNarrowing: {
            choices?: {
                [key: string]: string[];
            };
            forms?: string[];
            fromMonth?: string;
            plants?: string[];
            toMonth?: string;
        };
        ReportQuery: {
            cursor?: string;
            dimensions?: string[];
            filters?: components["schemas"]["ReportFilters"];
            kind?: string;
            measures?: components["schemas"]["ReportMeasure"][];
            /** Format: int32 */
            pageSize?: number;
            sort?: components["schemas"]["ReportSort"][];
        };
        ReportResultView: {
            atLeast?: boolean;
            columns?: components["schemas"]["DatasetColumnView"][];
            more?: boolean;
            next?: string;
            rows?: string[][];
        };
        ReportSort: {
            descending?: boolean;
            key?: string;
        };
        RequestAccepted: {
            message: string;
        };
        ResetNumberingFormatRequest: {
            /** @enum {string} */
            kind: "CATEGORY" | "DEFAULT" | "WITHOUT_OPTIONAL";
            selectorValue: string;
            /** Format: int64 */
            version: number;
        };
        ResetPasswordRequest: {
            newPassword: string;
            token: string;
        };
        ResolveApprovalRequest: {
            allowSelfApproval?: boolean;
            fallback?: components["schemas"]["ApprovalApproverSpec"];
            /** Format: uuid */
            recordId: string;
            steps: components["schemas"]["ApprovalStepSpec"][];
        };
        ResolvedStep: {
            label: string;
            left: {
                [key: string]: number;
            };
            name: string;
            nobody: boolean;
            people: components["schemas"]["ApprovalPersonView"][];
            skipped: boolean;
            usesFallback: boolean;
        };
        ReviewerChoice: {
            /** Format: uuid */
            id: string;
            kind: string;
            label: string;
        };
        ReviewerChoices: {
            groups: components["schemas"]["ReviewerChoice"][];
            people: components["schemas"]["ReviewerChoice"][];
        };
        ReviewerSearch: {
            text?: string;
        };
        RoleView: {
            description: string;
            /** Format: uuid */
            id: string;
            /** Format: int32 */
            members?: number;
            name: string;
            /** Format: uuid */
            parentId?: string;
        };
        RotateClientSecretRequest: {
            endTokensNow?: boolean;
            /** Format: int32 */
            overlapHours?: number;
        };
        RotateWebhookSecretRequest: {
            /** Format: int32 */
            overlapHours?: number;
        };
        RoutingApplicationView: {
            application: string;
            label: string;
        };
        RoutingIdentificationView: {
            active: boolean;
            label: string;
            value: string;
        };
        RoutingRuleView: {
            application: string;
            applicationLabel?: string;
            available: boolean;
            /** Format: uuid */
            id: string;
            identification: string;
            partA: string;
            /** Format: int64 */
            version: number;
        };
        RoutingView: {
            applications: components["schemas"]["RoutingApplicationView"][];
            identifications: components["schemas"]["RoutingIdentificationView"][];
            rules: components["schemas"]["RoutingRuleView"][];
        };
        SaveAccessPolicyRequest: {
            abilities: string[];
            description?: string;
            name: string;
            requiredLicenceType?: string;
        };
        SaveApplicationSettingRequest: {
            application: string;
            key: string;
            /** Format: int32 */
            value: number;
            /** Format: int64 */
            version?: number;
        };
        SaveDataAccessRequest: {
            fields: components["schemas"]["PermissionEntry"][];
            objects: components["schemas"]["PermissionEntry"][];
        };
        SaveGroupRequest: {
            description?: string;
            name: string;
        };
        SaveIntegrationRequest: {
            authHeaderName?: string;
            authKind: string;
            baseUrl: string;
            connectorType: string;
            credentialName?: string;
            label: string;
            name: string;
            scope: components["schemas"]["ScopeEntry"][];
            settings: {
                [key: string]: string;
            };
            subscriptions: components["schemas"]["Subscription"][];
            /** Format: int64 */
            version: number;
        };
        SaveMappingRequest: {
            definition: components["schemas"]["MappingSpec"];
            entity: string;
            /** Format: int64 */
            version: number;
        };
        SaveNumberingFormatRequest: {
            format: string;
            /** @enum {string} */
            kind: "CATEGORY" | "DEFAULT" | "WITHOUT_OPTIONAL";
            selectorValue: string;
            /** Format: int64 */
            version: number;
        };
        SaveObjectSharingRequest: {
            defaultAccess: string;
            grantViaHierarchy: boolean;
            /** Format: int64 */
            version?: number;
        };
        SavePlanRequest: {
            features: string[];
            licences: {
                [key: string]: number;
            };
            name: string;
            /** Format: int32 */
            trialDays?: number;
        };
        SaveProfileRequest: {
            abilities: string[];
            description?: string;
            licenceType: string;
            name: string;
        };
        SaveRoleRequest: {
            description?: string;
            name: string;
            /** Format: uuid */
            parentId?: string;
        };
        SaveRoutingRuleRequest: {
            application: string;
            identification: string;
            partA?: string;
            /** Format: int64 */
            version?: number;
        };
        SaveSharingRuleRequest: {
            accessLevel: string;
            active?: boolean;
            criterion?: components["schemas"]["QueryFilterNode"];
            kind?: string;
            name: string;
            object?: string;
            /** Format: uuid */
            sourceId?: string;
            sourceType?: string;
            /** Format: uuid */
            targetId: string;
            targetType: string;
            /** Format: int64 */
            version?: number;
        };
        SaveWebhookRequest: {
            address: string;
            events: string[];
            name: string;
            objects?: string[];
            /** Format: int64 */
            version?: number;
        };
        ScopeEntry: {
            create: boolean;
            object: string;
            read: boolean;
            update: boolean;
        };
        SearchRecordsRequest: {
            cursor?: string;
            /** Format: int32 */
            limit?: number;
            text: string;
        };
        SessionInfo: {
            /** Format: date-time */
            expires: string;
            kind: string;
            organization?: string;
            /** Format: date-time */
            started: string;
        };
        SessionLookupRequest: {
            email: string;
            reason: string;
        };
        SetActionPlanFormRequest: {
            /** Format: uuid */
            actionTemplateId?: string;
        };
        SetEntitlementRequest: {
            enabled?: boolean;
            reason: string;
        };
        SetOrganizationLimitsRequest: {
            /** Format: int32 */
            applicationPerMinute?: number;
            /** Format: int64 */
            organizationPerDay?: number;
            /** Format: int32 */
            organizationPerMinute?: number;
            reason: string;
        };
        SetPoolRequest: {
            /** Format: int32 */
            quantity: number;
            reason: string;
        };
        Setting: {
            choices: components["schemas"]["ConnectorChoice"][];
            defaultValue?: string;
            hint: string;
            key: string;
            kind: string;
            label: string;
            /** Format: int64 */
            max?: number;
            /** Format: int64 */
            min?: number;
            required: boolean;
        };
        ShareRecordRequest: {
            accessLevel: string;
            /** Format: uuid */
            granteeId: string;
            granteeType: string;
        };
        ShareTargetView: {
            /** Format: uuid */
            id: string;
            label: string;
        };
        SharingRuleView: {
            accessLevel: string;
            active?: boolean;
            criterion?: components["schemas"]["QueryFilterNode"];
            /** Format: uuid */
            id: string;
            kind: string;
            name: string;
            object: string;
            /** Format: uuid */
            sourceId?: string;
            sourceType?: string;
            /** Format: uuid */
            targetId: string;
            targetType: string;
            /** Format: int64 */
            version?: number;
        };
        /**
         * @description The style of one side. A side with no border is absent.
         * @enum {string}
         */
        SheetBorderStyle: "THIN" | "MEDIUM" | "THICK" | "DOTTED" | "DASHED" | "DOUBLE";
        SheetBorders: {
            bottom?: components["schemas"]["SheetBorderStyle"];
            left?: components["schemas"]["SheetBorderStyle"];
            right?: components["schemas"]["SheetBorderStyle"];
            top?: components["schemas"]["SheetBorderStyle"];
        };
        SheetCalculatedAnswerView: {
            kind: string;
            value: string;
        };
        SheetCalculatedCellView: {
            answer: components["schemas"]["SheetCalculatedAnswerView"];
            cell: string;
        };
        SheetCalculatedColumnView: {
            column: string;
            rows: components["schemas"]["SheetCalculatedAnswerView"][];
        };
        SheetCalculationView: {
            /** Format: int32 */
            bodyRows: number;
            cells: components["schemas"]["SheetCalculatedCellView"][];
            columns: components["schemas"]["SheetCalculatedColumnView"][];
        };
        /** @description A cell: the identifier of its row, a colon, the identifier of its column. */
        SheetCellRef: string;
        /** @description Only a fixed cell may carry a style. The size is one of four names and never a number: the page decides what each name looks like. */
        SheetCellStyle: {
            /** @enum {string} */
            alignment?: "LEFT" | "CENTER" | "RIGHT";
            bold?: boolean;
            /**
             * @description A named text colour from the theme palette; never arbitrary CSS.
             * @enum {string}
             */
            colour?: "DEFAULT" | "ACCENT" | "SUCCESS" | "DANGER";
            /** @enum {string} */
            fontSize?: "SMALL" | "NORMAL" | "LARGE" | "TITLE";
            italic?: boolean;
            underline?: boolean;
        };
        /** @description Paints the cells of a range whose value meets a comparison with a number. A closed rule: a comparison and one or two plain numbers, never a formula or other executable text. */
        SheetCondition: {
            /** @description The text colour. A rule paints a fill, a text colour, or both. */
            colour?: string;
            fill?: string;
            from: components["schemas"]["SheetCellRef"];
            /** @enum {string} */
            operator: "LT" | "LTE" | "EQ" | "NEQ" | "GTE" | "GT" | "BETWEEN" | "NOT_BETWEEN";
            to: components["schemas"]["SheetCellRef"];
            /** @description The number compared with, as a plain decimal text. */
            value: string;
            /** @description The upper number of BETWEEN and NOT_BETWEEN; absent for every other operator. */
            value2?: string;
        };
        /** @description A sheet (SH1A, ADR-0251): a list of sheets in format version 2, the only format since RV1 (ADR-0304). A template holds one sheet for now (a setting, platform.sheets.limits.max-sheets). The order of the sheets is the order of the tabs and is part of the document's hash. */
        SheetDocument: {
            /**
             * @description The format of this document.
             * @constant
             */
            formatVersion: 2;
            /** @description Groups of labels, for example all the KPI rows of a sheet. Absent means none. */
            labelSets?: components["schemas"]["SheetLabelSet"][];
            /** @description The labels of the template (L1, ADR-0306): the names an author gives to the cells that matter, which are the template's measure set. Absent means none. A label may point into any sheet. */
            labels?: components["schemas"]["SheetLabel"][];
            sheets: components["schemas"]["SheetTab"][];
        };
        SheetFillLimitsView: {
            formulas: components["schemas"]["SheetFormulaLimitsView"];
            /** Format: int32 */
            maxBytes: number;
            /** Format: int32 */
            maxCellChars: number;
            /** Format: int32 */
            maxRows: number;
        };
        SheetFillSummaryView: {
            /** Format: date-time */
            archivedAt?: string;
            /** Format: int64 */
            cellsBytes: number;
            cellsHash: string;
            /** Format: int32 */
            corrections: number;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            decidedAt?: string;
            /** Format: uuid */
            fillId: string;
            /** Format: uuid */
            ownerId: string;
            ownerObject: string;
            /** Format: int32 */
            rowCount: number;
            status: string;
            /** Format: date-time */
            submittedAt?: string;
            submittedBy?: string;
            /** Format: date-time */
            updatedAt: string;
            /** Format: int64 */
            version: number;
            /** Format: int32 */
            versionNo: number;
            versionStatus?: string;
        };
        SheetFillTabView: {
            editable: boolean;
            fillable: boolean;
            key: string;
            note?: string;
            /** Format: int32 */
            requiredEmpty: number;
            reviewer: boolean;
            title?: string;
        };
        SheetFillTabsView: {
            tabs: components["schemas"]["SheetFillTabView"][];
        };
        SheetFillView: {
            canEdit: boolean;
            cells: {
                [key: string]: unknown;
            };
            correction: boolean;
            editAs?: string;
            fill: components["schemas"]["SheetFillSummaryView"];
            grid: components["schemas"]["SheetDocument"];
            limits: components["schemas"]["SheetFillLimitsView"];
        };
        SheetFormulaFunctionView: {
            /** Format: int32 */
            least: number;
            /** Format: int32 */
            most: number;
            name: string;
        };
        SheetFormulaLimitsView: {
            functions: components["schemas"]["SheetFormulaFunctionView"][];
            /** Format: int32 */
            maxChainDepth: number;
            /** Format: int32 */
            maxChars: number;
            /** Format: int32 */
            maxDepth: number;
            /** Format: int32 */
            maxFormulas: number;
            /** Format: int32 */
            maxNodes: number;
            /** Format: int32 */
            maxSteps: number;
            /** Format: int32 */
            maxTextChars: number;
            textFormats: string[];
        };
        SheetFreeze: {
            /** @description Columns kept in view, counted from the left. */
            columns: number;
            /** @description Rows kept in view, counted from the top, header rows first. */
            rows: number;
        };
        /** @description The stable identifier of a column, a row or a header row. Generated, never typed, never reused inside one sheet; everything that points at a place (cells, merges, later comments and fill-ins) uses it, never a position. */
        SheetId: string;
        SheetImportNoteView: {
            code: string;
            /** Format: int32 */
            count: number;
            leftOut: boolean;
            words: string;
        };
        SheetImportPlaceView: {
            column: string;
            /** Format: int32 */
            row: number;
            /** Format: int32 */
            sheetRow?: number;
        };
        SheetImportReportView: {
            /** Format: int32 */
            columns: number;
            embeddedFilePlaces?: components["schemas"]["SheetImportPlaceView"][];
            firstRowIsTitle?: boolean;
            firstRowLabels?: boolean;
            /** Format: int32 */
            mergedAreas: number;
            notes: components["schemas"]["SheetImportNoteView"][];
            /** Format: int32 */
            rows: number;
            tabs?: components["schemas"]["SheetImportTabView"][];
            unplacedBoxPlaces?: components["schemas"]["SheetImportPlaceView"][];
            /** Format: int32 */
            worksheet?: number;
            worksheets?: components["schemas"]["SheetImportWorksheetView"][];
        };
        SheetImportResultView: {
            report: components["schemas"]["SheetImportReportView"];
            saved: boolean;
            version?: components["schemas"]["SheetVersionSummaryView"];
        };
        SheetImportTabView: {
            /** Format: int32 */
            columns: number;
            /** Format: int32 */
            dimension: number;
            embeddedFilePlaces: components["schemas"]["SheetImportPlaceView"][];
            firstRowIsTitle: boolean;
            firstRowLabels: boolean;
            key: string;
            /** Format: int32 */
            mergedAreas: number;
            /** Format: int32 */
            rows: number;
            title?: string;
            unplacedBoxPlaces: components["schemas"]["SheetImportPlaceView"][];
            /** Format: int32 */
            worksheet: number;
        };
        SheetImportWorksheetView: {
            /** Format: int32 */
            columns: number;
            /** Format: int32 */
            index: number;
            /** Format: int32 */
            rows: number;
            title?: string;
        };
        /** @description What the author states about one input cell; whatever is absent is as its column says. A merged input area is one cell, stated at its top left cell. The class is a field of the format; the server enforces the reviewer class from a later release (SH5). */
        SheetInput: {
            /**
             * @description Who fills the cell. Absent means filler.
             * @enum {string}
             */
            class?: "filler" | "reviewer";
            /** @description The most files an attachment cell holds. Absent means 5. */
            maxFiles?: number;
            /** @description The values of a cell whose type is picklist. */
            picklist?: {
                values: string[];
            };
            /** @description The fixed text a boolean_reason cell or an attachment cell shows with its answer or its files (SH5.1, ADR-0263). Only those two kinds take a prompt. It is the author's text: never logged. */
            prompt?: string;
            required?: boolean;
            /**
             * @description Overrides the type of the column. An attachment cell holds a list of file identifiers of the fill-in (ADR-0254). A boolean_reason cell holds a yes or no answer and an optional reason typed by the person filling in, under the prompt the cell states (SH5.1, ADR-0263).
             * @enum {string}
             */
            type?: "text" | "number" | "date" | "picklist" | "boolean" | "boolean_reason" | "attachment";
        };
        /** @description A label: a name for one cell, for a series (a row or a column whose other axis is a period or a dimension) or for a list column (a column of a sheet where the filler adds rows). The place is always the permanent identifiers of the sheet's rows and columns. Which parts go with which kind, and everything that must be true of the place, is checked on save. */
        SheetLabel: {
            axis?: components["schemas"]["SheetLabelAxis"];
            /** @description The column of a cell label or a list label, or the line of a series that runs along a column. */
            column?: components["schemas"]["SheetId"];
            /** @description The identifier of a label of an earlier Revision that this one continues, so that a chart over months stays one line when a label was deleted and made again. */
            continues?: components["schemas"]["SheetLabelId"];
            /** @description The text a person reads; free to change. The limit of this installation is lower (platform.sheets.limits.max-label-chars). */
            display: string;
            /**
             * @description Use in header (R4): the field of the fill-in's header that this label's value is copied to at every approval. Only a cell label may state one, a header field has one label in a template, and score is the only one. Absent means the label fills no header field.
             * @enum {string}
             */
            header?: "score";
            id: components["schemas"]["SheetLabelId"];
            /**
             * @description A cell is one value, a series a row or a column of values over a period or a dimension, a list a column the filler adds rows to.
             * @enum {string}
             */
            kind: "cell" | "series" | "list";
            /** @description The name a report and a formula use, unique in the template. */
            name: string;
            /** @description A series only: the columns (for a series along a row) or the rows (for a series along a column) that are its points, in order. */
            points?: components["schemas"]["SheetId"][];
            /** @description The row of a cell label, or the line of a series that runs along a row. */
            row?: components["schemas"]["SheetId"];
            /** @description The key of the sheet the label points into. */
            sheet: string;
            /** @description A series only: the line of its target series, over the same points. A row when the series runs along a row, a column when it runs along a column. */
            target?: {
                column?: components["schemas"]["SheetId"];
                row?: components["schemas"]["SheetId"];
            };
        };
        SheetLabelAxis: {
            /** @description A period axis: the month of the period of each point, in the order of the points. Month 1 is the first month of the period, not a calendar month, so one template serves every year. */
            months?: number[];
            /** @description A dimension axis: the row (for a series along a row) or the column (for a series along a column) whose cells name the points. */
            names?: components["schemas"]["SheetId"];
            /**
             * @description A period: each point is a month of the period of the fill-in. A dimension: each point has a name.
             * @enum {string}
             */
            type: "period" | "dimension";
        };
        /** @description The permanent identifier of a label or a set, made when it is created. A report, a dashboard or a formula that points at a label stores this, never its name, so renaming a label breaks nothing. Never reused. */
        SheetLabelId: string;
        SheetLabelSet: {
            /** @description The text a person reads. */
            display: string;
            id: components["schemas"]["SheetLabelId"];
            /** @description The identifiers of the labels in the set. */
            members: components["schemas"]["SheetLabelId"][];
            /** @description The name of the set, unique among the sets of the template. */
            name: string;
        };
        SheetLimitsView: {
            formulas: components["schemas"]["SheetFormulaLimitsView"];
            /** Format: int32 */
            maxBytes: number;
            /** Format: int32 */
            maxCellChars: number;
            /** Format: int32 */
            maxColumnWidth: number;
            /** Format: int32 */
            maxColumns: number;
            /** Format: int32 */
            maxFilesPerCell: number;
            /** Format: int32 */
            maxFixedTextChars: number;
            /** Format: int32 */
            maxHeaderRows: number;
            /** Format: int32 */
            maxImportBytes: number;
            /** Format: int32 */
            maxLabelChars: number;
            /** Format: int32 */
            maxLinkChars: number;
            /** Format: int32 */
            maxMerges: number;
            /** Format: int32 */
            maxPicklistValues: number;
            /** Format: int32 */
            maxRowHeight: number;
            /** Format: int32 */
            maxRows: number;
            /** Format: int32 */
            maxSheets: number;
            /** Format: int32 */
            minColumnWidth: number;
            /** Format: int32 */
            minRowHeight: number;
        };
        /** @description How a cell looks, beyond the bold, italic, underline, alignment, text colour name and size name of its style. Every part is a key of a closed list or a checked value, never a name or a style taken from a file. A colour is written #rrggbb; the server stores it in lower case. A cell may not state both a text colour name in its style and a text colour here, nor both a size name in its style and a size here. Input cells may carry a look (their boxes are drawn) but no style. */
        SheetLook: {
            borders?: components["schemas"]["SheetBorders"];
            /** @description The text colour. */
            colour?: string;
            /** @description The background colour. */
            fill?: string;
            /**
             * @description A key of the closed list of fonts. The page decides which fonts each key stands for.
             * @enum {string}
             */
            font?: "SANS_NEUTRAL" | "SANS_HUMANIST" | "SANS_WIDE" | "SANS_FRIENDLY" | "SANS_UNICODE" | "DISPLAY_HEAVY" | "DISPLAY_IMPACT" | "SERIF_TEXT" | "SERIF_SCREEN" | "SERIF_SLAB" | "MONO_CLASSIC" | "MONO_CODE" | "SANS_UI" | "SANS" | "SERIF" | "MONO";
            /**
             * @description A key of the closed list of number formats. Absent means GENERAL.
             * @enum {string}
             */
            numberFormat?: "GENERAL" | "WHOLE" | "TWO_DECIMALS" | "PERCENT" | "PERCENT_TWO_DECIMALS" | "THOUSANDS" | "THOUSANDS_TWO_DECIMALS" | "ACCOUNTING" | "MONTH_YEAR" | "SHORT_DATE";
            /** @description Whole points. */
            size?: number;
            /**
             * @description Absent means BOTTOM.
             * @enum {string}
             */
            verticalAlignment?: "TOP" | "MIDDLE" | "BOTTOM";
            wrap?: boolean;
        };
        /** @description Two cells, top left and bottom right, inside one zone (header rows or body), never overlapping another merge. Only the top left cell keeps content. */
        SheetMerge: {
            from: components["schemas"]["SheetCellRef"];
            to: components["schemas"]["SheetCellRef"];
        };
        SheetOptionsRequest: {
            allowDownload: boolean;
            viewOnly: boolean;
        };
        SheetPrint: {
            fitToWidth: boolean;
            /** @enum {string} */
            orientation: "PORTRAIT" | "LANDSCAPE";
            /** @enum {string} */
            paper: "A4" | "A3" | "LETTER";
            repeatHeaderRows: boolean;
        };
        SheetPrintView: {
            /** Format: double */
            marginBottom: number;
            /** Format: double */
            marginLeft: number;
            /** Format: double */
            marginRight: number;
            /** Format: double */
            marginTop: number;
            orientation: string;
            /** Format: int32 */
            pageHeightMm: number;
            /** Format: int32 */
            pageWidthMm: number;
            paper: string;
        };
        /** @description One sheet of a document: its body (dimension, rows mode, columns, header rows, rows, cells, merges) plus a key, a title, whether it is filled in, the frozen panes, the page set-up, and the cells whose type, requirement or class is stated one by one. Identifiers are unique inside one sheet. */
        SheetTab: {
            cells: {
                [key: string]: components["schemas"]["SheetTabCell"];
            };
            columns: components["schemas"]["SheetTabColumn"][];
            /** @description Conditional colours: a cell value compared with a number paints the cell. At most 50, in the order they are applied (the first that holds wins). Only a sheet that names its rows (dimension 2) has them. */
            conditions?: components["schemas"]["SheetCondition"][];
            /** @enum {integer} */
            dimension: 1 | 2;
            /** @description False for an information tab: no fill-in cell belongs to it. Absent means true. */
            fillable?: boolean;
            freeze?: components["schemas"]["SheetFreeze"];
            headerRows?: components["schemas"]["SheetTabRow"][];
            /** @description Input cells that state their own type, requirement or class, by cell reference. Only a sheet that names its rows (dimension 2) has them. */
            inputs?: {
                [key: string]: components["schemas"]["SheetInput"];
            };
            /** @description The permanent name of the sheet inside the template, unique in the document. Generated, never typed. */
            key: string;
            merges: components["schemas"]["SheetMerge"][];
            print?: components["schemas"]["SheetPrint"];
            rows: components["schemas"]["SheetTabRow"][];
            /** @enum {string} */
            rowsMode: "FIXED" | "REPEATABLE" | "FIXED_AND_REPEATABLE";
            /** @description The key of the one formula cell that is the score of a fill-in: the percent the sheet calculated, read by the platform when a fill-in is reviewed. Absent means the sheet has no score. It names a cell that holds a formula. */
            score?: string;
            /** @description The name of the tab: at most 31 characters, no markup. */
            title?: string;
        };
        SheetTabCell: {
            /** @description SH2, ADR-0252. The formula of a fixed cell, in its stored form (a spreadsheet formula without the equals sign whose references are tokens that name a column and a row by their identifiers). A cell with a formula holds no value of its own and is not an input cell. The answer is calculated by the server and is not stored. */
            formula?: string;
            /** @enum {string} */
            kind?: "fixed" | "input";
            /** @description An https address the text of a fixed cell opens. A property of the cell, never its value: the cell's text is what a person reads. Every other kind of address is refused. */
            link?: string;
            look?: components["schemas"]["SheetLook"];
            style?: components["schemas"]["SheetCellStyle"];
            value?: string | boolean | null;
        };
        SheetTabColumn: {
            default?: string | boolean | null;
            /** @description SH2, ADR-0252. The one formula of a calculated column, in its stored form (a spreadsheet formula without the equals sign whose references are tokens that name a column and a row by their identifiers). It is drawn and calculated at every body row. Only a sheet where the filler adds all the rows (dimension 1) has calculated columns. */
            formula?: string;
            id: components["schemas"]["SheetId"];
            label: string;
            picklist?: {
                values: string[];
            } | null;
            required?: boolean;
            /** @enum {string} */
            type: "text" | "number" | "date" | "picklist" | "boolean";
            /** @description In pixels, 8 to 1000 (the real forms have narrow columns); the platform setting may narrow the range further. */
            width?: number;
        };
        SheetTabRow: {
            /** @description In pixels, 4 to 600; the platform setting may narrow the range further. */
            height?: number;
            id: components["schemas"]["SheetId"];
            label?: string;
        };
        SheetTabView: {
            fillable: boolean;
            key: string;
            reviewer: boolean;
            title?: string;
        };
        SheetVersionSummaryView: {
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            decidedAt?: string;
            /** Format: int32 */
            dimension: number;
            /** Format: int64 */
            gridBytes: number;
            gridHash: string;
            held: boolean;
            /** Format: int32 */
            reviewEdits: number;
            /** Format: int32 */
            revisionNo?: number;
            rowsMode: string;
            status: string;
            /** Format: date-time */
            submittedAt?: string;
            /** Format: date-time */
            updatedAt: string;
            updatedBy?: string;
            /** Format: int64 */
            version: number;
            /** Format: int32 */
            versionNo: number;
        };
        SheetVersionView: {
            grid: components["schemas"]["SheetDocument"];
            print?: components["schemas"]["SheetPrintView"];
            prints?: {
                [key: string]: components["schemas"]["SheetPrintView"];
            };
            tabs?: components["schemas"]["SheetTabView"][];
            version: components["schemas"]["SheetVersionSummaryView"];
        };
        SheetVersionsView: {
            canChange: boolean;
            canChangeHeld: boolean;
            limits: components["schemas"]["SheetLimitsView"];
            usedSheetKeys: string[];
            versions: components["schemas"]["SheetVersionSummaryView"][];
        };
        SignInRequest: {
            email: string;
            password: string;
        };
        SignUpRequest: {
            email: string;
        };
        StartFillInRequest: {
            period?: string;
            plant?: string;
        };
        StartImportRequest: {
            delimiter?: string;
            dryRun?: boolean;
            externalIdField?: string;
            mapping?: {
                [key: string]: string;
            };
            operation: string;
        };
        SubmitApprovalRequest: {
            comment?: string;
            process?: string;
        };
        Subscription: {
            event: string;
            object: string;
        };
        SubscriptionInfo: {
            /** Format: date-time */
            periodEndsAt?: string;
            planKey: string;
            planName: string;
            /** Format: date-time */
            startedAt: string;
            status: string;
            /** Format: date-time */
            trialEndsAt?: string;
            trialExpired?: boolean;
        };
        SuggestedAudience: {
            department?: string;
            departmentLabel?: string;
            location: string;
            locationLabel: string;
        };
        SupportAccessRequestBody: {
            /** Format: int32 */
            minutes: number;
            reason: string;
        };
        SupportAccessView: {
            /** Format: date-time */
            accessExpiresAt?: string;
            active?: boolean;
            /** Format: uuid */
            id: string;
            reason: string;
            /** Format: date-time */
            requestedAt: string;
            /** Format: int32 */
            requestedMinutes?: number;
            requester: string;
            status: string;
        };
        SwitchOrganizationRequest: {
            slug: string;
        };
        SwitchTarget: {
            host: string;
            token: string;
        };
        SystemReportDatasetView: {
            label?: string;
            name?: string;
            tables?: components["schemas"]["SystemReportTableView"][];
        };
        SystemReportTableView: {
            columns?: components["schemas"]["DatasetColumnView"][];
            label?: string;
            name?: string;
        };
        /** @description A component inside a tab: anything but another set of tabs. TAB shows a tab of the organization (Sprint 18): its label is optional and replaces the label of the tab, the same as a TAB entry of an application's navigation. */
        TabComponent: {
            columns?: components["schemas"]["FieldNameShape"][];
            field?: components["schemas"]["FieldNameShape"];
            key: string;
            label?: string;
            /** @description Left out: 5. */
            limit?: number;
            object?: components["schemas"]["ObjectNameShape"];
            tab?: components["schemas"]["ApiNameShape"];
            /** @enum {string} */
            type: "DETAILS" | "RELATED_LIST" | "ACTIVITY" | "HISTORY" | "TAB";
            visibleWhen?: components["schemas"]["VisibilityRule"];
        } & (unknown & unknown & unknown);
        /** @description What a tab is beyond its name (Sprint 18, ADR-0128). The only kind today is CUSTOM: the tab shows a custom page. An object needs no tab of its own: the navigation item OBJECT opens it. */
        TabDefinition: {
            customPage?: components["schemas"]["ApiNameShape"];
            iconKey?: string;
            /** @enum {string} */
            kind: "CUSTOM";
        } & unknown;
        TabView: {
            apiName: string;
            definition: components["schemas"]["TabDefinition"];
            description: string;
            label: string;
            /** Format: int64 */
            version: number;
        };
        TemplateAudience: {
            department: string;
            departmentLabel: string;
            groupAvailable: boolean;
            location: string;
            locationLabel: string;
            /** Format: date-time */
            publishedAt: string;
            /** Format: int32 */
            versionNo: number;
        };
        TemplateContextView: {
            canChange: boolean;
            dimension: string;
            /** Format: int32 */
            financialYearStartMonth: number;
            fromApplication: boolean;
            grain: string;
            locked: boolean;
            reason?: string;
        };
        TemplateLifecycle: {
            /** Format: int32 */
            activeVersion: number;
            /** Format: int32 */
            approvedVersion: number;
            /** Format: int32 */
            draftVersion: number;
            /** Format: int32 */
            highestVersion: number;
            /** Format: int32 */
            inReviewVersion: number;
            /** Format: int32 */
            retiredVersion: number;
            state: string;
        };
        TemplateLifecycleView: {
            allowDownload: boolean;
            audience: components["schemas"]["TemplateAudience"][];
            canDownload: boolean;
            canPublish: boolean;
            canRetire: boolean;
            canSetOptions: boolean;
            canSubmit: boolean;
            canUnpublish: boolean;
            footerDate: boolean;
            /** Format: uuid */
            id: string;
            /** Format: date-time */
            lastRevisedAt?: string;
            lifecycle: components["schemas"]["TemplateLifecycle"];
            limitedToSuggested: boolean;
            noPlaceLeft: boolean;
            number?: string;
            numberPreview?: string;
            numberPreviewComplete: boolean;
            /** Format: int32 */
            openChangeRequests: number;
            retired: boolean;
            revision?: string;
            submitNote?: string;
            suggestedAudience: components["schemas"]["SuggestedAudience"][];
            /** Format: int32 */
            suggestionDropped: number;
            unpublishedPlaces: components["schemas"]["UnpublishedPlace"][];
            versionReviews: components["schemas"]["VersionReview"][];
            viewOnly: boolean;
        };
        TemplatePage: {
            canCreate: boolean;
            filtered: boolean;
            nextCursor?: string;
            rows: components["schemas"]["TemplateRow"][];
        };
        TemplateQuery: {
            cursor?: string;
            filter?: components["schemas"]["QueryFilterNode"];
            search?: string;
            /** Format: int32 */
            size?: number;
            sort?: components["schemas"]["QuerySortKey"][];
            state?: string;
        };
        TemplateReportingView: {
            /** Format: int32 */
            activeVersion: number;
            canChange: boolean;
            labels: components["schemas"]["LabelDetailView"][];
            rule: components["schemas"]["ActionPlanRuleView"];
        };
        TemplateRow: {
            category?: string;
            documentType?: string;
            /** Format: uuid */
            id: string;
            level?: string;
            lifecycle: components["schemas"]["TemplateLifecycle"];
            name?: string;
            number?: string;
            /** Format: int32 */
            openChangeRequests: number;
            partA?: string;
            retired: boolean;
            revision?: string;
        };
        TenantSummary: {
            displayName: string;
            slug: string;
        };
        TestExpressionRequest: {
            expression: string;
            objectApiName: string;
            purpose: string;
            values?: {
                [key: string]: string;
            };
        };
        TestValuesRequest: {
            values?: {
                [key: string]: string;
            };
        };
        UnpublishedPlace: {
            location: string;
            locationLabel: string;
        };
        UpdateApplicationRequest: {
            definition: components["schemas"]["ApplicationDefinition"];
            description?: string;
            label: string;
            /** Format: int64 */
            version: number;
        };
        UpdateApprovalProcessRequest: {
            active: boolean;
            allowSelfApproval: boolean;
            description?: string;
            entryCriteria?: string;
            /** Format: int32 */
            escalateAfterHours?: number;
            fallback?: components["schemas"]["ApprovalApproverSpec"];
            label: string;
            outcomes?: components["schemas"]["ApprovalOutcomesSpec"];
            /** Format: int32 */
            remindAfterHours?: number;
            steps: components["schemas"]["ApprovalStepSpec"][];
            /** Format: int64 */
            version: number;
        };
        UpdateConnectedAppRequest: {
            description?: string;
            name: string;
            objects?: string[];
            redirectUris?: string[];
            scopes: string[];
            /** Format: int32 */
            tokenMinutes: number;
            /** Format: int64 */
            version?: number;
        };
        UpdateCustomPageRequest: {
            definition: components["schemas"]["CustomPageDefinition"];
            description?: string;
            label: string;
            /** Format: int64 */
            version: number;
        };
        UpdateFieldRequest: {
            defaultValue?: string;
            description?: string;
            externalId?: boolean;
            indexed?: boolean;
            label: string;
            required?: boolean;
            searchable?: boolean;
            settings?: components["schemas"]["FieldSettings"];
            unique?: boolean;
            /** Format: int64 */
            version: number;
        };
        UpdateLayoutAssignmentRequest: {
            layout: string;
            /** Format: int64 */
            version: number;
        };
        UpdateLayoutRequest: {
            definition: components["schemas"]["PageLayoutDefinition"];
            description?: string;
            label: string;
            /** Format: int64 */
            version: number;
        };
        UpdateListViewRequest: {
            definition: components["schemas"]["ListViewDefinition"];
            label: string;
            scope: string;
            /** Format: int64 */
            version: number;
        };
        UpdateNotificationPreferencesRequest: {
            choices: components["schemas"]["PreferenceChoiceRequest"][];
        };
        UpdateNotificationTemplateRequest: {
            body: string;
            title: string;
            /** Format: int64 */
            version: number;
        };
        UpdateObjectRequest: {
            description?: string;
            label: string;
            pluralLabel: string;
            /** Format: int64 */
            version: number;
        };
        UpdateRecordPageAssignmentRequest: {
            recordPage: string;
            /** Format: int64 */
            version: number;
        };
        UpdateRecordPageRequest: {
            definition: components["schemas"]["RecordPageDefinition"];
            description?: string;
            label: string;
            /** Format: int64 */
            version: number;
        };
        UpdateRecordRequest: {
            clear?: string[];
            fields?: {
                [key: string]: unknown;
            };
            recordType?: string;
            /** Format: int64 */
            version: number;
        };
        UpdateRecordTypeAssignmentRequest: {
            defaultForProfile: boolean;
            /** Format: int64 */
            version: number;
        };
        UpdateRecordTypeRequest: {
            active?: boolean;
            availableFields?: string[];
            defaultType?: boolean;
            description?: string;
            label: string;
            layout?: string;
            picklistSubsets?: components["schemas"]["PicklistSubset"][];
            /** Format: int64 */
            version: number;
        };
        UpdateTabRequest: {
            definition: components["schemas"]["TabDefinition"];
            description?: string;
            label: string;
            /** Format: int64 */
            version: number;
        };
        UpdateValidationRuleRequest: {
            active: boolean;
            description?: string;
            errorField?: string;
            errorMessage: string;
            expression: string;
            label: string;
            /** Format: int64 */
            version: number;
        };
        UpdateWorkflowRequest: {
            actions: components["schemas"]["WorkflowActionSpec"][];
            active: boolean;
            condition?: string;
            description?: string;
            label: string;
            trigger: components["schemas"]["WorkflowTriggerSpec"];
            /** Format: int64 */
            version: number;
        };
        UsageView: {
            applications: components["schemas"]["ApplicationUsageView"][];
            enabled?: boolean;
            organization: components["schemas"]["LimitUsageView"][];
            words: string;
        };
        ValidateRecordRequest: {
            clear?: string[];
            fields?: {
                [key: string]: unknown;
            };
            /** Format: uuid */
            recordId?: string;
            recordType?: string;
        };
        ValidationRuleView: {
            active: boolean;
            apiName: string;
            description: string;
            errorField?: string;
            errorMessage: string;
            expression: string;
            label: string;
            objectApiName: string;
            /** Format: int64 */
            version: number;
        };
        VersionReview: {
            /** Format: uuid */
            requestId: string;
            /** Format: int32 */
            versionNo: number;
        };
        /** @description A condition, or a group of conditions combined with all (AND) or any (OR). */
        VisibilityInner: ({
            ability?: string;
            all?: components["schemas"]["VisibilityLeaf"][];
            any?: components["schemas"]["VisibilityLeaf"][];
            field?: components["schemas"]["FieldNameShape"];
            /** @enum {string} */
            operator?: "EQUALS" | "NOT_EQUALS" | "IS_EMPTY" | "IS_NOT_EMPTY";
            value?: string | number | boolean;
        } & (unknown & unknown)) & (unknown | unknown | unknown | unknown);
        /** @description One condition: a field compared with a value, or the person holding an ability. */
        VisibilityLeaf: ({
            ability?: string;
            field?: components["schemas"]["FieldNameShape"];
            /** @enum {string} */
            operator?: "EQUALS" | "NOT_EQUALS" | "IS_EMPTY" | "IS_NOT_EMPTY";
            value?: string | number | boolean;
        } & (unknown & unknown & unknown)) & (unknown | unknown);
        /** @description When a component or an action is shown. Closed data, never text that is evaluated: a condition, or all/any of conditions, nested once. The expression engine of Sprint 13 may add to this list, never replace it. */
        VisibilityRule: ({
            ability?: string;
            all?: components["schemas"]["VisibilityInner"][];
            any?: components["schemas"]["VisibilityInner"][];
            field?: components["schemas"]["FieldNameShape"];
            /** @enum {string} */
            operator?: "EQUALS" | "NOT_EQUALS" | "IS_EMPTY" | "IS_NOT_EMPTY";
            value?: string | number | boolean;
        } & (unknown & unknown)) & (unknown | unknown | unknown | unknown);
        WebhookAttemptView: {
            /** Format: int32 */
            attemptNo?: number;
            /** Format: int32 */
            durationMs?: number;
            /** Format: int32 */
            generation?: number;
            /** Format: int32 */
            httpStatus?: number;
            outcome: string;
            reason?: string;
            reasonWords?: string;
            /** Format: date-time */
            startedAt: string;
            statusClass: string;
        };
        WebhookCatalogue: {
            acting: string;
            deliveryStates: components["schemas"]["WebhookStateView"][];
            duplicates: string;
            events: components["schemas"]["WebhookEventView"][];
            /** Format: int32 */
            maxObjects?: number;
            /** Format: int32 */
            maxOverlapHours?: number;
            /** Format: int32 */
            maxSubscriptions?: number;
            /** Format: int32 */
            payloadVersion?: number;
            secretOnce: string;
            stopped: string;
            /** Format: int32 */
            toleranceSeconds?: number;
        };
        WebhookDeliveryPage: {
            items: components["schemas"]["WebhookDeliveryView"][];
            /** Format: uuid */
            next?: string;
        };
        WebhookDeliveryView: {
            /** Format: int32 */
            attempts?: number;
            /** Format: date-time */
            createdAt: string;
            eventType: string;
            /** Format: date-time */
            finishedAt?: string;
            /** Format: int32 */
            generation?: number;
            /** Format: uuid */
            id: string;
            lastStatusClass?: string;
            /** Format: date-time */
            nextAttemptAt?: string;
            object: string;
            queuedReason?: string;
            queuedReasonWords?: string;
            reason?: string;
            reasonWords?: string;
            /** Format: uuid */
            recordId?: string;
            /** Format: int64 */
            recordVersion?: number;
            state: string;
        };
        WebhookEventView: {
            description: string;
            key: string;
            title: string;
        };
        WebhookQueueView: {
            /** Format: int64 */
            deadLettered?: number;
            /** Format: int64 */
            done?: number;
            /** Format: date-time */
            oldestOpen?: string;
            /** Format: int64 */
            pending?: number;
            /** Format: int64 */
            skipped?: number;
        };
        WebhookReplayView: {
            more?: boolean;
            /** Format: int32 */
            replayed?: number;
        };
        WebhookStateView: {
            description: string;
            key: string;
            title: string;
        };
        WebhookTestView: {
            delivered?: boolean;
            message: string;
            reason: string;
            statusClass: string;
            verified?: boolean;
        };
        WebhookView: {
            actsAs?: string;
            actsAsYou?: boolean;
            address: string;
            circuit: string;
            /** Format: date-time */
            createdAt: string;
            disabledReason?: string;
            events: string[];
            /** Format: date-time */
            failingSince?: string;
            /** Format: uuid */
            id: string;
            /** Format: date-time */
            lastFailureAt?: string;
            /** Format: date-time */
            lastSuccessAt?: string;
            name: string;
            objects?: string[];
            /** Format: date-time */
            previousSecretUntil?: string;
            queue: components["schemas"]["WebhookQueueView"];
            running?: boolean;
            /** Format: date-time */
            secretMadeAt: string;
            /** Format: int32 */
            secretNumber?: number;
            state: string;
            stoppedReason?: string;
            verified?: boolean;
            /** Format: int64 */
            version?: number;
        };
        WorkflowActionSpec: {
            assignments?: components["schemas"]["WorkflowAssignmentSpec"][];
            /** Format: int32 */
            maxAttempts?: number;
            name: string;
            settings?: {
                [key: string]: string;
            };
            type: string;
        };
        WorkflowActivationRequest: {
            active: boolean;
            /** Format: int64 */
            version: number;
        };
        WorkflowAssignmentSpec: {
            field: string;
            fromField?: string;
            value?: string;
        };
        WorkflowBulkReplayRequest: {
            executions: string[];
        };
        WorkflowBulkReplayView: {
            results: components["schemas"]["WorkflowReplayResultView"][];
        };
        WorkflowCatalogueView: {
            actionTypes: components["schemas"]["CatalogueActionType"][];
            limits: components["schemas"]["CatalogueLimits"];
            triggerKinds: components["schemas"]["CatalogueTriggerKind"][];
        };
        WorkflowConditionCheckView: {
            actionProblems: {
                [key: string]: string[];
            };
            outcome: string;
            problem?: components["schemas"]["ExpressionProblemView"];
        };
        WorkflowDeadLetterSummaryView: {
            groups: components["schemas"]["DeadLetterGroup"][];
            /** Format: int64 */
            total: number;
        };
        WorkflowExecutionView: {
            /** Format: int32 */
            attempts: number;
            /** Format: int32 */
            chainDepth: number;
            failureType?: string;
            /** Format: date-time */
            finishedAt?: string;
            /** Format: uuid */
            id: string;
            objectApiName: string;
            /** Format: date-time */
            queuedAt: string;
            reason?: string;
            /** Format: uuid */
            recordId: string;
            /** Format: int64 */
            recordVersion?: number;
            /** Format: int32 */
            replayGeneration: number;
            /** Format: uuid */
            replayOf?: string;
            /** Format: uuid */
            replayedBy?: string;
            /** Format: int32 */
            resumeStep: number;
            /** Format: date-time */
            runAt: string;
            /** Format: date-time */
            startedAt?: string;
            status: string;
            steps?: components["schemas"]["WorkflowStepView"][];
            trigger: string;
            workflow: string;
            /** Format: int32 */
            workflowVersion: number;
        };
        WorkflowReplayRequest: {
            /** Format: int32 */
            fromStep?: number;
        };
        WorkflowReplayResultView: {
            /** Format: uuid */
            execution: string;
            outcome: string;
            reason?: string;
            /** Format: uuid */
            replay?: string;
        };
        WorkflowStepView: {
            /** Format: int32 */
            attempts: number;
            failureType?: string;
            /** Format: date-time */
            finishedAt?: string;
            name: string;
            /** Format: date-time */
            nextAttemptAt?: string;
            /** Format: int32 */
            position: number;
            reason?: string;
            /** Format: date-time */
            startedAt: string;
            status: string;
            type: string;
        };
        WorkflowTriggerSpec: {
            at?: string;
            dayOfWeek?: string;
            /** Format: int32 */
            days?: number;
            field?: string;
            fields?: string[];
            kind: string;
            outcome?: string;
            process?: string;
            selection?: components["schemas"]["QueryFilterNode"];
            time?: string;
            timeZone?: string;
        };
        WorkflowView: {
            actions: components["schemas"]["WorkflowActionSpec"][];
            active: boolean;
            apiName: string;
            condition?: string;
            /** Format: int32 */
            definitionVersion: number;
            description: string;
            label: string;
            objectApiName: string;
            trigger: components["schemas"]["WorkflowTriggerSpec"];
            /** Format: int64 */
            version: number;
        };
        WriteCredentialRequest: {
            value: string;
        };
    };
    responses: never;
    parameters: never;
    requestBodies: never;
    headers: never;
    pathItems: never;
}
export type $defs = Record<string, never>;
export interface operations {
    listAbilities: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListAbilityInfo"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listAccessPolicies: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListAccessPolicyView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createAccessPolicy: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveAccessPolicyRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseAccessPolicyView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateAccessPolicy: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                policyId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveAccessPolicyRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseAccessPolicyView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteAccessPolicy: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                policyId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getAccessPolicyDataAccess: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                policyId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseDataAccessView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    replaceAccessPolicyDataAccess: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                policyId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveDataAccessRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseDataAccessView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listApplicationSettings: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApplicationSettingsView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    saveApplicationSetting: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveApplicationSettingRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApplicationSettingsView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    resetApplicationSetting: {
        parameters: {
            query: {
                application: string;
                key: string;
                version: number;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApplicationSettingsView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getMyApplications: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListMyApplicationView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getCustomPageScript: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                customPageApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseCustomPageScriptView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listApprovalDelegations: {
        parameters: {
            query?: {
                delegator?: string;
                all?: boolean;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListApprovalDelegationView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createApprovalDelegation: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateApprovalDelegationRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalDelegationView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    revokeApprovalDelegation: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listApprovalTasks: {
        parameters: {
            query?: {
                tab?: string;
                object?: string;
                process?: string;
                limit?: number;
                cursor?: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiPageResponseApprovalTaskView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getApprovalInboxSummary: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalInboxSummaryView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listApprovals: {
        parameters: {
            query?: {
                status?: string;
                object?: string;
                process?: string;
                attention?: boolean;
                record?: string;
                limit?: number;
                cursor?: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiPageResponseApprovalInstanceSummaryView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getApproval: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalInstanceView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    approveApproval: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ApprovalDecisionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalInstanceView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    assignApproval: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ApprovalReassignRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalInstanceView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    cancelApproval: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ApprovalDecisionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalInstanceView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    reapplyApprovalOutcome: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ApprovalReapplyRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalInstanceView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    reassignApproval: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ApprovalReassignRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalInstanceView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    recallApproval: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ApprovalDecisionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalInstanceView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    rejectApproval: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ApprovalDecisionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalInstanceView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    searchApprovalPeople: {
        parameters: {
            query?: {
                text?: string;
                limit?: number;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListApprovalPersonView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listAuditEvents: {
        parameters: {
            query?: {
                limit?: number;
                cursor?: string;
                from?: string;
                to?: string;
                actor?: string;
                kind?: string;
                target?: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiPageResponseAuditEventView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getCsrfToken: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    acceptInvitation: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["InvitationLinkRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseInvitationAccepted"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    acceptInvitationAsNewPerson: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AcceptInvitationRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseInvitationAccepted"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    previewInvitation: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["InvitationLinkRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseInvitationPreview"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getCurrentUser: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseCurrentUser"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    changePassword: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ChangePasswordRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    requestPasswordReset: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ForgotPasswordRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRequestAccepted"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    completePasswordReset: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ResetPasswordRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    refreshSession: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    signIn: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SignInRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    signOut: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    signOutEverywhere: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    requestSignUp: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SignUpRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRequestAccepted"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    completeSignUp: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CompleteSignUpRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    switchOrganization: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SwitchOrganizationRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseSwitchTarget"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    completeSwitch: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CompleteSwitchRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listAuthorisedApplications: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListAuthorisedApplicationView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    revokeAuthorisedApplication: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseBoolean"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getAutomationHealth: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseAutomationHealthView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getChangeRequestByReview: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                reviewId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseChangeRequestView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    queryChangeRequests: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ChangeRequestQuery"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseChangeRequestPage"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getChangeRequestById: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                requestId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseChangeRequestView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listConnectedApps: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListConnectedAppView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    registerConnectedApp: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateConnectedAppRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseNewClientSecret"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getConnectedAppCatalogue: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseConnectedAppCatalogue"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getConnectedApp: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseConnectedAppDetail"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateConnectedApp: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UpdateConnectedAppRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseConnectedAppDetail"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    removeConnectedApp: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseBoolean"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    disableConnectedApp: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseConnectedAppDetail"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    enableConnectedApp: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseConnectedAppDetail"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    rotateConnectedAppSecret: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["RotateClientSecretRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseNewClientSecret"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    revokeConnectedAppSecret: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
                secretId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseConnectedAppDetail"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listCredentials: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListCredentialView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    writeCredential: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["WriteCredentialRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseCredentialView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    removeCredential: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseBoolean"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    rollBackCredential: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseCredentialView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getMyDataAccess: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseDataAccessView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getDataCatalogue: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseDataCatalogue"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listDocumentRouting: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRoutingView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    saveDocumentRouting: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveRoutingRuleRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRoutingView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    removeDocumentRouting: {
        parameters: {
            query: {
                version: number;
            };
            header?: never;
            path: {
                ruleId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRoutingView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    issueEmbeddedToken: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["EmbeddedTokenRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseEmbeddedTokenView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listFillIns: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
                templateId?: string;
                status?: string;
                size?: number;
                cursor?: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseFillInPage"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    queryFillIns: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FillInQuery"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseFillInPage"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    reportFillIns: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FillReportRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseFillInPage"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getFillInReportColumns: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
                templateId: string;
                versionNo?: number;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseReportColumnsView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getFillInActionPlan: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                fillId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseActionPlanStateView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    startFillInActionPlan: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                fillId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseFillInStartedView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    submitFillIn: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                fillId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseFillInSubmittedView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listGroups: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListGroupView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createGroup: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveGroupRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseGroupView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getGroup: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                groupId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseGroupView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateGroup: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                groupId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveGroupRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseGroupView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteGroup: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                groupId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    addGroupMember: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                groupId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AddGroupMemberRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseGroupView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    removeGroupGroup: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                groupId: string;
                innerGroupId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseGroupView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    removeGroupPerson: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                groupId: string;
                membershipId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseGroupView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    giveGroupPolicy: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                groupId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AssignPolicyRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseGroupView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    takeGroupPolicy: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                groupId: string;
                policyId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseGroupView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    receiveChange: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                inboundId: string;
                entity: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseInboundResultView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listIntegrationHealth: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListIntegrationHealthView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listIntegrations: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListIntegrationView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createIntegration: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveIntegrationRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseIntegrationView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listConnectorTypes: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListConnectorTypeView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getMappingCatalogue: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseMappingCatalogueView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getIntegration: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseIntegrationView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateIntegration: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveIntegrationRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseIntegrationView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    removeIntegration: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseBoolean"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getCircuit: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseCircuitView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    actOnCircuit: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CircuitRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseCircuitView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listDeliveries: {
        parameters: {
            query?: {
                limit?: number;
                state?: string[];
            };
            header?: never;
            path: {
                name: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListDeliveryView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    replayDeliveries: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ReplayRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseReplayView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listDeliveryAttempts: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
                delivery: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListAttemptView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    replayDelivery: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
                delivery: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseDeliveryView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    disableIntegration: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseIntegrationView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    enableIntegration: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["EnableIntegrationRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseIntegrationView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getIntegrationHealth: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseIntegrationHealthView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    setFlowLimits: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FlowLimitsRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseFlowLimitsView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listMappings: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListMappingView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getMapping: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
                object: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseMappingView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    saveMappingDraft: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
                object: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveMappingRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseMappingView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    discardMappingDraft: {
        parameters: {
            query: {
                version: number;
            };
            header?: never;
            path: {
                name: string;
                object: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseBoolean"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    tryMapping: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
                object: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["MappingDryRunRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseMappingDryRunView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    publishMapping: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
                object: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["MappingVersionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseMappingView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    stopMapping: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
                object: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseMappingView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    testIntegration: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                name: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseIntegrationTestView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listInvitations: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListInvitationView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    inviteMember: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["InviteRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRequestAccepted"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    resendInvitation: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                invitationId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRequestAccepted"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    revokeInvitation: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                invitationId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listLicenceTypes_1: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListLicenceTypeItem"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listLicencePools: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListLicencePoolView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listMembers: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListMemberView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getMemberAccess: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                membershipId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseMemberAccessView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getMemberDataAccess: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                membershipId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseDataAccessView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    replaceMemberDataAccess: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                membershipId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveDataAccessRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseDataAccessView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deactivateMember: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                membershipId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    grantMemberAbility: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                membershipId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["GrantAbilityRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    revokeMemberAbility: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                membershipId: string;
                ability: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    giveMemberLicence: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                membershipId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    releaseMemberLicence: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                membershipId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    assignMemberPolicy: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                membershipId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AssignPolicyRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    unassignMemberPolicy: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                membershipId: string;
                policyId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    setMemberProfile: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                membershipId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AssignProfileRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    reactivateMember: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                membershipId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    setMemberRole: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                membershipId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AssignRoleRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listApplicationDefinitions: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListApplicationView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createApplication: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateApplicationRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApplicationView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getApplicationDefinition: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                applicationApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApplicationView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateApplication: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                applicationApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UpdateApplicationRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApplicationView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteApplication: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                applicationApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listApprovalProcesses: {
        parameters: {
            query?: {
                object?: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListApprovalProcessView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getApprovalCatalogue: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalCatalogueView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getApprovalChoices: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalChoicesView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createApprovalProcess: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateApprovalProcessRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalProcessView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    checkApprovalProcess: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CheckApprovalProcessRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalProcessCheckView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    resolveApprovalProcess: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ResolveApprovalRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalResolutionView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getApprovalProcess: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                processApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalProcessView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateApprovalProcess: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                processApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UpdateApprovalProcessRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalProcessView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteApprovalProcess: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                processApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    activateApprovalProcess: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                processApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ApprovalProcessActivationRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalProcessView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listChangeSets: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListChangeSetView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createChangeSet: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateChangeSetRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseChangeSetView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getChangeSet: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseChangeSetView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    discardChangeSet: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    addChange: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ChangeRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseChangeSetView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    removeChange: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
                changeId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseChangeSetView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    previewChangeSet: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseChangeSetReportView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    publishChangeSet: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseChangeSetView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    validateChangeSet: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseChangeSetReportView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    uploadCustomPageScript: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: {
            content: {
                "text/javascript": string;
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseCustomPageAssetView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listCustomPageDefinitions: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListCustomPageView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createCustomPage: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateCustomPageRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseCustomPageView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getCustomPageDefinition: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                apiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseCustomPageView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateCustomPage: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                apiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UpdateCustomPageRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseCustomPageView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteCustomPage: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                apiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    checkExpression: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CheckExpressionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseExpressionCheckView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listExpressionFunctions: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListFunctionView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    testExpression: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TestExpressionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseExpressionTestView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listFieldTypes: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListFieldTypeView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listInvalidStoredFormulas: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListFormulaReportItemView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listNotificationTemplates: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseNotificationTemplatesView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createNotificationTemplate: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateNotificationTemplateRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseNotificationTemplateView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    checkNotificationTemplate: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CheckNotificationTemplateRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseNotificationTemplateCheckView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateNotificationTemplate: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                kind: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UpdateNotificationTemplateRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseNotificationTemplateView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    resetNotificationTemplate: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                kind: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listObjects: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListObjectSummaryView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createObject: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateObjectRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseObjectView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getObject: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseObjectView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateObject: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UpdateObjectRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseObjectView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteObject: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getObjectAuthorship: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListAuthorshipView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createField: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateFieldRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseFieldView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateField: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                fieldApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UpdateFieldRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseFieldView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteField: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                fieldApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    testFormulaField: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                fieldApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TestValuesRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseExpressionTestView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    addFieldValue: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                fieldApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AddFieldValueRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseAddedFieldValueView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listLayoutAssignments: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListLayoutAssignmentView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createLayoutAssignment: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateLayoutAssignmentRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseLayoutAssignmentView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getLayoutAssignment: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                key: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseLayoutAssignmentView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateLayoutAssignment: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                key: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UpdateLayoutAssignmentRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseLayoutAssignmentView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteLayoutAssignment: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                key: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    resolveLayout: {
        parameters: {
            query?: {
                profileId?: string;
                recordType?: string;
            };
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseLayoutResolutionView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listLayouts: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListLayoutView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createLayout: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateLayoutRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseLayoutView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getLayout: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                layoutApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseLayoutView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateLayout: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                layoutApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UpdateLayoutRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseLayoutView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteLayout: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                layoutApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listRecordPageAssignments: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListRecordPageAssignmentView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createRecordPageAssignment: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateRecordPageAssignmentRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordPageAssignmentView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getRecordPageAssignment: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                key: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordPageAssignmentView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateRecordPageAssignment: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                key: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UpdateRecordPageAssignmentRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordPageAssignmentView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteRecordPageAssignment: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                key: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    resolveRecordPage: {
        parameters: {
            query?: {
                profileId?: string;
                recordType?: string;
            };
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordPageResolutionView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listRecordPages: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListRecordPageView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createRecordPage: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateRecordPageRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordPageView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getRecordPage: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                pageApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordPageView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateRecordPage: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                pageApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UpdateRecordPageRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordPageView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteRecordPage: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                pageApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listRecordTypeAssignmentsOfObject: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListRecordTypeAssignmentView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listRecordTypes: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListRecordTypeView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createRecordType: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateRecordTypeRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordTypeView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getRecordType: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                recordTypeApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordTypeView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateRecordType: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                recordTypeApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UpdateRecordTypeRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordTypeView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteRecordType: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                recordTypeApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listRecordTypeAssignments: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                recordType: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListRecordTypeAssignmentView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createRecordTypeAssignment: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                recordType: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateRecordTypeAssignmentRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordTypeAssignmentView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getRecordTypeAssignment: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                recordType: string;
                profileId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordTypeAssignmentView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateRecordTypeAssignment: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                recordType: string;
                profileId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UpdateRecordTypeAssignmentRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordTypeAssignmentView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteRecordTypeAssignment: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                recordType: string;
                profileId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getObjectRelationships: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseObjectRelationshipsView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listValidationRules: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListValidationRuleView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createValidationRule: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateValidationRuleRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseValidationRuleView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getValidationRule: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                ruleApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseValidationRuleView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateValidationRule: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                ruleApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UpdateValidationRuleRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseValidationRuleView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteValidationRule: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                ruleApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    testValidationRule: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                ruleApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TestValuesRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseExpressionTestView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listReleases: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListReleaseView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    rollbackLatestRelease: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseReleaseView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    checkRollback: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseChangeSetReportView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listTabDefinitions: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListTabView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createTab: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateTabRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseTabView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getTabDefinition: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                apiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseTabView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateTab: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                apiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UpdateTabRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseTabView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteTab: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                apiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listWorkflows: {
        parameters: {
            query?: {
                object?: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListWorkflowView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getWorkflowCatalogue: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWorkflowCatalogueView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createWorkflow: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateWorkflowRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWorkflowView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    checkWorkflowCondition: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CheckWorkflowConditionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWorkflowConditionCheckView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getWorkflow: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                workflowApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWorkflowView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateWorkflow: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                workflowApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UpdateWorkflowRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWorkflowView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteWorkflow: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                workflowApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    activateWorkflow: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                workflowApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["WorkflowActivationRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWorkflowView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getNotificationPreferences: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseNotificationPreferencesView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateNotificationPreferences: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UpdateNotificationPreferencesRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseNotificationPreferencesView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listNotifications: {
        parameters: {
            query?: {
                unread?: boolean;
                limit?: number;
                cursor?: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiPageResponseNotificationView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    markAllNotificationsRead: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getNotificationSummary: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseNotificationSummaryView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    openNotification: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseNotificationOpenView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    markNotificationRead: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listNumberingSettings: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseNumberingSettingsView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    advanceNumberingCounter: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                seriesKey: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AdvanceNumberingCounterRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseNumberingPreviewView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listNumberingCounters: {
        parameters: {
            query?: {
                cursor?: string;
            };
            header?: never;
            path: {
                seriesKey: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseNumberingCountersView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    saveNumberingFormat: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                seriesKey: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveNumberingFormatRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseNumberingSettingView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    resetNumberingFormat: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                seriesKey: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ResetNumberingFormatRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseNumberingSettingsView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    previewNumbering: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                seriesKey: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PreviewNumberingRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseNumberingPreviewView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    decideAuthorizationRequest: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["DecideAuthorizationRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseAuthorizationDecisionView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    readAuthorizationRequest: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ReadAuthorizationRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseAuthorizationRequestView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getObjectForm: {
        parameters: {
            query?: {
                recordType?: string;
                recordId?: string;
                layout?: string;
            };
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseObjectFormView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getFormulaRecalculation: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseFormulaRecalculationView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    startFormulaRecalculation: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseFormulaRecalculationView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listImports: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListImportJobView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    startImport: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["StartImportRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseImportJobView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getImport: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                importId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseImportJobView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    cancelImport: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                importId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseImportJobView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    downloadImportErrors: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                importId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The report */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "text/csv": string;
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    sendImportFile: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                importId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "text/csv": string;
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseImportJobView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getObjectIndexStatus: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseObjectIndexStatusView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getLookupLabels: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                fieldApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["LookupLabelsRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseLookupLabelsView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getLookupOptions: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                fieldApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["LookupOptionsRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListLookupOptionView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getRecordPage_1: {
        parameters: {
            query?: {
                recordType?: string;
                recordId?: string;
            };
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordPageDescriptorView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listRecords: {
        parameters: {
            query?: {
                limit?: number;
                cursor?: string;
            };
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiPageResponseRecordView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createRecord: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateRecordRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getRecordApprovalHistory: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ApprovalHistoryRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListRecordApprovalHistoryView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    bulkRecords: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["BulkRecordsRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseBulkRecordsResponse"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    queryRecords: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["QueryRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiPageResponseQueriedRecordView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    searchRecords: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SearchRecordsRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiPageResponseQueriedRecordView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    validateRecord: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ValidateRecordRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordCheckView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getRecord: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteRecord: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateRecord: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UpdateRecordRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getRecordApproval: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordApprovalView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    submitRecordForApproval: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SubmitApprovalRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalInstanceView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listRecordFiles: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListRecordFileView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    uploadRecordFile: {
        parameters: {
            query?: never;
            header: {
                "X-File-Name": string;
            };
            path: {
                objectApiName: string;
                id: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/octet-stream": string;
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordFileView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteRecordFile: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                id: string;
                fileId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    downloadRecordFile: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                id: string;
                fileId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The bytes of the file */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/octet-stream": string;
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    changeRecordOwner: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ChangeOwnerRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listRecordShareTargets: {
        parameters: {
            query: {
                kind: string;
                search?: string;
            };
            header?: never;
            path: {
                objectApiName: string;
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListShareTargetView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listRecordShares: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListRecordShareView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    shareRecord: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ShareRecordRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordShareView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    unshareRecord: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                id: string;
                granteeId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listDeletedRecords: {
        parameters: {
            query?: {
                limit?: number;
                cursor?: string;
            };
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiPageResponseRecordView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    purgeRecord: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    restoreRecord: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRecordView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listListViews: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListListViewView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createListView: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateListViewRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListViewView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateListView: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
                viewId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UpdateListViewRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListViewView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteListView: {
        parameters: {
            query: {
                version: number;
            };
            header?: never;
            path: {
                objectApiName: string;
                viewId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    leaveOrganization: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    signOutEveryoneElse: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listMyOrganizations: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListOrganizationSummary"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createOrganization: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateOrganizationRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseOrganizationCreated"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listPlatformAuditEvents: {
        parameters: {
            query?: {
                limit?: number;
                cursor?: string;
                from?: string;
                to?: string;
                actor?: string;
                kind?: string;
                target?: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiPageResponseAuditEventView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getPlatformAutomationHealth: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseAutomationHealthView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listFeatures: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListCatalogueItem"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    addFeature: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AddCatalogueItemRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseCatalogueItem"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listLicenceTypes: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListLicenceTypeItem"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    addLicenceType: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AddLicenceTypeRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseLicenceTypeItem"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listPlatformOrganizations: {
        parameters: {
            query?: {
                limit?: number;
                cursor?: string;
                search?: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiPageResponsePlatformOrganizationSummary"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    provisionOrganization: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ProvisionOrganizationRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponsePlatformOrganizationSummary"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getPlatformOrganization: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                organizationId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponsePlatformOrganizationDetail"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deactivateOrganization: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                organizationId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["LifecycleRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    setOrganizationEntitlement: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                organizationId: string;
                feature: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SetEntitlementRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponsePlatformOrganizationDetail"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    inviteFirstAdministrator: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                organizationId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FirstAdministratorRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRequestAccepted"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    resendFirstAdministratorInvitation: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                organizationId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRequestAccepted"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getOrganizationLimits: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                organizationId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseOrganizationLimitsView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    setOrganizationLimits: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                organizationId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SetOrganizationLimitsRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseOrganizationLimitsView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    resetOrganizationLimits: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                organizationId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ReasonRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseOrganizationLimitsView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    setOrganizationLicencePool: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                organizationId: string;
                licenceType: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SetPoolRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponsePlatformOrganizationDetail"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    reinstateOrganization: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                organizationId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["LifecycleRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    signOutOrganizationEverywhere: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                organizationId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ReasonRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    changeOrganizationSubscription: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                organizationId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ChangeSubscriptionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponsePlatformOrganizationDetail"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listOrganizationSupportAccess: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                organizationId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListSupportAccessView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    requestSupportAccess: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                organizationId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SupportAccessRequestBody"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    cancelSupportAccessRequest: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                organizationId: string;
                grantId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    suspendOrganization: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                organizationId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["LifecycleRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listPlatformPeople: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListPlatformPersonView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    grantPlatformRole: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["GrantPlatformRoleRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponsePlatformPersonView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    revokePlatformRole: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                assignmentId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listPlans: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListPlanInfo"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    savePlan: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                key: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SavePlanRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponsePlanInfo"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    lookUpSessions: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SessionLookupRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListSessionInfo"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    signOutPersonEverywhere: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SessionLookupRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getPlatformStatus: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponsePlatformStatus"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listProfiles: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListProfileView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createProfile: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveProfileRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseProfileView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateProfile: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                profileId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveProfileRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseProfileView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteProfile: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                profileId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getProfileDataAccess: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                profileId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseDataAccessView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    replaceProfileDataAccess: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                profileId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveDataAccessRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseDataAccessView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    makeProfileDefault: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                profileId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    reportApprovalDataset: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalReportDatasetView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    reportApprovalQuery: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
            };
            header?: never;
            path: {
                object: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["ApprovalReportRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseApprovalReportResultView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    reportChartKinds: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseReportChartKindsView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listReportDashboards: {
        parameters: {
            query: {
                /** @description The application whose dashboards are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
                page: components["schemas"]["PageRequest"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiPageResponseReportDashboardListView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createReportDashboard: {
        parameters: {
            query: {
                /** @description The application whose dashboards are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ReportDashboardRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseReportDashboardOpenView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    reportDashboardFilters: {
        parameters: {
            query: {
                /** @description The application whose dashboards are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseReportDashboardFiltersView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    reportDashboardHome: {
        parameters: {
            query: {
                /** @description The application whose dashboards are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseReportDashboardHomeView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    chooseReportDashboardHome: {
        parameters: {
            query: {
                /** @description The application whose dashboards are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["ReportDashboardHomeRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseReportDashboardHomeView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    readReportDashboard: {
        parameters: {
            query: {
                /** @description The application whose dashboards are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
            };
            header?: never;
            path: {
                dashboardId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseReportDashboardOpenView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateReportDashboard: {
        parameters: {
            query: {
                /** @description The application whose dashboards are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
            };
            header?: never;
            path: {
                dashboardId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ReportDashboardRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseReportDashboardOpenView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteReportDashboard: {
        parameters: {
            query: {
                /** @description The application whose dashboards are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
                version: number;
            };
            header?: never;
            path: {
                dashboardId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    reportDatasets: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListReportDatasetEntryView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listReportDefinitions: {
        parameters: {
            query: {
                templateId?: string;
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
                page: components["schemas"]["PageRequest"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiPageResponseReportDefinitionView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createReportDefinition: {
        parameters: {
            query: {
                templateId?: string;
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ReportDefinitionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseReportDefinitionView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    previewReportDefinition: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ReportDefinitionPreviewRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseReportDefinitionRunView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    readReportDefinition: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
            };
            header?: never;
            path: {
                definitionId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseReportDefinitionView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateReportDefinition: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
            };
            header?: never;
            path: {
                definitionId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ReportDefinitionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseReportDefinitionView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteReportDefinition: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
                version: number;
            };
            header?: never;
            path: {
                definitionId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    runReportDefinition: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
            };
            header?: never;
            path: {
                definitionId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["ReportDefinitionRun"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseReportDefinitionRunView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    reportObjectDataset: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. For the objects several applications share (templates, fill-ins, change requests) the answer counts only the records of this application. */
                application: string;
            };
            header?: never;
            path: {
                object: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseObjectReportDatasetView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    reportObjectQuery: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. For the objects several applications share (templates, fill-ins, change requests) the answer counts only the records of this application. */
                application: string;
            };
            header?: never;
            path: {
                object: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["ObjectReportRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseObjectReportResultView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    reportSystemDataset: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
            };
            header?: never;
            path: {
                dataset: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseSystemReportDatasetView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    reportTemplateDataset: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseReportDatasetView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    reportTemplateQuery: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist or that the organization does not have. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["ReportQuery"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseReportResultView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listRoles: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListRoleView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createRole: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveRoleRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRoleView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateRole: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                roleId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveRoleRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRoleView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteRole: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                roleId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listObjectSharing: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListObjectSharingView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getObjectSharing: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseObjectSharingView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    setObjectSharing: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                objectApiName: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveObjectSharingRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseObjectSharingView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listSharingRules: {
        parameters: {
            query?: {
                object?: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListSharingRuleView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createSharingRule: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveSharingRuleRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseSharingRuleView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getSharingRule: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                ruleId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseSharingRuleView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateSharingRule: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                ruleId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveSharingRuleRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseSharingRuleView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    deleteSharingRule: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                ruleId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getSheetFill: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                fillObject: string;
                fillId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseSheetFillView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getSheetFillCalculation: {
        parameters: {
            query?: {
                sheet?: string;
            };
            header?: never;
            path: {
                fillObject: string;
                fillId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseSheetCalculationView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    saveSheetFillCells: {
        parameters: {
            query: {
                version: number;
            };
            header?: never;
            path: {
                fillObject: string;
                fillId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": Record<string, never>;
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseSheetFillSummaryView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getSheetFillTabs: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                fillObject: string;
                fillId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseSheetFillTabsView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listSheetVersions: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                ownerObject: string;
                ownerId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseSheetVersionsView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createSheetVersion: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                ownerObject: string;
                ownerId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["NewSheetVersionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseSheetVersionSummaryView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    importSheetVersion: {
        parameters: {
            query: {
                format: string;
                firstRowLabels?: boolean;
                preview?: boolean;
                replace?: boolean;
                worksheet?: number;
                fillerAddsRows?: number[];
            };
            header?: never;
            path: {
                ownerObject: string;
                ownerId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/octet-stream": string;
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseSheetImportResultView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getSheetVersion: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                ownerObject: string;
                ownerId: string;
                versionNo: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseSheetVersionView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    calculateSheetVersion: {
        parameters: {
            query?: {
                sheet?: string;
            };
            header?: never;
            path: {
                ownerObject: string;
                ownerId: string;
                versionNo: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseSheetCalculationView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    saveSheetGrid: {
        parameters: {
            query: {
                version: number;
            };
            header?: never;
            path: {
                ownerObject: string;
                ownerId: string;
                versionNo: number;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["SheetDocument"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseSheetVersionSummaryView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listSupportAccess: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListSupportAccessView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    approveSupportAccess: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                grantId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["ApproveSupportAccessRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    denySupportAccess: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                grantId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    revokeSupportAccess: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                grantId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listTemplates: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
                search?: string;
                category?: string;
                partA?: string;
                retired?: boolean;
                state?: string;
                sort?: string;
                size?: number;
                cursor?: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseTemplatePage"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    templateAudienceOptions: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseAudienceOptionsView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    templateNumberingInfo: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["NumberingInfoRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseNumberingInfoView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    queryTemplates: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TemplateQuery"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseTemplatePage"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    setTemplateActionPlanRule: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ChangeActionPlanRuleRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseTemplateReportingView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listChangeRequests: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
                status?: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseChangeRequestsView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createChangeRequest: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateChangeRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseChangeRequestView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    downloadChangeRequestRegisterDraft: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RegisterInput"];
            };
        };
        responses: {
            /** @description The Excel file */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet": string;
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    drawChangeRequestRegister: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RegisterInput"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRegisterView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    readChangeRequestRegisterFile: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/octet-stream": string;
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRegisterFileView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getChangeRequest: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
                requestId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseChangeRequestView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    addChangeComment: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
                requestId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["NewChangeComment"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseChangeRequestView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getChangeRequestRegister: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
                requestId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRegisterView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    completeChangeRequestRegister: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
                requestId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RegisterCompletion"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseRegisterView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    downloadChangeRequestRegister: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
                requestId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The Excel file */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet": string;
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createRevisedCopy: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
                requestId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseChangeRequestView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getTemplateContext: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseTemplateContextView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    setTemplateContext: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ChangeContextRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseTemplateContextView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    downloadTemplateSheet: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
                versionNo?: number;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The Excel file */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet": string;
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getFillInOptions: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseFillInOptionsView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    startFillIn: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["StartFillInRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseFillInStartedView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    setTemplateLabelDetails: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
                labelId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ChangeLabelDetailRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseTemplateReportingView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getTemplateLifecycle: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseTemplateLifecycleView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    setTemplateSheetOptions: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SheetOptionsRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseTemplateLifecycleView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getTemplatePlants: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponsePlantPublicationState"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    publishTemplateToPlants: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PublishPlantsRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponsePlantPublicationState"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getTemplateActionPlanForm: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseActionPlanFormView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    setTemplateActionPlanForm: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SetActionPlanFormRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseActionPlanFormView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    templatePlantOptions: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseAudienceOptionsView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    templatePlantReviewerChoices: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ReviewerSearch"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseReviewerChoices"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    publishTemplate: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PublishTemplateRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseTemplateLifecycleView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getTemplateReporting: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseTemplateReportingView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    retireTemplate: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseTemplateLifecycleView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    templateSuggestionOptions: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseAudienceOptionsView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    unpublishTemplate: {
        parameters: {
            query: {
                /** @description The application whose records are meant (its API name). It chooses among the sets of records only and proves nothing: NOT_FOUND, in the same words, for an application that does not exist, one the organization does not have and the platform host. What the caller may do inside the set is decided by the same rights as ever. */
                application: string;
            };
            header?: never;
            path: {
                templateId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseTemplateLifecycleView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getCurrentTenant: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseTenantSummary"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getApiUsage: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseUsageView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listWebhooks: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListWebhookView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    createWebhook: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveWebhookRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseNewWebhookSecret"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getWebhookCatalogue: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWebhookCatalogue"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getWebhook: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWebhookView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    updateWebhook: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveWebhookRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWebhookView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    removeWebhook: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseBoolean"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listWebhookDeliveries: {
        parameters: {
            query?: {
                state?: string[];
                before?: string;
                limit?: number;
            };
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWebhookDeliveryPage"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    replayWebhookDeliveries: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWebhookReplayView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listWebhookAttempts: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
                delivery: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListWebhookAttemptView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    replayWebhookDelivery: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
                delivery: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWebhookReplayView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    disableWebhook: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWebhookView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    enableWebhook: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["EnableWebhookRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWebhookView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    endWebhookSecretOverlap: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWebhookView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    rotateWebhookSecret: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RotateWebhookSecretRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseNewWebhookSecret"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    testWebhook: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWebhookTestView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listWorkflowExecutions: {
        parameters: {
            query?: {
                limit?: number;
                cursor?: string;
                workflow?: string;
                object?: string;
                status?: string;
                trigger?: string;
                dead?: boolean;
                record?: string;
                from?: string;
                to?: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiPageResponseWorkflowExecutionView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getWorkflowDeadLetterSummary: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWorkflowDeadLetterSummaryView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    replayWorkflowExecutions: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["WorkflowBulkReplayRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWorkflowBulkReplayView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    getWorkflowExecution: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                executionId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWorkflowExecutionView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    cancelWorkflowExecution: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                executionId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWorkflowExecutionView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    replayWorkflowExecution: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                executionId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["WorkflowReplayRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseWorkflowReplayResultView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    listWorkflowParkedEvents: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiResponseListParkedEventView"];
                };
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
    redriveWorkflowParkedEvent: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                eventId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Error. The code says what went wrong; the message is safe to show. */
            default: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiErrorResponse"];
                };
            };
        };
    };
}
