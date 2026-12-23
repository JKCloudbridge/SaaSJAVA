# ADR-0307: Totals by group under record security, at volume: the measurement and the decision for R1 (R0)

- **Status:** Accepted (measurement done; the decision binds R1, which is not started)
- **Date:** 2026-12-23
- **Track:** Functional track, sheet engine and reporting, fifth step of the enhanced spreadsheet roadmap (`docs/enhanced_spreadsheet.md`). A spike: no product code, no migration, no setting.
- **Related:** [ADR-0082](0082-storage-benchmark-specification-gate-g1.md) and [ADR-0083](0083-storage-benchmark-result-gate-g1.md) (thresholds fixed before the numbers; the pass holds only for hardware at least as big), [ADR-0115](0115-the-record-access-model-and-how-it-reaches-a-statement.md) and [ADR-0118](0118-view-all-modify-all-and-one-evaluation.md) (one evaluator: the statement), [ADR-0185](0185-shares-to-roles-the-typed-grantee-and-the-choice-of-roles-and-groups.md) (a measured cost kept in the ADR), [ADR-0306](0306-labels-the-template-context-the-value-store-and-the-action-plan-rule.md) (the value store measured here).

## Context

The record query engine has no grouping or totals. Today's dashboards read up to 50,000 headers and add up in Java. Reports (R1 to R4) need totals by plant, month and label, and every number must count only what the viewer may read, by the same statement as the lists, never a second rule. R0 asks whether that is fast enough at realistic volume, and by which way, before R1 is built.

## The measurement

Harness: `benchmark/reports/` (outside the build and CI; commands in its README). Thresholds: `benchmark/reports/THRESHOLDS.md`, written and frozen before any number; one rule was added before the first measurement (judge on the product's indexes first, "advised" rows apart). Not one threshold was changed after a number was seen.

**Machine.** A laptop with Docker Desktop: the engine sees 20 processors and 8 GB; the PostgreSQL 18.6 container was given 6 GB and 6 processors, `shared_buffers` 2 GB, `effective_cache_size` 4 GB, `work_mem` 16 MB, `random_page_cost` 1.1, `jit` off, parallel workers per gather 2. The runner is Java 25 with the application's JDBC driver, connected over the loopback network (network time is therefore included, application time other than the runner's is not). Latencies are of one whole transaction: set the organization, run the statement, fetch every row, commit. The pass holds only for hardware at least as big.

**Data.** The repository's real migrations V001 to V103 and the application role, row level security forced; every measured statement runs as `platform_app`, and the runner refuses to start if that role could bypass security, if security is not forced on the four tables, if it sees rows with no organization set, or if the other organization can read a row. Organization `tenant-a`: 50,524 monthly fill-ins x 40 values, 2,000 yearly fill-ins x 1,440 rows (720 values and 720 targets), 300 list fill-ins x 2,000 rows x 3 columns, 300,000 records of another object; `tenant-b` half the size. 8,867,177 value rows (4.7 GB with indexes), 378,973 headers, 179,223 shares. Statuses 70 percent approved. Plants differ in size by a factor of 2.5 (chance 1.0 down to 0.4). Counts were shaped from the real workbooks (counts only: about 60 KPIs with a target row each; the largest list sheet about 4,000 rows).

**Viewers**, with the product's own resolver, `AdmissionPlans` and `JsonbQuerySql`: V1 administrator (view-all, no condition); V2 plant head (own user, three groups, a role chain, 1,689 shares reached); V3 member by explicit shares, role shares and two subordinates' records (about 330 records); V4 a real condition that matches nothing.

**Candidates.** A: one statement, the value rows `fill_id in (select id from object_record where ... approved and <the viewer's admission>)` (semi-join; an `exists` form measured too). B: two steps, the visible header identifiers, then totals `fill_id = any(ids)`. C: the identifiers (at most 50,000), the raw values, totals in Java. D: a rolled-up table kept by triggers.

### Results (p95, milliseconds; 50 runs after 5 warm-up runs, parameters rotated)

Ranges are over the runs; the machine was in a different cache state in each (the first run came after a container restart), which moved numbers by up to 3 times in either direction. No run changes a verdict except where written.

