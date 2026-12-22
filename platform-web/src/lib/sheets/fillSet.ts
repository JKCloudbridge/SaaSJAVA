import {
  canonicalFillText,
  explainFillPlace,
  fromApiFill,
  problemsByCell,
  reapplyFill,
  sameFill,
  toApiFill,
} from "./fillModel";
import type { FillDoc } from "./fillTypes";
import type { GridDoc } from "./types";

/**
 * The cells of a whole fill-in: one entry for each tab that takes a fill-in, in the order of the Revision it is pinned to
 * (SH7, ADR-0264). Fill format 3 already is a list of sheets, so a fill-in of one tab is a set of one and is written exactly
 * as it always was. Everything here is pure; the rules of a cell stay in `fillModel`, which works on one tab at a time, and
 * the server decides again on every save.
 */
export interface FillSet {
  /** The keys of the tabs that take a fill-in, in the order the server sends and expects them. */
  order: string[];
  /** The cells of each of those tabs, by key. */
  fills: Record<string, FillDoc>;
}

/** What a tab holds before anything is typed. */
export function emptyFill(key: string): FillDoc {
  return { formatVersion: 3, sheetKey: key, rows: [] };
}

/**
 * Reads the cells document of the API into a set. An entry that names no sheet is taken for the sheet `fallbackKey`
 * (a fill-in of one tab that an older answer left unnamed); an entry that repeats a key is ignored.
 */
export function fromApiFillSet(raw: unknown, fallbackKey = "main"): FillSet {
  const source = typeof raw === "object" && raw !== null ? (raw as { sheets?: unknown }) : {};
  const order: string[] = [];
  const fills: Record<string, FillDoc> = {};
  for (const entry of Array.isArray(source.sheets) ? source.sheets : []) {
    const read = fromApiFill({ sheets: [entry] });
    const key = read.sheetKey ?? fallbackKey;
    if (key in fills) {
      continue;
    }
    order.push(key);
    fills[key] = { ...read, sheetKey: key };
  }
  return { order, fills };
}

/** The set with an empty entry for each of `keys` that has none, and no entry for a key that is not in `keys`. */
export function withTabs(set: FillSet, keys: readonly string[]): FillSet {
  const fills: Record<string, FillDoc> = {};
  for (const key of keys) {
    fills[key] = set.fills[key] ?? emptyFill(key);
  }
  return { order: [...keys], fills };
}

/**
 * The cells of a fill-in as the editor starts from them, for the tabs of the template it is pinned to. A template of one tab
 * that takes a fill-in names its tab by the sheet, whatever key an answer gave the entry (as every screen did before SH7);
 * with several, the server's entries are the tabs that take a fill-in, each present even when it holds nothing yet.
 */
export function initialFillSet(raw: unknown, tabs: readonly { key: string; fillable: boolean }[]): FillSet {
  const read = fromApiFillSet(raw, tabs[0]?.key);
  const only = tabs.length === 1 && tabs[0]?.fillable ? tabs[0].key : null;
  if (only !== null) {
    const first = read.order[0];
    return { order: [only], fills: { [only]: { ...(first ? read.fills[first] : undefined) ?? emptyFill(only), sheetKey: only } } };
  }
  const fillable = tabs.filter((tab) => tab.fillable).map((tab) => tab.key);
  return withTabs(read, read.order.length > 0 ? read.order.filter((key) => fillable.includes(key)) : fillable);
}

/** The cells as they go to the server: fill format 3 names each sheet and holds its rows inside it. */
export function toWireSet(grids: Readonly<Record<string, GridDoc>>, set: FillSet): unknown {
  return {
    formatVersion: 3,
    sheets: set.order.map((key) => {
      const body = toApiFill(grids[key]!, set.fills[key] ?? emptyFill(key));
      return { key, rows: body.rows };
    }),
  };
}

/** The text of the whole fill-in with every object's keys in order: used to tell whether there is something to save. */
export function canonicalFillSetText(grids: Readonly<Record<string, GridDoc>>, set: FillSet): string {
  return set.order.map((key) => `${key}\n${canonicalFillText(grids[key]!, set.fills[key] ?? emptyFill(key))}`).join("\n");
}

