"use client";

import Link from "next/link";
import { useMemo, useRef, useState } from "react";
import { ReportChart } from "@/components/reports/ReportChart";
import { filterLabels, tileNotes } from "@/lib/dashboards/words";
import { narrowingKey, narrowingOf, type FilterValues } from "@/lib/dashboards/filterModel";
import type { Limiter } from "@/lib/dashboards/limiter";
import { HEADING_STYLE, REPORT_TILE, type DashboardFilterView } from "@/lib/dashboards/shape";
import type { TileDraft } from "@/lib/dashboards/dashboardState";
import { filteredListHref } from "@/lib/records/paths";
import { collectPages, runPage, type Collected } from "@/lib/reports/reportApi";
import { useCollected } from "@/lib/reports/useCollected";

/**
 * What one tile of a dashboard shows (R3, ADR-0316): a heading or a note as text (data, never markup), a tile whose
 * report the person may mend but not read as one plain sentence (the same words whether it was removed or cannot be
 * opened), or a saved report run for the person who is looking, with the dashboard's filters added by the server. Each
 * tile has its own state: one that fails shows its own words and a Retry, and the others stay. An answer to an older
 * question is dropped (`useCollected`). The tile decides nothing and filters no number.
 */
export function DashboardTileBody({
  application,
  tile,
  values,
  offered,
  limiter,
}: {
  application: string;
  tile: TileDraft;
  /** What the person chose for the filters; the tile asks the server for exactly that, and the server does the narrowing. */
  values: FilterValues;
  offered: readonly DashboardFilterView[];
  limiter: Limiter;
}) {
  if (tile.kind !== REPORT_TILE) {
    return tile.style === HEADING_STYLE ? (
      <h3 className="dashboard-heading">{tile.text}</h3>
    ) : (
      <p className="dashboard-note">{tile.text}</p>
    );
  }
  if (tile.unavailable || !tile.report) {
    return (
      <p className="hint dashboard-unavailable" data-testid={`dashboard-unavailable-${tile.key}`}>
        This report is not available. It was removed, or you cannot open it.
      </p>
    );
  }
  if (tile.report.status === "BROKEN") {
    return (
      <p role="alert" className="form-message" data-testid={`dashboard-broken-${tile.key}`}>
        This report cannot be drawn now. {(tile.report.problems ?? []).map((problem) => problem.words).join(" ")}
      </p>
    );
  }
  return <RunningReport application={application} tile={tile} values={values} offered={offered} limiter={limiter} />;
}

function RunningReport({
  application,
  tile,
  values,
  offered,
  limiter,
}: {
  application: string;
  tile: TileDraft;
  values: FilterValues;
  offered: readonly DashboardFilterView[];
  limiter: Limiter;
}) {
  // The filters the server said this report cannot be narrowed by: asking again with them would repeat an answer.
  const [skipped, setSkipped] = useState<string[]>([]);
  const answers = useRef(new Map<string, Collected>());
  const narrowing = useMemo(() => narrowingOf(values, offered, skipped), [values, offered, skipped]);
  const [attempt, setAttempt] = useState(0);
  const report = tile.report;
  const reportId = tile.reportId ?? "";
  const key = `${application}:${reportId}:${report?.version ?? ""}:${narrowingKey(narrowing)}:${attempt}`;
  const run = useCollected(() => {
    const known = answers.current.get(key);
    if (known) {
      return Promise.resolve({ ok: true as const, data: known });
    }
    return limiter.run(async () => {
      const outcome = await collectPages((cursor) => runPage(application, reportId, cursor, narrowing));
      if (outcome.ok) {
        answers.current.set(key, outcome.data);
        const not = outcome.data.narrowed?.notApplied ?? [];
        if (not.some((one) => !skipped.includes(one))) {
          // The same numbers, and the words about the filter, are what the question without it will show.
          const without = narrowingOf(values, offered, [...skipped, ...not]);
          answers.current.set(`${application}:${reportId}:${report?.version ?? ""}:${narrowingKey(without)}:${attempt}`, outcome.data);
          setSkipped((before) => [...new Set([...before, ...not])]);
        }
      }
      return outcome;
    });
  }, key);
  const labels = useMemo(() => filterLabels(offered), [offered]);
  const words = useMemo(() => {
    const own: Record<string, string> = {};
    (report?.definition?.measures ?? []).forEach((measure, at) => {
      if (measure.title) {
        own[`m${at}`] = measure.title;
      }
    });
    return own;
  }, [report]);
  // A title the person gave the tile wins over the report's own.
  const chart = useMemo(
    () => (report?.definition?.chart && tile.title ? { ...report.definition.chart, title: tile.title } : report?.definition?.chart),
    [report, tile.title],
  );
  if (run.failure) {
    return (
      <div className="stack" data-testid={`dashboard-failed-${tile.key}`}>
        <p role="alert" className="form-message">
          {run.failure.message}
        </p>
        <button
          type="button"
          className="button button-secondary"
          onClick={() => {
            answers.current.delete(key);
            setAttempt((count) => count + 1);
          }}
        >
          Try this tile again
        </button>
      </div>
    );
  }
  const object = report?.definition?.dataset?.object;
  return (
    <>
      <ReportChart
        chart={chart}
        table={run.collected?.table ?? { columns: [], rows: [] }}
        titles={words}
        notes={tileNotes(run.collected, labels)}
        missing={run.collected?.missing}
        loading={run.loading}
        testId={`dashboard-tile-${tile.key}`}
      />
      {object && run.collected?.opens && !run.loading ? <Opens object={object} table={run.collected.table} opens={run.collected.opens} /> : null}
    </>
  );
}

/**
 * The lists behind the numbers of a tile (AP6): one link for a single number, one for each group otherwise. The server
 * gave the filter each was counted with, so the list holds exactly those records.
 */
function Opens({ object, table, opens }: { object: string; table: Collected["table"]; opens: NonNullable<Collected["opens"]> }) {
  if (opens.length === 1 && table.columns.every((column) => column.role !== "DIMENSION")) {
    return (
      <p className="dashboard-opens">
        <Link href={filteredListHref(object, opens[0])}>Show the list</Link>
      </p>
    );
  }
  return (
    <ul className="dashboard-opens">
      {table.rows.slice(0, opens.length).map((row, at) => (
        <li key={at}>
          <Link href={filteredListHref(object, opens[at])}>
            {row[0] ?? "None"}: {row[row.length - 1] ?? "0"}
          </Link>
        </li>
      ))}
    </ul>
  );
}
