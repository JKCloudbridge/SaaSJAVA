<#
.SYNOPSIS
    Sprint R0: totals by group over fill-in values under record security, at volume. Outside the Maven build and
    outside CI on purpose. Builds a scratch PostgreSQL 18 container with the repository's real migrations, loads
    generated data (generated names only), and runs the Java runner. Results go to results\<time>\.
.EXAMPLE
    .\run-reports-benchmark.ps1 -Phase Setup      # container, migrations, data (about 10 minutes)
    .\run-reports-benchmark.ps1 -Phase Run        # the measurements, default driver mode (idle, then loaded)
    .\run-reports-benchmark.ps1 -Phase Run -Mode custom
    .\run-reports-benchmark.ps1 -Phase Advised    # adds the two scratch indexes, then runs again into results\<time>-advised
    .\run-reports-benchmark.ps1 -Phase Rollup     # installs candidate D (scratch triggers) and measures it
    .\run-reports-benchmark.ps1 -Phase Engine     # Sprint R1: the same questions through the report engine's own statements
    .\run-reports-benchmark.ps1 -Phase Cleanup    # removes the container and its data
#>
[CmdletBinding()]
param(
    [ValidateSet('Setup', 'Run', 'Advised', 'Rollup', 'Engine', 'Cleanup')][string]$Phase = 'Run',
    [ValidateSet('default', 'custom')][string]$Mode = 'default',
    [int]$Runs = 50,
    [string]$Only = 'a,b,c,d,list,t7',
    [string]$Memory = '6g',
    [int]$Cpus = 6
)
Set-StrictMode -Version 2.0
$ErrorActionPreference = 'Stop'
$Container = 'platform-r0-pg'
$Volume = 'platform-r0-data'
$Root = $PSScriptRoot
$Repo = Split-Path (Split-Path $Root -Parent) -Parent
$env:MSYS_NO_PATHCONV = '1'
function Say($t) { Write-Host ("[{0}] {1}" -f (Get-Date -Format 'HH:mm:ss'), $t) }
function Psql([string]$args2) { & docker exec $Container psql -X -q -U postgres -d bench -v ON_ERROR_STOP=1 @($args2 -split ' ') }

if ($Phase -eq 'Cleanup') {
    & docker rm -f $Container 2>$null | Out-Null
    & docker volume rm -f $Volume 2>$null | Out-Null
    Say 'Container and data removed.'
    return
}

if ($Phase -eq 'Setup') {
    & docker info --format '{{.ServerVersion}}' | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Docker is not running. Start Docker Desktop and try again.' }
    & docker rm -f $Container 2>$null | Out-Null
    & docker volume rm -f $Volume 2>$null | Out-Null
    $settings = @('shared_buffers=2GB', 'effective_cache_size=4GB', 'work_mem=16MB', 'maintenance_work_mem=512MB',
        'max_wal_size=8GB', 'min_wal_size=1GB', 'checkpoint_timeout=15min', 'random_page_cost=1.1',
        'effective_io_concurrency=200', 'max_connections=200', 'max_parallel_workers_per_gather=2', 'jit=off', 'track_io_timing=on')
    $run = @('run', '-d', '--name', $Container, '--memory', $Memory, '--cpus', "$Cpus", '--shm-size', '1g',
        '-p', '127.0.0.1:55433:5432', '-e', 'POSTGRES_PASSWORD=bench', '-e', 'POSTGRES_DB=bench', '-v', "${Volume}:/var/lib/postgresql", 'postgres:18')
    foreach ($s in $settings) { $run += @('-c', $s) }
    & docker @run | Out-Null
    for ($i = 0; $i -lt 60; $i++) { Start-Sleep -Seconds 2; & docker exec $Container pg_isready -U postgres -d bench -q 2>$null; if ($LASTEXITCODE -eq 0) { break } }
    Start-Sleep -Seconds 4
    & docker exec $Container mkdir -p /r0 | Out-Null
    & docker cp (Join-Path $Repo 'platform-app/src/main/resources/db/migration') "${Container}:/r0/migration" | Out-Null
    & docker cp (Join-Path $Repo 'db/manual') "${Container}:/r0/manual" | Out-Null
    & docker cp (Join-Path $Root 'sql') "${Container}:/r0/sql" | Out-Null
    Say 'Applying the repository migrations (real schema, row level security forced)'
    & docker exec $Container bash -c 'psql -X -q -U postgres -d bench -c "create table flyway_schema_history (installed_rank integer, version text, success boolean default true)" && for f in $(ls /r0/migration/V*.sql | sort); do psql -X -q -U postgres -d bench -v ON_ERROR_STOP=1 -1 -f $f >/dev/null || { echo FAILED $f; exit 1; }; done && psql -X -q -U postgres -d bench -v ON_ERROR_STOP=1 -f /r0/manual/M001__create_application_role.sql >/dev/null'
    if ($LASTEXITCODE -ne 0) { throw 'Migrations failed.' }
    & docker exec $Container psql -X -q -U postgres -d bench -c "alter role platform_app login password 'bench'" | Out-Null
    Say 'Loading the generated data'
    & docker exec $Container psql -X -q -U postgres -d bench -f /r0/sql/10-load.sql
    if ($LASTEXITCODE -ne 0) { throw 'Load failed.' }
    Say 'Setup done.'
    return
}

