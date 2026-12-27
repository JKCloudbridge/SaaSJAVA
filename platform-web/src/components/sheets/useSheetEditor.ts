"use client";

import { useCallback, useEffect, useMemo, useReducer, useRef } from "react";
import { sameDocument } from "@/lib/sheets/adapter";
import { awaitsExternals, prefetchExternals } from "@/lib/sheets/formula/externals";
import { useExternalLookup } from "./ExternalLookup";
import {
  answerSet,
  type AnswerSet,
  barText,
  check,
  othersOf,
  clearCellFormula,
  clearColumnFormula,
  columnBarText,
  layoutOf,
  setCellFormula,
  setColumnFormula,
  specOf,
} from "@/lib/sheets/formula/edit";
import { displayRows, normalized } from "@/lib/sheets/geometry";
import {
  addColumn,
  addRow,
  clearCells,
  mergeRect,
  moveColumn,
  moveRow,
  pasteBlock,
  removeColumn,
  removeRow,
  selectionState,
  setCellKind,
  setCellText,
  setFontSize,
  setAlignment,
  setTextColour,
  setShape,
  toggleStyle,
  unmergeAt,
  updateColumn,
  updateRow,
  type ColumnChange,
  type SelectionState,
} from "@/lib/sheets/gridModel";
import * as hist from "@/lib/sheets/history";
import { setInputs, type InputSettings } from "@/lib/sheets/inputs";
import * as labelModel from "@/lib/sheets/labels";
import { canMarkScore, isScore, setScore } from "@/lib/sheets/score";
import {
  addTab,
  moveTab,
  removeTab,
  renameTab,
  setFreeze,
  setTabInformation,
  type TabOutcome,
  type TabShape,
} from "@/lib/sheets/tabEdit";
import { focusTab, otherTabDocs } from "@/lib/sheets/tabs";
import type { Alignment, TextColour } from "@/lib/sheets/types";
import type { CellKind, DisplayRow, FontSize, GridDoc, GridLine, OpResult, Rect, RowsMode, Selection, SheetLimits } from "@/lib/sheets/types";

/** The sentence under the grid: what the last action did, or why it was refused. */
export interface EditorMessage {
  text: string;
  error: boolean;
}

interface State {
  history: hist.History<GridDoc>;
  saved: GridDoc;
  selection: Selection;
  message: EditorMessage | null;
}

type Action =
  | { type: "run"; op: (doc: GridDoc) => OpResult; success?: string }
  | { type: "paste"; row: number; column: number; matrix: string[][]; limits: SheetLimits }
  | { type: "select"; selection: Selection }
  | { type: "undo" }
  | { type: "redo" }
  | { type: "say"; message: EditorMessage | null }
  | { type: "reset"; doc: GridDoc }
  | { type: "focus"; key: string }
  | { type: "saved"; doc: GridDoc };

const START: Selection = { ar: 0, ac: 0, fr: 0, fc: 0 };

function reduce(state: State, action: Action): State {
  switch (action.type) {
    case "run": {
      const result = action.op(state.history.present);
      if (!result.ok) {
        return { ...state, message: { text: result.error, error: true } };
      }
      const text = result.note ?? action.success ?? "";
      return {
        ...state,
        history: hist.push(state.history, result.doc),
        message: text ? { text, error: false } : null,
      };
    }
    case "paste": {
      const rows = displayRows(state.history.present);
      const pasted = pasteBlock(state.history.present, rows, action.row, action.column, action.matrix, action.limits);
      const said = `Pasted ${pasted.applied} cell${pasted.applied === 1 ? "" : "s"}${
        pasted.skipped > 0 ? `, ${pasted.skipped} skipped` : ""
      }${pasted.problems.length > 0 ? `. ${pasted.problems.join(" ")}` : "."}`;
      return {
        ...state,
        history: hist.push(state.history, pasted.doc),
        message: { text: said, error: pasted.problems.length > 0 },
      };
    }
    case "select":
      return { ...state, selection: action.selection };
    case "undo":
      return { ...state, history: hist.undo(state.history), message: null };
    case "redo":
      return { ...state, history: hist.redo(state.history), message: null };
    case "say":
      return { ...state, message: action.message };
    case "reset":
      return { history: hist.start(action.doc), saved: action.doc, selection: START, message: null };
    case "focus": {
      // Another tab is the one worked on (SH7). The saved copy is turned the same way, so that choosing a tab never makes
      // the document look changed; the undo history belongs to the tab it was made on and starts again.
      const now = focusTab(state.history.present, action.key);
      if (now === state.history.present) {
        return state;
      }
      return { history: hist.start(now), saved: focusTab(state.saved, action.key), selection: START, message: null };
    }
    case "saved":
      return { ...state, saved: action.doc };
  }
}

