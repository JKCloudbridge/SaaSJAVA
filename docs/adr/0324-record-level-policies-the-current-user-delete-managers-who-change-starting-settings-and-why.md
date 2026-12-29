# ADR-0324: Record level policies: the current user, delete, managers who change, starting settings and "why"

- **Status:** Accepted 2026-12-29; developed, automated tests written and not yet run, not seen in a browser
- **Date:** 2026-12-29
- **Sprint:** RS1 (a side sprint on top of S17, S17A and S21)
- **Related:** [ADR-0115](0115-the-record-access-model-and-how-it-reaches-a-statement.md), [ADR-0116](0116-defaults-hierarchy-and-sharing-rules.md) (point 2 is changed for policies), [ADR-0117](0117-explicit-sharing-and-who-may-share.md), [ADR-0118](0118-view-all-modify-all-and-one-evaluation.md), [ADR-0125](0125-record-level-security-on-writes-links-and-uniqueness.md), [ADR-0189](0189-who-sees-a-template-the-fixed-private-default-abilities-and-field-rights-of-shipped-policies-the-approvers-edit-and-the-open-task-read.md)

## Context

A criteria sharing rule compares only with fixed values, reaches only a role or a group, and gives at most read and change. A person therefore cannot be given "the records assigned to me" by setup. From this sprint the code and the documents call a sharing rule a **record level policy**. API paths, field names and table names stay.

Unchanged: object and field permissions come first and a record never gives more than they allow; everything only adds; the higher access wins, whatever the order or date of a policy; the statement is the only evaluator.

## Decision

### 1. The current user

A new comparison `IS_CURRENT_USER` (no values), in the manner of `IS_EMPTY`. It is a comparison and not a value, so no typed text can ever be read as it.

- Accepted only in the condition of a record level policy, only on a field that is a link to a user and is not a system field. A list, a saved view, a workflow selection or a report that sends it is refused as today ("choose a comparison from the list").
- `RecordAccessResolver` binds it to the member's own user id, giving an ordinary "equals" condition inside `Admission.Meets`. The data module, the plan and the statement do not change. Lists and reports can bind it the same way later.
- `createdById` is not offered: it has no index, and one more index on the record table is a cost on every write. The owner already covers what a person created and kept.

### 2. Who gets it, and how much

- New target `EVERYONE`: every member who may read the object. No target identifier.
- New policy levels `READ`, `READ_WRITE`, `READ_WRITE_DELETE`, a type of their own. `ShareLevel` (a share of one record) keeps two values, and its table and check are not touched, so a share cannot give delete.

### 3. Five admissions, not three

| Admission | Decides | Made of |
|---|---|---|
| read | see | as today; policies of any level |
| edit | change | as today; policies from read and change; the hierarchy when its level is read and change |
| delete | move to the recycle bin, restore | the owner; policies of the delete level; everyone under Public read and write |
| purge (new) | remove for good | the owner; everyone under Public read and write (what delete is today) |
| manage (new) | change the owner, share by hand | edit, with every `IS_CURRENT_USER` condition taken as **false** |

Modify all still gives everything. purge is inside delete, delete inside edit, edit inside read, manage inside edit. Each admission is evaluated by the statement builder that lists use.

"Taken as false" is exact because a filter has only AND and OR: an AND that holds it gives nothing, an OR drops that branch. So "Assigned to is me **or** Priority is High" still lets the person change the owner of a High record, which they reach without being named.

The object permission is asked first, as today: delete and purge need the delete right from an access policy. Records the platform keeps are still never deleted. A record removed to the bin is purged by the retention job as today, whoever removed it.

### 4. Managers may change

`object_sharing_setting` gets `hierarchy_access` (`READ`, `READ_WRITE`; default `READ`, so existing rows do not change). With `READ_WRITE` the records owned below a member join their edit and manage admissions. Never delete or purge. The people below are then looked up under Public read only too. A request that does not send the level leaves it as it is.

The hierarchy follows **owners** only. A manager of the person named by a policy gets nothing (left for Part 2).

### 5. Starting settings of a shipped object

An object file may declare `startingSharing`: a default and record level policies for `EVERYONE`. It differs from `sharingDefault`, which stays "fixed".

- No setting row: the declared default applies (not Public read and write).
- A declared policy applies while **no row, live or removed**, carries its key (`sharing_rule.starting_key`). Opening the policies in Setup writes the missing ones as ordinary rows. Removing one leaves the removed row, so it does not come back.
- Nothing is written while records are read, so no organization has a moment without its starting protection.
- Every declaration is checked when the application starts.

### 6. Why can this person see it?

The resolver is restructured to build each admission from **labelled parts** (owner, hierarchy, each policy, shares). A decision is the union of the parts; an explanation is the same parts, each tested against the one record with `RecordMatcher`. There is no second interpretation that could disagree. Object permission, default, View all and Modify all are reported before the parts. The person asked about is sent in the body of a `POST` (`/api/v1/objects/{object}/records/{id}/access-explanation`), never in an address. It answers only a caller who may manage sharing and can read the record. Open approval tasks are not listed: they show content and give no access (ADR-0189).

### 7. A policy keeps its field and the field's index

A field a policy names cannot be removed (as today) and, new, cannot lose its index, live or through a change set. The Setup field form gets an **Indexed** box (it had none, and dropped the flag, with the external identifier and searchable marks, on every save); the list of field types says which types can be indexed (`allowsIndexed`).

## Older release after a rollback

| New data | What the previous release does |
|---|---|
| target `EVERYONE` | reaches nobody |
| level `READ_WRITE_DELETE` | reads it as Read |
| `IS_CURRENT_USER` | refuses the condition: the policy gives nothing |
| `hierarchy_access` | ignores it: managers read only |
| `starting_key` | ignores it: the rows are ordinary rules |

Every case gives the same or less, never more. The migration only adds and widens checks. This was checked by reading the previous release's code, not by running it against new rows.

## Alternatives rejected

- **A marker among the values** (a special text or object): a value is what a person types; a marker there invites collision.
- **A new property on the filter node:** the previous release would silently drop it while reading stored JSON.
- **A rule in Java for "assigned to me":** a second evaluator (ADR-0115).
- **Copying starting settings into each organization when it is made:** misses existing organizations and objects gained later with a plan feature.

## Consequences

- ADR-0116 point 2 is changed: a record level policy may give delete. A share and the hierarchy still never do.
- One response field, `targetId`, becomes optional (absent for `EVERYONE`).
- A policy on a fixed Private object is still accepted and applied, as before this sprint (tried on 2026-12-29 with an owner policy on the template object: a member outside then listed and read the template). It is kept: a policy only adds, and an administrator who writes one means it. The Sharing tab says so for such an object. With "everyone" one policy can open every record of the object to all who may read it.
- A "current user" condition is one more OR branch in the statement of a list. It has not been measured on a large object yet.
- There is no separate right to give a record to another owner: whoever may change a record for a reason other than being named in it may also change its owner and share it.
