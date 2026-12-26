# ADR-0306: Labels, the template context, the value store and the Action plan rule (L1)

- **Status:** Accepted by the product owner on the plan of the L1 prompt (the nine questions answered with the recommendations, with the answers to questions 5 and 6 given below, 2026-12-22). **Built; what ran and what did not is in `Sprint L1.md`.**
- **Date:** 2026-12-22
- **Track:** Functional track, sheet engine, third step of the enhanced spreadsheet roadmap (`docs/enhanced_spreadsheet.md`). Not a numbered sprint. Built in five slices (L1A: 1 to 3, L1B: 4 and 5).
- **Related:** [ADR-0251](0251-sheets-format-version-2-and-the-engine.md) (the format this adds to), [ADR-0261](0261-the-score-of-a-fill-in-the-limit-in-application-settings-the-action-plan-and-top-management-last.md) (the score), [ADR-0193](0193-fill-ins-the-rest-attachments-reportable-columns-the-report-and-the-archive.md) (the reportable flag this replaces), [ADR-0260](0260-the-creator-publishes-to-the-plants-the-reviewers-of-a-plant-and-the-monthly-fill-in.md) (the monthly fill-in), [ADR-0264](0264-several-sheets-in-one-template-one-fill-in-over-all-of-them-and-formulas-across-them.md) (tabs).

## Context

A template said which of its columns a report could read (the reportable flag), which cell was its score (a marker) and, for one application, that a fill-in was for a plant and a month (a header field). There was no way to name a cell, a row of months or a column as a measure, no way for a template to say what identifies one of its fill-ins, and the score was the only value the platform kept apart from the cells. The reports to come (R1 to R3) need one calendar of named values, whatever the shape of the sheet.

## Decision

### Labels (slice 1)
1. **Labels are a part of the whole document**, beside the tabs (`labels` and `labelSets`, format version 2, purely additive). A document with none is byte for byte what it was: **the golden file of 61 documents did not change** and a document with no labels has the same hash.
2. **A label has a permanent identifier** (`^[a-z][a-z0-9]{7,19}$`, never reused), a name (`[a-z][a-z0-9_]{0,39}`, unique in the template), a display text and a kind: **cell** (one cell), **series** (a row or a column over a period axis, whose points are months 1 to 12 *of the period*, not calendar dates, so one template serves every year; or over a dimension axis whose points are named by a line; with an optional target line) or **list** (a column the filler adds rows to). The place is always the permanent identifiers of the sheet, so inserting, moving or renaming breaks nothing. One label for each cell (`label_overlap`).
3. **The validator judges every label**, in its staged style, with a stable code, fixed words and a place of identifiers (27 codes, each with a line in the hostile corpus). Messages name a label only by identifier. Limits (settings `platform.sheets.labels.*`): 300 labels, 20 sets, 300 members of a set, 20,000 value rows for a fill-in.
4. **A new Revision keeps every identifier** (a copy). A label that **continues** a label of an earlier Revision keeps one series across Revisions; it may name only a label that a Revision in use had (`continuesRefusal`).
5. **A formula does not use label names yet** (X1).

### The value store (slice 2)
6. **`sheet_fill_value` is widened** (V101, expand only): the label identifier, a part (value or target), the period (first day of the month, or none), the point name, and the fill-in's context copied onto each row, so that a total by plant and month needs no join. A cell label gives one row, a series one row for each point, a list column one row for each filled row, a calculated cell its answer (an error gives none). Written in the transaction of every save, the counted correction and the reviewer's edit, as before, **and by the same rule of who may see a value: only through the fill-in's header and its record security**. A save that would keep more than 20,000 rows is refused whole.
7. **The reportable flag is gone** from the format, the upload, the screens and the validator; the Report page reads list-column labels. Nothing was in production.
8. **A fill-in carries its context** (`context_dimension`, `context_period`, `period_start_month`), written once at the start and never changed (a database trigger).

### The template context (slice 3)
9. **A template has a context**: what identifies one of its fill-ins besides the template (**nothing or a plant**) and how its period is kept (**none, a month, a financial year**). The author sets it on the template (any person who may change the template; no new ability). The application gives the default: **Management Core: plant and month, so every template that exists behaves as before** (`monthlyFillIn` keeps its name and now only supplies this default); any other application: none.
10. **The first fill-in fixes the context for good** (`inspection_template_context`, V102): the start locks the row in its own transaction (a template that chose nothing is fixed at the default it had), and the database refuses any change of a locked row. A change is also refused when a fill-in exists although no row says so (a fill-in started before the table existed).
11. **One fill-in for a document, its plant and its period** (`inspection_fill_period`, generalised: the plant or the period may be empty, not both).
12. **The representation of a yearly period is `FY2026`, named by the calendar year the financial year starts in.** It cannot be mistaken for a month (`YYYY-MM`), fits the 7 characters of the `period` field, and every reader of months (the Management Core dashboards and lists filter on months) ignores it. A screen reads it `2026-27` (or `2026` when the year starts in January).
13. **The first month of the financial year** (the answer to question 5) is one setting for the whole organization, month 1 to 12, default January, a new setting kind `MONTH`, kept in the same table as the application settings under the reserved application name `organization` (no migration) and shown last on Setup, Application settings. **A fill-in copies the month when it starts and never changes it**; a change applies to fill-ins started after it.
14. **Where a plant is chosen** (the answer to question 6). Where the application publishes to plants: unchanged (the plants the document is published to that the person heads). Where it does not (Document Management): the locations of the departments the person belongs to, and **every location for a person who may publish to any location or may set the organization up** (the abilities `sheets.publish-any-location`, `access.manage`, `metadata.manage`, `application-settings.manage`).

