# ADR-0302: Entitlement, the switch for this half, and the kill switch (S31A)

- **Status:** Accepted
- **Date:** 2026-11-25
- **Sprint:** S31A
- **Related:** [ADR-0267](0267-a-connected-application-acts-as-the-member-who-registers-it.md), [ADR-0273](0273-abilities-entitlement-the-key-space-of-keyed-writes-and-what-sprint-31-leaves-out.md), [ADR-0296](0296-a-second-kind-of-connected-application-for-people.md)

## Decision

1. **The plan feature `integrations` gates both kinds.** Registering is refused with `409` and the plan's words when the
   organization lacks it; the authorization endpoint answers as for a client that does not exist; a pending request that waits
   is held back (`404`) and answers again when the feature returns; a token is refused (`401`) and works again when the
   feature returns, because nothing was ended. Licence, permission and feature stay three separate mechanisms: the ability
   (`clients.manage`, `clients.view`) is asked before the plan, so a member without it is told `403` and nothing about the plan.
2. **The kill switch of Sprint 31 (`PLATFORM_CLIENTS_ENABLED`) switches both kinds off.**
3. **A switch for this half alone: `PLATFORM_USER_APPS_ENABLED`, off by default**
   (`platform.identity.clients.user-apps.enabled`). Merging the sprint changes nothing for a deployment that does not want it.
   With it off, **everything answers as if user applications did not exist**: registering one is `404`, the list and the
   detail leave them out, the catalogue says so (`userApps: false`) so the screens offer none, the authorization endpoint and
   the token endpoint answer as for a client that does not exist (no pending request is made; `invalid_client`), the consent
   and authorised-applications endpoints answer `404`, and live tokens stop at their next request. Nothing is lost: the rows
   stay, and turning the switch on again brings back what had not ended. The organization's own software (machine
   applications) is not part of this switch.
4. **The `local` profile starts unchanged** (the switch is off there too); the tests switch it on in the `test` profile and start
   an instance with it off for the tests of the switch. The CI smoke container switches it on.
5. **No new ability.** A person's own list and revoke need none; the administrator's part uses `clients.view` and
   `clients.manage`.
6. **Settings** (`platform.identity.clients.user-apps.*`): `enabled` (false), `request-life` (10 minutes, 1 to 30),
   `public-refresh` (true). The token lives are the web application's own. All have safe defaults.

## Consequences

- `UserAppEntitlementIT` proves the plan feature and the switch; `ClientPropertiesTest` proves the defaults and that the
  switch does nothing while connected applications are off.
