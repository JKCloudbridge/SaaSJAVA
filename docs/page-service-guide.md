# The page service: a custom page that calls your own software

This guide is for the engineer of an organization. It shows how a custom page asks **your own server** to do something
(a price, a check, a calculation) and gets the answer back, and how a page asks the platform to **submit a record for
approval**. Everything here is in plain words; the decision behind it is [ADR-0323](adr/0323-object-tabs-a-pages-submit-box-and-the-page-service-cp1.md),
and how a custom page runs at all is in [custom-pages.md](custom-pages.md).

## 1. What it is, in one picture

```
person's browser          the platform                       your server (the page service)
┌─────────────┐  ask    ┌──────────────────────┐  signed   ┌───────────────────────────────┐
│ custom page │ ──────▶ │ checks, signs, calls │ ────────▶ │ checks the signature, does it │
│ (your JS)   │ ◀────── │ hands back the JSON  │ ◀──────── │ answers with JSON             │
└─────────────┘  answer └──────────────────────┘  answer   └───────────────────────────────┘
```

* The **browser never contacts your server.** The page asks the platform; the platform calls your address.
* There is **one page service for each organization**: one https address. Every custom page of the organization may use it
  (pages made later too) unless an administrator narrows the list.
* The platform **never repeats a call by itself**. If a call times out, nobody knows whether your server did the work: the page
  is told so in plain words.

### What your organization needs

* A server **reachable from the internet over https**, with a certificate a browser would accept. A server that only your
  office network can reach **cannot be used**: the platform calls from its own servers.
* The address must be a public name. An address that points to a private network, a plain `http` address, an address with a user
  name in it and a name that moves between a public and a private address are all refused.
* An organization whose plan has the integrations feature, and a member who holds the abilities **View the page service** and
  **Manage the page service** (an administrator holds them).

## 2. The steps

1. **Write the page.** One JavaScript file; see section 8 for a small example with both buttons.
2. **Upload it.** Setup, Tabs. Upload the file, make a custom page that uses it, and a tab that shows the page (or put the tab on a
   record page). Only people who may open the page can use it.
3. **Write your service** (section 4) and make it reachable.
4. **Register the address.** Setup, Page service, *Register the page service*. The platform shows the **signing secret once**:
   copy it into your service's configuration now. It cannot be shown again; if it is lost, make a new one.
5. **Send a test.** The platform sends a signed message of type `ping` to your address. Your service must answer `200` with a JSON
   body (for example `{"ok":true}`).
6. **Switch it on.** It can be switched on only after a test of the address *as it stands*. Changing the address switches the
   service off (it can only be changed while off) and the test is void until you send it again.
7. **Choose the pages** that may use it (all pages is the default).

## 3. The call, step by step

1. The page calls `platform.service("/quotes/calculate", { sku: "A", count: 3 })`.
2. The platform reads **which page this is from the page's access token**, never from what the page sent, and checks that the
   organization has a service that is switched on and that this page may use it.
3. It checks the path (section 6), the size, the limits and the circuit breaker, then **signs** one JSON message and `POST`s it to
   `<your address><the path>` (for example `https://service.example.test/quotes/calculate`).
4. Your service checks the signature, does the work and answers with JSON within the deadline (10 seconds).
5. The platform hands the page `{ status, answer, requestId, callId }`. Nothing else of your answer reaches the browser: no
   header and no cookie.

### The message your service receives

One JSON document. **Every fact is inside the signed bytes**:

```json
{
  "version": 1,
  "type": "call",
  "callId": "0190c1f4-8a2b-7c3d-9e4f-0123456789ab",
  "requestId": "req-7",
  "time": "2026-12-29T09:30:00Z",
  "organization": "0190c1f4-8a2b-7c3d-9e4f-0123456789ac",
  "user": "0190c1f4-8a2b-7c3d-9e4f-0123456789ad",
  "page": "Quotes__c",
  "path": "/quotes/calculate",
  "input": { "sku": "A", "count": 3 }
}
```

* `user` is the **identifier** of the person looking at the page. It is not a name, an e-mail address, a role or a token: the
  platform never gives your service anything of the person's own session.
* `type` is `ping` for a test (no `page`, `path` or `input`).
* The headers are `Platform-Call-Id`, `Platform-Timestamp` (whole seconds, also signed) and `Platform-Signature`.

### Check the signature first

[`examples/page-service/SignatureCheck.java`](examples/page-service/SignatureCheck.java) is a complete check in the JDK alone. The
steps, whatever language you use:

1. `Platform-Timestamp` is a whole number of seconds and within five minutes of your clock.
2. One part `v1=<hex>` of `Platform-Signature` equals the HMAC-SHA256 (lower case hexadecimal) of `<timestamp>.<the body bytes
   exactly as they arrived>` made with your signing secret. While a replaced secret still overlaps the header has two parts:
   accept either, with the secrets you hold.
3. Compare in constant time, and **only then parse the body**. Never re-serialise the body before checking it.

### What your service answers

* **A JSON body** with the media type `application/json` (or a `+json` type), and a status from 200 to 299, or from 400 to 499
  to refuse the input. Both are handed to the page as data (`status` and `answer`). A `204` with no body is accepted.
