# ADR-0337: Parts of a record belong to people, and what the report phase of an audit adds

Status: accepted (built with Audit plan part 5). It rests on ADR-0330, ADR-0331, ADR-0333 to ADR-0335.

## Context

An audit report phase has two rules that field permissions cannot express: the auditee never changes the finding of a
non-conformity report, and the auditor never changes the answer. The same person is auditor in one audit and auditee in
the next, so the right follows from the record and not from the access policy.

## Decision

### Parts of a record

A shipped object's file may declare **parts**: a list of fields, the link to a user that owns them, and the values of a
status field during which they may be written.

- The write pipeline applies it after the before-save stage, on everything the write changes: the screen, bulk change,
  import, the public API, connected applications, custom page scripts and the approver's change of an open field. A save
  that touches one field of another part is refused as a whole, in words that name the field.
- It only takes away. The object, field and record rights are asked as before.
- A person who holds `approvals.override-lock` may write any part. The audit record of the change says who did.
- The platform's own writes of a solution's module (and of an approval hook) are not judged; every other platform write
  (a workflow action, the outcome of an approval, an inbound change) is refused for a field of a part.
- The form the server describes marks a closed field read only, so the screen decides nothing.

### Buttons that ask for a value, and new records from a record

- A record button may ask for one value of a field of the record beside the reason (a new date, another person).
- A module may offer "New ..." on a related list of a record and on a line of a fill-in tab, with the values the new
  record starts with. The server offers it and the write rules refuse by the same check.

### The summary of an audit

- It is a fill-in tab (ADR-0333) started by the lead auditor, never submitted and never approved. A tab whose filler is
  a link of the record lets only that person type; when the link changes, the record's owner hands the draft over.
- A tab may declare a list of records above the form and a **tally**: the number of records not in some status compared
  with the number a cell label of the form holds. A difference is a warning, never a refusal.

### Submit by the record's own button

An approval hook may say that the record page offers no Submit of its own; the module's button then starts the
review through `ApprovalStarter`, and the hook's `onSubmit` holds both the button and the approval endpoint to who may
submit.

## Consequences

- Objects that declare no parts behave as before.
- A person who may override the lock can still correct a finding; the audit trail shows it.
- The verification is written through the step's open fields (AP4). Until part 6 closes the NCR, an approved NCR stays
  Answered and its auditor can still correct the verification.