# --- compile the harness against the built application classes (needs the JDK and Maven) ---
Push-Location $Repo
try {
    & .\mvnw -q -B -ntp -pl platform-app -am compile -DskipTests
    if ($LASTEXITCODE -ne 0) { throw 'The application did not compile.' }
    & .\mvnw -q -B -ntp -pl platform-app dependency:build-classpath '-Dmdep.outputFile=target/r0-classpath.txt' '-Dmdep.includeScope=runtime'
    $cp = "platform-app/target/classes;platform-api-contract/target/classes;platform-shared-kernel/target/classes;" + (Get-Content -Raw 'platform-app/target/r0-classpath.txt').Trim()
    $classes = Join-Path $Root 'target/classes'
    New-Item -ItemType Directory -Force -Path $classes | Out-Null
    $sources = Get-ChildItem -Recurse -Path (Join-Path $Root 'java') -Filter *.java | ForEach-Object { $_.FullName }
    & javac -nowarn -d $classes -cp $cp @sources
    if ($LASTEXITCODE -ne 0) { throw 'The harness did not compile.' }
    $stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
    $suffix = ''
    if ($Phase -eq 'Advised') { Psql '-f /r0/sql/30-advised-indexes.sql'; $suffix = '-advised' }
    if ($Phase -eq 'Rollup') { & docker exec $Container psql -X -q -U postgres -d bench -v ON_ERROR_STOP=1 -f /r0/sql/20-candidate-d.sql; $Only = 'rollup'; $suffix = '-rollup' }
    $extra = @()
    if ($Phase -eq 'Engine') {
        # Sprint R1: migration V104 of the repository, then the yearly shape gets the first month of its financial year
        # (scratch data, the calendar year; the triggers are off for this one update).
        $has = (& docker exec $Container psql -X -A -t -U postgres -d bench -c "select count(*) from information_schema.columns where table_name = 'sheet_fill_value' and column_name = 'period_start_month'").Trim()
        if ($has -eq '0') {
            Get-Content -Raw (Join-Path $Repo 'platform-app/src/main/resources/db/migration/V104__add_period_start_month_to_fill_values.sql') | & docker exec -i $Container psql -X -q -U postgres -d bench -v ON_ERROR_STOP=1
            Say 'Giving the yearly values the first month of their financial year'
            & docker exec $Container psql -X -q -U postgres -d bench -v ON_ERROR_STOP=1 -c "set session_replication_role = replica; update sheet_fill_value set period_start_month = 1 where context_period like 'FY%'; analyze sheet_fill_value"
        }
        $Only = 'engine,t7e'; $suffix = '-engine'; $extra = @('savefix=on')
    }
    $out = Join-Path $Root "results/$stamp$suffix"
    Say "Running ($Mode, $Runs runs, $Only) into $out"
    & java '-Duser.timezone=UTC' '-Xmx2g' -cp "$classes;$cp" app.platform.data.internal.ReportsRunner $out "mode=$Mode" "runs=$Runs" "only=$Only" @extra
}
finally { Pop-Location }
