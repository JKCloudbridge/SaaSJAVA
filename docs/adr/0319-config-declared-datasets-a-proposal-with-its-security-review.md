# ADR-0319: Datasets declared in a solution file instead of in code (proposal, with its security review)

- **Status:** Proposed. Nothing is built. It needs the owner's approval of the phases below, and its security review (section "Security review") is part of the decision, not a later step.
- **Date:** 2026-12-25
- **Track:** Functional track, sheet engine and reporting, follow-up to R4. Not a numbered sprint.
- **Related:** [ADR-0318](0318-shipped-dashboards-system-datasets-and-the-proof-that-the-numbers-equal-r4.md) (system datasets are code today; this is the step that makes the next one data), [ADR-0312](0312-object-datasets-and-the-application-narrowing-r1d.md) and [ADR-0311](0311-totals-and-grouping-in-the-record-store-r1d-slice-a.md) (what a person can already group by configuration), [ADR-0115](0115-record-level-security-is-answered-by-the-statement-sprint-17.md) (one rule of who may see a record).

## Context

The owner wishes to minimize per-table code ("I want to minimize this config things like tables you did for Quality. Any way we can do it via config later?"). Today a table such as "Fill-ins by department" is a Java class (`QualityDataset`, `ManagementDataset`, `BoardTables`) because the source is not something the report engine can group by itself. Seventeen Quality tables, ten plant-comparison tables and seven board tables are code, and each new page of that kind would add more.

What makes a table code, from the tables that exist:

1. **The source is not a record or a label** (the department tables, the history of a template's approvals, the steps of a request): a small reader of its own.
2. **A derivation the grouping lacks**: a rank of the plants, a band (excellent, good, below) from two settings, the change against the earlier month, a share (rejected of all), an average of days between two dates.
3. **A join by name**: a fill-in with its template's name or its department's label.
4. **A list that is not a total** (recent activity).

Only the first is a reason for code that stays: a reader is written once and reviewed once. The other three are a short closed list of derivations, and a list of derivations is data.

## Decision (proposed)

1. **A declared dataset is a file of a solution**, `solutions/<key>/datasets/<name>.json`, carried and handed over like a shipped dashboard (a closed shape, judged when the application starts, present only while the organization has the solution, read only, never a table). It states: a **source**, the **columns** it offers (each a field of the source or one derivation of one), the **measures**, an optional fixed **condition** and the dashboard filters it **accepts** (by name: the period, a location). A shipped report then stands on it (`dataset.kind = SYSTEM`, the table is the declared one) and so does a report a person builds, exactly as in part 4 of R4.
2. **A source is one of a closed list of readers, written in code once and reviewed once.** Every reader answers *facts for the person who asks*, through the module that owns them and its one rule of who may see a record: `RECORDS(object)` (the record store, `Records.query` and `Records.group`), `APPROVALS(object)` (`ApprovalFacts`), `TEMPLATE_EVENTS` (the history of a template's versions, `SheetLifecycle`), `DEPARTMENTS` (`DepartmentAudiences`). A new reader is a new case, a class and a test; a new **table** is a file.
3. **A derivation is one of a closed list**, each a small pure function with its own tests against a reference: `month`, `day`, `year` of a date; `label` (the words of a picklist value); `band` (a number against two settings of the application); `change` (against the earlier period); `share` (one measure over another); `rank`; `days_between` (two dates); `top(n)` of a list. An expression typed in a file is never read: there is **no expression, no SQL, no function name from a file**, only a derivation from the list with its parameters.
4. **Everything the file names is checked when the application starts** against what exists (the object, the fields, the settings, the reader, the derivation, the filters), with unknown properties refused, and every refusal has a stable code and a line in a hostile corpus (as for every closed shape of this platform).
5. **The engine pushes down where it can.** A declaration over `RECORDS` that needs only grouping runs as `Records.group` (indexed, bounded, one statement). A declaration that needs a derivation the store does not have (a rank, a share, a change) folds the rows `Records.query` returned for the person, in memory, bounded by the same `platform.inspection.home.max-scanned` as today, and says "at least" when the bound was reached.
6. **The proof is the parity test that already exists.** `QualityDashboardParityIT` (595 comparisons), `ManagementDashboardParityIT` and `ManagementBoardParityIT` stay and are the acceptance test: each table of each of the three dashboards is re-declared and must give, for the same five kinds of viewer, the same rows as the code gives today. The code of a table is deleted only when its declaration passes, and only after the owner says "delete".

## What stays code, and why (honest list)

- The four readers of decision 2 (they are the places where "who may see this" is decided, so they are not data).
- The arithmetic of a derivation (`band`, `rank`, `change`, `share`): once, tested against a reference, parameterised by the file.
- A table that is a *list* (recent activity) needs a list kind; if the owner does not want it, it stays a table of code.
- Expected result: of the 34 tables, most become files; the board's tracker status (Awaiting, Submitted, Late, Overdue from two stamped days and the platform's day) is the least certain and is the spike's test.

## Security review (what must be true before any of this is built)

| # | Threat | Control (decided now) | How it is proved |
|---|---|---|---|
| 1 | A declaration shows a person records they may not read | A declared dataset has **no access rule of its own**. A reader returns only what the module that owns the data returns for that person; a field the person cannot read does not exist for them in a column, a condition or a derivation (as for every query). | Parity tests per viewer, plus a test per reader that a person who reads nothing gets no rows and a test that a hidden field cannot be named. |
| 2 | Text from a file reaches SQL or is run | None can: a file names a reader, fields and derivations from closed lists; SQL is built only from fixed fragments with parameters (`JsonbQuerySql`); there is no expression. | The hostile corpus (one line per trick); a source scan that no class reads a string of a file into a statement; the existing "only the storage names the table" tests stay. |
| 3 | An organization declares a dataset to read another organization's data | Only **a solution the platform ships** may declare (a file in the build, not a row, not a person's input). Nothing a tenant writes is a declaration. Declaring by an organization is **out of this ADR** and needs its own review. | A test that no endpoint, table or setting can add a declaration; the existing solution-boundary tests. |
| 4 | Cost: a declaration that scans everything | Bounds in the reader (rows scanned, groups, columns, derivations per table), a time limit, the same concurrency limit as a report; a table that reaches a bound says "at least". The validator refuses a declaration whose worst case exceeds the bounds. | A cost test like `TemplateListCostIT`; a test that a file over a bound stops the start. |
| 5 | A difference in answers reveals what the person may not see (zero versus absent) | The existing rule stays: a section the person cannot read has **no rows**, never a zero; an empty group does not exist. | Parity tests already compare absent with absent. |
| 6 | The settings of an application (limit, bands) leak | A derivation reads a setting only through `ApplicationSettings` for the application of the request; the value is never logged. | The log-is-clean test of the reports. |
| 7 | A declaration changes the meaning of a number silently | Each declared table has a parity test or a reference test; a change to a file is a change to the build, reviewed as code is. | CI. |
| 8 | Logs and metrics carry values | Nothing typed, no plant, month, score or filter reaches a log or a metric; the metric has the dataset's name and the result only. | The existing `platform.reports.system` timer and the clean-log tests. |

