# Sprint R0: thresholds (frozen 2026-12-23, before any measurement; never moved after a number is seen)

Rule (as ADR-0082): a candidate passes only if every threshold that applies to it is met, exactly as written, in a
run of the unmodified harness. A query that was not run is "not measured", not a pass. If a threshold was badly chosen,
the result says so and the candidate is still judged as written.

How a number is made: p95 over 50 runs after 5 warm-up runs, rotating the label, the year and the plant so that one
cached plan or page cannot flatter it. The first run after a restart of the container is reported separately and not
judged. Times are measured by the Java runner through JDBC (the application's own driver), so the loopback network is
included.

| Id | Query | Viewer, size | Limit |
|----|-------|--------------|-------|
| T1 | (a) one label by plant and month, one year, approved only | administrator, monthly shape | p95 <= 300 ms |
| T2 | (a) | plant head, monthly shape | p95 <= 300 ms |
| T2b | (a) | member by shares (viewer 3), monthly shape | p95 <= 800 ms |
| T3 | (b) the 60 x 12 table of one template, one plant | plant head, yearly shape | p95 <= 500 ms |
| T4 | (c) count of fill-ins by status and plant | administrator and plant head <= 300 ms; viewer 3 <= 800 ms | p95 |
| T5 | (d) first page of the points list (50 rows, cursor), and pages 2 to 20 | administrator and plant head | each page p95 <= 200 ms |
| T6 | cost of the security condition alone | viewers 1 and 2 | with <= 2 x without, or <= 25 ms more, whichever is larger |
| T7 | (a) while 20 sessions save fill-ins (one save every 100 ms each) | plant head | p95 <= 1.5 x idle p95 |
| T8 | any of (a) to (d) | viewer 4 (a real condition that matches nothing) | p95 <= 100 ms |
| T9 | memory held by the Java side of a way | any | <= 64 MB live at one time |
| T10 | candidate D only: cost of keeping the rolled-up table, and its correctness | saves | <= 20 ms more per save; totals equal a full recount after 1,000 saves, approvals and corrections |

Candidate C (Java) also fails a query if it reaches the 50,000-row scan limit before it has read everything (the
answer would be incomplete). Candidate D is judged on the viewers it can answer; the viewers it cannot answer are
listed as failures of coverage.

Shapes: monthly 50,000 fill-ins x 40 values; yearly 2,000 fill-ins x 1,440 rows (720 values + 720 targets); list shape
(reported, not judged) 300 fill-ins x 2,000 rows x 3 labelled columns; a second organization at half the monthly size.

## Added before the first measurement (2026-12-23): which indexes a pass is judged on
Every threshold is first judged on the indexes the product has today (V101 as it is). A second set of rows is then
measured after two scratch indexes (sql/30-advised-indexes.sql) that R1 could add; those rows are labelled
"advised" and a candidate that passes only with them is reported as "passes with the advised indexes", never as a
plain pass. The thresholds themselves are the same in both.
