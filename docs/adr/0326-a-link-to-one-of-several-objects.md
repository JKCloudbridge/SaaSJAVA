# ADR-0326: A link to one of several objects

- **Status:** Accepted 2026-12-29; developed in slice A, tested 2026-12-30, not seen in a browser
- **Date:** 2026-12-29
- **Sprint:** TM1, slice A
- **Related:** ADR-0113 (the query engine and the index policy), ADR-0125 (record level security on links), ADR-0181 and
  ADR-0225 (shipped applications), ADR-0064 to ADR-0067 (change sets and releases)

## Context

A link field points to one object (`ReferenceConfiguration.targetObject`). A task must say what it is about: an account, an
opportunity, a case, a template or a fill-in, and objects the organization adds later. `record_link` already stores the
target object on each row. An object has four indexed link slots.

## Decision

### A setting of the lookup, not a new field type

The stored type stays `LOOKUP`. The configuration keeps `targetObject` (the first object) and gains `targetObjects` (all of
them, only when there are two or more).

A new type was refused: a release that does not know a stored type refuses the whole organization's definitions, so one
such field would make a rollback take every screen down. An older release ignores an unknown configuration key.

- Lookup only: not master-detail, not unique, never a link to a user.
- Objects may be added, never removed (as today the one target may not change).
- In Java `targetObject()` is replaced by `targets()`, so that every reader stops compiling until it has been looked at.

### The value and who decides the object

The value stays one record id. Record ids are unique across objects, so the platform reads the object of an id from the
record store; the browser never sends it. `record_link.target_object` holds the object of that value. The link index of
the field is filled by the ordinary backfill.

A target the organization does not have (its plan feature is off) stays in the stored field. It is left out of what the
organization is shown about the field, is never offered and is refused on write. A change of the field keeps it. Stored
values stay.

### Who may link, and what others learn

Exactly as ADR-0125. A link is set only to a record the person can read; every other id (unknown, unreadable, wrong
object) gives the same refusal. A value that does not change is not checked again, so somebody who cannot see the linked
record can still save the rest. Labels, object name and address are answered only for readable records; for the others
nothing is answered, not even the object.

### Names and addresses

- An object file may name `titleFields` (contact: first and last name; fill-in: name, plant, month). Links and pickers
  show them; the header of a record's own page is unchanged. A part the reader may not read is left out.
- The picker looks for every typed word (at most four) in any part, also in small letters, capitals and with a first
  capital, because the record store compares text exactly. A name with a capital inside is found only as written. An
  object with searchable fields is searched as before.
- The address comes from the existing `NoticeDestination` seam, so a template, fill-in or change request opens its own
  screen and every other record the record page.
- A new colour role `--color-link` (light and dark) for every link value. A link to a user stays text.

### Filters without a slot

A filter "equals" or "is one of" on an unindexed link field is answered from `record_link` and counts as indexed. So
Related to and Contact take no slot, a task uses two of the four (Assigned to, Assigned by), and two stay free. This is
done only for a link to several objects, and not while its link index is still being filled.

### Who declares that a task may point to a template or a fill-in

Not built in slice A; it comes with the Task object (slice B). The words of one application may not appear in generic
files (`SolutionBoundaryTest`), so the Task file will list Account, Opportunity and Case, and each template and fill-in
object file will declare itself (`linkedFrom: [Task.relatedToId]`). There are two of each, so the picker shows the
application's name beside an object whose label appears twice. Change requests are not offered. Slice B also has to add
the way an administrator adds objects to a field that the platform ships.

### The list on the linked record

The platform's own record page lists, under Related Records, the objects that point to the record, a multi-object link
included; the record page builder offers the same part. A page an administrator designed is not changed.

## Every place that reads the target

| Place | With several objects |
|---|---|
| Write pipeline | finds the object of each id and checks it against that object; one refusal for all |
| Lookup search and labels | search takes the chosen object; labels also answer object and address per readable record |
| Object form | lists the objects this person is offered |
| Record links, link backfill | the row carries the value's object; a backfilled old value is of the first object |
| Record page related lists and relationships | one for each object |
| Removal and restore | the object of the target is read; a restore empties a link whose target is gone |
| Import | a record id works; finding the target by an external identifier is refused in words |
| Public API | the field description also lists the objects (additive) |
| Integration mapping | unchanged: lookups are never written by a mapping |
| Workflows | may set such a link; copying one link field into another needs every object to be accepted there |
| Query and formulas | following the link to read a field of the target is refused in words |
| Reports | unchanged in slice A: a link is grouped by its identifier, as before |
| Sharing settings | not a link to a user, so not offered |
| Change sets, releases, rollback | stored and compared as a list; adding only; a rollback of an addition is refused |

### After a rollback to the previous release (by reading the code, not run)

It sees an ordinary lookup to the first object: it shows no name for a value of another object and accepts only the first
object for a new value. Two risks: restoring a binned task there may empty a link to another object, and saving that
field definition there may drop the extra objects.

## Consequences

One new kind of answer in the query planner. No new table. A filter that lists many thousands of linked tasks is bounded
by the same scan limit as other filters.