## Phases (proposed)

- **P0, the spike (small, decides the rest):** declare five representative tables (`TEMPLATES_BY_STATUS`, `FILLS_BY_DEPARTMENT`, `ACTIVE_TEMPLATES`, `SCORES_BY_PLANT`, `PLANTS_OVER_MONTHS`) with the three derivations they need and prove them against the parity tests for five viewers. If the spike cannot do `SCORES_BY_PLANT` (rank and band) without an expression, the list of derivations is wrong and this ADR is revised, not bent.
- **P1:** the shape, the validator and its corpus, the engine and the reference interpreter, the four readers behind one seam.
- **P2:** every other table of the three dashboards declared and proved.
- **P3:** the code of a table is deleted after "delete" from the owner, one dashboard at a time, with its parity test staying.
- **P4 (separate ADR and review, not decided here):** an administrator declares a dataset in a screen. Everything in the table above changes character when a person, not the build, writes the file; it is the larger decision and is not implied by P0 to P3.

## Consequences

- A new dashboard of the same kind costs a file and a parity test, not a class.
- The platform gains one more closed shape to keep (the declaration) and one more place a number can be wrong; the parity tests and the reference interpreter are what make that safe.
- Nothing about who may see a record changes, because nothing here is allowed to decide it.

## Questions for the owner

1. Approve P0 (the spike) as the next step? It builds the smallest slice of the engine and tests it against five tables; nothing is deleted.
2. Is a "list" table (recent activity) worth a list kind, or does it stay code?
3. P4 (an administrator declaring datasets in a screen): leave it out of scope for now?
