import type { ReportDefinitionView } from "@/lib/reports/types";
import { place, type Change, type GridBounds, type Placed } from "./gridModel";
import {
  HEADING_SIZE,
  HEADING_STYLE,
  NOTE_SIZE,
  NOTE_STYLE,
  REPORT_TILE,
  REPORT_TILE_SIZE,
  TEXT_TILE,
  UNAVAILABLE_STATE,
  type DashboardFilterStart,
  type DashboardOpenView,
  type DashboardRequest,
  type DashboardTile,
} from "./shape";

/**
 * What a person is choosing while they build a dashboard (R3, ADR-0316, ADR-0132): interface state, kept in the page and
 * turned into the API's shape on Save, and back from what the server sent. The server's closed shape and its checks are
 * the judge; this only holds the draft and says what changed. A tile keeps the report the server described for the
 * person (its name and chart), so a tile just added can be drawn before anything is saved.
 */
export interface TileDraft extends Placed {
  kind: string;
  reportId?: string;
  text?: string;
  style?: string;
  title?: string;
  /** Whether the person can open the report: false for a tile they may mend and not read. */
  unavailable: boolean;
  /** What the server described of the report, when the person can open it. */
  report?: ReportDefinitionView;
}

export interface DashboardState {
  id?: string;
  version?: number;
  name: string;
  scope: "PERSONAL" | "SHARED";
  tiles: TileDraft[];
  /** The filters the dashboard offers and the values each starts with. */
  filters: DashboardFilterStart[];
}

export function emptyState(): DashboardState {
  return { name: "", scope: "PERSONAL", tiles: [], filters: [] };
}

/** The draft of a dashboard the server sent, tile for tile as it was saved. */
export function fromOpenView(view: DashboardOpenView): DashboardState {
  return {
    id: view.id,
    version: view.version,
    name: view.name ?? "",
    scope: view.scope === "SHARED" ? "SHARED" : "PERSONAL",
    tiles: (view.tiles ?? []).map((entry) => {
      const tile = entry.tile ?? {};
      return {
        key: tile.key ?? "",
        kind: tile.kind ?? "",
        reportId: tile.reportId,
        text: tile.text,
        style: tile.style,
        title: tile.title,
        x: tile.x ?? 0,
        y: tile.y ?? 0,
        w: tile.w ?? 1,
        h: tile.h ?? 1,
        unavailable: entry.state === UNAVAILABLE_STATE,
        report: entry.report,
      };
    }),
    filters: (view.filters ?? []).map((filter) => ({ ...filter, plants: [...(filter.plants ?? [])] })),
  };
}

function toTile(draft: TileDraft): DashboardTile {
  const tile: DashboardTile = { key: draft.key, kind: draft.kind, x: draft.x, y: draft.y, w: draft.w, h: draft.h };
  if (draft.kind === REPORT_TILE) {
    tile.reportId = draft.reportId;
    if (draft.title) {
      tile.title = draft.title;
    }
  } else {
    tile.text = draft.text;
    tile.style = draft.style;
  }
  return tile;
}

/** The body Save sends: nothing the draft holds only for drawing (the report, the unavailable mark) goes with it. */
export function toRequest(state: DashboardState): DashboardRequest {
  return {
    name: state.name.trim(),
    scope: state.scope,
    version: state.version,
    definition: {
      formatVersion: 1,
      tiles: state.tiles.map(toTile),
      filters: state.filters.map((filter) => ({
        dimension: filter.dimension,
        ...((filter.plants ?? []).length > 0 ? { plants: filter.plants } : {}),
        ...(filter.fromMonth ? { fromMonth: filter.fromMonth, toMonth: filter.toMonth } : {}),
        ...(filter.width ? { width: filter.width } : {}),
      })),
    },
  };
}

/** A copy of a dashboard as a new personal one: the tiles the person was shown, under a new name. */
export function copyOf(state: DashboardState): DashboardState {
  return {
    ...state,
    id: undefined,
    version: undefined,
    name: `${state.name} copy`.slice(0, 80),
    scope: "PERSONAL",
    tiles: state.tiles.filter((tile) => !tile.unavailable),
  };
}

/** What "unsaved changes" compares: the request without anything only drawn. */
export function snapshotOf(state: DashboardState): string {
  return JSON.stringify(toRequest(state));
}

function placed(state: DashboardState, change: Change<TileDraft>): { state: DashboardState; reason?: string } {
  return change.ok ? { state: { ...state, tiles: change.tiles } } : { state, reason: change.reason };
}

/** Adds a saved report in the first free place. */
export function addReport(state: DashboardState, report: ReportDefinitionView, key: string, bounds: GridBounds) {
  return placed(
    state,
    place(
      state.tiles,
      { key, kind: REPORT_TILE, reportId: report.id, unavailable: false, report, ...REPORT_TILE_SIZE },
      bounds,
    ),
  );
}

/** Adds a heading or a note in the first free place. */
export function addText(state: DashboardState, heading: boolean, key: string, bounds: GridBounds) {
  const size = heading ? HEADING_SIZE : NOTE_SIZE;
  return placed(
    state,
    place(
      state.tiles,
      { key, kind: TEXT_TILE, text: heading ? "Heading" : "Note", style: heading ? HEADING_STYLE : NOTE_STYLE, unavailable: false, ...size },
      bounds,
    ),
  );
}

/** Replaces the tiles after a grid change; a change that was refused leaves the draft as it was and says why. */
export function withGrid(state: DashboardState, change: Change<TileDraft>) {
  return placed(state, change);
}

export function editTile(state: DashboardState, key: string, patch: Partial<Pick<TileDraft, "title" | "text">>): DashboardState {
  return { ...state, tiles: state.tiles.map((tile) => (tile.key === key ? { ...tile, ...patch } : tile)) };
}

/** Offers a filter (starting with no values) or stops offering it. */
export function toggleFilter(state: DashboardState, dimension: string, on: boolean): DashboardState {
  const without = state.filters.filter((filter) => filter.dimension !== dimension);
  return { ...state, filters: on ? [...without, { dimension, plants: [] }] : without };
}

/** Sets the values a filter starts with. */
export function startFilter(state: DashboardState, start: DashboardFilterStart): DashboardState {
  // The width a person chose stays when the starting values change.
  return {
    ...state,
    filters: state.filters.map((filter) =>
      filter.dimension === start.dimension ? { ...start, width: start.width ?? filter.width } : filter,
    ),
  };
}

/** Sets how many of the twelve columns a filter takes; none puts it back to the usual width. The server judges the number. */
export function widenFilter(state: DashboardState, dimension: string, width: number | undefined): DashboardState {
  return {
    ...state,
    filters: state.filters.map((filter) => (filter.dimension === dimension ? { ...filter, width } : filter)),
  };
}