/**
 * The author's edits of the tabs of the template (ED1, ADR-0305). Each is one step of the history; each answers the reason
 * in words when it is refused, otherwise null, and a refused edit changes nothing. The server judges the whole document
 * again at save.
 */
export interface TabEditing {
  /** A new blank tab at the end: its title, its shape, and every key the server says a version ever stored. */
  add(title: string, shape: TabShape, used: readonly string[]): { key: string } | { error: string };
  rename(key: string, title: string): string | null;
  move(key: string, delta: -1 | 1): string | null;
  /** Marks a tab as information only (nothing in it is filled in), or as filled in again. */
  setInformation(key: string, information: boolean): string | null;
  remove(key: string): string | null;
  /** The rows and columns of the open tab that stay in view while the rest scrolls; zero and zero takes the freeze off. */
  freeze(rows: number, columns: number): string | null;
}

/**
 * The author's edits of the labels and sets of the template (L1, ADR-0306). Each is one step of the history and answers the
 * reason in words when it is refused, otherwise null. The server judges every label again on save.
 */
export interface LabelEditing {
  add(label: labelModel.Label): string | null;
  addMany(labels: labelModel.Label[]): string | null;
  rename(id: string, change: { name?: string; display?: string }): string | null;
  remove(id: string): string | null;
  setContinues(id: string, continues: string | null): string | null;
  /** Uses a cell label in the header (R4), or takes that back; the tick moves from any other label that had it. */
  setHeader(id: string, header: labelModel.HeaderField | null): string | null;
  addSet(set: labelModel.LabelSet): string | null;
  changeSet(id: string, change: Partial<Omit<labelModel.LabelSet, "id">>): string | null;
  removeSet(id: string): string | null;
}

/** What the editor offers a view. Every edit is one step of the history; a refused edit changes nothing. */
export interface SheetEditor {
  doc: GridDoc;
  rows: DisplayRow[];
  selection: Selection;
  rect: Rect;
  state: SelectionState;
  message: EditorMessage | null;
  canUndo: boolean;
  canRedo: boolean;
  /** Whether the document differs from the last one saved or loaded. */
  dirty: boolean;
  limits: SheetLimits;
  select(selection: Selection): void;
  say(text: string, error?: boolean): void;
  undo(): void;
  redo(): void;
  /**
   * Types fixed text into a cell. A text that starts with an equals sign is a formula, as in a spreadsheet (to type text
   * that starts with one, put an apostrophe before it). Returns the reason in words when the text is refused, otherwise
   * null.
   */
  setText(rowId: string, columnId: string, text: string): string | null;
  /** Whether formulas can be written here: the sheet is in the new format and the server said what formulas may be. */
  canWriteFormulas: boolean;
  /** The text a cell is edited as: its formula with the equals sign, or an empty text when it holds none. */
  formulaText(rowId: string, columnId: string): string;
  /** The formula of a calculated column as the bar shows it, or an empty text. */
  columnFormulaText(columnId: string): string;
  /** The reason, in the server's words, that a formula typed at a row would be refused, or null when it passes the gate. */
  checkFormula(rowId: string, text: string): string | null;
  /** Asks the server about the other templates a typed formula names, so that Enter can write them by identifiers (X1). */
  prefetchFormula(text: string): void;
  /** Whether the cell is the one the template marks as its score (MC2B). */
  isScore(rowId: string, columnId: string): boolean;
  /** Whether the cell may be marked as the score: it holds a formula in the new format. */
  canMarkScore(rowId: string, columnId: string): boolean;
  /** Marks the cell as the score of a fill-in, or takes the mark off; a sheet has one mark. */
  markScore(rowId: string, columnId: string, on: boolean): void;
  /** Gives a column of a sheet where the filler adds the rows its formula; an empty text takes it off. */
  setColumnFormula(columnId: string, text: string): string | null;
  /** What the browser works out for every formula while a person types (the server's answer is the one that counts). */
  previews: AnswerSet;
  clear(rect: Rect): void;
  paste(row: number, column: number, matrix: string[][]): void;
  bold(): void;
  italic(): void;
  underline(): void;
  alignment(alignment: Alignment): void;
  colour(colour: TextColour): void;
  size(size: FontSize): void;
  kind(rowId: string, columnId: string, kind: CellKind): void;
  /**
   * Makes the selected cells input cells with these settings (SH5.1, ADR-0263): their kind, whether they are required,
   * who fills them. One step of the history; returns the reason in words when it is refused, otherwise null.
   */
  setInputs(settings: InputSettings): string | null;
  merge(): void;
  unmerge(): void;
  addColumn(afterId: string | null): void;
  removeColumn(id: string): void;
  moveColumn(id: string, delta: -1 | 1): void;
  updateColumn(id: string, change: ColumnChange): void;
  addRow(zone: "header" | "body", afterId: string | null): void;
  removeRow(id: string): void;
  moveRow(id: string, delta: -1 | 1): void;
  updateRow(id: string, change: Partial<Pick<GridLine, "label" | "height">>): void;
  shape(dimension: 1 | 2, rowsMode?: RowsMode): void;
  /** The key of the tab the editor works on (SH7); a template of one tab has the one. */
  tabKey: string;
  /** Works on another tab of the template; every tab is written back in its own place. An unknown key does nothing. */
  focus(key: string): void;
  /** Adds, renames, moves, marks and removes tabs, and freezes panes (ED1). */
  tabEditing: TabEditing;
  /** Adds, renames, deletes and groups labels (L1). */
  labelEditing: LabelEditing;
  /** Starts again from a document just loaded: no history, nothing unsaved. */
  reset(doc: GridDoc): void;
  /** The document in the editor is what is stored now: nothing is unsaved. */
  markSaved(doc: GridDoc): void;
}

