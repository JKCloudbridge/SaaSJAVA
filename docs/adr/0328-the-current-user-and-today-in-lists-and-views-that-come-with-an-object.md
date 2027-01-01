# ADR-0328: The current user and today in lists, and views that come with an object

- **Status:** Accepted; built 2026-12-30 (lists and saved views), focused tests passed. Reports follow in slice E
- **Date:** 2026-12-29
- **Sprint:** TM1, slice C
- **Related:** ADR-0130 (lists and saved views), ADR-0324 (the current user in record level policies)

## Context

List filters and saved views compare with fixed values only. "My tasks" and "Overdue" need the person looking and the
day of looking. No organization has a time zone setting.

## Decision

### Comparisons without a stored value

- `IS_CURRENT_USER` (as ADR-0324, one meaning) and `IS_NOT_CURRENT_USER` on a user link; `BEFORE_TODAY`, `IS_TODAY` and
  `AFTER_TODAY` on a date.
- Each is turned into an ordinary comparison before the statement is built, after the field is resolved against what the
  person may read.
- Accepted by lists, saved views and reports on objects, where a signed-in member is asking. Workflows, the public API and
  connected applications keep refusing them; sharing keeps what ADR-0324 gave it (current user only, not the other four).
- The form description offers them apart (`relativeOperators`), so the screens that do not take them (workflow
  selections) cannot show them.
- A saved view stores the comparison, not the value, so each person sees their own. It grants nothing.

### Which day is today

One deployment setting, `PLATFORM_TIME_ZONE`, default UTC. It also dates Completed on (ADR-0327). A zone per organization
can follow without changing stored views.

### Views that come with an object

`listViews` in an object file. They are computed, not stored; nobody can change or remove them; a person may copy one.
One of them may open first.

| View | Filter | Order |
|---|---|---|
| My tasks (opens first) | assigned to me; status Not started, In progress or Waiting | due date, earliest first |
| Assigned by me | assigned by me; assigned to is not me | due date |
| Overdue | due before today; status Not started, In progress or Waiting | due date |

## Consequences

- The list of saved views answers two more marks (shipped, opens first): additive. A view of an object without such a
  block is as before.
- A shipped view is left out for a person who may not read a field its filter or order uses, and shows only the columns
  they may read. Changing or removing it is refused (409).
- A list is asked for after its views are known, so that the view which opens first does not replace a list on screen.
- The cursor of a page holds the person and the day in its signature: a next page asked after midnight of a view about
  today is refused and the list starts again from the first page.
