# ADR-0333: A fill-in tab of a record, and a link that offers only some records (AP2)

- **Status:** Accepted 2027-01-01. Built in slices A to C; tests written, not yet run.
- **Sprint:** AP2, slices A, B and C
- **Related:** [ADR-0186](0186-the-sheets-module-versions-the-owner-seam-and-the-request-size.md),
  [ADR-0192](0192-fill-ins-the-header-record-the-cell-table-and-review-by-the-approval-engine.md),
  [ADR-0261](0261-the-score-of-a-fill-in-the-limit-in-application-settings-the-action-plan-and-top-management-last.md),
  [ADR-0330](0330-read-access-that-follows-the-parent-record.md),
  [ADR-0331](0331-what-a-shipped-object-file-may-bring.md)

## Context

A record (an audit) needs a form from Document Management filled in inside it. The forms differ, so they can never be
fixed fields. The same need comes back for the check sheet (AP3), the summary (AP5) and the customer audit (CA2).

A fill-in today is started from a document, needs access to that document, and only its creator may type in it. It has
no field for the record it was started in, and the audit plan's decision 3 says it gets none.

## Decision

### 1. Declared in the object's file

```yaml
fillTabs:
  - key: plan
    label: Audit plan
    template: planTemplateId      # the link to the document, chosen by a person
    fill: planFillId              # the link only the platform writes
    filledBy: ownerId             # who may start it
    readers:
      fields: [auditor1Id, auditee1Id, observer1Id]        # and the others
      children: [{ object: AuditProcess, fields: [auditorId, auditeeId] }]
    plant: plant
    period: startDate             # its month
    submit: { whenStatus: [Closed] }                       # or: byPerson
    closedWhen: [Closed, Cancelled]
```

`metadata` reads and checks it; `data` knows only that a tab exists, its key and what it locks; the cluster
`inspection` does the work. The two meet in the shared kernel. No generic module names an audit.

### 2. Starting

One transaction, as the platform, on the pattern of the Action plan:

1. Hold the record's row. Two people pressing Start therefore make one fill-in: the second sees it.
2. Check: the link is empty, the record is not closed, the caller is the one `filledBy` names and may fill in, the
   form passes section 7 for the record's plant, and the record has a plant and a start date.
3. Make the header with the record's application, plant and month, named "<form>, IA-0001". No monthly claim.
4. Start the fill-in on the Revision in use (pinned by the database for good).
5. Write the link on the record through the write pipeline, and share the header for reading with the readers.

The reverse question ("which record does this fill-in belong to?") is answered from `record_link`, which the write
pipeline already keeps for every link. **No new table.**

Because the application is set, an approval process whose entry criteria ask for an empty application or another
application does not fit. A process with no entry criteria on the fill-in object would still fit; the manual steps say
to add them, and a test proves both cases.

### 3. While the fill-in exists

- The `template` link is locked, and so is the record's `plant` once any of its forms was started (the fill-in
  carries the plant and can never change it). Before that both are free.
- Readers follow the people: after every save of the record or of its rows, the cluster keeps the platform-made read
  shares of the header equal to the named people (`RecordShares.keepReaders`). A share made by hand is not touched.
- Taking off a person who still holds an open draft is refused: hand the draft over first.
- A record in a `closedWhen` status closes its fill-ins for typing and for files. The module `sheets` asks this
  through a shared-kernel question, as it asks about record locks.

### 4. Who types, and handing over

`sheet_fill` gets a column `filler_id`, empty meaning the creator, changeable only while the fill-in is a draft or
returned (the database holds that). Every place that asks "is this the filler?" reads it: saving, submitting,
refreshing, files, lists and notices. Handing over also passes the header record to the new person, so their right to
change it and the "filled by" name in lists follow. The owner of the record (the plan creator) hands over, to a person
of the audit who may fill in. Audited by identifiers.

### 5. Endpoints (cluster `inspection`)

