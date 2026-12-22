"use client";

import { useMemo, useReducer } from "react";
import {
  addFillRow,
  canEditAs,
  cellSpec,
  clearFillCells,
  displayDoc,
  gridDisplayRows,
  pasteFill,
  removeFillRow,
  setFillChoice,
  setFillFiles,
  setFillValue,
  type CellSpec,
  type EditAs,
} from "@/lib/sheets/fillModel";
import { emptyFill, sameFillSet, type FillSet } from "@/lib/sheets/fillSet";
import type { FillChoice, FillDoc, FillLimits, FillOp } from "@/lib/sheets/fillTypes";
import { normalized } from "@/lib/sheets/geometry";
import * as hist from "@/lib/sheets/history";
import type { GridDoc, Selection } from "@/lib/sheets/types";
import type { EditorMessage, SheetGridEditor } from "./useSheetEditor";

/** What a tab with no cells to fill in says to someone who tries to change it. */
const INFO_ONLY = "This sheet is for information. Nothing in it is filled in.";

interface State {
  history: hist.History<FillSet>;
  saved: FillSet;
  /** The selection of the tab it was made on: another tab starts at the top left. */
  selection: { key: string; at: Selection };
  message: EditorMessage | null;
}

type Action =
  | { type: "run"; key: string; op: (fill: FillDoc) => FillOp; success?: string }
  | { type: "paste"; key: string; op: (fill: FillDoc) => { fill: FillDoc; message: EditorMessage } }
  | { type: "select"; key: string; selection: Selection }
  | { type: "undo" }
  | { type: "redo" }
  | { type: "say"; message: EditorMessage | null }
  | { type: "reset"; set: FillSet }
  | { type: "replace"; set: FillSet }
  | { type: "saved"; set: FillSet };

const START: Selection = { ar: 0, ac: 0, fr: 0, fc: 0 };

/** The set with one tab's cells replaced. */
function withFill(set: FillSet, key: string, fill: FillDoc): FillSet {
  return { order: set.order, fills: { ...set.fills, [key]: fill } };
}

function reduce(state: State, action: Action): State {
  switch (action.type) {
    case "run": {
      const now = state.history.present;
      const current = now.fills[action.key];
      if (!current) {
        return { ...state, message: { text: INFO_ONLY, error: true } };
      }
      const result = action.op(current);
      if (!result.ok) {
        return { ...state, message: { text: result.error, error: true } };
      }
      const text = result.note ?? action.success ?? "";
      return {
        ...state,
        history: hist.push(state.history, withFill(now, action.key, result.fill)),
        message: text ? { text, error: false } : null,
      };
    }
    case "paste": {
      const now = state.history.present;
      const current = now.fills[action.key];
      if (!current) {
        return { ...state, message: { text: INFO_ONLY, error: true } };
      }
      const result = action.op(current);
      return {
        ...state,
        history: hist.push(state.history, withFill(now, action.key, result.fill)),
        message: result.message,
      };
    }
    case "select":
      return { ...state, selection: { key: action.key, at: action.selection } };
    case "undo":
      return { ...state, history: hist.undo(state.history), message: null };
    case "redo":
      return { ...state, history: hist.redo(state.history), message: null };
    case "say":
      return { ...state, message: action.message };
    case "reset":
      return { history: hist.start(action.set), saved: action.set, selection: { key: "", at: START }, message: null };
    case "replace":
      return { ...state, history: hist.push(state.history, action.set), message: null };
    case "saved":
      return { ...state, saved: action.set };
  }
}

