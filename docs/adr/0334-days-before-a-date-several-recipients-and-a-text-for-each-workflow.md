# ADR-0334: Days before a date, several recipients, and a text for each workflow (AP2)

- **Status:** Accepted 2027-01-01. Built in slices D and E.
- **Sprint:** AP2, slice E (and the messages of slice D)
- **Related:** [ADR-0136](0136-workflow-definitions-versions-and-lifecycle.md),
  [ADR-0138](0138-workflow-actions-and-the-shape-of-their-settings.md),
  [ADR-0141](0141-idempotency-exactly-once-and-replay.md), [ADR-0155](0155-the-text-of-notices-and-mails.md),
  [ADR-0327](0327-task-management-values-the-platform-writes-buttons-and-the-assignment-notice.md)

## Decision

### 1. A new kind of trigger, `DAYS_BEFORE_DATE`

`DAYS_AFTER_DATE` keeps its stored name and meaning. The new kind takes 1 day or more, with the same time, time zone
and selection.

- The dates already covered are remembered as today. A date equal to today or earlier is never sent, also after the
  server was stopped.
- The key that stops a repeat is made of the workflow, the record and the date itself, so one date is reminded once,
  whatever is changed in the workflow. A record moved to a new date is reminded for that date.
- A date moved to tomorrow after today's time has passed gets no reminder.
- A release before this one leaves such a workflow out of the catalogue with a warning (it already does that for a
  trigger it cannot read); nothing else is affected.

### 2. Up to 12 recipients

A `SEND_EMAIL` or `NOTIFY` action may name `recipientFields`, a list of up to 12 user fields. Empty fields are
skipped. All empty ends the step as done with "nobody to tell". A person named twice is told once; a person who is no
longer an active member is skipped. Each mail counts in the organization's hourly limit. An action with the single
`recipientField` behaves as before.

### 3. A subject and text for one workflow

A `SEND_EMAIL` action may hold its own plain-text subject and body, with the checks of ADR-0155 and placeholders
for fields of the record chosen from a list. Every chosen field is an edge of the dependency graph.

- Not offered: long and rich text, and any field that holds more than a short value.
- A value is put in only if **that recipient may read that record and that field**, else a dash. There is no notion of
  "a field everybody may read", because rights are given by each access policy.
- The mail queue keeps identifiers only. The text is made when the mail is sent. Nothing of it is logged or audited.
- Off unless chosen, with a warning in Setup that mail leaves the platform.

This amends ADR-0155 point 3 for this one case: the administrator may choose record values for a workflow's own mail.

### 4. Messages about a scheduled record (slice D)

Generic notice kinds (scheduled, changed, taken off, cancelled) in a new preference category "Schedules". One notice
and one mail for each person and each save, never to the person who saved. The mail says that something was scheduled
and gives the link; with the application setting on (default off) the application adds its lines through a
shared-kernel contract, filled when the mail is sent and only with what the recipient may read.

## Consequences

- Migrations widen the check constraints of trigger kinds (three tables), notice kinds and categories, as `NOT VALID`
  then validated.
- A release before this one cannot read a queued mail of the new kinds (as V116 notes for assignments).

## As built

- The several fields are one setting, `recipientFields`, with the names separated by commas; a setting of an action may
  now be up to 1000 characters.
- `workflow_step.mails` counts the mails of a step that sends several, so the hourly limit counts mails.
- A reminder's execution key is `before:<workflow>:<record>:<date>`.
- The words of a workflow's own mail and the lines of a schedule mail are made at send time through two contracts of the
  shared kernel (`WorkflowMailWords`, `MailDetails`); the record is read as the recipient (`RecordWords`).
- Schedule and Cancel are buttons a module puts on a record (`RecordButtons`,
  `POST /api/v1/objects/{object}/records/{id}/buttons/{key}`). The rows are written first and the audit last, and the
  people are told by the write of the audit.
- The status of a process row is written by the module `auditplan` (Planned, or Scheduled for a row added to a
  scheduled audit) and no longer by the object's file.
- A mail to somebody taken off links to the list of the object, not to the record.