Under `/api/v1/records/{object}/{recordId}/fill-tabs/{tab}`: read (what the tab shows and why), `start`, `hand-over`;
and "which record does this fill-in belong to", answered only to a caller who may read that record. The read also
names the application and objects the fill-in screens must ask with, so a person without Document Management in their
menu can still use the tab.

### 6. The screen

The record page gets the part `FILL` (one tab key), placed by default in the declared order of tabs and placeable by
an administrator. The open tab is in the address. The tab reuses the fill-in screen (sheet, autosave, view, print,
files, attachments) without leaving the record; unsaved cells warn before the tab is left. A notice about such a
fill-in opens the record on that tab.

### 7. A link that offers only some records

A link field of an object file may say `offers: { rule: published-forms, by: plant }`. The rule is a bean behind a
shared-kernel contract: given the value of `by` and some candidate identifiers it answers which are admitted.
`published-forms` admits a document published to that plant (location), with a Revision in use, not retired and not
view only. Reading rights stay the lookup's own rule. The picker and the save use the same question, and a refused
identifier gets the words of an unknown one. `LookupService` learns nothing about audits or plants.

### 8. Rows kept on a record, and the View page (slice C)

A master-detail child may say `rowEditing` (its link, an order number, columns, words). Its related list on the record
above is then changed in place: a popup with the ordinary form, move up and down, remove. The module that owns the
object may add buttons and warnings behind the contract `RecordListSupport` (`.../records/{id}/lists/{rows}`); a
button writes its rows as the caller. An object may say `printView`: its record page offers View, every readable field
of the form and the rows on one page, with Print.

## Consequences

- A rollback to the release before: `filler_id` is ignored, so after a hand-over the creator types again.
- Fill-ins started in an audit appear in Document Management's fill-in lists, reports and counts, like the Action
  plan does.
- The list of several fill-ins inside a tab (one per process) is built with the check sheets in AP3.

## Note, AP3 (2027-01-01): one fill-in for each record below the record

The check sheets of an audit are one fill-in for each process row, shown on one tab of the audit.

- **Declared** on the same list: a tab with `rows: { object, link, order, number, title, date, except, handOverTo }`
  takes `template`, `fill` and `filledBy` from the rows' object. The people who read, the plant, the month and the
  status stay those of the record. `openIn` lists the statuses in which a fill-in may be started.
- **Lines.** The tab shows every line, also those not started. The server names the line a person who asked for none is
  taken to (their own first line that is not done). The open line is in the address (`&row=`).
- **Who starts** is the person the row names. They need no access to the document: the record's owner chose it among
  those published to the plant.
- **Once started** the row's document and the record's plant are fixed, the row cannot be removed, and a person no
  longer changes who fills it in. The owner of the record hands the draft over, and the platform then writes the new
  person on the row, so the row always says who fills it in.
- **Retiring a document** (or the Revision a fill-in was made on) no longer stops a fill-in that was started in a
  record: it can still be saved and sent, so that a record's work is never left half way. Nothing new can be started
  from a retired document. A new Revision changes no started fill-in, as before.
- **Submit.** A tab says `submitByPerson`. Where it does not (the audit plan), a person's Submit is refused and the
  screen offers none; before this note the screen offered it.
- **Progress.** `rows.progress: { field, started, done }` names the field of the row the platform moves: started when
  the fill-in is made, done when it is sent, back to started when it comes back. It follows the fill-in's status.
- **Audit only** (module `auditplan`): the first started row makes a scheduled audit In progress; when every process
  with a check sheet is done the lead auditor is told once (notice `RECORD_WORK_DONE`, V121); a scheduled audit with
  no check sheet gets **Start audit** for the lead auditor.
- **Mail links.** The application may name the page a recipient lands on (`MailDetails.page`): the schedule mail and a
  workflow's reminder open the audit on the Check sheet tab.
- **One migration:** V121 (a notice kind). No new table.