/**
 * What the grid itself needs of an editor: the document, the rows to draw, the selection, the last message, and the few
 * edits a key or a paste can make. The author's editor offers all of it; the editor of a fill-in (FF1) offers it over the
 * cells a filler types, so one grid draws both. The shortcuts of bold, italic and underline are the author's alone: a filler
 * does not format a cell (the retired fill format 2, RV1), so the fill-in's editor has none.
 */
export type SheetGridEditor = {
  /** Present when the grid can edit a cell as a formula (the author's editor). */
  formulaText?: (rowId: string, columnId: string) => string;
} & Pick<
  SheetEditor,
  | "doc"
  | "rows"
  | "selection"
  | "rect"
  | "message"
  | "select"
  | "say"
  | "setText"
  | "clear"
  | "paste"
  | "undo"
  | "redo"
> & Partial<Pick<SheetEditor, "bold" | "italic" | "underline">>;

/**
 * The state of an edit session over one grid: the document with its undo history, the selection and the last message
 * (FA3, ADR-0172 section 4, ADR-0186). Every edit is one of the pure operations of `lib/sheets/gridModel`; this hook
 * only keeps their results. It decides no rule and no permission.
 */
/** What the bar says while the server is asked about another template a formula names. */
const LOOKING_UP = "Looking up the other template. Press Enter again in a moment.";

