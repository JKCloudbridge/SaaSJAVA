# ADR-0317: The dashboard screens, the grid, the cost, and what R4 needs (R3, slice B)

- **Status:** Accepted (built in slice B; what ran and what did not is in `Sprint R3.md`)
- **Date:** 2026-12-24
- **Track:** Functional track, sheet engine and reporting, tenth step of the enhanced spreadsheet roadmap. Not a numbered sprint.
- **Related:** [ADR-0316](0316-saved-dashboards-filters-that-add-and-who-sees-which-tile-r3.md) (the saved dashboard and its rules), [ADR-0314](0314-the-chart-description-the-chart-registry-and-plain-svg-r2.md) (the chart), [ADR-0132](0132-admin-screens-builders-and-state-conventions.md) (builders: a drag is never the only way), [ADR-0168](0168-the-home-screens-in-the-list-and-detail-pattern.md) (list and detail pages), [ADR-0126](0126-visual-design-system-and-self-hosted-fonts.md) (tokens only)

## Context

Slice A made a dashboard data and made the server the judge of every tile. The screen has to let a person arrange tiles without a developer, show the numbers of the server for exactly the filter chosen, never draw an older answer as the current one, and cost the server a bounded number of runs. It must also leave R4 what it needs without changing R3.

## Decision

1. **The grid is pure functions** (`lib/dashboards/gridModel.ts`): the first free place, move, grow, resize, take out, the reading order, a key for a new tile. A drag, a button and a key end in the same call; the columns, the rows and the most tiles come from the server's description of the bounds, not from the file. A refusal is a plain sentence at once and the draft is left as it was; the server judges the same shape at save. A property over 600 seeded random changes holds that no two tiles ever cover each other.
2. **A drag is never the only way.** A report or a text is added by a button (a real button a keyboard reaches) or by dropping a chip on the canvas; a tile is moved by the four arrow keys (Shift makes them resize, Delete takes it out) or by buttons that name the tile, and sized by two numbers. **A placed tile is not dragged with the pointer**: that needs the pixel place turned into a cell, which this release does not build; the buttons and keys cover it.
3. **One builder, one viewer.** `Dashboard` (read only, what R4 and the home pages place) and `DashboardBuilder` share `DashboardGrid` and `DashboardTileBody`. The page (`/dashboards`) keeps the application, the open dashboard, whether it is being edited and a viewer's filter choice in the address. A person who only looks sees no edit control: Edit, Make a copy and Remove are drawn only when the API's list of abilities does not rule them out **and** the server said the dashboard can be changed by them (`editable`); the server decides anyway.
4. **Each tile has its own state and runs through one limiter.** At most four runs at a time (`limiter.ts`: the place of a finished or failed ask is handed on at once, so one tile never holds the others back). A tile that fails shows its own words and a "Try this tile again"; the others stay. An answer to an older question is dropped (`useCollected`), and **while a newer question is on its way the tile shows no number at all**: an older answer is never drawn as the current one.
5. **The server narrows, the tile only asks.** A tile sends the viewer's choice as the server's `narrowing` and says in words what the server answered (`narrowed`): which filters it applied, that it cannot be narrowed by one (and is shown whole), or that nothing matches. A half-chosen period is not sent and the bar says so. A tile that was told once that its report cannot be narrowed by a filter stops asking with that filter (the answer is the same numbers). The first change of a filter therefore still runs every tile once; the later ones run only the tiles that have the dimension (threshold D2 is checked on both and the first may fail: a server hint of which dimensions a tile has would remove it, at the cost of a describe for each tile when the dashboard is read; not built).
6. **A tile never reveals a report.** A tile whose report the person cannot open is not in what the server sends a viewer; to a person who may change the dashboard it is one plain sentence ("This report is not available. It was removed, or you cannot open it."), the same for every cause, and it is kept when they save.
7. **No list in the browser.** The two kinds of tile, the two styles of a text and the two kinds of filter are the shape of the saved description and live in `lib/dashboards/shape.ts` and nowhere else; which filters exist, their names and values, the bounds and every refusal come from the server (a scan test fails otherwise, as it does for any literal colour or pixel size). Style is the `dashboard-*` classes and three tokens in `tokens.css`; a tile reads its place from custom properties, so a narrow screen stacks them in reading order by ignoring the place.
8. **The click from a tile** is not built in the screen: the report of a tile is opened from the Reports page; a click through to a record list needs one address slice for each tile and is R4's.

