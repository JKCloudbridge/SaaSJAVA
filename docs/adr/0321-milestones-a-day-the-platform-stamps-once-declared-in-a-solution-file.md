# ADR-0321: Milestones: a day the platform stamps once, declared in a solution file (proposal)

- **Status:** Proposed. Nothing is built. It needs the owner's approval of the decision and of the phases.
- **Date:** 2026-12-26
- **Track:** Functional track, sheet engine and reporting, follow-up to R4. Not a numbered sprint.
- **Related:** [ADR-0320](0320-scoredon-and-plansenton-stay-and-the-hand-coded-home-pages-are-gone.md) (the two fields that raised the question), [ADR-0266](0266-the-plant-board-two-stamped-days-and-the-due-days-of-an-action-plan.md) (where they were introduced), [ADR-0198](0198-save-time-template-numbers-and-compatible-fill-formatting.md) (`RecordWriteRule`, the seam this proposal reuses), [ADR-0183](0183-a-field-only-the-platform-writes.md) (platform-written fields), [ADR-0319](0319-config-declared-datasets-a-proposal-with-its-security-review.md) (the same wish for tables).

## 1. In plain words (read this first)

**The question the owner asked.** "Our software uses `scoredOn` and `planSentOn` as hooks for one feature. Is the software generic? How do established CRMs handle such needs when other applications come later?"

**What the two fields are.** Each one is *the first day something happened to a record*:

| Field | The day when | Used for |
|---|---|---|
| `scoredOn` | the reviewer's Submit first approved a fill-in that has a score | the plant board: when the plant was told, and the due day of its Action plan |
| `planSentOn` | the plant head first sent an Action plan | the plant board: was the plan sent on time, how many days it took |

**Why they are code today.** Java in the cluster module writes them (`FillApprovalHooks`, `FillHeaders`). An administrator cannot declare such a stamp, because:

1. a workflow action can write a typed value or copy a field, but has no "today";
2. a workflow, an approval outcome or a before-save automation may not write a field that only the platform writes, and these two are such fields **on purpose** (nobody may type or forge them);
3. a solution bundle ships objects, numbering, policies, settings and dashboards, but no workflows and no approval processes.

**Is that a problem?** For one application, no. It becomes one when a second application needs "the first day X happened, and a due day after it". CAPA, audit findings and supplier actions will all need that. Each would need Java and a release.

**What established systems do.** They do not let each customer write code for every date. They give a short ladder, and use code only at the bottom:

1. settings: custom fields, formulas, validation rules, totals over child records;
2. **built-in history and milestones**: the system itself records when a status first changed, and counts to a due day;
3. visual automation: "when this happens, if that is true, do this";
4. code inside the platform, fenced in with strict limits (triggers, small server functions);
5. code outside, through events and an API.

Most needs are met by steps 1 to 3. We have 1, 3 (with the gaps above) and 5. **We lack step 2.** That is the gap this decision closes.

**The proposal in one sentence.** Let a solution file say, on an object, "when this field first becomes this value, stamp this date field with today's day, once, and never let anyone type it"; then `scoredOn` and `planSentOn` become two lines of data instead of two pieces of Java, and the next application declares its own.

**What it is not.** It is not code from a file, not a formula, not a workflow, and not something an administrator can use to write a date they choose. The platform decides *when* (a closed rule), the file only *names* the field, the value to watch for and the date field to stamp.

**What it costs and when to build it.** A small mechanism (about the size of the numbering rule), one new tested seam, and a careful move of the two existing stampers. Suggested moment: **before CAPA starts**, because CAPA's actions will need due days. Not before: the plant board works today and is the only user.

## 2. Context (for engineers)

- `RecordWriteRule` (shared by the data module, ADR-0198) already lets a trusted rule contribute *declared platform-written fields* inside the ordinary write pipeline, after the person's input has passed its checks. Numbering uses it. It is handed the record as it is (`current`, null on create), the merged result (`merged`) and whether the writer is the platform. `stored(before, after)` runs after the write.
- Every write path goes through the pipeline: a person's write, bulk, import, restore, and the platform's own `BackgroundWrites` (used by approval hooks and the cluster). So a rule sees a change whoever makes it.
- A platform-written field is refused for every member (`FieldSecurity.checkWrite`), is left out by `WorkflowActionChecks.settable` and `BeforeSave`, and may be written only by `BackgroundWrites` or a `RecordWriteRule`. That is exactly the status a stamp needs.
- Today's stampers:
  - `FillApprovalHooks.beforeApprove`: if the score judgement is not "no score" and `scoredOn` is blank, it adds `scoredOn = periods.today()` to the hook's write.
  - `FillHeaders.planSent`, called by the Action plan's first Submit: one `BackgroundWrites.update` of `planSentOn`.
  - The day comes from the platform's clock (`FillPeriods.today()`, UTC, year-month-day). `PlantBoardStampsUseTheClockTest` forbids asking the database or the machine for the time in these classes.
