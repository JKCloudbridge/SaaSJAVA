# Runbook: the page service

What it is: the one https address of an organization's own software that its custom pages call through the platform
(ADR-0323; the engineer's side is [../page-service-guide.md](../page-service-guide.md)). This page is for the person who operates
the platform.

## Settings (all have safe defaults)

| Setting | Default | Meaning |
|---|---|---|
| `platform.page-service.enabled` (`PLATFORM_PAGE_SERVICE_ENABLED`) | `true` | `false` is the **kill switch**: every call is refused with the reason `kill_switch` and nothing is sent; the setup screens still work. Set to false in staging with the other outbound switches. |
| `deadline` | 10s | One deadline for a call, from the name lookup to the last byte. |
| `max-request-bytes`, `max-response-bytes` | 65,536 and 262,144 | The signed message and the answer. |
| `max-path-chars` | 200 | The longest path a page may ask for. |
| `per-person-per-minute` | 60 | Calls one person may start in a minute. |
| `max-in-progress-per-organization` | 8 | Calls of one organization under way at once, on all instances. |
| `max-in-progress-per-instance` | 64 | Calls one instance makes at once: protects its threads. |
| `max-overlap` | 24h | The longest two signing secrets sign at once. |
| `circuit.*` | as the other integrations | The breaker of the address (failures in a row, how long it stays open, probes). |

## What to look at

* Metrics `platform.pageservice.calls{result}` (`ok` or the stable reason), `platform.pageservice.gate{result}`,
  `platform.pageservice.circuit{state}`, `platform.pageservice.tests{result}`, `platform.pageservice.changes{result}`. Never a path,
  an input, an answer, an address or an organization's name.
* The audit trail has the changes of a service (`page_service.created`, `updated`, `pages_changed`, `enabled`, `disabled`,
  `secret_rotated`, `tested`, `removed`) by identifier and counts.
* A service that is `FAILING` for a long time is not switched off by the platform (calls are held back by the circuit breaker
  and resume by themselves). An administrator switches it off.

## Things that look like faults and are not

* **A call that waits is not holding the database.** A call to a slow service holds no transaction and no database connection; it
  holds one of the organization's calls in progress (8) and one thread of the instance. Another organization's slow service does
  not slow this one.
* **"We do not know whether it did what was asked"** is the platform being honest about a time-out: it never repeats a call.
* **A page that was removed cannot call**, even if it is on a narrowed list; if it comes back (a rollback, or a page of the same
  name) it is on the list again.

## Rolling out

Migration V113 is expand only (two tables and one column with a default). The old release ignores them; the new release treats a
token issued before the migration as having no checked page, so a page that was open during the roll must be reloaded before it
can call (tokens live five minutes).
