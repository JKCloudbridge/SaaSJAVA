# ADR-0320: `scoredOn` and `planSentOn` stay; the hand-coded Home pages are gone (R4, slices B and C)

- **Status:** Accepted by the owner on 2026-12-25 (option 1: keep both fields; slice B done on the owner's "delete"). Nothing was dropped. The owner then asked whether the two fields should be configuration instead of code: see the follow-up section.
- **Date:** 2026-12-25
- **Track:** Sheet engine and reporting, R4. Not a numbered sprint.
- **Related:** [ADR-0318](0318-shipped-dashboards-system-datasets-and-the-proof-that-the-numbers-equal-r4.md) (decision 1 said slice C retires only these two columns), [ADR-0319](0319-config-declared-datasets-a-proposal-with-its-security-review.md).

## Context

ADR-0318 planned to retire the header fields `scoredOn` and `planSentOn` after the hand-coded dashboards were gone, on the belief that only those pages read them. Reading the code before slice C showed that the shipped plant board reads them too: `ManagementDataset` and `PlantBoardNumbers` work out the board's "scored on", "due on", "sent on" and "days to decide" from them. They are facts about time (the day the reviewer's Submit stamped the score; the day the plant head first sent an Action plan), written by `FillApprovalHooks` and `FillHeaders`, and nothing else stores them.

## Slice B: what was deleted (owner said "delete", 2026-12-25)

- The endpoints `POST /api/v1/quality-home/summary`, `POST /api/v1/management-home/summary` and `POST /api/v1/management-home/plant-board`, with `QualityHomeController`, `ManagementHomeController` and `ManagementHome`.
- The hand-coded pages: `solutions/inspection/home/` and `solutions/inspection/management/` of the web app. `HomePage` now draws the dashboard that is the application's Home, else the generic overview of its tabs.
- Their tests (the endpoint and parity integration tests, the narrowing test of `ManagementHome`) and the generated client types. **The parity tests were the proof before deletion; they compared a shipped dashboard with the old endpoint and cannot outlive it.** Their last green run is recorded in the R4 sprint document.
- **Kept, because the shipped dashboards use them:** `QualityHome` (the counting; its single-call entry was removed), `QualityHomeViews`, `QualityHomeStore`, `QualityHomeProperties` and the setting `platform.inspection.home.max-scanned`, `ManagementNumbers`, `PlantBoardNumbers`, `ManagementDataset`, `BoardTables`, `ManagementBoardViews` and the parts of `ManagementHomeViews` they use.
- **The default Home:** `"home": true` on `plant-board` (Management Core) and on a `quality-overview` file for each of `inspection`, `document-management` and `environment-management` (the last two are copies with their own application key). An administrator's choice still wins.
- Not in the public contract, so `PublicContractBaselineTest` is unaffected.

## Slice C: the options

1. **Keep both fields (recommended).** They are small, platform-written and needed by the board. No migration. ADR-0318 decision 1 is amended: slice C retires nothing.
2. **Work the days out from the approval history.** Possible, but a score stamped by a correction (not an approval) has no decision day, and the board would read the approval tables for every fill-in. Needs its own measurement.
3. **Drop them and show no timing.** Loses today's tiles. Not recommended.

A column drop is a contract migration (it can run only when no running release reads the column; `PendingMigrationsAreSafeTest` applies). `score` and `result` stay in every option.

## Follow-up raised by the owner (2026-12-25)

The owner asked whether two fields stamped by Java make the software less generic. Read in the code, an administrator or a solution file cannot declare such a stamp today, for three reasons:

1. An action's value is a literal or a copy of a field; there is no "current day" value.
2. A workflow, an approval outcome and a before-save automation may not set a field that only the platform writes (`WorkflowActionChecks.settable`), and these two fields are such fields on purpose: nobody may type them.
3. A solution bundle ships objects, numbering, policies, settings and dashboards, but no workflow and no approval process.

Both fields say the same thing: the first day a record reached a certain state. The proposed generic form is a **milestone** declared on the object (which field, which value, first time only), written by the platform in the transaction of the change and never typed, with an optional number of days to a due day. Not designed and not built. It needs its own decision record. Suggested moment: when a second application needs a due day.

## Consequences

- The fields stay and the board is unchanged.
- The deleted tests were part of the safety net. What replaces them for the counting is the shipped-dashboard tests (`ReportDashboardsIT`, `ApplicationHomeIT`, `SystemTableReportsIT`, `ReportObjectsIT`, `ApplicationOfTheKindTests`) and the unit tests of the arithmetic (`ManagementNumbersTest`, `PlantBoardNumbersTest`). A new integration test that runs each shipped dashboard for several viewers and compares its numbers with the lists is the recommended next addition.