## The inventory for R4 (final)

Read from `QualityHome`, `ManagementHome` and `ManagementBoardViews`, which are not changed. "Yes" means a saved report of the three dataset kinds, with a plant and period filter where it has them, can give the same number; the proof that it does is R4's parity test.

| Page | Tile | Dataset and chart | Filter | R3 can express it? |
|---|---|---|---|---|
| Quality | Fills waiting for a review | approval, number | none | Yes |
| Quality | Templates waiting for approval, with the age of the oldest | approval, number (largest days waiting) | none | Yes |
| Quality | Average days of an approval | approval, number | none | Yes |
| Quality | Open change requests | object (the change request header), number | none | Yes, with a parity test: the page counts as the change request tab does |
| Quality | Templates by level and document type | object, stacked bar | none | Yes |
| Quality | Fills by template (ten most) | object, bar, ordered, a page of ten | none | Yes |
| Quality | Active templates, fills sent in the period, templates published, rejected share | lifecycle and events of the sheet module; a ratio | location, department, a period of days | **Needs** a system dataset (cost: a dataset of the sheets module with its own access rule) and a ratio of two counts |
| Quality | Templates by status, published per month, fills per day, fills by department, days at each step, recent activity | the same system datasets; a list | location, department, period | **Needs** system datasets; a list tile for recent activity |
| Management | Waiting for review | approval, number | none | Yes |
| Management | Open Action plans | object (fill-ins that answer another), number | none | Yes, with a parity test |
| Management | Plants over months | object, line (average score by plant and month), a gap is a gap | plant, period | Yes |
| Management | Fills by month and status | object, stacked bar | plant, period | Yes |
| Management | Scores by plant | object, bar | plant, period | Numbers yes; the bands and the rank **need** a band description in the chart (cost: a part of the chart description from the application's settings) |
| Management | Action plans by plant and where they stand | object, stacked bar | plant | In part: "owed" **needs** a status worked out from a clock |
| Management | Plants that sent, average score, plants below the limit | "n of m", average of the plants' averages, a limit | plant, month | **Needs** a count with its whole, a second level of totals (ADR-0315) and a limit in the question |
| Management | Average of the plants by month | second level of totals | plant, period | **Needs** a second level of totals |
| Board | Plant tiles (change since the earlier month), tracker grid, plan table, pending list, four KPIs, a streak | statuses from the clock and the due days, lists, a matrix | plant, month | **Needs** system datasets for dates, a list tile and a matrix tile; none can be saved as a chart today |

About 10 of about 33 tiles can be expressed completely and two in part. **What R3 leaves and what each costs:** a link tile (an address slice for each tile); a list tile and a matrix tile (a new kind of tile with its own closed description, and a server answer in rows of records); the bands (a part of the chart description and the application's settings); "n of m" and a ratio (calculated measures over the object and approval datasets, or a count with its whole); the second level of totals (a grouping over a grouping in `Records.group`, with its oracle test); statuses from the clock (a system dataset in the module that owns the dates); system datasets for the lifecycle and the events of the sheets. R4 as "delete the hand-coded pages" is therefore far from parity; its scope should be chosen from this table.

## Consequences

The screen adds one route, one link in the Home rail and the user menu, and about fifteen files of the front end; nothing of the existing pages changes. The cost is up to four runs at a time for a dashboard of up to twenty-four tiles, and one run for each tile again when a filter changes.

## Amendment of 2026-12-26: filters as lists to pick from, and filters of a width of their own

1. **A filter of values is a list to pick from** (`components/ui/PickList`): a button that says what is chosen ("All", the names of one or two, "3 selected") and opens a panel with a search box, the choices, and, when several may be chosen, "Select shown" and "Clear". The plants and the documents take several values; a filter that takes one choice (a period of days, a location, a department) takes one, with "Default" as the first row. A filter of months is still a first and a last month. The list is what the server offered; it decides nothing and filters no number.
2. **A filter takes as many of the twelve columns as the dashboard says** (ADR-0316 amendment). The page draws the filters on the same twelve columns as the tiles; the builder has a number for each offered filter. On a narrow screen every filter takes the whole width.
3. Cost: one more control to draw in each filter; no new request.

