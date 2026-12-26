"use client";

import { useEffect, useMemo, useState, type DragEvent, type KeyboardEvent } from "react";
import { BuilderShell } from "@/components/builder/BuilderShell";
import { allReports } from "@/lib/reports/reportApi";
import type { ReportDefinitionView } from "@/lib/reports/types";
import { changeDashboard, createDashboard, dashboardFilters, readDashboard } from "@/lib/dashboards/dashboardApi";
import {
  addReport,
  addText,
  editTile,
  emptyState,
  fromOpenView,
  snapshotOf,
  startFilter,
  toRequest,
  toggleFilter,
  widenFilter,
  withGrid,
  type DashboardState,
  type TileDraft,
} from "@/lib/dashboards/dashboardState";
import { startOf, startingValues, type FilterValues } from "@/lib/dashboards/filterModel";
import { grow, nextKey, nudge, remove, resize, type Change, type GridBounds } from "@/lib/dashboards/gridModel";
import { createLimiter, RUNS_AT_ONCE } from "@/lib/dashboards/limiter";
import { FILTER_COLUMNS, FILTER_DEFAULT_SPAN, REPORT_TILE, type DashboardFiltersView } from "@/lib/dashboards/shape";
import { refusalLines } from "@/lib/dashboards/words";
import { useOffers } from "@/lib/session/SessionProvider";
import { DashboardFilterBar } from "./DashboardFilterBar";
import { DashboardGrid } from "./DashboardGrid";
import { DashboardTileBody } from "./DashboardTileBody";
import { tileName } from "./Dashboard";

const DRAG_TYPE = "text/plain";

/**
 * The screen where a person arranges a dashboard (R3, ADR-0316, ADR-0132): the saved reports they may open and two kinds
 * of text on the left, the grid in the middle, the dashboard's own settings and the selected tile's on the right. The
 * draft is interface state, turned into the server's closed shape on Save; the server judges it again and its words are
 * shown with the place that is wrong, with the work kept. **A drag is never the only way**: every tile is added by a
 * button, a key or a drag, and moved, made bigger or smaller and taken out by buttons and by the keys (the arrows move,
 * with Shift they resize, Delete takes out). The page decides no permission: Save, and the choice of sharing, are drawn
 * only when the API's list of abilities does not rule them out, and the server decides anyway.
 */