/** What a view of a fill-in is given: the grid's own editor surface over the cells, and what only a fill-in has. */
export interface FillEditor extends SheetGridEditor {
  /** The sheet the fill-in was made on: the tab that is open. */
  grid: GridDoc;
  /** The cells the person has typed in the tab that is open, saved or not. */
  fill: FillDoc;
  limits: FillLimits;
  canUndo: boolean;
  canRedo: boolean;
  /** Whether the cells of any tab differ from the last ones saved or loaded. */
  dirty: boolean;
  /** The key of the tab that is open. */
  tabKey: string;
  /** The cells of every tab that takes a fill-in, saved or not (SH7). */
  set: FillSet;
  /** The sheet of every tab, by key, the ones that take a fill-in and the information tabs. */
  grids: Record<string, GridDoc>;
  /**
   * Whether the caller may type into the cell of this row and column: the sheet's own rule, and the class of the cell
   * against the person (the filler's cells and the reviewer's are not typed by the same person, SH5). Never in a tab that
   * takes no fill-in.
   */
  canEditCell(rowId: string, columnId: string): boolean;
  /** What the cell holds: its type, whether it is required, its class and its list, as the sheet states it. */
  spec(rowId: string, columnId: string): CellSpec;
  /** Names the files of an attachment cell (identifiers only); an empty list clears it. */
  setFiles(rowId: string, columnId: string, files: readonly string[]): string | null;
  /** Gives a Yes/No cell with a reason its answer and reason (SH5.1); either may be left out. */
  setChoice(rowId: string, columnId: string, choice: FillChoice): string | null;
  addRow(): void;
  removeRow(rowId: string): void;
  /** Starts again from cells just loaded: no history, nothing unsaved. */
  reset(set: FillSet): void;
  /** The cells in the editor are what is stored now: nothing is unsaved. */
  markSaved(set: FillSet): void;
  reapply(set: FillSet): void;
}

/** One tab of the template as the editor needs it. */
export interface FillTabSpec {
  key: string;
  grid: GridDoc;
  /** False for an information tab: it is shown and never typed into. */
  fillable: boolean;
}

/**
 * The state of a session of filling in a template (FF1, ADR-0192; SH7, ADR-0264): the cells of every tab with one undo
 * history, the selection and the last message. Every edit is one of the pure operations of `lib/sheets/fillModel`, applied
 * to the tab that is open; this hook only keeps their results, and shows the sheet of the open tab with its cells laid
 * over it as the document the grid draws. It decides no rule and no permission.
 *
 * @param tabs every tab of the template, in order
 * @param initial the cells that were loaded, an entry for each tab that takes a fill-in
 * @param current the key of the tab that is open; an unknown key opens the first tab
 */