- Readers: `PlantBoardNumbers` and `ManagementDataset` (the shipped plant board and Management tables) read both fields as text `yyyy-MM-dd` and work out due and late from them and from the setting `actionPlanDueDays`.

## 3. Decision (proposed)

1. **A milestone is declared on an object, in its object file.** Example for the fill-in header (illustrative, the final names are for the build):

   ```yaml
   milestones:
     - field: scoredOn            # a platform-written DATE (or 10-character text) field of this object
       when: { field: status, becomes: APPROVED }
       only-if: { field: score, is: not-empty }
     - field: planSentOn
       when: { field: status, becomes: SUBMITTED }
       only-if: { field: parentFill, is: not-empty }
   ```

2. **The rule is closed and fixed in code, once.** "When" is one of: a field *becomes* a value (it was not that value before this write and is after it), or a field *becomes not empty*. "Only if" is the same small closed condition the platform already uses for visibility rules (a field compared with a value, combined with all/any, one level deep). No expression, no formula, no code, no SQL, no clock function in a file.
3. **First time only.** The stamp is written only when the target field is empty. A later correction never moves it. A milestone that must be repeatable (every time) is a different feature and is not part of this decision.
4. **The day is the platform's own clock**, UTC, the same `FillPeriods.today()` source, so the existing clock test keeps holding. The milestone adds no second source of time.
5. **One implementation, as a `RecordWriteRule`.** A single generic rule (not one per object) reads the declarations of the object being written, decides inside the write transaction and contributes the stamp as a declared platform-written field. It therefore applies to every write path, takes the record's own row lock like any write, and respects the approval lock exactly as the numbering rule does (the platform's hook write is the permitted one).
6. **The target field must be platform-written** and of a date-like type; the loader refuses a milestone that names a field a member can edit, a field that another milestone or rule already writes, or a field that does not exist. The same loader check refuses an unknown "when" or "only-if" field or a value the field cannot hold (a picklist value that does not exist).
7. **A due day is a separate, optional step (M3 below),** declared as "this many days after a milestone", the number coming from an application setting (as `actionPlanDueDays` does today). It is worked out when read, never stored, so changing the setting changes the answer for every open item and the history stays honest. It is not part of the first build.
8. **Nothing in the file can reach another record, another tenant or the network.** A milestone reads the record being written and writes one field of the same record.
9. **Administrators declaring their own milestones is out of scope** (the same stance as ADR-0319 phase P4). Solution files are shipped with the application and reviewed like code; letting an organization declare one is a separate decision with its own security review.

## 4. Options considered

