# ADR-0329: Reports, dashboards and Home for applications without templates

- **Status:** Accepted; built 2026-12-30 (focused tests passed 2026-12-31)
- **Date:** 2026-12-29
- **Sprint:** TM1, slice E
- **Related:** ADR-0308 to ADR-0318 (report engine, datasets, dashboards, shipped dashboards, Home), ADR-0328

## Context

Every report, dashboard and Home address asks `RecordSets.require(application)`, which answers "not found" for an
application that declares no templates, fill-ins and change requests. No shipped dashboard stands on an ordinary object.

## Decision

- An application without templates gets the object datasets of **its own objects** and the dashboard and Home choice over
  them. Template, approval-request and system datasets stay "not found" for it. No new module edge: the solution module
  answers "which objects does this application have" through a shared-kernel contract (`ApplicationObjects`).
- **Shipped applications only.** An application an administrator made is **not** served. The three tables of saved reports,
  dashboards and Home choices accept an application name of lower-case letters, digits and hyphens (V106, V108, V110), and
  such an application's name ends in `__c`. Serving it needs a migration and its own decision; not built here.
- The report engine stays in the module it is in. Moving it is a later refactoring with no change of behaviour.
- Applications with templates: same datasets, same narrowing, same numbers.
- Three gaps the Task dashboard needed:
  1. a total without a grouping ("how many") is now answered, one row; it was refused (`no_key`);
  2. for an application without templates, a group reads as words: a picklist label, the name of a person or record, and
     "Unknown" for one that cannot be named; never an identifier. Applications with templates answer as before;
  3. "me" and "today" work in report conditions (ADR-0328), and the report builder offers them. This applies to every
     object dataset.
- A shipped dashboard on the Task dataset, the application's Home: open tasks, overdue, my open tasks, by status, by
  person. Every number is counted by the same read rules as the list, so it equals the list of the same filter.
- A Home page with no page of its own draws the chosen or shipped dashboard, and the old overview when there is none.
- People may build their own reports and dashboards on their tasks, or copy the shipped one, with the abilities that
  already govern that. The shipped one is read only.
- A tile does not open a list: tiles cannot do that today and this sprint does not build it.

## Consequences

Numbers differ between two people by what each may read. That is intended. A report on a link groups by the record, so
two people with the same name are two bars with the same words.
