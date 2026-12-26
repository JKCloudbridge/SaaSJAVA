"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { dashboardFilters, readDashboard } from "@/lib/dashboards/dashboardApi";
import { fromOpenView, type TileDraft } from "@/lib/dashboards/dashboardState";
import { NO_FILTERS, startingValues, type FilterValues } from "@/lib/dashboards/filterModel";
import { createLimiter, RUNS_AT_ONCE } from "@/lib/dashboards/limiter";
import type { DashboardFiltersView, DashboardOpenView } from "@/lib/dashboards/shape";
import { refusalLines } from "@/lib/dashboards/words";
import { DashboardFilterBar } from "./DashboardFilterBar";
import { DashboardGrid } from "./DashboardGrid";
import { DashboardTileBody } from "./DashboardTileBody";

/** The words that name a tile to assistive technology. */
export function tileName(tile: TileDraft): string {
  return tile.title || tile.report?.name || tile.text || (tile.unavailable ? "Unavailable report" : "Tile");
}

/**
 * A saved dashboard drawn for reading (R3, ADR-0316): the one component R4 and the home pages place. It reads the
 * dashboard (judged by the server for this person: a tile whose report they cannot open is not in it), reads the filters
 * the server describes and draws each tile with its own run, at most four at a time. A viewer's filter choice is theirs:
 * it is told to the page (`onFilters`) so it can live in the address, and the server runs each tile again with it added.
 * It draws no edit control and decides nothing.
 *
 * @param initial what the viewer chose already (from the address); the dashboard's starting values when none
 * @param onLoaded told the dashboard once it is read (the page needs its name, version and whether it is editable)
 */
export function Dashboard({
  application,
  dashboardId,
  initial,
  onFilters,
  onLoaded,
  testId = "dashboard",
}: {
  application: string;
  dashboardId: string;
  initial?: FilterValues;
  onFilters?: (values: FilterValues) => void;
  onLoaded?: (view: DashboardOpenView) => void;
  testId?: string;
}) {
  const [view, setView] = useState<DashboardOpenView | undefined>();
  const [offered, setOffered] = useState<DashboardFiltersView | undefined>();
  const [failure, setFailure] = useState<string[]>([]);
  const [values, setValues] = useState<FilterValues | undefined>(initial);
  const [limiter] = useState(() => createLimiter(RUNS_AT_ONCE));
  const loaded = useRef(onLoaded);
  useEffect(() => {
    loaded.current = onLoaded;
  });

  useEffect(() => {
    let current = true;
    void Promise.all([readDashboard(application, dashboardId), dashboardFilters(application)]).then(([opened, filters]) => {
      if (!current) {
        return;
      }
      if (!opened.ok) {
        setFailure(refusalLines(opened.failure));
        return;
      }
      if (!filters.ok) {
        setFailure(refusalLines(filters.failure));
        return;
      }
      setView(opened.data.data);
      setOffered(filters.data.data);
      setFailure([]);
      loaded.current?.(opened.data.data);
    });
    return () => {
      current = false;
    };
  }, [application, dashboardId]);

  const state = useMemo(() => (view ? fromOpenView(view) : undefined), [view]);
  const filters = useMemo(() => offered?.filters ?? [], [offered]);
  const chosen = useMemo(() => values ?? (state ? startingValues(state.filters, filters) : NO_FILTERS), [values, state, filters]);
  const shown = useMemo(() => (state?.filters ?? []).map((filter) => filter.dimension ?? ""), [state]);
  const widths = useMemo(() => Object.fromEntries((state?.filters ?? []).map((filter) => [filter.dimension ?? "", filter.width])), [state]);

  if (failure.length > 0) {
    return (
      <ul className="form-message" role="alert" data-testid={`${testId}-failure`}>
        {failure.map((line) => (
          <li key={line}>{line}</li>
        ))}
      </ul>
    );
  }
  if (!view || !state) {
    return (
      <p className="hint" role="status">
        Loading the dashboard…
      </p>
    );
  }
  return (
    <div className="stack" data-testid={testId}>
      <DashboardFilterBar
        offered={filters}
        shown={shown}
        widths={widths}
        values={chosen}
        onChange={(next) => {
          setValues(next);
          onFilters?.(next);
        }}
      />
      {state.tiles.length === 0 ? (
        <p className="empty-state">This dashboard has nothing on it yet.</p>
      ) : (
        <DashboardGrid
          tiles={state.tiles}
          name={tileName}
          tile={(tile) => (
            <DashboardTileBody application={application} tile={tile} values={chosen} offered={filters} limiter={limiter} />
          )}
        />
      )}
    </div>
  );
}
