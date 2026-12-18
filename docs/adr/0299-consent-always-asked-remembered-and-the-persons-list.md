# ADR-0299: Consent: always asked, remembered, and the person's own list (S31A)

- **Status:** Accepted
- **Date:** 2026-11-25
- **Sprint:** S31A
- **Related:** [ADR-0296](0296-a-second-kind-of-connected-application-for-people.md), [ADR-0300](0300-where-the-request-waits-cookies-the-consent-page-and-clickjacking.md), [ADR-0301](0301-what-a-delegated-token-may-do-and-which-events-end-a-grant.md)

## Context

Consent is the new trust boundary of the platform and its new attack surface: consent phishing (an application with a name
that looks like another), clickjacking, a screen that hides what is being granted, an application that asks for more later.
The person's answer is the only thing that lets third-party code act as them.

## Decision

1. **Asked once for a person, an application and a set of scopes; remembered; asked again for more.** `oauth_consent` (V098,
   tenant-scoped, forced row level security) keeps what a person agreed to: the person, the application, the scopes, when.
   `ConsentRules` decides what the next request needs: no consent is `ASK_FIRST`; a consent that covers every scope asked for is
   `NONE` (the flow is silent while the consent and the person's session exist); one that covers less is `ASK_MORE`. The new
   consent holds the old scopes and the new ones together, and the older row ends with the reason `superseded`.
2. **Never skipped for lack of a first consent.** There is no trusted application, no flag and no kind that turns the first
   question off, not even for an application the same organization registered: the only input of the rule is the consent in
   force and the request. The library's own consent requirement is on for every user application as a **second lock**
   (`RememberedConsents` is its view of the table): even a bug that skipped the question could not make a code without a
   consent covering the scopes.
3. **Only an active member answers.** The question is answered on the organization's host with the person's own session
   (which exists only for an active member of that organization, ADR-0026), so a person who left, was suspended or was
   deactivated cannot answer. A consent given earlier by such a person stops working with the grants that hang on it
   (ADR-0301).
4. **What the screen shows, all from the server** (`AuthorizationRequestView`): the application's name and description (the
   administrator's words, plain text: the registration refuses markup, control characters and web addresses in them; the
   screen draws text and never a link), **the host of the address the person will be sent back to**, what each scope means
   in plain words (a mark "New" only where some scopes were agreed before and some are new), the sentence "this application
   will act as you: it can do only what you are allowed to do, and only what you agree to here", and Allow and Deny. The
   browser holds no list of scopes and no word about them (a scan test keeps it so).
5. **Deny** sends the standard `access_denied` and the application's own state to the registered address, records nothing
   but a counted audit record, and makes no code.
6. **The person's list** ("Authorised applications", in the user menu inside an organization): each consent in force with
   the application's name and description, the hosts it sends the person back to, what was agreed to, when, and when it was
   last used (at most a minute behind). **Revoke** ends the consent and **every access token and refresh token the
   application holds for the person, in the same transaction**. It needs no ability: it is the person's own, found by the
   person's identifier in the query; another person's, an ended one and an unknown one answer alike (`404`).
7. **What an administrator sees** is a count of people and the last use, never who (ADR-0296). Removing an application ends
   every consent to it.
8. **Retention.** A consent is never deleted (an end mark and "last used" are the only changes the database allows); an
   ended one stays as the record of what was agreed and when it ended. The grants it hung on are purged with the existing
   grant clean-up. Erasing them with an organization's data belongs to the data-erasure work of Sprint 34.

## Consequences

- `ConsentRulesTest` (asked again for more, never skipped, active member only, writing does not imply reading);
  `UserAppAuthorizationIT` (silent second authorisation, asked again for more, the administrator who registered it is asked
  too); `ConsentAccessIT` (every endpoint by every kind of caller); `UserAppGuardIT` (the database rules for the consent
  table); frontend `ConsentPage.test.tsx` and `AuthorisedApplications.test.tsx`.
