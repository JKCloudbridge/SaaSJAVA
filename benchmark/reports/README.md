# Sprint R0: totals by group over fill-in values, under record security, at volume

A measurement, not a product feature. **Outside the Maven build and outside CI**; nothing here is part of the application.
Question: can totals by group (plant, month, label), counted only over what the viewer may see, be fast enough at realistic
volume, and which way of doing it? Thresholds: [THRESHOLDS.md](THRESHOLDS.md), frozen before the first number. The result and
the decision for R1 are in the ADR of this sprint; the numbers of each run are in `results/` (ignored by git).

## What it uses of the product
The schema is the repository's own migrations V001 to V103 plus the manual role migration M001, applied to a scratch
PostgreSQL 18 container; every measured statement runs as `platform_app` (no bypass of row level security, forced on all
tables) after setting the organization like the application does. The security condition is the product's own: the
viewer's description is made by the product's resolver (`ReportViewers`, compiled into the resolver's package because the
resolver is package private), turned into a plan by `AdmissionPlans` and into statement text by `JsonbQuerySql`. If any of
those classes change shape the harness stops compiling; it can not drift silently.

## Run it (Docker, JDK 25, Maven wrapper; PowerShell, from `platform/`)
```powershell
.\benchmark\reports\run-reports-benchmark.ps1 -Phase Setup      # container, migrations, generated data
.\benchmark\reports\run-reports-benchmark.ps1 -Phase Run        # queries a to d, list shape and the concurrent load (T7)
.\benchmark\reports\run-reports-benchmark.ps1 -Phase Run -Mode custom   # the driver without reusable plans
.\benchmark\reports\run-reports-benchmark.ps1 -Phase Advised    # adds the two scratch indexes of sql/30 and runs again
.\benchmark\reports\run-reports-benchmark.ps1 -Phase Rollup     # candidate D (scratch triggers) and T10; changes data: run last
.\benchmark\reports\run-reports-benchmark.ps1 -Phase Engine     # Sprint R1: T1 to T8 again through the report engine's own statements (applies V104 first; changes the scratch data a little)
.\benchmark\reports\run-reports-benchmark.ps1 -Phase Cleanup    # remove the container and its data
```
Data is generated (generated names only: `tenant-a`, `plant-01`, ...). The scratch container publishes PostgreSQL on
127.0.0.1:55433 with the password `bench` (a throw-away container; nothing real is in it).

## Files
`sql/10-load.sql` generator, `sql/20-candidate-d.sql` rolled-up table and its triggers (scratch, never a migration),
`sql/30-advised-indexes.sql` the two indexes R1 may add, `java/` the viewer builder and the runner, `results/` output
(`raw-<mode>.csv`, `plans-<mode>.txt`, `log-<mode>.txt`).
