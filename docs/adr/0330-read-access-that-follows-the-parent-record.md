# ADR-0330: Read access that follows the parent record

- **Status:** Accepted 2027-01-01. Built: the platform-made shares (slice B, V117) and read access that follows the
  parent (slice C)
- **Sprint:** AP1, slices B and C
- **Related:** [ADR-0115](0115-the-record-access-model-and-how-it-reaches-a-statement.md),
  [ADR-0118](0118-view-all-modify-all-and-one-evaluation.md),
  [ADR-0125](0125-record-level-security-on-writes-links-and-uniqueness.md),
  [ADR-0324](0324-record-level-policies-the-current-user-delete-managers-who-change-starting-settings-and-why.md),
  [ADR-0106](0106-record-links-and-delete-behaviours.md)

## Context

A record that belongs to another (a row, a report, a monthly check) is usually read by whoever may read the record it
belongs to. Today nothing passes from a parent to its children. Each child would need a copy of every person of the
parent, and every copy can go stale.

## Decision

### 1. Declared on a master-detail field of a shipped object

```yaml
- apiName: auditId
  type: MASTER_DETAIL
  settings: { targetObject: Audit }
  readFollowsParent:
    when: { op: NE, field: status, values: [Draft] }   # optional, on the child
```

- Only in an object file. Setting it in Setup is not built.
- At most one such field on an object. At most two levels (grandchild, child, parent). No circles. All checked when the
  application starts.

### 2. What it gives

**Read only.** Never change, delete, removal for good, share or change of owner.

A member reaches a child through its parent when all of these hold:

- they may read the child object (an access policy), and field rights are unchanged;
- they may read the parent record, by any reason at all (owner, policy, share, hierarchy, View all, its own parent),
  which includes the object right on the parent;
- the parent record is not in the recycle bin;
- the condition on the child, if declared, is met.

### 3. One evaluator

The security module resolves the parent's read access with the same function and adds it to the child's reasons as a
new admission ("the parent link points to a record that this admission admits"). The data module turns it into a
condition of the same statement that lists use, through `record_link`, so it needs no indexed slot. When the parent
admits everything the condition on the child alone is used; when it admits nothing the reason gives nothing.

Lists, search, single read, lookups, related lists, reports, exports, files and webhooks ask this evaluator, so they
follow without code of their own. Each is proved by a test.

"Why does this person see it?" gets a new reason, naming the parent object and never the parent record.

### 4. People named only on a child

Somebody named on a process row but not on the parent gets a **read share on the parent** made by the platform.

- `record_share.made_by_rule` (V117) says a rule keeps the share. A share made or changed by hand clears it. The
  platform removes only a share that still carries the mark. One rule keeps the shares of a record.
- A transaction lock on the parent record is taken before deciding whether any live child still names the person, so two
  saves at once neither double nor lose a share.
- The share is given up when the person's last row changes, is deleted, or goes to the bin, and recomputed on restore
  and when the parent changes owner. The owner of the parent never needs one.

## Alternatives rejected

- **Copy the parent's people onto every child:** large writes on every change, and stale copies are a security fault.
- **Shares on every child:** the same, with millions of rows.
- **A rule in Java:** a second evaluator (ADR-0115).
- **A join on an indexed slot:** costs one of four link slots on every child object.

## Consequences

- A person who reads a parent can also *link* a new child to it (ADR-0125 asks only read of a link target). An object
  whose children not everybody may add needs a rule of its own. For the audit plan see the module's write rule.
- Managers above the parent's owner read the children too, through the parent.
- A list on a child carries one more branch. Measured on 200,000 parents and 2,000,000 children before acceptance; more
  than twice the earlier time stops the work.
- The objects that declare it are new with it, so an earlier release has none of them; it ignores the share mark:
  less access, never more.
- The condition hides a child from the parent's readers, not from the child's own reasons: its owner and the owner's
  managers read it as every record.