| Id | Judged on | Result | Verdict |
|----|-----------|--------|---------|
| T1 (a), V1 | A, B | A 10 to 30, B 6 to 18; C 113 to 328 | A, B pass. C passes in two of three cache states, fails in the cold one |
| T2 (a), V2 / V3 | A, B | V2: A 7 to 31, B 9 to 40; V3: A 5 to 15, B 7 to 34 | A, B pass (300 and 800) |
| T3 (b), V2 | A, B | with the predicate `label_id is not null`: A 139 base, 56 advised; B 93 and 28 | pass on the product's indexes. My first statement lacked the predicate (partial index unusable): 553 to 1,142 ms, a fail, **superseded**, and the lesson is for R1 below |
| T4 (c) | A | V1 17 to 62, V2 4 to 18, V3 4 to 13 | A passes. C fails for V1: the administrator reaches 52,824 headers, over the 50,000 scan limit, so the answer is incomplete |
| T5 (d), V1 / V2, first page and pages 2 to 20 | A on product indexes | V1 first 121 to 414, later 81 to 235; V2 first 177 to 191, later 66 to 160 | **state-dependent**: passes in some runs, fails in others. With the advised points index: V1 16 and 14, V2 180 and 140: **pass** |
| T5, B | B | V1 4,254 and 4,849 (reusable plans); 186 and 203 with custom plans; V2 407 and 390 (reusable plans), 57 and 53 (custom) | **B fails** in the mode the application's driver uses |
| T6 | (a) and (b), V1 and V2 | (a) V1 11 against 4 (+7 ms), V2 9 against 5 (+4); advised +13; (b) V2 139 against 97 (1.4x) | pass by the "2x or 25 ms more" rule; V1 (a) is 2.7x in ratio alone, which is why the rule has the floor. Not measured: the same pair for (c) and (d) |
| T7 | A, plant head | the product's save statement as it is: 8.4x, only 4 saves a second reached; with the save corrected (below): **1.07x** at 180 saves a second | fails as the product stands; passes with the correction |
| T8 | A, B, V4 | (a) 4 to 13; (b) 17 to 73; (c) 3 to 12; (d) first page A 2 to 21, B 7 to 94 | pass |
| T9 | C | live heap measured at the point everything was read: at most 16 MB with 50,000 identifiers | pass (an upper bound; the measure includes the runner's own start-up growth) |
| T10 | D | save cost +2.1 ms (median), +2.4 ms (mean) on a 28 ms save; after 1,000 operations (600 saves, 300 status changes, 100 corrections) the rolled-up table equals a full recount, both directions, and so does the count table | pass |
| D, coverage | D | reads (a), (b), (c) in 7 to 32 ms for V1, V2, V4. **Cannot answer V3** (shares and hierarchy are not plant rights) **and (d)** (it holds no rows) | fails coverage |

Plans, in words (`results/run1/plans-default.txt`): (a) reads the labelled index `sheet_fill_value_label` for the label and year (about 320 rows), checks each against the header's status by an index-only scan, and the viewer's admission turns into one bitmap read of `record_share` (1,689 identifiers for the plant head in 0.3 ms) plus the owner index: total about 2.5 ms of execution. (c) reads 52,824 headers through `object_record_list` for the administrator (17 ms) and a handful through the share index for others. A viewer who sees nothing finishes in under a millisecond of execution: the admission is evaluated before the value rows are paired with it, and nothing scans the store. (d) without the points index sorts every row of the template; with it the first page is read in order.

## Findings that decide R1

1. **The product's own save is slow.** `FillValueStore.replace` deletes the old copy with `where tenant_id, fill_object, fill_id` but the unique index it should use (`sheet_fill_value_tab_cell`) is partial on `deleted_at is null`, which the statement does not repeat, so the planner scans the whole table: **about 0.9 s per save at 8.9 million rows**, and concurrent saves slow reads 8x (T7). With `and deleted_at is null` a save takes about 28 ms and T7 is 1.07x. **R1 must fix this first** (the same holds for the `COUNT` statement). Not changed here.
2. **A partial index is used only when the statement repeats its predicate** (`label_id is not null`). Every dataset statement must.
3. **The driver's reusable plans can be 25 times slower** for the `= any(ids)` shape (B on the points list), and never hurt the semi-join shape (A). Candidate A is robust to the driver's plan mode; B is not.
4. **Today's dashboards**: at this volume the administrator reaches 52,824 headers; a scan bound of 50,000 makes every "count by status" and similar answer "at least" for that viewer (and C cannot be complete). They also read in Java what a statement answers in 17 ms.
5. **Numbers move with the cache** by up to 3x between runs (first run after a restart against warmed runs); a verdict that depends on that is written as "state-dependent".

## Decision for R1

1. **Candidate A, the semi-join in one statement**, over the viewer's admission as the lists build it: totals in the database, `GROUP BY` plant, period, label, never a second rule, no Java side totals. It passes T1 to T4, T6, T7 (after finding 1), T8, and T5 with the points index.
2. **The module seam.** `sheets` names the value table, `data` names `object_record`; no statement may name both today. R1 adds a **shared-kernel contract implemented by `data`** that gives a viewer's *visible header identifiers as a statement fragment* (a closed value object: text built only from fixed fragments and numbered parameters, never from a typed text, produced by the same builder as the list's condition and held to it by a test that the two are equal). The module that owns the value table embeds it as `fill_id in (<fragment>)`. Neither module names the other's table; an architecture test names the one class that embeds a fragment. A second rule for who may see a record is not written.
3. **Migration notes for R1** (not added now): the corrected delete (`and deleted_at is null`, in the statement, no migration); the index `(tenant_id, owner_object, owner_id, period, id) where label_id is not null and part = 'VALUE'` for the points list (it turned 121 to 414 ms into 16 ms and made T5 stable); the index `(tenant_id, owner_object, owner_id, context_dimension, context_period, label_id, period) where label_id is not null` for one plant's table (optional: it took (b) from 139 to 56 ms; (b) passes without it); keep `sheet_fill_value_label` unchanged (it serves (a)). A list template's plant-head first page (reported, not judged: 551 to 1,300 ms in every state) needs an index that leads with the plant; decide it when the list datasets are designed.
4. **Do not use B or C.** B is plan-sensitive in the mode the application's driver uses; C is incomplete over 50,000 headers and 10 to 30 times slower.
5. **Do not use D as the main way.** It is fast to read (7 to 32 ms) and cheap to keep (+2 ms), but its security is by plant, so it cannot answer a viewer who sees one fill-in by an explicit share, nor the points list; making it answer would need a second rule for who sees a record, which ADR-0115 forbids. It stays the documented fallback if a report ever needs more than candidate A gives (a measure the rows cannot answer fast enough), with the restriction written in the report ("totals by plant rights only").
6. **Left unanswered:** 10 million records in one object; totals over a viewer who reaches tens of thousands of records through shares (V3 here reaches 330); the cost of a second organization's load at the same time (the second organization was loaded, and proved isolated, but not driven); the application's own time and the HTTP layer.

