# ADR-0303: Audit, metrics, logs, and what Sprint 31A leaves out (S31A)

- **Status:** Accepted
- **Date:** 2026-11-25
- **Sprint:** S31A
- **Related:** [ADR-0012](0012-observability.md), [ADR-0272](0272-attribution-logs-and-metrics-of-a-connected-application.md), [ADR-0296](0296-a-second-kind-of-connected-application-for-people.md), [ADR-0300](0300-where-the-request-waits-cookies-the-consent-page-and-clickjacking.md)

## Decision

1. **Audit** (by identifier of the application and counts; never an address, a description, a scope text, a state, a code or a
   token): `clients.user_app_registered` (scopes, addresses, whether confidential), `clients.redirect_changed` (added, ended),
   `clients.consent_granted` (number of scopes, whether it was for more), `clients.consent_denied`, `clients.consent_revoked`
   (tokens ended), and the existing `clients.disabled|removed|updated|secret_*` and `clients.token_refused` (the true reason
   of a refusal at the token endpoint, once for each window, never said to the caller). The audience rule of `clients.` already
   covers them. A person's `consent_granted` names the person as the actor.
2. **Metrics** by result, never a client, an address or a person as a tag: `platform.clients.user_app.requests{result}`
   (started, refused), `platform.clients.user_app.decisions{result}` (allowed, denied), and the existing
   `platform.clients.auth.failures{reason}` and `platform.clients.tokens{result}`.
3. **Logs**: nothing of another party's text and no code or token reaches a log, an audit record, an event, a metric tag or an
   error (`UserAppLogsAreCleanIT` puts canaries in the address, the state, the description, the code, the tokens, the verifier
   and the request identifier and searches every place). Request records, answers and views print as `[redacted]`.
4. **The contract.** `platform-public-api-v1.json` gains the `authorizationCode` security scheme (relative `authorizationUrl`,
   `tokenUrl` and `refreshUrl`, the scopes, the consent behaviour in words, the answers a developer sees), additively; the
   internal contract gains the consent, authorised-applications and extended connected-application records.
   `docs/public-api.md` has the developer's instructions with pseudo-requests, no host and no product name.
5. **Left out on purpose:** a platform-wide application directory (ADR-0296); social or external sign-in; OIDC discovery for
   third parties; token introspection and exchange; dynamic client registration; the device flow; a developer portal outside
   Setup; an access audit of every read made through an application; a consent that expires on its own (a consent lasts until
   the person ends it, and the person's list shows the last use); erasing consents with an organization's data (Sprint 34); any
   change to the web client's own flow or its fixed redirect rule; webhooks, quotas and rate-limit headers (Sprint 32).
6. **To prove before the switch is turned on in a deployment:** the kept browser script on two real https hosts (staging), and
   the container smoke step 39 once CI has run it. Both are in the manual steps.
