# ADR-0327: Task management: values the platform writes, buttons on a record, and the assignment notice

- **Status:** Slice B built 2026-12-29 (tested 2026-12-30, not seen in a browser); the notice (slice D) built 2026-12-30, focused tests passed
- **Date:** 2026-12-29
- **Sprint:** TM1, slices B and D
- **Related:** ADR-0154 to ADR-0156 (notices), ADR-0181 (shipped applications), ADR-0183 and ADR-0198 (values the platform
  writes), ADR-0321 (proposal: stamps declared in a file), ADR-0324 (record level policies), ADR-0326

## Context

A shipped application Task management (one object, Task; tabs Home and Task) needs two values only the platform writes
(Assigned by, Completed on), one button that changes a record, buttons that follow the record, and a notice.

## Decision

### The application and the object

- Solution `task-management`, plan feature `task-management` (one row added by a migration, in no plan by default).
- Access policies *Task user* (create, read, change, delete) and *Task manager* (also View all).
- Sharing starts Private with two policies: Assigned to is the current user gives read and change; Assigned by is the
  current user gives read. Owner and hierarchy are as for every object.
- **Task accepts an organization's own fields.** It is the first shipped object to do so (all others refuse); the metadata
  guide changes with it. Fields added by the organization share the object's indexed slots.
- Status is required and starts at Not started, so that "not completed" never misses an empty value.
- Subject is searchable: the object file gains the key `searchable`. No backfill, the object is new.
- Assigned to starts as the person creating the task; system writes leave it empty.

### Values the platform writes, declared in the object file

`platformValues` in an object file, run by one generic write rule inside the write pipeline (the only way a record is
written). No code that names Task.

| Value | Written when | Value |
|---|---|---|
| Assigned by | Assigned to changes | the member who saves; empty when Assigned to is emptied |
| Completed on | status becomes Completed | today; emptied when the status leaves Completed |

A member saving on screen, in bulk, by import or through a connected application (which acts as its member) is that
member. A workflow, an approval or another platform write leaves Assigned by empty. A person cannot send either value:
a platform-written field is not editable, and a sent one is refused.

Needed: `platformWritten` for a user link and a date (today only text, decimal, yes/no), and the write rule is told who is
saving. This is a narrow piece of the ADR-0321 proposal, not all of it.

### Buttons follow the record, for every object

- Edit is offered when `RecordPermission.may(EDIT)` and no lock stops the person; Delete when `may(DELETE)`; Share as
  today; the file buttons when the server says so (new field `mayChangeFiles`). Rights do not change.
- A declared record action (`recordActions` in an object file): a label, the values it sets and the condition that offers
  it. Mark complete sets Status to Completed and is offered when the person may edit and the status is not Completed or
  Cancelled. The browser sends an ordinary save with the record's version. It is offered on a designed page too.

This is not custom buttons: an organization cannot declare one.

### The page

No layout mechanism for shipped objects: the generated layout is used. Corrected while building: the built-in `description`
field can never be written by a person, so Task has its own field `taskDescription`, labelled Description. A generated layout
leaves a built-in field out when an own field carries the same label, so it does not stand there twice and empty.

### The notice

- Two kinds, one category a person can switch off (**Assignments**, in the application and by mail): `RECORD_ASSIGNED`
  (names the record, no facts) and `RECORDS_ASSIGNED` (one for a whole job, its only fact the object's API name). Migration
  V116 widens the two database checks.
- The words are the platform's own, name the object only and cannot be rewritten by an administrator.
- Declared in the object file (`notifyOnAssign`), so it is not code for Task. A field an administrator adds never notifies.
- Sent after the record is stored, in the transaction of the save, when the field's value changes to somebody else than
  the person saving. The key is the record and its version, so one change tells once; assigning back later is a new
  assignment and tells again.
- **Changed from the draft:** a change the platform makes (a workflow) notifies too. The person has a task either way, and
  there is no "yourself" to leave out.
- **Import and bulk change:** one notice per person for the job, which opens the list. The key is the job, so an import
  resumed on another instance cannot tell a person twice in the application (a mail could repeat in that one case, for a
  person who switched the in-app notice off). A dry run and a rolled back call tell nobody.
- A connected application that saves tasks one at a time tells once per task; its bulk call tells once per person.
- A person who cannot open the record gets "not found" from the link. The notice grants nothing.

## Consequences

Edit and Delete disappear for people who could never use them, on every object. An earlier release shows a stored notice
of the new kinds as "A notice" and ignores a stored switch of the category (read in the code, not tried). It cannot
send a waiting mail of the new kinds: let the mail queue empty before going back.
