# ADR-0338: The follow-up phase: closing an NCR and an audit, the monthly checks, and Home

Status: accepted (Audit plan part 6). It rests on ADR-0330, ADR-0331, ADR-0337.

## Decisions

### Closed means fixed
A shipped object's file may declare `fixedWhile: { field, values, words, override }`. A record in one of those values is
read only for members (with `override: true`, a person who may override an approval's lock may still correct it) and
for every platform write except a solution's own (a workflow, an approval outcome and an inbound change are refused). It
is decided in the same place as the parts of a record (ADR-0337), so the form and the save agree. Audit (Closed),
NCR (Closed, override) and monthly check (Accepted, override) declare it. The rows, files and fill-ins below a closed
audit are refused by the module's rules and file rules.

### Approving an NCR closes it
The approval hook refuses an approval while "effective" says Not effective, and closes the NCR in the transaction of the
last approval. It also notes the number of monthly checks in force at that moment on the NCR, so a later change of the
setting counts only for NCRs closed afterwards.

### Closing an audit
A button of the lead auditor and the plan creator. It refuses with the whole list, then sends the plan and summary
forms as they are, without review and in the name of who filled them, through a shared-kernel contract the fill-in
module implements, and closes the audit in the same transaction. Reopening needs the override and a reason.

### The job of the monthly checks
No new timer: the recycle-bin clean-up, which already visits every organization in its own context, also runs the
record upkeep that modules register (`RecordUpkeep`). For each closed NCR with checks left, it holds the NCR's row,
reads the checks it has and makes the missing months up to the current one. The held row serialises two servers, and
the existing months make a repeat harmless, so a month is never made twice and a stopped server catches up. A unique
key on the record store was not used: it would need the object's uniqueness to be built for each organization first,
and the row lock already gives the same guarantee. Days and months are those of the deployment's time zone (ADR-0328);
the platform has no time zone for each organization.

### Home
A shipped dashboard on the application's own objects. The filters plant, period, kind, standard and status apply to the
records that have such a field; the platform copies the period and the kind onto the records that need them. A number of
an object report opens the list of the same filter, which the server returns with the answer.

## Consequences
A release that adds `fixedWhile` to another object freezes it the same way. An organization that switches the feature off
stops the job, because the object is then not in its catalogue.