export function useFillSetEditor(
  tabs: readonly FillTabSpec[],
  initial: FillSet,
  limits: FillLimits,
  editAs: EditAs | undefined,
  current: string,
): FillEditor {
  const [state, dispatch] = useReducer(reduce, initial, (set): State => ({
    history: hist.start(set),
    saved: set,
    selection: { key: "", at: START },
    message: null,
  }));
  const open = tabs.find((tab) => tab.key === current) ?? tabs[0]!;
  const key = open.key;
  const grid = open.grid;
  const set = state.history.present;
  const fill = set.fills[key] ?? emptyFill(key);
  const grids = useMemo(() => Object.fromEntries(tabs.map((tab) => [tab.key, tab.grid])), [tabs]);
  const doc = useMemo(() => displayDoc(grid, fill), [grid, fill]);
  const rows = useMemo(() => gridDisplayRows(grid, fill), [grid, fill]);
  // The selection stays inside the grid when rows were removed, and starts at the top left on a tab it was not made on.
  const selection = useMemo<Selection>(() => {
    const last = (n: number) => Math.max(0, n - 1);
    const clamp = (value: number, max: number) => Math.min(Math.max(0, value), max);
    const from = state.selection.key === key ? state.selection.at : START;
    return {
      ar: clamp(from.ar, last(rows.length)),
      ac: clamp(from.ac, last(grid.columns.length)),
      fr: clamp(from.fr, last(rows.length)),
      fc: clamp(from.fc, last(grid.columns.length)),
    };
  }, [state.selection, key, rows.length, grid.columns.length]);
  const rect = useMemo(() => normalized(selection), [selection]);
  const dirty = useMemo(() => !sameFillSet(grids, set, state.saved), [grids, set, state.saved]);

  return {
    grid,
    fill,
    tabKey: key,
    set,
    grids,
    doc,
    rows,
    selection,
    rect,
    message: state.message,
    limits,
    canUndo: hist.canUndo(state.history),
    canRedo: hist.canRedo(state.history),
    dirty,
    select: (next) => dispatch({ type: "select", key, selection: next }),
    say: (text, error = false) => dispatch({ type: "say", message: text ? { text, error } : null }),
    undo: () => dispatch({ type: "undo" }),
    redo: () => dispatch({ type: "redo" }),
    canEditCell: (rowId, columnId) => open.fillable && canEditAs(grid, editAs, rowId, columnId),
    spec: (rowId, columnId) => cellSpec(grid, rowId, columnId),
    setFiles: (rowId, columnId, files) => {
      const result = setFillFiles(grid, fill, rowId, columnId, files);
      dispatch({ type: "run", key, op: (current) => setFillFiles(grid, current, rowId, columnId, files) });
      return result.ok ? null : result.error;
    },
    setChoice: (rowId, columnId, choice) => {
      const result = setFillChoice(grid, fill, rowId, columnId, choice, limits);
      dispatch({ type: "run", key, op: (current) => setFillChoice(grid, current, rowId, columnId, choice, limits) });
      return result.ok ? null : result.error;
    },
    setText: (rowId, columnId, text) => {
      const result = setFillValue(grid, fill, rowId, columnId, text, limits);
      dispatch({ type: "run", key, op: (current) => setFillValue(grid, current, rowId, columnId, text, limits) });
      return result.ok ? null : result.error;
    },
    clear: (target) => {
      const ids = rows.slice(target.r0, target.r1 + 1).filter((row) => row.zone === "body").map((row) => row.id);
      const columns = grid.columns.slice(target.c0, target.c1 + 1).map((column) => column.id);
      dispatch({ type: "run", key, op: (current) => ({ ok: true, fill: clearFillCells(grid, current, ids, columns) }) });
    },
    paste: (row, column, matrix) =>
      dispatch({
        type: "paste",
        key,
        op: (current) => {
          const pasted = pasteFill(grid, current, gridDisplayRows(grid, current), row, column, matrix, limits);
          const said = `Pasted ${pasted.applied} cell${pasted.applied === 1 ? "" : "s"}${
            pasted.skipped > 0 ? `, ${pasted.skipped} skipped` : ""
          }${pasted.problems.length > 0 ? `. ${pasted.problems.join(" ")}` : "."}`;
          return { fill: pasted.fill, message: { text: said, error: pasted.problems.length > 0 } };
        },
      }),
    addRow: () =>
      dispatch({ type: "run", key, op: (current) => addFillRow(grid, current, limits), success: "Row added." }),
    removeRow: (rowId) =>
      dispatch({ type: "run", key, op: (current) => removeFillRow(grid, current, rowId), success: "Row removed." }),
    reset: (next) => dispatch({ type: "reset", set: next }),
    markSaved: (next) => dispatch({ type: "saved", set: next }),
    reapply: (next) => dispatch({ type: "replace", set: next }),
  };
}

/**
 * The editor of a template that has one tab, the form every screen had before SH7: its cells with their undo history, the
 * selection and the last message. It is {@link useFillSetEditor} over one tab.
 */
export function useFillEditor(grid: GridDoc, initial: FillDoc, limits: FillLimits, editAs?: EditAs): FillEditor {
  const key = grid.sheet?.key ?? initial.sheetKey ?? "main";
  const tabs = useMemo<FillTabSpec[]>(() => [{ key, grid, fillable: true }], [key, grid]);
  const set = useMemo<FillSet>(() => ({ order: [key], fills: { [key]: { ...initial, sheetKey: key } } }), [key, initial]);
  return useFillSetEditor(tabs, set, limits, editAs, key);
}
