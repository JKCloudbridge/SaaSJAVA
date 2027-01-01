# ADR-0332: Finding a link to a user without an indexed slot

- **Status:** Accepted 2027-01-01, built in slice B
- **Sprint:** AP1, slice B
- **Related:** [ADR-0106](0106-record-links-and-delete-behaviours.md),
  [ADR-0119](0119-record-predicates-in-the-plan-and-the-owner-index.md),
  [ADR-0324](0324-record-level-policies-the-current-user-delete-managers-who-change-starting-settings-and-why.md),
  [ADR-0326](0326-a-link-to-one-of-several-objects.md)

## Context

An object has four indexed link slots. Ten fields that each name a person cannot be indexed, so "one of them is me"
cannot be used in a record level policy or, on a large object, in a list.

## Decision

A filter "equals" or "is one of" on a link to **any user field** without a complete slot is answered from
`record_link`, as links to several kinds of record are since ADR-0326, and counts as indexed. "Is me" is bound to the
member first. It applies to lists, saved views, queries and record level policies, shipped and made by an administrator.

- Only while the field's link index is complete (the ordinary backfill already covers user links); until then the old
  path is used.
- A field with a complete slot keeps using it, so no existing plan changes.
- "Is not me", "is empty" and sorting still need a slot.
- System fields (created by, changed by) are not links and are not covered.

Every user link, and not only those a file names: the pointers are already kept for all of them, and one rule is easier
to explain than a flag.

## Consequences

- An administrator can write a record level policy on any link to a user without flagging it as indexed. Nothing that
  exists gives different records.
- Several such conditions joined by "or" are several lookups of the same index; measured with the ten fields, and
  merged into one lookup if the plan shows it is needed.
- An earlier release answers such a policy by reading the values of the records: the same records, slower (to be checked
  by reading its code).