| Option | What | Verdict |
|---|---|---|
| **A. Milestone (this proposal)** | A declared, closed, platform-written stamp | **Recommended.** Matches what the established systems call a milestone or status history; keeps the field platform-written; no new power for administrators. |
| B. A "current day" value for workflow actions, and let workflows write platform-written fields | Reuses the workflow engine | Rejected. It would let any administrator forge a fact the platform vouches for (the board's timing); it breaks the meaning of "platform-written" (ADR-0183); and workflows run after the event, outside the write, so a failed or delayed run leaves a missing stamp. |
| C. Keep the Java and copy it for each new application | What we do today | Fine for one application, wrong for the second; every new application needs a release and a reviewer who knows the history. |
| D. Read the day from the approval history instead of storing it | No new field | A score stamped by a correction has no decision day; a status that moved without an approval has none either; and every board read would query approval tables for every fill-in. Rejected for the board, still possible for a future report that only needs "when was it approved". |
| E. A general code extension (server-side tenant code) | Maximum freedom | Not now. Decision D6 stays deferred; milestones remove the commonest reason for it, which is the point. |

## 5. Security and safety review

| # | Threat | Control |
|---|---|---|
| 1 | An administrator forges a milestone day | The target field is platform-written (refused for members, workflows, approval outcomes and before-save). Only the one generic rule writes it, and only from a declaration in a shipped file. |
| 2 | A solution file carries code or an expression | The shape is closed data: a field name, a value, and one of two comparisons. The loader checks every name against the object. There is no text that is ever evaluated. A hostile corpus (`milestones/hostile-declarations.txt`, one line per trick and a test that fails when a refusal code has none) holds the loader to it, as for sheets and datasets. |
| 3 | A milestone writes another record or object | It receives only the record being written and may return changes to that record. The rule's interface cannot name another record. |
| 4 | The stamp moves or is stamped twice | Written only when the target is empty, inside the write that carries the record's version; two concurrent writes cannot both see it empty (the second fails the version check or finds it filled). A property test: whatever the sequence of writes, the stamp never changes once set. |
| 5 | The approval lock is bypassed | The rule contributes inside the write the lock guard already judged. It adds no new write path and does not touch a locked record on its own. |
| 6 | The clock is wrong or manipulated | One clock source (`FillPeriods.today()`); the existing source scan test is extended to the new class; the test profile fixes the clock. |
| 7 | A value is leaked in a log, audit record, event or metric | The day, the watched value and the field names are never logged by the rule; the write is audited as any write (identifiers and field names). A log-hygiene test (`MilestonesLogsAreCleanIT`) holds it. |
| 8 | A malformed file stops the application or slows every write | The loader fails the start with a plain message naming the file and the line; at most five milestones per object (a setting); the rule reads the declarations of one object from memory and compares two fields, so the cost is a map lookup per write, measured in the build. |
| 9 | An old record is stamped wrongly | Declaring a milestone never changes existing records. A record that already passed the state has no stamp (as `scoredOn` is empty for a fill-in made before it existed). A back-fill, if wanted, is a separate counted job with its own decision, like the formula recalculation. |

## 6. What changes, what stays

**Changes (when built):**
- The object file reader and validator learn `milestones:`; the standard-metadata baseline records the attribute (names, not days).
- One generic `RecordWriteRule` implementation in `data` (or the object-file owner), with the loader's declarations handed to it through a shared-kernel contract, in the same way object roles and number series are handed over. No new module edge.
- `InspectionFill.yml` and `EnvironmentFill.yml` declare the two milestones above. The Java stamping of `scoredOn` and `planSentOn` is deleted in the last step, after parity (M2).

**Stays:**
- The field names, types and values (`scoredOn`, `planSentOn`, text `yyyy-MM-dd`), so the plant board, the Management tables, the policies' read lists and every stored record are untouched. (Moving the type to a real date type is a later migration, not part of this.)
- `score` and `result` and `FillScores`; they are a calculation, not a milestone.
- ADR-0320: both fields stay.

## 7. Phases

| Phase | What | Proof | Needs from the owner |
|---|---|---|---|
| **M0** | This document accepted (or changed). | Owner's decision. | Approve the idea and the suggested moment (before CAPA). |
| **M1** | The mechanism: declaration shape, loader and validator with its hostile corpus, the generic rule, settings (maximum per object), a throw-away object in a test file that declares milestones. | Unit tests of the rule and the loader; a property test (once set, never moves); `MilestonesIT` on a real database (create, update, bulk, import, restore, a locked record, two racing writes, a second instance); `MilestonesLogsAreCleanIT`; the clock source test extended. | Nothing. |
| **M2** | Move the two stampers: declare the milestones in the two fill-in object files, run old and new side by side in a test, then delete the Java stampers. | The existing `ScoreAndActionPlanIT`, `PlantBoardNumbersTest`, the board and dashboard tests, and a new test that for every fill-in in a seeded world the stamps equal what the Java wrote (days, "first time only", "not stamped without a score", "not stamped on a plain fill-in"). Delete only after green. | "Delete" for the old Java, as for slice B. |
| **M3 (optional)** | A due day: "N days after milestone, N from an application setting", worked out on read and offered to reports and dashboards as a derived column. | Property test on the arithmetic; the board's due and late numbers equal the old ones. | Decide if wanted. |
| **M4 (separate decision)** | Organization-declared milestones in Setup. | Its own security review, as ADR-0319 P4. | A separate decision, later or never. |

## 8. Tests (planned)

No database: `MilestoneDeclarationTest` (the loader and the hostile corpus), `MilestoneRuleTest` (the closed comparisons, first time only, a property over random write sequences), `MilestonesSourceTest` (one clock source, no database time, no logging of values), the baseline test. Real PostgreSQL: `MilestonesIT`, `MilestoneParityIT` (M2), `MilestonesLogsAreCleanIT`, and the unchanged `ScoreAndActionPlanIT`, `TenantIsolationIT` (no new table, so no new entry), `SchemaConventionsIT`. Frontend: none (no screen). **No migration** is expected in M1 and M2.

## 9. Open questions for the owner

1. **Approve the idea (A) over keeping Java for each application?** My recommendation: yes, but build it only when the second application needs a due day.
2. **Suggested moment:** before CAPA. Does CAPA need a due day on its actions? If yes, this comes first.
3. **Type of the stamped field:** keep text `yyyy-MM-dd` for now (nothing changes for readers) or move to a real date type with a migration later? My recommendation: keep text now.
4. **Back-fill of old records** when a milestone is added to an object that already has records: not needed for the two existing fields; needed later only if an application wants history it did not have. Say if you want it in M1.
5. **Repeating milestones** ("every time the status becomes X") are not covered. Is any known need of this kind? If so, say which, so the design can allow for it.

## 10. Consequences

- The next application that needs "the first day X happened" declares it in a file; no Java, no release of the cluster module.
- The plant board stops being the one place where a date stamp is special code, which answers the owner's question: it was purpose-built the first time, and becomes generic when the second user arrives.
- The rule "platform-written means only the platform writes it" is kept and used, not bent.
- One more declared attribute in object files, one more thing the loader checks, and one more seam to keep tested: small, but real.
