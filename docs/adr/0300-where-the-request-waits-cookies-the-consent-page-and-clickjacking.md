# ADR-0300: Where the request waits: cookies, the consent page and clickjacking (S31A)

- **Status:** Accepted
- **Date:** 2026-11-25
- **Sprint:** S31A
- **Related:** [ADR-0019](0019-authentication-implementation.md), [ADR-0126](0126-visual-design-system-and-self-hosted-fonts.md), [ADR-0171](0171-sign-in-once-and-enter-the-organization.md), [ADR-0296](0296-a-second-kind-of-connected-application-for-people.md), [ADR-0297](0297-redirect-addresses-exact-match-and-the-rule-chosen-by-the-client.md), [ADR-0299](0299-consent-always-asked-remembered-and-the-persons-list.md)

## Context

The browser reaches the authorization endpoint by a top-level navigation that **starts on the application's site**. The
platform's cookies are `SameSite=Strict` (the forgery cookie and the session cookies), and the sign-in session cookie
`platform_login` has its own path (`/api/v1/oauth2/authorize`) and is cleared once the web client's own code step is done. A
browser does not send a Strict cookie on a request that starts on another site, and a redirect that follows such a request
is still part of the same cross-site navigation. So **no cookie of the platform arrives** on the first request or on the
redirects after it, and the authorization endpoint cannot learn who the person is. The brief forbids weakening any cookie
for the rest of the API to change that.

## Decision

1. **The authorization endpoint never reads a session for a user application.** `LoginSessionSecurityContextRepository`
   returns an empty context whenever the request names a `ua_` client, before it looks at any cookie. So a request that does
   carry a cookie (a development setup where both addresses share a site) is treated like one that does not, and the library
   can never make a code on the first hop before the consent question is answered.
2. **The library judges the request, then hands over.** It validates the client, the exact address, the scopes, PKCE and the
   response type. Finding nobody signed in, the entry point (`ApiSecurityHandlers.AuthorizeEntryPoint`) calls
   `UserAppAuthorization.begin`, which re-judges the raw parameters and stores them as a **pending request**
   (`oauth_pending_request`: platform-level like the authorization records, because it is made before anybody has signed
   in; found only by the **hash** of a 256-bit secret and only on the host named in `bound_tenant_id`; lives
   `platform.identity.clients.user-apps.request-life`, 10 minutes by default; decided once; removed by the clean-up) and
   answers a redirect to **a page of the platform's own web app**: `/oauth/authorize?request=<secret>`. Anything that cannot
   go on is one `400` that names no part and redirects nowhere.
3. **The consent page is on the platform's own site**, so its calls to the API are same-site and carry the person's cookies,
   with no cookie weakened: a person who is not signed in is sent to sign in and brought back to the same address
   (`continue`); then the page calls `POST /api/v1/oauth-requests/read` and `.../decide`. Both are POST with the identifier
   **in the body**, so it reaches no access log, and the answer is posted **only with the person's own session and the
   forgery token** (the cookie alone never answers: `ConsentAccessIT`).
4. **What the page shows comes from the server's record of the request.** It takes nothing from the address but the
   identifier; the application name, the scopes and the host come from the server. Nothing the application sent in the query
   after the request was stored is drawn.
5. **Clickjacking.** The page is served with `Content-Security-Policy: frame-ancestors 'none'` and the older
   `X-Frame-Options: DENY` (`next.config.ts`, with `Cache-Control: no-store` and `Referrer-Policy: no-referrer` so the address,
   which holds a one-time identifier, is never sent on). `nextConfig.test.ts` holds the headers; the kept browser script
   `browser-checks/user-app-cookies.mjs` proves them in a real browser.
6. **Answering.** The first answer wins (`decide` is one conditional update). Allow records the consent, makes the code with
   the library's own step (driven in-process for the person the page proved) and returns the address to follow, built by the
   server from the stored, validated address with the code and the application's own state encoded. Deny returns the same
   address with `error=access_denied`. All of it is one transaction: a failure undoes the answer, the consent and the code.
7. **What the browser script proves, and what could not be proved on this machine.** On two real sites (`localhost` and
   `127.0.0.1`) the first request carries no cookie of the platform, the consent page's calls do, every cookie is exactly as
   it was, and the page cannot be framed. A staging environment with real https hosts does not exist yet (Sprint 33 applied
   nothing); the same script runs there unchanged with `BASE_URL` set, and the manual steps ask for it before the switch is
   turned on in a deployment.

## Consequences

- No cookie changed (`AuthCookies`, the forgery cookie and the session cookies keep their attributes and paths).
- `UserAppRedirectIT` and `UserAppAuthorizationIT` drive the whole flow with no cookie on the first request.
- The development proxy needs nothing: `/oauth/authorize` is a page of the web application and the authorization address is
  under `/api`.