export function DashboardBuilder({
  application,
  dashboardId,
  onSaved,
}: {
  application: string;
  dashboardId?: string;
  /** Told the identifier once a dashboard is saved, so the address can follow. */
  onSaved?: (id: string) => void;
}) {
  const canBuild = useOffers("dashboards.build");
  const canShare = useOffers("dashboards.share");
  const [offered, setOffered] = useState<DashboardFiltersView | undefined>();
  const [reports, setReports] = useState<ReportDefinitionView[]>([]);
  const [state, setState] = useState<DashboardState>(() => emptyState());
  const [snapshot, setSnapshot] = useState(() => snapshotOf(emptyState()));
  const [selected, setSelected] = useState<string | undefined>();
  const [problems, setProblems] = useState<string[]>([]);
  const [notice, setNotice] = useState<string | undefined>();
  const [busy, setBusy] = useState(false);
  const [limiter] = useState(() => createLimiter(RUNS_AT_ONCE));

  useEffect(() => {
    let current = true;
    void (async () => {
      const [filters, list, opened] = await Promise.all([
        dashboardFilters(application),
        allReports(application),
        dashboardId ? readDashboard(application, dashboardId) : Promise.resolve(undefined),
      ]);
      if (!current) {
        return;
      }
      if (filters.ok) {
        setOffered(filters.data.data);
      } else {
        setProblems(refusalLines(filters.failure));
      }
      if (list.ok) {
        setReports(list.data.reports);
      }
      if (opened) {
        if (opened.ok) {
          const next = fromOpenView(opened.data.data);
          setState(next);
          setSnapshot(snapshotOf(next));
        } else {
          setProblems(refusalLines(opened.failure));
        }
      }
    })();
    return () => {
      current = false;
    };
  }, [application, dashboardId]);

  const bounds: GridBounds | undefined = useMemo(
    () => (offered ? { columns: offered.columns ?? 12, maxTileRows: offered.maxTileRows ?? 8, maxTiles: offered.maxTiles ?? 24 } : undefined),
    [offered],
  );
  const filters = useMemo(() => offered?.filters ?? [], [offered]);
  const dirty = snapshotOf(state) !== snapshot;
  const start = useMemo(() => startingValues(state.filters, filters), [state.filters, filters]);
  const chosen = state.tiles.find((tile) => tile.key === selected);

  function apply(result: { state: DashboardState; reason?: string }, keep?: string) {
    setState(result.state);
    setNotice(result.reason);
    if (keep) {
      setSelected(keep);
    }
  }

  function add(report: ReportDefinitionView) {
    if (!bounds) {
      return;
    }
    const key = nextKey(state.tiles);
    const result = addReport(state, report, key, bounds);
    apply(result, result.reason ? undefined : key);
  }

  function addWords(heading: boolean) {
    if (!bounds) {
      return;
    }
    const key = nextKey(state.tiles);
    const result = addText(state, heading, key, bounds);
    apply(result, result.reason ? undefined : key);
  }

  function change(result: Change<TileDraft>, key: string) {
    apply(withGrid(state, result), key);
  }

  function takeOut(key: string) {
    setState({ ...state, tiles: remove(state.tiles, key) });
    setNotice(undefined);
    setSelected(undefined);
  }

  function onTileKey(tile: TileDraft, event: KeyboardEvent<HTMLElement>) {
    if (!bounds || event.target !== event.currentTarget) {
      return;
    }
    const steps: Record<string, [number, number]> = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] };
    const step = steps[event.key];
    if (step) {
      event.preventDefault();
      change(event.shiftKey ? grow(state.tiles, tile.key, step[0], step[1], bounds) : nudge(state.tiles, tile.key, step[0], step[1], bounds), tile.key);
    } else if (event.key === "Delete") {
      event.preventDefault();
      takeOut(tile.key);
    }
  }

  function dropOn(event: DragEvent<HTMLElement>) {
    event.preventDefault();
    const text = event.dataTransfer.getData(DRAG_TYPE);
    const report = reports.find((one) => `report:${one.id}` === text);
    if (report) {
      add(report);
    } else if (text === "heading" || text === "note") {
      addWords(text === "heading");
    }
  }

  async function save() {
    setBusy(true);
    setProblems([]);
    setNotice(undefined);
    const request = toRequest(state);
    const outcome = state.id ? await changeDashboard(application, state.id, request) : await createDashboard(application, request);
    setBusy(false);
    if (!outcome.ok) {
      setProblems(refusalLines(outcome.failure));
      return;
    }
    const next = fromOpenView(outcome.data.data);
    setState(next);
    setSnapshot(snapshotOf(next));
    setNotice("Saved.");
    onSaved?.(next.id ?? "");
  }

  const controls = (tile: TileDraft) => {
    if (!bounds) {
      return null;
    }
    const name = tileName(tile);
    const button = (label: string, run: () => void, text: string) => (
      <button type="button" aria-label={`${label} ${name}`} onClick={run}>
        {text}
      </button>
    );
    return (
      <span className="move-buttons">
        {button("Move left", () => change(nudge(state.tiles, tile.key, -1, 0, bounds), tile.key), "←")}
        {button("Move right", () => change(nudge(state.tiles, tile.key, 1, 0, bounds), tile.key), "→")}
        {button("Move up", () => change(nudge(state.tiles, tile.key, 0, -1, bounds), tile.key), "↑")}
        {button("Move down", () => change(nudge(state.tiles, tile.key, 0, 1, bounds), tile.key), "↓")}
        {button("Make narrower", () => change(grow(state.tiles, tile.key, -1, 0, bounds), tile.key), "−W")}
        {button("Make wider", () => change(grow(state.tiles, tile.key, 1, 0, bounds), tile.key), "+W")}
        {button("Make shorter", () => change(grow(state.tiles, tile.key, 0, -1, bounds), tile.key), "−H")}
        {button("Make taller", () => change(grow(state.tiles, tile.key, 0, 1, bounds), tile.key), "+H")}
        {button("Take out", () => takeOut(tile.key), "✕")}
      </span>
    );
  };

  return (
    <BuilderShell
      crumbs={[{ label: "Dashboards", href: "/dashboards" }, { label: state.name || "New dashboard" }]}
      title={state.name || "Dashboard builder"}
      backHref="/dashboards"
      dirty={dirty}
      busy={busy}
      saveLabel={state.id ? "Save changes" : "Save dashboard"}
      onSave={() => void save()}
      canSave={canBuild}
      testId="dashboard-builder"
    >
      {problems.length > 0 ? (
        <ul className="form-message" role="alert" data-testid="dashboard-problems">
          {problems.map((line) => (
            <li key={line}>{line}</li>
          ))}
        </ul>
      ) : null}
      {notice ? (
        <p role="status" className="hint" data-testid="dashboard-notice">
          {notice}
        </p>
      ) : null}
      <div className="dashboard-panes">
        <aside className="card dashboard-pane" aria-label="Add to the dashboard">
          <h2>Add</h2>
          <div className="stack">
            <button type="button" className="button button-secondary" draggable onDragStart={(event) => event.dataTransfer.setData(DRAG_TYPE, "heading")} onClick={() => addWords(true)}>
              Add a heading
            </button>
            <button type="button" className="button button-secondary" draggable onDragStart={(event) => event.dataTransfer.setData(DRAG_TYPE, "note")} onClick={() => addWords(false)}>
              Add a note
            </button>
          </div>
          <h3>Reports you can open</h3>
          {reports.length === 0 ? <p className="hint">No saved report yet. Build one on the Reports page.</p> : null}
          <ul className="report-items">
            {reports.map((report) => (
              <li key={report.id} className="report-item">
                <button
                  type="button"
                  className="link-button"
                  draggable
                  onDragStart={(event) => event.dataTransfer.setData(DRAG_TYPE, `report:${report.id}`)}
                  aria-label={`Add ${report.name}`}
                  onClick={() => add(report)}
                >
                  {report.name}
                </button>
                {report.status === "BROKEN" ? <span className="badge">Needs attention</span> : null}
              </li>
            ))}
          </ul>
        </aside>

        <div className="dashboard-canvas" onDragOver={(event) => event.preventDefault()} onDrop={dropOn} data-testid="dashboard-canvas">
          {state.tiles.length === 0 ? (
            <p className="empty-state">Add a report or a text from the left, or drop one here.</p>
          ) : (
            <DashboardGrid
              tiles={state.tiles}
              name={tileName}
              selected={selected}
              onSelect={setSelected}
              onTileKey={onTileKey}
              controls={controls}
              tile={(tile) => (
                <DashboardTileBody application={application} tile={tile} values={start} offered={filters} limiter={limiter} />
              )}
            />
          )}
        </div>

        <aside className="card dashboard-pane" aria-label="Properties">
          <h2>Dashboard</h2>
          <label className="field">
            Name
            <input value={state.name} maxLength={80} onChange={(event) => setState({ ...state, name: event.target.value })} />
          </label>
          <label className="field">
            Who can open it
            <select value={state.scope} onChange={(event) => setState({ ...state, scope: event.target.value === "SHARED" ? "SHARED" : "PERSONAL" })}>
              <option value="PERSONAL">Only me</option>
              <option value="SHARED" disabled={!canShare}>
                Everyone in the application
              </option>
            </select>
          </label>
          {filters.length > 0 ? (
            <fieldset className="dashboard-filter">
              <legend>Filters it offers</legend>
              {filters.map((view) => (
                <label key={view.key} className="check">
                  <input
                    type="checkbox"
                    checked={state.filters.some((one) => one.dimension === view.key)}
                    onChange={(event) => setState(toggleFilter(state, view.key ?? "", event.target.checked))}
                  />
                  {view.label}
                </label>
              ))}
            </fieldset>
          ) : null}
          {state.filters.length > 0 ? (
            <fieldset className="dashboard-filter" data-testid="dashboard-filter-widths">
              <legend>Width of each filter (columns of 12)</legend>
              {state.filters.map((one) => (
                <label key={one.dimension} className="field">
                  {filters.find((view) => view.key === one.dimension)?.label ?? one.dimension}
                  <input
                    type="number"
                    min={1}
                    max={FILTER_COLUMNS}
                    value={one.width ?? FILTER_DEFAULT_SPAN}
                    onChange={(event) =>
                      setState(widenFilter(state, one.dimension ?? "", event.target.value === "" ? undefined : Number(event.target.value)))
                    }
                  />
                </label>
              ))}
            </fieldset>
          ) : null}
          <DashboardFilterBar
            offered={filters}
            shown={state.filters.map((one) => one.dimension ?? "")}
            widths={Object.fromEntries(state.filters.map((one) => [one.dimension ?? "", one.width]))}
            values={start}
            legend="Starting values"
            testId="dashboard-starting-values"
            onChange={(values: FilterValues) => {
              let next = state;
              for (const view of filters.filter((one) => state.filters.some((filter) => filter.dimension === one.key))) {
                next = startFilter(next, startOf(view.key ?? "", view, values));
              }
              setState(next);
            }}
          />
          {chosen ? (
            <section className="stack" aria-label="The selected tile">
              <h3>{tileName(chosen)}</h3>
              {chosen.kind === REPORT_TILE ? (
                <label className="field">
                  Title shown on this dashboard
                  <input value={chosen.title ?? ""} maxLength={80} onChange={(event) => setState(editTile(state, chosen.key, { title: event.target.value || undefined }))} />
                </label>
              ) : (
                <label className="field">
                  Words
                  <input value={chosen.text ?? ""} onChange={(event) => setState(editTile(state, chosen.key, { text: event.target.value }))} />
                </label>
              )}
              {bounds ? (
                <div className="report-inline">
                  <label className="field">
                    Columns wide
                    <input
                      type="number"
                      min={1}
                      max={bounds.columns}
                      value={chosen.w}
                      onChange={(event) => change(resize(state.tiles, chosen.key, Number(event.target.value), chosen.h, bounds), chosen.key)}
                    />
                  </label>
                  <label className="field">
                    Rows high
                    <input
                      type="number"
                      min={1}
                      max={bounds.maxTileRows}
                      value={chosen.h}
                      onChange={(event) => change(resize(state.tiles, chosen.key, chosen.w, Number(event.target.value), bounds), chosen.key)}
                    />
                  </label>
                </div>
              ) : null}
            </section>
          ) : (
            <p className="hint">Choose a tile to change its title or its size.</p>
          )}
        </aside>
      </div>
    </BuilderShell>
  );
}