### Reporting details and the Action plan rule (slice 4)
15. **Reporting details are kept outside the Revision** (`inspection_label_detail`, V103): unit (at most 20 characters), how to total (sum, average, smallest, largest, latest), which way is better, a target label and two thresholds. The people who may change the template set them, with no new Revision. A label the template never had in a Revision in use is refused. Audited by identifier and the number of parts set, never by a value.
16. **The Action plan rule is a template's own** (`inspection_action_plan_rule`, V103): on or off, the cell label that is the score, a limit of its own or the application's. **A template with no row keeps what it always had** (the marker and the application's limit), so Management Core is exactly as before; **a template that switched the rule off writes no score and no result**; a template that names a label is judged by that label's number with the units and bounds of the marker (0 to 100, percent formats). `FillScores` is still the only place that compares a score with a limit. The Action plan form stays in `inspection_action_plan_link`; naming it from the rule writes that same link. The header fields `score` and `result` stay until R4.

### The screens and the upload (slice 5)
17. **Labelling is done in the Sheet tab of a draft**: right click (or the context-menu key, or the "Label…" button) on a cell; a corner mark on a labelled cell, apart from every other mark, read to a screen reader; the **Labels** panel (label, where it points, kind, unit; rename, delete, "continues the label …", sets); and **"Label all rows"**, which only proposes (one series for each named row, the months read from the month header and mapped to months of the period by the first month of the financial year, the target row below it) and adds nothing until the person confirms. **The browser holds no rule: the server judges every label on save.** The context, the details and the rule are on the template's Details tab.
18. **The upload turns defined names into labels** of the draft: a name that points at one cell of the table (a cell that is filled in or calculated) is a cell label; a name that points at a whole column of a sheet where the filler adds rows is a list label. Every other name is counted by its reason (a row or column of a sheet that names its rows, which would be a series and needs its months; a cell outside the table; a cell that holds fixed text; a name that cannot be a label's name; a name or cell another label has; over the limit). Counts only; a name is never logged.

## What this leaves out

Reports, datasets, charts and dashboards (R1 to R3); totals by group; shared measures across templates; a yearly fill-in reviewed month by month (Y0); references across templates and label names in formulas (X1); other dimensions than the plant; a quarter; removing `score` and `result` (R4); unit and direction in the helper (they are set on the template once the Revision exists).

## How this can fail

- **A hash that changes for a document with no labels:** held by the golden file, unchanged.
- **A label whose place was removed in a new draft:** refused at save with the label named by identifier.
- **Two labels on one cell:** `label_overlap`. **A series whose header is not months:** the helper numbers the columns in order and says so; the server judges the axis.
- **A yearly and a monthly fill-in of one plant on one month:** a template has one grain; two templates claim separately.
- **A context changed after fill-ins exist:** refused by the application and by the database.
- **The Management Core dashboard reading a period with two meanings:** it filters on months and never matches `FY…`.
- **The value table growing:** a bound of 20,000 rows for a fill-in, refused whole.
- **A value written for a fill-in the reader may not see:** a value is read only through the header's record security.

## Notes on earlier decisions

- **ADR-0251:** format version 2 gained `labels` and `labelSets`, and lost the column flag `reportable`.
- **ADR-0261:** the score may now be a label and the rule a template's own; the marker stays valid; `FillScores` reads the rule.
- **ADR-0193 (FF2):** the reportable flag is replaced by list-column labels; the value table is widened.

## Note (2026-12-26, L1 fixes: SE-1, SE-2, SE-3, SE-4, SE-7): the Label dialog

Frontend only; the format, the validator, the hash and the endpoints did not change. (1) **Label… on a cell that already has a label opens those labels first**, with text, name and kind as they were set, to rename, change, tick or untick "use in header" and delete (the same operations as the Labels panel: `renameLabel`, `setHeader`, `removeLabel`); "Add another label" is offered unless a one-cell label sits on that very cell, which the server would refuse as an overlap. (2) **The first guess** for the text is the cell's own text, else the first text to the left in the row, else the nearest text above in the column, else empty; a generated heading (`column_N`, `row_N`) is never proposed. (3) **The hover** is on the whole cell ("Label: text (name x)", one for each label); the triangle keeps its look and does not take the pointer, so a click or a right click still reaches the cell. (4) **Help and a way to the panel:** one example under each kind, what the text and the name are, the tick only for one cell, and a "See all labels" link to the Labels panel. (5) **A label and its tick are one step of the history** (`addLabel` takes `header` and moves the tick), and every step of the label editor reports on the latest document, not on the copy of the render: the stale read made "That label does not exist." appear when a label was added and ticked in one click. A name with a capital letter shows the rule at once and is not changed silently; the server still judges on save.
