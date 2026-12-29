# ADR-0323: A tab for an object, a confirmation box for a page's Submit, and the organization's page service (CP1)

- **Status:** Proposed (draft of 2026-12-28; the owner asked for the build on 2026-12-29: object tabs, the Submit box and the page service are developed, tests written and partly run; waiting for the owner's approval)
- **Date:** 2026-12-28
- **Sprint:** CP1 (side sprint on top of S18 to S21, S24 and S32)
- **Related:** [ADR-0127](0127-custom-page-scripts-and-the-sandboxed-iframe.md), [ADR-0128](0128-tabs-and-security-aware-navigation.md),
  [ADR-0152](0152-entitlement-abilities-visibility-and-telling-the-approver.md),
  [ADR-0208](0208-the-integration-definition-and-the-address-rules.md),
  ADR-0274 to ADR-0279 (webhooks), decision D6 (tenant code on our servers stays deferred)

## Context

A custom page can read and write records with the viewer's rights. It cannot ask the organization's own server program a question,
and it cannot start an approval. A tab can show only a custom page.

Checked in the code while preparing this draft:

- The script of a custom page is served only when a menu entry of an application lists a tab that shows the page. A tab that sits only
  on a record page is not looked at, so such a page is answered "does not exist" (read in `MyApplications.openable`; not yet run).
- A request waiting for an outside server would hold one of the organization's six "requests in progress" (ADR-0108).
- The token of a page's script keeps whatever page name the request sent, unchecked.

## Decision

### 1. An object tab

- `Tab.Kind` gains `OBJECT`; the definition is `{"kind":"OBJECT","object":"<api name>"}`. The kind of a tab never changes. No migration.
- The dependency graph gets the edge tab to object, so an object a tab opens cannot be removed. A record page that names an object tab is
  refused.
- The member's menu turns an object tab into the ordinary `OBJECT` entry (label: the menu item's, else the tab's), judged by the same read
  permission. The browser needs no new route. If the menu already lists that object, the second entry is left out.
- This changes ADR-0128: an object still needs no tab, but may have one.
- **Downgrade:** the previous release reads an unknown kind as a custom tab with no page, and the dependency check would then refuse the
  next publication. Before rolling the application back, object tabs are removed. The new code still reads an unknown kind as a custom tab (no tab of an unknown kind can be saved, because the schema refuses it).

### 2. Submit for approval from a page

- The script only asks. New messages on the private channel: `submit-approval` (object, record) and `approval-result` (`submitted`,
  `cancelled` or `refused` with words). Additive, so the protocol version stays.
- The host page draws its own box. It reads the record's title and the processes itself as the signed-in person and shows no text of the
  script. On confirm it makes the ordinary submit call with the person's session, through the same code as the record page's button.
- `EmbeddedAccessPolicy` stays as it is for approvals: a script calling the approval address is still refused (note added to ADR-0152).
- Against traps: one box at a time (a second request while one is open is refused, no second box); three seconds of quiet after Cancel
  (`APPROVAL_PAUSE_MS`; a request in that time is refused without a box); the focus never starts on Submit (it starts on the first
  field, or on Cancel while the box loads); the box goes with the page (the host aborts it when the frame is rebuilt or removed);
  object name and record identifier are checked for shape first, and a request that is not of the right shape is refused without a box.
  Built differently from the first draft of this ADR: no one-second delay on Submit (the sprint brief did not ask for it and the
  focus rule already protects against a stray Enter) and three seconds, not five.
- A refusal of the submit is shown to the page as `refused` with the API's words and the box closes; a record that cannot be submitted
  (no process, not allowed) shows the API's reason with one OK button and answers `refused`.
- On a record page the context gains `record: {object, id}`. The frame is rebuilt when the record changes.
- The script gate also accepts a tab placed on a record page of an object the member may read.

### 3. The page service

An https address of the organization that its custom pages call through the platform. One per organization. It lives in the module
`integration` (no new module edge).

- **Which page calls** comes from the token. Issuing a token for a page first asks whether the member may open it; the token row is marked
  checked (`embedded_token.page_checked`), and only a checked token may call. Contracts in the shared kernel: may this member open this
  page (implemented by `application`), which page is the caller (implemented by `identity`), a custom page was removed (implemented by
  `integration`, called by `metadata` in the same transaction, which takes it off a narrowed list).
- **The call:** `POST /api/v1/page-service/calls` with `path`, `input` and an optional `requestId` of the page. One new POST rule in
  `EmbeddedAccessPolicy`. A person's ordinary session and a client token are refused there.
- **The message** is one JSON document: version, type (`call` or `ping`), call identifier, request identifier, time, organization, user
  identifier, page, path, input. All facts are in the body, and the signature covers `<timestamp>.<body>`, the scheme of the webhooks.
  No name, address, role or token of the person.
- **The answer:** a JSON body with a 2xx or 4xx status is handed back as `{status, answer}`. A redirect, a 5xx, a body that is not JSON, a
  body over the bound and a timeout are stable reasons in the platform's words. No header of the service reaches the browser. No retry.
  A timeout says that it is not known whether the work happened.
- **Waiting holds nothing:** admit (short transaction), call with no transaction or connection, record the end (short transaction). The
  call address is exempt from the organization's requests-in-progress limit and has limits of its own: per person per minute, in progress
  per organization, in progress per instance (which protects the server's threads), a circuit breaker, one deadline that includes the name
  lookup, bounded sizes. A kill switch.
- **Setup:** the address is switched on only after a signed ping as it stands, and is frozen while on (`SubscriptionMachine`, unchanged).
  Every custom page may use it, later ones included, unless the list is narrowed; an emptied narrow list allows none. No automatic
  switch-off. The signing secret is shown once and replaced with an overlap. Abilities `page-service.view` and `page-service.manage`, plan
  feature `integrations`. Changes are audited by identifier and counts; a call is counted in metrics, not audited.
- **Storage (V113, expand only):** `page_service`, `page_service_call` (the short-lived rows that count calls in progress and per person
  on every instance) and the column on `embedded_token`.

### 4. Locks changed on purpose, by name

- `IntegrationArchitectureTest`: one more user of the outbound client, `PageServiceCaller`.
- `SecretsArchitectureTest`: **not changed** (see "Built differently" below): the signing secret of the page service is revealed
  by `WebhookSigner`, the one class that already does so, so the list of readers of a secret is the same.
- The engineering guide: a second case where a request calls out (the page service), beside the connection test.
- `CustomPageBackendReferenceIsInertTest` is not touched.
- `EmbeddedAccessPolicy` gains the one rule `POST /api/v1/page-service/calls`; the block on the approval address is unchanged.
- The organization's requests-in-progress limit (`DefaultOrganizationLimits`) does not apply to the call address, because the call
  may wait for the service for its whole deadline; the page service has limits of its own.

### 5. Built differently from the first draft (Slices B and C)

- **One signer.** The signing secret of the page service is sealed under the service's identifier and signed by `WebhookSigner`
  and `WebhookSignatures` (names `wh-<id>-<n>`), with `Platform-*` headers instead of `Webhook-*`. A second signer would have
  copied 130 lines and added a second class that reveals a secret for no gain.
- **The list of pages is not changed by a callback from `metadata`.** What is stored is the chosen list; what counts is the stored
  list **and** the pages that exist now. A page that was removed cannot call; if it comes back by a rollback, or a page with the
  same name is made again, it is on the list again. This keeps `metadata` free of the page service (no callback contract).
- **Token.** `embedded_token.page_checked` is true only for a token issued after the platform asked whether the member may open the
  page. A token may still be issued with no page (the data interface works as before) but it cannot call the service. A page the
  member may not open, a page that does not exist and a forged name all answer "This page does not exist." in the same words.
- **Failures are errors**, not answers: a failed call answers `503` (or `429` for the limits, `409` for a state, `403` for a page
  that is not allowed, `400` for a path, `413` for a message that is too large) with the platform's own sentence, `fields.reason`
  (the stable key) and `fields.outcome` (`unknown` or `not_done`). A `429` carries `Retry-After`.
- **Kill switch** `platform.page-service.enabled` (`PLATFORM_PAGE_SERVICE_ENABLED`), set to false in staging with the other
  outbound switches (`integrations_enabled` of the deployment files).
- **The test** goes to the address itself; a call goes to the address plus the page's path.
- **`EgressClient.Answer`** gained the media type of the answer (additive; the old constructors remain).
- **Abilities** are `page-service.view` and `page-service.manage`; the plan feature is `integrations`.
- **Not repeated, and not audited per call:** a call is counted in metrics by its stable reason; the audit trail records the
  changes of the service (registered, address changed, pages chosen, switched on or off, secret replaced, tested, removed) by
  identifier and counts only.

## Consequences

- An organization needs a server reachable from the internet over https with a certificate a browser would accept.
- The service sees only a user identifier. It reads records through the public API as the member who registered the connected
  application, not as the viewer, so it must check the user before returning data.
- A token lives five minutes, so a member who loses a page can still call for up to that long.
- A rollback of a removed page brings the page back but not its place on a narrowed list.

## Rejected

- The browser calling the outside address: the frame's content policy would have to open, and nothing would sign the user.
- Passing the person's token to the service: it would let the service act as the person.
- Submitting from the script's own token: one click the person never saw could lock records.
- The page's name taken from the request: any page, or any script, could claim to be another.