* Not accepted, and shown to the page as a failure with a reason: a redirect (the platform never follows one), a status of 500 or
  more, `429`, a body that is not JSON, a body larger than 256 KiB, and an answer after the deadline.

## 4. Writing the service (Java, JDK only, outline)

```java
// 1. Read the raw bytes of the request body.
byte[] body = exchange.getRequestBody().readAllBytes();
// 2. Check the signature before anything else (SignatureCheck above).
if (!SignatureCheck.isFromThePlatform(header("Platform-Timestamp"), header("Platform-Signature"), body,
        List.of(System.getenv("PLATFORM_SIGNING_SECRET")))) {
    exchange.sendResponseHeaders(401, -1);
    return;
}
// 3. Parse it with your JSON library, then decide by "type" and "path".
//    A "ping" gets { "ok": true }. A call to /quotes/calculate gets its answer.
// 4. Answer with Content-Type: application/json.
```

**Keep the signing secret out of the page, the repository and the logs.** It belongs in your server's secret store.

## 5. Reading and writing records from your service

Your service reads and writes records through the platform's **public API** with a **connected application** (Setup, Connected
applications). Two things to know, in plain words:

* **A connected application acts as the member who registered it, for ever.** So everything your service does with records is done
  with that member's rights, **not the rights of the person looking at the page**. A service that returns records without
  asking "may this person see this?" gives every person the data of the registering member.
* **Therefore your service must check the `user` identifier** of the message before it returns data: look the person up in your
  own rules, or call the public API in a way that only returns what that person should see. Register the application as a
  **dedicated integration member** with only the rights the service needs.

## 6. The path

A page may ask for **any short relative path**; nothing is registered. It must start with one slash; each part may use letters,
digits, dash, underscore and dot; no part may be empty or made of dots; at most 200 characters. A query (`?`), an escape (`%`), a
space, a colon, an at sign, a back slash, two slashes, a dotted part and anything that looks like an address is refused before
anything is sent. Put the work to do in the path or in the input, and check both.

## 7. What can go wrong, and what it means

A failed call is an error with the platform's own words, a stable reason in `error.fields.reason[0]` and, in
`error.fields.outcome[0]`, `unknown` (your service may have done what was asked) or `not_done` (it certainly did not). The page
should show `error.message`.

| `reason` | What it means | Outcome |
|---|---|---|
| `not_switched_on` | No page service is switched on. | not done |
| `page_not_allowed` | The administrator limited the service to other pages. | not done |
| `plan_off`, `kill_switch` | The plan has no integrations feature, or calls are stopped on this platform. | not done |
| `request_too_large` | What the page sent is over 64 KiB. | not done |
| `limited` | One person made too many calls this minute (60). Wait the seconds in `Retry-After`. | not done |
| `busy` | The organization already has the most calls in progress (8). Try again. | not done |
| `unavailable` | Your service kept failing, so the platform pauses calls to it for a short time. | not done |
| `address_not_allowed`, `name_not_found`, `connect_failed`, `tls_failed` | The platform could not reach your address. | not done |
| `secret_unavailable` | The platform could not sign the call. | not done |
| `timed_out` | Your service did not answer in 10 seconds. **Check before you try again.** | unknown |
| `response_invalid` | The connection broke or the answer could not be read. | unknown |
| `response_too_large` | The answer was over 256 KiB. | unknown |
| `redirect_refused` | Your service answered with a redirect. | unknown |
| `service_failed` | Your service answered with a status of 500 or more. | unknown |
| `service_busy` | Your service answered `429`. | unknown |
| `answer_not_json` | The answer was not JSON, or had no JSON media type. | unknown |

**Make your service safe to call twice**: use `callId` or `requestId` to notice a call you already handled. The platform never
repeats a call, but a person may click again.

### The limits

One deadline of 10 seconds for the whole call; messages up to 64 KiB, answers up to 256 KiB; 60 calls a minute for one person; 8
calls in progress for the organization; a circuit breaker that pauses calls after several failures in a row. An administrator
sees the last failure on the Page service screen, in these same words.

## 8. A small example page with both buttons

[`examples/page-service/quote-page.js`](examples/page-service/quote-page.js) asks the service for a price and, on a record page,
asks the platform to offer the person to submit the record for approval. It writes all text with `textContent`.

### Submit for approval

`platform.submitForApproval({ object, record })` only **asks**. The platform opens its **own** box ("Submit this record for
approval?") with the record's title and the process, which it reads itself as the signed-in person; **nothing the page wrote is
shown in the box**. On confirm it makes the ordinary submit with the person's session, so every rule of approval applies, and the
page gets `{ outcome: "submitted" | "cancelled" | "refused", message? }`. One box is open at a time, a request in the few seconds
after a Cancel is refused without a box, and the box closes when the page goes away. On a record page `context.record` is
`{ object, id }`; on an application tab there is none. A page cannot call the approval address itself: it is refused.

## 9. Checklist before you switch it on

* The address is https, public, and your service answers a signed `ping` with 200 and JSON.
* The signing secret is in your secret store, not in the page.
* Your service checks the signature **first** and the `user` **before** it returns data.
* Your service can be called twice for the same `callId` without harm.
* The pages that may use the service are the pages that should.
