# ADR-0297: Redirect addresses: exact match, and the rule is chosen by the client (S31A)

- **Status:** Accepted
- **Date:** 2026-11-25
- **Sprint:** S31A
- **Related:** [ADR-0019](0019-authentication-implementation.md), [ADR-0296](0296-a-second-kind-of-connected-application-for-people.md), [ADR-0298](0298-the-authorization-code-flow-pkce-public-clients-and-refresh-tokens.md)

## Context

`CallbackRedirectValidator` lets the one-time code go **only** to this host's own callback path. That is what keeps a grant
on its host and what makes the platform's own web client safe, and the sprint must not touch it. A third-party application's
redirect address is on **another host by definition**. A code sent to an address that is not the application's own is the
way a flow is stolen, so the rule for these applications has to be stricter than a list of patterns.

## Decision

1. **A second rule, chosen by the client and by nothing else.** `ClientAwareRedirectValidator` is the validator of the
   authorization endpoint: if the client the library found is a user application (`ua_`) the address must **exactly equal**
   an address registered for it; every other client (the platform's web client) goes through `CallbackRedirectValidator`
   unchanged. The client is the one the library found through the repository, so a request cannot name one kind and be
   judged as another. An architecture test holds the web rule's source to its old text.
2. **What may be registered** (`UserAppRedirects.problemWith`; the database holds the core, `oauth_client_redirect_shape`):
   `https` with a lower-case host of at least two labels that is not a number, an optional port that is not the default and
   has no leading zero, and a path of letters, digits and `- . _ ~ /` with no empty or dot segment; or, for a native
   application, `http://127.0.0.1/<path>` or `http://[::1]/<path>` with **no port**. Never a fragment, a query, user
   information, a wildcard, an escape, a back slash, white space, a character outside printable ASCII (a host with a
   non-ASCII letter is registered in its ASCII form, so a look-alike letter is visible as itself), a private-use scheme
   (they can be hijacked on a device), `localhost`, or more than 2048 characters. At most **five** addresses are in use for
   one application (the database refuses a sixth). An address that stops being used is **ended**, never edited or deleted.
3. **What matches** (`UserAppRedirects.matches`): the text the application sends equals a registered address, or equals a
   registered loopback address with a port from 1 to 65535 inserted after the host (the port is the only part a native
   application cannot know in advance and the only part allowed to vary). No pattern, no prefix match, no case folding, no
   normalisation, no decoding. The stored text is what is compared, byte for byte.
4. **A code is sent only to the address stored from the validated request.** At the moment of the answer the platform uses
   the address stored with the pending request (ADR-0300), which equals a registered one, and the library applies the same
   validator again when it makes the code; the page only follows the address the server returns.
5. **A refusal says nothing.** The library's one error for an address it cannot use, shown by the endpoint itself, never
   redirects to the rejected address and never quotes a part of it; a refusal at registration is a fixed sentence.

## Consequences

- The hostile corpus `src/test/resources/identity/hostile-redirects.txt` has one line for each trick (a different case of
  the host, a trailing dot, a port, a user-information trick, an encoded character, a second parameter, a path that only
  starts the same, a look-alike letter, an open redirect behind a registered host, loopback forms, and more). It is run by
  a unit test (`UserAppRedirectsTest`) and by the real endpoint (`UserAppRedirectIT`: every line refused before any
  redirect, nothing kept). A new trick is one more line and no code.
- An open redirect on a registered host cannot be prevented by the platform; the registered path is exact and a query is not
  allowed, which removes the usual way to build one. The runbook says to register the exact path.
