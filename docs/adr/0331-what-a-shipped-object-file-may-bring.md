# ADR-0331: What a shipped object's file may bring

- **Status:** Accepted 2027-01-01. Built (slices A, B and D)
- **Sprint:** AP1, slices A, B and D
- **Related:** [ADR-0064](0064-record-types.md), [ADR-0181](0181-the-solution-framework.md),
  [ADR-0324](0324-record-level-policies-the-current-user-delete-managers-who-change-starting-settings-and-why.md),
  [ADR-0327](0327-task-management-values-the-platform-writes-buttons-and-the-assignment-notice.md),
  [ADR-0328](0328-the-current-user-and-today-in-lists-and-views-that-come-with-an-object.md)

## Context

The objects of a new application need more than an object file can say today. What any object could use goes into the
file; what only one application does goes into its module's write rule (here `app.platform.auditplan`).

## Decision

### 1. Keys of an object file

| Key | Meaning |
|---|---|
| `platformWritten` on a picklist or a link to another record | As for other types: not required, no default. A member, an import, the public API and a connected application are refused; a workflow, a before-save automation, an approval outcome and a mapping cannot be set up to write it. Only platform code does. |
| `valuesFrom: Object.field` on a picklist | The list the organization sees on that other picklist, switched-off values included, so that an old record stays readable. Nothing is stored twice. |
| `recordTypes` | Starting record types: key, label, active, default, allowed picklist values. |
| `newBox` | New starts with choices: the record type, then the named picklist. |
| `sections`, `offForm` | Named sections of the generated layout, and fields it leaves out. A layout an organization designs wins. |
| `platformValues` with `writes: VALUE` | A fixed value written when the record is made. |
| `ownerFollowsParent` on a master-detail | The child belongs to the parent's owner, also after the owner changes. |
| `deleteOnlyWhile` | The record may be deleted only while a field has one of the values; the refusal has the file's words. |
| `titleFields` | An auto-number may be named, and then names the record (an NCR has no short text). |
| `linkedFrom`, `listViews`, `startingSharing` | Unchanged. |

### 2. Starting record types

Written once, then the organization's own, as `startingSharing` does: `record_type.starting_key`. A starting type
applies while no row, live or removed, carries its key. Nothing is written while types are read: the first time an
administrator adds, changes or removes a record type of the object, the missing rows are written first. A removed one
stays removed. An administrator can rename, switch off or add one.

### 3. The New box

The server puts the choices in `ObjectForm` (additive). The browser lists nothing itself. A step with one choice is
skipped. Clone keeps the type and shows no box. Objects that do not ask for the box are unchanged.

### 4. Lists

One addition to ADR-0328, for lists and saved views only: `IS_THIS_MONTH` on a date. `IS_CURRENT_USER` on the owner
already worked.

### 5. Seams of a write rule

`RecordWriteRule` gains, each with a default that changes nothing:

- the values a new record starts with where the caller gave none (fields people write, such as a process's auditor);
- the fields required for this record type (the form marks them, the pipeline refuses them missing; slice B);
- the record type locked after a state;
- a call when a record is removed, restored or changes owner, in the same transaction.

The pipeline stays the only way a record is written.

## Alternatives rejected

- **Marking the people fields required in the file:** a record type that does not offer them could never be valid
  (ADR-0064), and other types must allow them empty.
- **Copying record types into every organization when it is made:** misses existing organizations.
- **A new copy of each list for each object:** two lists of plants would drift apart.

## Consequences

- One migration for `record_type.starting_key` (expand only).
- The standard metadata baseline and `docs/metadata-guide.md` change.
- A value the platform copies may be a picklist value that has since been switched off; a write rule's contribution is
  accepted as a value of the field.
- A record removed on its own and brought back after the copied value changed above it keeps the old value until it is
  next saved.
