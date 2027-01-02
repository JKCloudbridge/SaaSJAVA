# Audit plan (key `audit-management`)

Plan an audit, carry it out, report what was found and follow every non-conformity until it is closed. Decisions:
[ADR-0330](../adr/0330-read-access-that-follows-the-parent-record.md),
[ADR-0331](../adr/0331-what-a-shipped-object-file-may-bring.md),
[ADR-0332](../adr/0332-finding-a-link-to-a-user-without-an-indexed-slot.md),
[ADR-0333](../adr/0333-a-fill-in-tab-of-a-record-and-a-link-that-is-narrowed.md),
[ADR-0334](../adr/0334-days-before-a-date-several-recipients-and-a-text-for-each-workflow.md). It replaces the placeholder of
[ADR-0225](../adr/0225-the-order-of-applications-and-objects-and-policies-shared-between-solutions.md). The key, the plan
feature and the application's API name stay `audit-management`; the words people read say "Audit plan".

- **Plan feature:** `audit-management`, in no plan by default. Taking it away hides the application and its records;
  nothing is deleted.
- **Tabs:** Home (empty until the dashboard), Audits, NCRs, Monthly checks, Process list.
- **Files:** `platform-app/src/main/resources/solutions/audit-management/`: `solution.yml` (application and access
  policies) and `objects/*.yml`. Rules only an audit has: module `app.platform.auditplan`.

## Objects

| Object | What it is | Owner |
|---|---|---|
| `Audit` | One audit | The plan creator |
| `AuditProcess` | One process of an audit (a list on the audit, no tab) | The audit's owner, also after it changes |
| `NonConformity` ("NCR") | One non-conformity with answer and verification | The auditor who creates it |
| `MonthlyCheck` | One month's check of a closed NCR, made by the platform | Set by the platform |
| `AuditProcessEntry` ("Process list") | The processes an organization audits | Who adds it; everyone reads |

Plant and department are the lists of Department groups, so an audit and a publication mean the same places. The
fields are listed in [standard-objects.md](../standard-objects.md).

## Rules

- An audit is removed only while it is Draft, together with its processes.
- Only somebody who may change an audit adds a process to it. Only an auditor of the audit (Auditor 1 to 4, or the
  auditor of one of its processes) creates an NCR for it.
- A process starts with the audit's first auditor and auditee; an NCR starts with its process's auditee and today.
- First party needs Auditor 1 and Auditee 1. Nobody is named twice among the auditors, the auditees or the observers;
  somebody may be both in one audit, never on one process. The people of a closed audit are fixed.
- The ten people of an audit read it through the sharing policy "Named in the audit". Somebody named only on a process
  gets a read share of the audit, which goes with their last process; a share made by hand stays.
- The platform copies the plant to processes, NCRs and monthly checks, the department to NCRs, and the auditee and
  plan creator to monthly checks, also when the record above changes.
- The access policies (Audit planner, Auditor, Auditee, Audit viewer) say what a person may do; which records they
  reach comes from sharing.

## Who sees what

- Whoever may read an audit reads its processes and its NCRs; whoever may read an NCR reads its monthly checks
  (`readFollowsParent`, ADR-0330). Reading only: it never lets anyone change, delete or share.
- An NCR that is still Draft is not reached through its audit. Its auditor sees it; so do its owner and the owner's
  managers, as for every record.
- The auditor of an NCR reads and changes it; its auditee does once it is sent. The auditee of a monthly check reads
  and changes it. These are record level policies an administrator can change. That reading follows the audit is part
  of the objects and cannot be changed in Setup.

## Party and kind

- The record types First party (default), Second party and Third party come with the object; the last two start
  inactive. Each allows its own kinds. An administrator renames, switches on or removes them in Object settings.
- New asks for the party and then the kind in a box. A step with one choice is skipped.
- Party and kind are fixed once the audit is no longer Draft. A change of party keeps the kind the audit has.

## Planning an audit (ADR-0333, ADR-0334)

- **Audit plan** tab: the chosen form, filled in inside the audit by the plan creator, who can hand a draft over. The
  people of the audit read it. Only a form in use, not view only and published to the audit's plant can be chosen.
- **Process list** on the Details tab: add, change, move and remove rows, or fill it from the usual processes.
- **View** shows the whole audit on one page with **Print**.
- **Schedule** (plan creator, Draft) needs a start date, the plant, Auditor 1, Auditee 1, a started plan form and at
  least one process with date, auditor and auditee. Everything missing is said at once. Everyone named gets one notice
  and one email at the address of their account.
- **After scheduling**, a person added or taken off is told once, and a new day or time of a process tells its two
  people. Nothing else sends.
- **Cancel audit** asks for a reason, cancels the audit and its processes, closes the forms and tells everyone once
  (nobody for a draft). An audit whose form was started is cancelled, never deleted.
- **Application setting** "Show audit details in emails" (off): IA No., plant, standard, start date, opening meeting
  and the person's own processes, as far as they may read them.

## Carrying out an audit (AP3, ADR-0333)

- **Check sheet** tab: one line for each process, also those not started, with process, check sheet, auditor, date and
  state (Not started, In progress, Done). A line opens in the tab, with Back to the list. An auditor lands on their own
  first process that is not done; everybody else lands on the list. The open line is in the address.
- **Start:** the auditor of the process, once the audit is Scheduled, also before the date of the process. Access to the
  document in Document Management is not needed. A process with no check sheet says that the plan creator can choose one.
- **Who reads:** everyone named on the audit and its processes, and the plan creator. Only the auditor types.
- **After the start** the check sheet and the plant are fixed, the process cannot be removed, and the plan creator hands
  the draft to another auditor on the tab. A retired check sheet can still be finished; a new Revision changes nothing.
- **Status:** the first start makes the audit In progress; Submit makes the process Done. With no check sheet anywhere the
  lead auditor presses **Start audit**. When all are done the tab says so and the lead auditor is told; the audit does
  not move further by itself.
- **Submit** asks once, refuses an incomplete sheet and moves to the first missing cell. Afterwards only a person who may
  override can correct it; each correction is counted and audited.
- The schedule mail and the reminder open the audit on this tab.

## The reminder

A reminder is a workflow an administrator makes (trigger `DAYS_BEFORE_DATE`, several recipient fields): no application
can bring one.

## What is not built yet

The summary tab, the NCR buttons, closing an audit and the dashboard. A person's name is plain text:
there is no page for one user to link to.
