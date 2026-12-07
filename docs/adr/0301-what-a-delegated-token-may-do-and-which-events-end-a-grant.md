# ADR-0301: What a delegated token may do, and which events end a grant (S31A)

- **Status:** Accepted
- **Date:** 2026-11-25
- **Sprint:** S31A
- **Related:** [ADR-0127](0127-custom-page-scripts-and-the-sandboxed-iframe.md), [ADR-0249](0249-the-access-seam-for-scopes-no-cross-origin-rule-and-what-sprint-30-leaves-out.md), [ADR-0269](0269-tokens-and-grants-of-connected-applications.md), [ADR-0270](0270-scopes-and-the-object-list-of-a-connected-application.md), [ADR-0271](0271-where-the-token-of-a-connected-application-may-go.md), [ADR-0296](0296-a-second-kind-of-connected-application-for-people.md), [ADR-0299](0299-consent-always-asked-remembered-and-the-persons-list.md)

## Context

A user application is third-party code. The authority it uses is the **person's**, not the registering administrator's, so the
person's own security events must end it, which is the opposite of a machine application's (ADR-0269).

## Decision

1. **What a delegated token may do is exactly the machine rule.** It reaches the **public prefix and nothing else**:
   `ClientTokenAccessFilter` looks at the token (both kinds carry the same attributes, set by one place in
   `TokenAuthentication`), so client management, the consent and authorised-applications endpoints (which take the person's
   own session only), the internal API, the platform host and another organization's host are all refused with `403` or as
   an unknown token. The scopes and the object list only ever narrow; the consenting person's permissions, fields, record
   rules and locks decide every request. A user application cannot register clients, read the person's sessions or change
   anything of their account.
2. **The registration is read at every request** (`MachineTokens`, now for both kinds): the switches, the plan feature, the
   state, the scopes held, the object list, **and for a user application the person's consent in force**; the scopes are the
   token's, the application's and the consent's intersection. A grant is used only through its own kind's flow: a grant that
   names a secret belongs to a machine application and one that does not to a user application.
3. **Which events end a delegated grant.** The grant is **not** excluded from the person's security version (the liveness
   rule excludes only grants that name a secret, which are machine grants). One place holds each rule:

   | Event | Ends a delegated grant? | Where the rule lives |
   |---|---|---|
   | The person changes their password | **yes** | `AuthorizationStore.ALIVE` (security version) and `revokeAll` |
   | The person signs out everywhere | **yes** | `AuthorizationStore.revokeAll` |
   | The organization ends everyone's sessions | **yes** | `AuthorizationStore.revokeAllOfOrganization` |
   | A platform person ends the person's sessions | **yes** | `AuthorizationStore.revokeAll` |
   | The person is suspended or deactivated | **yes** | `ALIVE` (user active) and `revokeAllIncludingApplications` |
   | The person's membership ends or is deactivated | **yes** | `revokeAllIn` and the membership check of every request |
   | The person takes the consent back | **yes** | `UserAppAuthorization.revoke` and the consent in force at every request |
   | The administrator switches the application off | **yes** | `ClientRegistry.disable` (`revokeByClient`); switching it on does not bring a token back |
   | The administrator narrows the scopes, the objects or the token life | **yes** | `ClientRegistry.update` |
   | The administrator removes the application | **yes**, and its consents and addresses end | `ClientRegistry.remove` |
   | The plan loses the feature, or either switch is off | the token is **refused** (not ended): it works again when the feature or the switch returns | `MachineTokens`, `PersistentRegisteredClients` |
   | The refresh token is idle 8 hours, or the grant is 30 days old | **yes** | the library's refresh lifetime and `ALIVE` |
   | A replaced refresh token is replayed (past the grace of a moment) | **yes**, the whole family | `AuthorizationStore.detectReuse` |

   `UserAppGrantLifecycleIT` has one test for each row, and two instances agree.
4. **A machine grant keeps its Sprint 31 rules** (a password change and "sign out everywhere" do not end it; the member leaving
   does): `ClientMemberLeavesIT` is unchanged and still passes by design.
5. **Idempotency, attribution and limits.** The key space of a keyed write already contains the member and the application's
   row (`PublicCaller.idempotencyKeySpace`), so two applications used by one person do not collide
   (`UserAppIdempotencyIT`). `via_client` in the log and audit trail is set by the filter for both kinds. The limiter keys on
   the application row (`PublicRateLimitFilter`), so it covers this kind with no change.

## Consequences

- The person's list of sign-in sessions (`liveGrantsOf`) still excludes any grant that names an application, so a delegated
  grant is shown in the list of authorised applications and never as a session.
- A consent that ends makes every token of it fail at the next request even before its grants are marked ended.
