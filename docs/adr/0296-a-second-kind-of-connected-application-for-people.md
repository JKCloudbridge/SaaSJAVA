# ADR-0296: A second kind of connected application: software that acts for the people who agree to it (S31A)

- **Status:** Accepted
- **Date:** 2026-11-25
- **Sprint:** S31A
- **Related:** [ADR-0006](0006-no-static-api-keys.md), [ADR-0267](0267-a-connected-application-acts-as-the-member-who-registers-it.md), [ADR-0268](0268-the-client-registry-and-the-secrets-of-a-connected-application.md), [ADR-0269](0269-tokens-and-grants-of-connected-applications.md), [ADR-0297](0297-redirect-addresses-exact-match-and-the-rule-chosen-by-the-client.md), [ADR-0299](0299-consent-always-asked-remembered-and-the-persons-list.md)

## Context

Sprint 31 let an organization's **own software** call the public API as a connected application that acts as the member
who registered it, for ever. It left out the other half of "OAuth 2.0 for user applications and machines": software made
by **someone else** that a **person** lets act for them (a mobile application, a reporting tool of another company). Each
person signs in, sees what the application wants, agrees, and the application then acts **as that person, within what they
agreed to, until they take it back**. The rule that governs both halves is the one of Sprint 31: scope is necessary, never
sufficient; the permissions, fields, record rules and locks of the member behind the token decide every request.

## Decision

1. **One registry, two kinds.** `oauth_client` gets a `kind`: `MACHINE` (Sprint 31, unchanged) or `USER_APP`. The identifier
   says the kind before anything is read: `ca_` for a machine application, `ua_` for a user application (24 letters and
   digits each). The database ties the columns to the kind (V098): a machine application always names its member, is
   confidential and never refreshes; a user application names **no member at all** (its authority is whoever consents);
   neither the kind nor the secret-keeping ever changes. A machine application cannot start an authorization-code flow
   and a user application cannot ask for client credentials: the client check refuses the other kind's grant type with the
   one `invalid_client` answer, and a machine grant can be written only for a machine application.
2. **Who registers one, and where it lives.** An organization's administrator, with `clients.manage` and `clients.view`,
   **per organization**: the application has a different client identifier in each organization, is found only on the host
   of the organization that registered it (row level security), and its grants are bound to that host. A person's consent
   alone is never enough to let an application ask: the administrator approves which applications may ask the people of
   their organization. The registration form is the existing Setup, Connected applications screen with a second kind.
3. **Why there is no platform-wide directory now.** A directory would let one registration be used in every organization
   and would need a review process, a trust model for third parties, and a way to explain an unknown application to a
   person who has no relation to its publisher. Per-organization registration needs none of that, and a directory can be
   added later as a second source of registrations without changing the grant, the consent or the token (the application
   would be found by the same identifier on the same host). It is left out on purpose.
4. **What an administrator sees.** For each user application: its name, description, scopes, optional object list, token
   life, addresses, whether it keeps a secret and may refresh, **how many people** have authorised it and when it was last
   used; never which person authorised what. The administrator can change it, switch it off and on and remove it.
5. **Attribution.** The grant names the application and the person; the log line and the audit trail already carry
   `via_client` (ADR-0272) and need nothing new.

## Consequences

- `ClientKind` is the one place that states which flow each kind may use and which columns agree with it
  (`ClientKindRulesTest`); the database check `oauth_client_kind_shape` says the same (`UserAppGuardIT`).
- The Sprint 31 tests keep their meaning: nothing about a machine application changed except that its identifier shape check
  now allows both prefixes and the kind check pins `ca_` to `MACHINE`.
- The registration answer carries a secret only for a confidential application (`NewClientSecret.clientSecret` is optional).