/** Whether two sets mean the same thing, tab by tab. */
export function sameFillSet(grids: Readonly<Record<string, GridDoc>>, a: FillSet, b: FillSet): boolean {
  if (a === b) {
    return true;
  }
  return (
    a.order.length === b.order.length &&
    a.order.every((key, at) => key === b.order[at] && sameFill(grids[key]!, a.fills[key] ?? emptyFill(key), b.fills[key] ?? emptyFill(key)))
  );
}

/** Reapplies only the local changes of each tab to the latest server document, keeping unrelated remote edits. */
export function reapplyFillSet(
  grids: Readonly<Record<string, GridDoc>>,
  base: FillSet,
  local: FillSet,
  remote: FillSet,
): FillSet {
  const fills: Record<string, FillDoc> = {};
  for (const key of remote.order) {
    fills[key] = reapplyFill(
      base.fills[key] ?? emptyFill(key),
      local.fills[key] ?? emptyFill(key),
      remote.fills[key] ?? emptyFill(key),
      grids[key],
    );
  }
  return { order: [...remote.order], fills };
}

/**
 * Which tab a place of the server's answer is about, and the place as a tab of one sheet would have it. With several tabs
 * that take a fill-in a place names its tab, `cells.sheets.<key>.rows[2].cells.<column>`; with one it does not
 * (`cells.rows[2].cells.<column>`) and `key` is null.
 */
export function splitPlace(place: string): { key: string | null; place: string } {
  const named = /^cells\.sheets\.([A-Za-z0-9_-]+)((?:\.|\[).*)?$/.exec(place);
  return named?.[1] ? { key: named[1], place: `cells${named[2] ?? ""}` } : { key: null, place };
}

/** A tab as the words about a place need it. */
export interface PlaceTab {
  key: string;
  name: string;
  grid: GridDoc;
}

/**
 * Says where a place of the server's answer is, for a person: "Row 3, Temperature", and with several tabs the tab first,
 * "Data, Row 3, Total". A place that is not a cell is shown as it is.
 */
export function explainSetPlace(tabs: readonly PlaceTab[], sent: FillSet, place: string): string {
  const split = splitPlace(place);
  const key = split.key ?? (sent.order.length === 1 ? (sent.order[0] ?? null) : null);
  const tab = tabs.find((one) => one.key === key);
  if (!tab || key === null) {
    return place === "cells" ? "The fill-in" : place.replace(/^cells\./, "");
  }
  const words = explainFillPlace(tab.grid, sent.fills[key] ?? emptyFill(key), split.place);
  return sent.order.length > 1 ? `${tab.name}, ${words}` : words;
}

/**
 * The refusals of a save gathered by the cell each is about, for the form view of one tab; a refusal that is about a cell
 * of another tab, or about no cell, is returned apart.
 */
export function problemsByCellOfTab(
  grids: Readonly<Record<string, GridDoc>>,
  sent: FillSet,
  problems: readonly { place: string; message: string }[],
  current: string,
): { cells: Map<string, string[]>; other: { place: string; message: string }[] } {
  const mine: { place: string; message: string }[] = [];
  const other: { place: string; message: string }[] = [];
  for (const problem of problems) {
    const split = splitPlace(problem.place);
    const key = split.key ?? (sent.order.length === 1 ? (sent.order[0] ?? null) : null);
    if (key === current) {
      mine.push({ ...problem, place: split.place });
    } else {
      other.push(problem);
    }
  }
  const grid = grids[current];
  if (!grid) {
    return { cells: new Map(), other: [...other, ...mine] };
  }
  const found = problemsByCell(grid, sent.fills[current] ?? emptyFill(current), mine);
  return { cells: found.cells, other: [...other, ...found.other] };
}

/** The tabs that a list of refusals is about, by key, so a tab can say it holds something the server refused. */
export function tabsWithProblems(sent: FillSet, problems: readonly { place: string }[]): Set<string> {
  const keys = new Set<string>();
  for (const problem of problems) {
    const split = splitPlace(problem.place);
    const key = split.key ?? (sent.order.length === 1 ? (sent.order[0] ?? null) : null);
    if (key) {
      keys.add(key);
    }
  }
  return keys;
}