export function useSheetEditor(initial: GridDoc, limits: SheetLimits): SheetEditor {
  const [state, dispatch] = useReducer(reduce, initial, (doc): State => ({
    history: hist.start(doc),
    saved: doc,
    selection: START,
    message: null,
  }));
  const doc = state.history.present;
  const lookup = useExternalLookup();
  const [, askedAgain] = useReducer((n: number) => n + 1, 0);
  /** Starts asking about the templates a typed formula names; the answer arrives later and draws the bar again. */
  const prefetchFormula = useCallback(
    (text: string) => {
      if (lookup === null || !awaitsExternals(text)) return;
      void prefetchExternals(text, lookup).then(askedAgain, askedAgain);
    },
    [lookup],
  );
  const rows = useMemo(() => displayRows(doc), [doc]);
  // The selection stays inside the grid when rows or columns were removed.
  const selection = useMemo<Selection>(() => {
    const last = (n: number) => Math.max(0, n - 1);
    const clamp = (value: number, max: number) => Math.min(Math.max(0, value), max);
    return {
      ar: clamp(state.selection.ar, last(rows.length)),
      ac: clamp(state.selection.ac, last(doc.columns.length)),
      fr: clamp(state.selection.fr, last(rows.length)),
      fc: clamp(state.selection.fc, last(doc.columns.length)),
    };
  }, [state.selection, rows.length, doc.columns.length]);
  const rect = useMemo(() => normalized(selection), [selection]);
  const selected = useMemo(() => selectionState(doc, rows, rect), [doc, rows, rect]);
  const dirty = useMemo(() => !sameDocument(doc, state.saved), [doc, state.saved]);
  const spec = useMemo(() => specOf(limits.formulas), [limits.formulas]);
  // The other tabs are read for the formulas that name them (SH7): what is shown is what the server will calculate.
  const otherSheets = doc.sheet.otherSheets;
  const others = useMemo(
    () => otherTabDocs(otherSheets).map((tab) => ({ key: tab.key, doc: tab.doc })),
    [otherSheets],
  );
  const previews = useMemo(() => answerSet(doc, spec, undefined, others), [doc, spec, others]);

  const run = useCallback((op: (d: GridDoc) => OpResult, success?: string) => dispatch({ type: "run", op, success }), []);

  const rowAt = (index: number) => rows[index];
  const keys = selected.keys;
  // An edit of the tabs: the answer is read from the document now, and the same function is the step of the history.
  const tabStep = (op: (d: GridDoc) => TabOutcome): TabOutcome => {
    const result = op(doc);
    if (result.ok) {
      dispatch({ type: "run", op });
    }
    return result;
  };
  const refusal = (result: TabOutcome): string | null => (result.ok ? null : result.error);
  const tabEditing: TabEditing = {
    add: (title, shape, used) => {
      const result = tabStep((d) => addTab(d, { title, shape, used }, limits));
      return result.ok ? { key: result.open } : { error: result.error };
    },
    rename: (key, title) => refusal(tabStep((d) => renameTab(d, key, title))),
    move: (key, delta) => refusal(tabStep((d) => moveTab(d, key, delta))),
    setInformation: (key, information) => refusal(tabStep((d) => setTabInformation(d, key, information))),
    remove: (key) => refusal(tabStep((d) => removeTab(d, key))),
    freeze: (rowCount, columnCount) => refusal(tabStep((d) => setFreeze(d, rowCount, columnCount))),
  };

  // The document the next step starts from. A click may take two steps one after the other (a label and then the next
  // thing), and the second must see what the first made, so the answer is worked out on the latest document and not on
  // the copy of this render (SE-7: "That label does not exist." for a label added a moment before).
  const latest = useRef(doc);
  useEffect(() => {
    latest.current = doc;
  });
  const labelStep = (op: (d: GridDoc) => OpResult): string | null => {
    const result = op(latest.current);
    dispatch({ type: "run", op });
    if (result.ok) {
      latest.current = result.doc;
    }
    return result.ok ? null : result.error;
  };
  const labelEditing: LabelEditing = {
    add: (label) => labelStep((d) => labelModel.addLabel(d, label)),
    addMany: (labels) => labelStep((d) => labelModel.addLabels(d, labels)),
    rename: (id, change) => labelStep((d) => labelModel.renameLabel(d, id, change)),
    remove: (id) => labelStep((d) => labelModel.removeLabel(d, id)),
    setContinues: (id, continues) => labelStep((d) => labelModel.setContinues(d, id, continues)),
    setHeader: (id, header) => labelStep((d) => labelModel.setHeader(d, id, header)),
    addSet: (set) => labelStep((d) => labelModel.addSet(d, set)),
    changeSet: (id, change) => labelStep((d) => labelModel.changeSet(d, id, change)),
    removeSet: (id) => labelStep((d) => labelModel.removeSet(d, id)),
  };

  return {
    doc,
    rows,
    selection,
    rect,
    state: selected,
    message: state.message,
    canUndo: hist.canUndo(state.history),
    canRedo: hist.canRedo(state.history),
    dirty,
    limits,
    select: (next) => dispatch({ type: "select", selection: next }),
    say: (text, error = false) => dispatch({ type: "say", message: text ? { text, error } : null }),
    undo: () => dispatch({ type: "undo" }),
    redo: () => dispatch({ type: "redo" }),
    setText: (rowId, columnId, text) => {
      if (text.startsWith("=") && awaitsExternals(text)) {
        prefetchFormula(text);
        return LOOKING_UP;
      }
      const op = (d: GridDoc): OpResult => {
        if (text.length > 1 && text.startsWith("=")) {
          return setCellFormula(d, rowId, columnId, text, spec);
        }
        const typed = text.startsWith("'=") ? text.slice(1) : text;
        const result = setCellText(d, rowId, columnId, typed, limits);
        return result.ok ? { ...result, doc: clearCellFormula(result.doc, rowId, columnId) } : result;
      };
      const result = op(doc);
      dispatch({ type: "run", op });
      return result.ok ? null : result.error;
    },
    canWriteFormulas: spec !== null,
    formulaText: (rowId, columnId) => barText(doc, rowId, columnId),
    columnFormulaText: (columnId) => columnBarText(doc, columnId),
    prefetchFormula,
    checkFormula: (rowId, text) => {
      if (!(text.length > 1 && text.startsWith("="))) return null;
      if (spec === null) return "Formulas are not available here.";
      if (awaitsExternals(text) && lookup !== null) return LOOKING_UP;
      const layout = layoutOf(doc, 1);
      const position = layout.rowIds.indexOf(rowId) + 1;
      if (position === 0) return "A formula belongs to a row of the sheet, not to a row the filler adds.";
      const result = check(text, position, layout, spec, othersOf(doc));
      return result.ok ? null : result.error;
    },
    setColumnFormula: (columnId, text) => {
      const op = (d: GridDoc): OpResult =>
        text.trim() === "" ? { ok: true, doc: clearColumnFormula(d, columnId) } : setColumnFormula(d, columnId, text, spec);
      const result = op(doc);
      dispatch({ type: "run", op });
      return result.ok ? null : result.error;
    },
    isScore: (rowId, columnId) => isScore(doc, rowId, columnId),
    canMarkScore: (rowId, columnId) => canMarkScore(doc, rowId, columnId),
    markScore: (rowId, columnId, on) => run((d) => setScore(d, rowId, columnId, on)),
    previews,
    clear: (target) =>
      run((d) => {
        const cleared = clearCells(d, displayRows(d), target);
        if (!cleared.ok) return cleared;
        const rowsNow = displayRows(cleared.doc);
        let next = cleared.doc;
        for (let r = target.r0; r <= target.r1; r++) {
          for (let c = target.c0; c <= target.c1; c++) {
            const row = rowsNow[r];
            const column = next.columns[c];
            if (row && column) next = clearCellFormula(next, row.id, column.id);
          }
        }
        return { ...cleared, doc: next };
      }),
    paste: (row, column, matrix) => dispatch({ type: "paste", row, column, matrix, limits }),
    bold: () => run((d) => toggleStyle(d, keys, "bold")),
    italic: () => run((d) => toggleStyle(d, keys, "italic")),
    underline: () => run((d) => toggleStyle(d, keys, "underline")),
    alignment: (next) => run((d) => setAlignment(d, keys, next)),
    colour: (next) => run((d) => setTextColour(d, keys, next)),
    size: (next) => run((d) => setFontSize(d, keys, next)),
    kind: (rowId, columnId, next) => run((d) => setCellKind(d, rowId, columnId, next)),
    setInputs: (settings) => {
      const op = (d: GridDoc): OpResult => setInputs(d, keys, settings, limits.maxPicklistValues);
      const result = op(doc);
      dispatch({ type: "run", op });
      return result.ok ? null : result.error;
    },
    merge: () => run((d) => mergeRect(d, displayRows(d), rect, limits), "Merged."),
    unmerge: () => {
      const anchor = rowAt(selection.fr) ? { row: selection.fr, column: selection.fc } : { row: 0, column: 0 };
      run((d) => unmergeAt(d, displayRows(d), anchor.row, anchor.column), "Unmerged.");
    },
    addColumn: (after) => run((d) => addColumn(d, after, limits)),
    removeColumn: (id) => run((d) => removeColumn(d, id)),
    moveColumn: (id, delta) => run((d) => moveColumn(d, id, delta)),
    updateColumn: (id, change) => run((d) => updateColumn(d, id, change, limits)),
    addRow: (zone, after) => run((d) => addRow(d, zone, after, limits)),
    removeRow: (id) => run((d) => removeRow(d, id)),
    moveRow: (id, delta) => run((d) => moveRow(d, id, delta)),
    updateRow: (id, change) => run((d) => updateRow(d, id, change, limits)),
    shape: (dimension, rowsMode) => run((d) => setShape(d, dimension, rowsMode)),
    tabKey: doc.sheet.key,
    focus: (key) => dispatch({ type: "focus", key }),
    tabEditing,
    labelEditing,
    reset: (next) => dispatch({ type: "reset", doc: next }),
    markSaved: (next) => dispatch({ type: "saved", doc: next }),
  };
}