## How this measurement could mislead, and what was done

- **A warm cache** flatters repeated runs: the first call of each series after a container restart is recorded apart (`first_ms`), three runs in different states are reported, and a number that depends on the state is not called a pass.
- **A plan that follows the statistics:** `ANALYZE` after the load, a vacuum before the A/B, the plan of every statement printed; the generic-plan switch was measured on purpose.
- **Row level security off for the owner:** the runner refuses to run as a role that could bypass it; all numbers are the application role's.
- **Simple viewers:** the viewers have several groups, nested role chains, subordinates and shares spread over plants; V2's own statement reads 1,689 identifiers.
- **A too even shape:** plants differ in size, statuses are mixed, 5 percent of values are blank.
- **Faults of the harness found and corrected before the verdict**, each written here: query (b) missed `label_id is not null`; the concurrent-load window was 0.6 s (now 30 s with 1,000 repeats); the first candidate D trigger scanned the table (fixed in the scratch trigger); one run was stopped because B on the points list took minutes per viewer (now a 5 s cap, recorded as "too slow"). Superseded runs are kept in `results/` (`aborted-run1`, `run1-t7`, `run3-repeat`).

## Consequences

- R1 starts with the corrected delete and the seam of point 2, and owns the two migrations of point 3.
- The harness stays as the regression suite of the report engine (R1 repeats T1 to T8 through the real engine).
- Nothing in the product changed in this sprint.
