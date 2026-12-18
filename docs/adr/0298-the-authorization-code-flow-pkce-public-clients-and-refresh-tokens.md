# ADR-0298: The authorization-code flow with PKCE, public clients and refresh tokens (S31A)

- **Status:** Accepted
- **Date:** 2026-11-25
- **Sprint:** S31A
- **Related:** [ADR-0019](0019-authentication-implementation.md), [ADR-0268](0268-the-client-registry-and-the-secrets-of-a-connected-application.md), [ADR-0296](0296-a-second-kind-of-connected-application-for-people.md), [ADR-0297](0297-redirect-addresses-exact-match-and-the-rule-chosen-by-the-client.md), [ADR-0300](0300-where-the-request-waits-cookies-the-consent-page-and-clickjacking.md)

## Context

The library already implements the authorization-code grant. Three things need a decision: PKCE for every kind of client
(the platform's client check replaced the library's, which is where the verifier of a confidential client was checked),
whether an application that **cannot keep a secret** (a mobile application) may be given refresh tokens (the library gives a
public client none), and the lifetimes.

## Decision

1. **PKCE is required of every user application**, confidential or public, `S256` only. The authorization endpoint refuses a
   request without a challenge or with another method (`requireProofKey`). The code exchange of a **public** client is
   checked by the library (its own client authentication, with the verifier). Because the platform replaced the library's
   client-secret check, the verifier of a **confidential** client is checked in `ClientAuthenticationProvider` by `Pkce`
   (the SHA-256 of the verifier, URL-safe Base64, compared in constant time; a missing, misshapen or wrong verifier is
   `invalid_grant`).
2. **Public clients may be given refresh tokens through one reviewed hook, `PublicClientRefresh`**, that keeps every rule the
   platform already holds:
   - only a client that was **allowed** one: the registration says so (`allows_refresh`), the setting
     `platform.identity.clients.user-apps.public-refresh` says so, and the library's own condition (the client has the
     refresh grant) still applies; a client that did not ask for the grant never receives a token;
   - the code exchange of a public client is authenticated by the library (PKCE verified) and only then is the client named
     with an internal method for the library's last step, which is the one that decides whether a refresh token is made;
   - the refresh token is **opaque, stored as a hash, replaced on every use, and a replayed replaced token ends the whole
     family** (the rotation and reuse detection of `AuthorizationStore`, ADR-0019), bound to the client and the person: the
     library's refresh step refuses another client's token;
   - a public client refreshes by sending its identifier and the refresh token: a converter turns exactly that request into
     a client authentication, and the client check judges only the state of the registration (on, kind, switches, plan
     feature). There is no secret to compare, and the refresh token itself is the proof of possession.
3. **Lifetimes.** The access token lives 15 minutes by default (the machine default; the registration may choose 5 to 60).
   The refresh token is the web application's policy: replaced on every use, **8 hours idle, 30 days in all**
   (`platform.identity.tokens.refresh-idle` and `refresh-absolute`; the absolute end is enforced by the same liveness rule
   that ends every grant). The authorization code lives `platform.identity.tokens.authorization-code` (2 minutes) and is
   single use.
4. **A public client without refresh** runs the flow again when its token ends. That is **silent** while the consent and the
   person's session exist (ADR-0299).
5. **Machine applications get no refresh token**, as before.
6. **Confidential clients** authenticate with Basic or the form body exactly as a machine application does, with the same
   limit on failed attempts and the same single `invalid_client` answer for every cause.

## Consequences

- `PkceTest` holds the verifier check to the example of the standard; `UserAppRedirectIT` covers a missing, short and wrong
  verifier for both kinds of client and a code used twice, expired or made for another application;
  `UserAppGrantLifecycleIT` covers rotation, reuse detection, the idle limit and the absolute limit.
- A grant of a user application is a row of the one `oauth2_authorization` table with the application and the consent named
  (V098), so every existing way to end grants applies to it.
