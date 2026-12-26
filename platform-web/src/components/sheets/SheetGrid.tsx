"use client";

import { useVirtualizer } from "@tanstack/react-virtual";
import { memo, useEffect, useId, useMemo, useRef, useState, type ClipboardEvent, type KeyboardEvent, type MouseEvent } from "react";
import { flushSync } from "react-dom";
import {
  at,
  cellKey,
  cellKind,
  contains,
  DEFAULT_COLUMN_WIDTH,
  FOOTER_HEIGHT,
  indexesOf,
  LABEL_BAND_HEIGHT,
  mergeRects,
  ROW_NUMBER_WIDTH,
  type MergeRect,
} from "@/lib/sheets/geometry";
import { Icon } from "@/components/ui/Icon";
import { columnLetters, rowNumber } from "@/lib/sheets/addresses";
import { parseClipboard } from "@/lib/sheets/gridModel";
import { edgesOf, type Edges } from "@/lib/sheets/look/borders";
import { describe, type CellStyleDescription } from "@/lib/sheets/look/cellStyle";
import { judge, readConditions } from "@/lib/sheets/look/conditions";
import { displayOf, type Answer } from "@/lib/sheets/look/display";
import { effectiveFreeze, readFreeze } from "@/lib/sheets/look/freeze";
import { readLook } from "@/lib/sheets/look/look";
import { lookSource } from "@/lib/sheets/look/sheetLook";
import type { AnswerKind } from "@/lib/sheets/look/numberFormat";
import type { GridCell } from "@/lib/sheets/types";
import type { SheetGridEditor } from "./useSheetEditor";

/** What a cell shows: text as it is, a yes or no in words. */
function shown(value: GridCell["value"]): string {
  if (value === true) {
    return "Yes";
  }
  if (value === false) {
    return "No";
  }
  return value ?? "";
}

/** The class that gives a cell its size, one of the four names. */
const SIZE_CLASS = { SMALL: "sheet-size-small", NORMAL: "", LARGE: "sheet-size-large", TITLE: "sheet-size-title" } as const;
const ALIGN_CLASS = { LEFT: "sheet-align-left", CENTER: "sheet-align-center", RIGHT: "sheet-align-right" } as const;
const COLOUR_CLASS = { DEFAULT: "sheet-colour-default", ACCENT: "sheet-colour-accent",
  SUCCESS: "sheet-colour-success", DANGER: "sheet-colour-danger" } as const;

interface Editing {
  row: number;
  column: number;
  initial: string;
}

export interface SheetGridProps {
  /** Fill-ins commit valid input as it is typed, so the draft debounce includes the active cell. */
  liveInput?: boolean;
  editor: SheetGridEditor;
  /** True when the grid may be looked at and copied from but not changed. */
  readOnly: boolean;
  /**
   * Fill mode (FF1, ADR-0192): whether a person may type into the cell of this row and column. The grid of an author
   * leaves it out (any body cell takes text); the grid of a filler passes the sheet's own rule, so a cell the sheet fixes
   * is not opened. It only spares the person a refusal: the editor and the server decide again.
   */
  canEditCell?: (rowId: string, columnId: string) => boolean;
  /** The name of the grid for a screen reader. */
  label: string;
  /**
   * The author's grid lets the width of a column be changed by dragging the right edge of its label, as in a spreadsheet.
   * Called once when the drag ends (or a key was pressed), with the new width in pixels, or undefined to go back to the
   * default width. Without it no handle is drawn (a read-only grid, and the grid of a filler: the width belongs to the sheet).
   */
  onResizeColumn?: (columnId: string, width: number | undefined) => void;
  /**
   * The same for the height of a row (UI3B): the bottom edge of a header row or a named row is dragged, one drag is one
   * change, a double click goes back to the default height. Without it no handle is drawn (a read-only grid, the grid of a
   * filler, and the sample rows of a sheet whose filler adds the rows, which have no height of their own).
   */
  onResizeRow?: (rowId: string, height: number | undefined) => void;
  /**
   * The footer row (FA7, ADR-0201): one row at the bottom, across the full width and bordered like the rest, with this text
   * at its right. An empty text leaves the row blank; without the property there is no row (a fill-in, a draft the author is
   * building). It is made when the sheet is shown, never part of the document, and the person cannot move onto it or type
   * into it.
   */
  footer?: string;
  /**
   * The answers of the formulas, by cell key (SH2, ADR-0252): a cell that holds a formula shows its answer as plain text,
   * and an error as its code. The server's answer when the document is the saved one, the browser's while an author types.
   */
  formulaAnswers?: Record<string, string>;
  /**
   * The kind of each answer, by cell key (SH4): only a number is written in its number format and judged by the conditional
   * colours; an answer with no kind is shown as the text it is.
   */
  formulaKinds?: Record<string, string>;
  /**
   * A cell that is filled through a popup rather than typed into (SH5.1: a Yes/No cell with a reason; an attachment cell):
   * called when the person opens a cell with Enter, F2, a double click or a double tap. Answers true when it opened the
   * popup, so the grid opens no text box. Typing a key still starts the text box (a yes or a no can be typed).
   */
  openCell?: (rowId: string, columnId: string) => boolean;
  /**
   * The grid drawn as the form it is (SH_6, the View page of a fill-in): a sheet in format version 2 shows no band of column
   * letters and no row numbers, only the sheet at its own widths. Typing, selection and keys are as ever. A sheet in
   * version 1 keeps its named column headings, which are all the headings it has.
   */
  paper?: boolean;
  /** Puts the focus on the grid when it is first drawn, so the keys work at once (the View page). */
  autoFocus?: boolean;
  /**
   * The cells that carry a label (L1, ADR-0306), by cell key, with the display names of their labels: a small marker is
   * drawn on each, and the names are read to a screen reader and shown on hover.
   */
  cellMarks?: ReadonlyMap<string, readonly string[]>;
  /**
   * Called for the secondary click on a cell, or the context-menu key on the cell that has the focus (the author's grid
   * only): the cell is selected first. The grid opens no menu of its own; the caller opens what it offers there.
   */
  onCellContext?: (rowId: string, columnId: string) => void;
}

/** The kinds an answer may have; anything else is shown as text. */
function answerKind(kind: string | undefined): AnswerKind {
  return kind === "number" || kind === "boolean" || kind === "error" || kind === "blank" ? kind : "text";
}

/** The positions 0 to count - 1. */
const range = (count: number): number[] => Array.from({ length: Math.max(0, count) }, (_, i) => i);

/** The narrowest and the widest a column may be: the same bounds as the schema of the sheet. */
const MIN_COLUMN_WIDTH = 40;
const MAX_COLUMN_WIDTH = 1000;

const clampWidth = (width: number) => Math.min(MAX_COLUMN_WIDTH, Math.max(MIN_COLUMN_WIDTH, Math.round(width)));

/** The shortest and the tallest a row may be: the same bounds as the schema of the sheet. */
const MIN_ROW_HEIGHT = 16;
const MAX_ROW_HEIGHT = 400;

const clampHeight = (height: number) => Math.min(MAX_ROW_HEIGHT, Math.max(MIN_ROW_HEIGHT, Math.round(height)));

/**
 * Our own grid (FA3, ADR-0172): a table-based editor of the canonical document that draws only the rows and columns on
 * the screen. It follows the ARIA grid pattern (grid, row, columnheader, gridcell; one tab stop; the active cell named by
 * `aria-activedescendant`; rows and columns counted for a reader), takes its look from the design tokens through the
 * `sheet-*` classes, and makes no request. Every change goes through the editor, which uses the pure operations of the
 * model; the grid only turns a key, a click or a paste into one of them.
 */
export function SheetGrid({
  liveInput = false,
  editor,
  readOnly,
  canEditCell,
  label,
  onResizeColumn,
  onResizeRow,
  footer,
  formulaAnswers,
  formulaKinds,
  openCell,
  paper = false,
  autoFocus = false,
  cellMarks,
  onCellContext,
}: SheetGridProps) {
  const { doc, rows, selection, rect } = editor;
  const gridId = useId();
  const scrollRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  const dragging = useRef(false);
  const lastTap = useRef(0);
  const [editing, setEditing] = useState<Editing | null>(null);
  // The width a column has while its edge is being dragged; the document changes once, when the drag ends (one undo step).
  const [live, setLive] = useState<{ id: string; width: number } | null>(null);
  // The same for the height of a row while its bottom edge is being dragged.
  const [liveRow, setLiveRow] = useState<{ id: string; height: number } | null>(null);
  const heightOf = (row: { id: string; height: number }) => (liveRow && liveRow.id === row.id ? liveRow.height : row.height);
  const widthOf = (column: { id: string; width?: number }) =>
    live && live.id === column.id ? live.width : (column.width ?? DEFAULT_COLUMN_WIDTH);

  const indexes = useMemo(() => indexesOf(doc, rows), [doc, rows]);
  const rects = useMemo(() => mergeRects(doc, indexes), [doc, indexes]);
  const { anchors, covered } = useMemo(() => {
    const anchorMap = new Map<string, MergeRect>();
    const coveredSet = new Set<string>();
    for (const m of rects) {
      anchorMap.set(`${m.r0}:${m.c0}`, m);
      for (let r = m.r0; r <= m.r1; r++) {
        for (let c = m.c0; c <= m.c1; c++) {
          if (r !== m.r0 || c !== m.c0) {
            coveredSet.add(`${r}:${c}`);
          }
        }
      }
    }
    return { anchors: anchorMap, covered: coveredSet };
  }, [rects]);
  const rowTop = useMemo(() => {
    let y = 0;
    return [...rows.map((row) => { const top = y; y += liveRow && liveRow.id === row.id ? liveRow.height : row.height; return top; }), y];
  }, [rows, liveRow]);
  // Every sheet is drawn from the look it states (SH4; format version 1 was retired in RV1, ADR-0304). It has a band of row
  // numbers at its left (SH5.1): every column starts after it. A grid drawn as the form leaves out the letters and the
  // numbers (SH_6).
  const bare = paper;
  const gutter = bare ? 0 : ROW_NUMBER_WIDTH;
  const band = bare ? 0 : LABEL_BAND_HEIGHT;
  const colLeft = useMemo(() => {
    let x = gutter;
    return [...doc.columns.map((column) => { const left = x; x += live && live.id === column.id ? live.width : (column.width ?? DEFAULT_COLUMN_WIDTH); return left; }), x];
  }, [doc.columns, live, gutter]);
  const totalHeight = at(rowTop, rows.length);
  // A footer of two lines (the number and the Revision, then the day) is two rows (MC1, ADR-0257).
  const footerLines = footer === undefined ? [] : footer.split("\n");
  const footerHeight = footerLines.length * FOOTER_HEIGHT;
  const totalWidth = at(colLeft, doc.columns.length);

  const borderSource = useMemo(() => lookSource(doc, rows), [doc, rows]);
  const rules = useMemo(
    () => readConditions(doc.sheet?.conditions, (id) => indexes.rowPos.get(id), (id) => indexes.colPos.get(id)),
    [doc.sheet?.conditions, indexes],
  );
  // What the view measured, so the fixed part never takes more than a share of it. Until it is measured, a plain size.
  const [view, setView] = useState({ width: 800, height: 400 });
  const freeze = effectiveFreeze(readFreeze(doc.sheet?.freeze), rects, {
    rowHeights: rows.map(heightOf),
    columnWidths: doc.columns.map(widthOf),
    viewHeight: Math.max(0, view.height - band),
    viewWidth: Math.max(0, view.width - gutter),
  });
  const frozenHeight = at(rowTop, freeze.rows);
  const frozenWidth = at(colLeft, freeze.columns);

  // eslint-disable-next-line react-hooks/incompatible-library -- the compiler skips this component; nothing here is memoized by hand
  const rowVirtual = useVirtualizer({
    count: rows.length,
    getScrollElement: () => scrollRef.current,
    estimateSize: (i) => heightOf(at(rows, i)),
    overscan: 3,
    paddingStart: band,
    scrollPaddingStart: band + frozenHeight,
    initialRect: { width: 800, height: 400 },
  });
  const columnVirtual = useVirtualizer({
    horizontal: true,
    count: doc.columns.length,
    getScrollElement: () => scrollRef.current,
    estimateSize: (j) => widthOf(at(doc.columns, j)),
    overscan: 1,
    paddingStart: gutter,
    scrollPaddingStart: frozenWidth,
    initialRect: { width: 800, height: 400 },
  });

  // The rows and columns to draw: those on the screen, the anchor of every merged area that reaches into them, and the
  // active cell (so that the keyboard never loses it).
  const visibleRows = (() => {
    const set = new Set(rowVirtual.getVirtualItems().map((item) => item.index));
    const columnsShown = columnVirtual.getVirtualItems().map((item) => item.index);
    if (set.size > 0 && columnsShown.length > 0) {
      const [rMin, rMax] = [Math.min(...set), Math.max(...set)];
      const [cMin, cMax] = [Math.min(...columnsShown), Math.max(...columnsShown)];
      for (const m of rects) {
        // an area in the fixed columns is always on the screen, whatever the columns that scrolled into view
        const across = m.c1 < freeze.columns || (m.c0 <= cMax && m.c1 >= cMin);
        if (m.r0 <= rMax && m.r1 >= rMin && across) {
          set.add(m.r0);
        }
      }
    }
    set.add(selection.fr);
    return [...set].filter((i) => i < rows.length).sort((a, b) => a - b);
  })();
  const visibleColumns = (() => {
    const set = new Set(columnVirtual.getVirtualItems().map((item) => item.index));
    const rowsShown = rowVirtual.getVirtualItems().map((item) => item.index);
    if (set.size > 0 && rowsShown.length > 0) {
      const [cMin, cMax] = [Math.min(...set), Math.max(...set)];
      const [rMin, rMax] = [Math.min(...rowsShown), Math.max(...rowsShown)];
      for (const m of rects) {
        // an area in the fixed rows is always on the screen too
        const down = m.r1 < freeze.rows || (m.r0 <= rMax && m.r1 >= rMin);
        if (down && m.c0 <= cMax && m.c1 >= cMin) {
          set.add(m.c0);
        }
      }
    }
    set.add(selection.fc);
    return [...set].filter((j) => j < doc.columns.length).sort((a, b) => a - b);
  })();
  // The fixed rows and columns are always drawn, in their own layer; the rest is what the virtual window holds.
  const fixedRows = range(freeze.rows);
  const fixedColumns = range(freeze.columns);
  const scrollingRows = visibleRows.filter((i) => i >= freeze.rows);
  const scrollingColumns = visibleColumns.filter((j) => j >= freeze.columns);

  const measured = rowVirtual.scrollRect;
  useEffect(() => {
    if (measured && measured.height > 1 && measured.width > 1) {
      setView((now) =>
        Math.abs(now.height - measured.height) > 1 || Math.abs(now.width - measured.width) > 1
          ? { width: measured.width, height: measured.height }
          : now,
      );
    }
  }, [measured]);

  useEffect(() => {
    if (autoFocus) {
      scrollRef.current?.focus();
    }
    // only when the grid is first drawn
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    if (editing && inputRef.current) {
      inputRef.current.focus();
      if (editing.initial === "") {
        inputRef.current.select();
      }
    }
  }, [editing]);

  useEffect(() => {
    const up = () => {
      dragging.current = false;
    };
    window.addEventListener("mouseup", up);
    return () => window.removeEventListener("mouseup", up);
  }, []);

  const lastRow = rows.length - 1;
  const lastColumn = doc.columns.length - 1;
  const cellId = (r: number, c: number) => `${gridId}-${r}-${c}`;

  /** The anchor of the merged area that holds the position, or the position itself. */
  const anchorOf = (r: number, c: number): [number, number] => {
    if (!covered.has(`${r}:${c}`)) {
      return [r, c];
    }
    const hit = rects.find((m) => contains(m, r, c));
    return hit ? [hit.r0, hit.c0] : [r, c];
  };

  const moveTo = (row: number, column: number, extend: boolean) => {
    const [r, c] = anchorOf(Math.max(0, Math.min(lastRow, row)), Math.max(0, Math.min(lastColumn, column)));
    editor.select(extend ? { ...selection, fr: r, fc: c } : { ar: r, ac: c, fr: r, fc: c });
    // a fixed row or column is always in view: moving onto it scrolls nothing
    if (r >= freeze.rows) rowVirtual.scrollToIndex(r);
    if (c >= freeze.columns) columnVirtual.scrollToIndex(c);
  };

  const startEdit = (row: number, column: number, seed?: string) => {
    const target = rows[row];
    if (seed === undefined && target && target.zone !== "blank" && openCell?.(target.id, at(doc.columns, column).id)) {
      // The cell is filled through its own popup (SH5.1). The popup is also how a person who may only read sees what the
      // cell holds (the files of an attachment cell, the reason of a Yes/No answer), so it opens in a read-only grid too
      // and says itself what may be changed.
      return;
    }
    if (readOnly) {
      // A read-only grid does nothing else when a cell is opened.
      return;
    }
    if (!target || target.zone === "blank") {
      editor.say("The blank rows show what a filler will get. They cannot be changed.", true);
      return;
    }
    if (canEditCell && !canEditCell(target.id, at(doc.columns, column).id)) {
      editor.say("This cell is fixed text and cannot be typed into.", true);
      return;
    }
    const cell = doc.cells[cellKey(target.id, at(doc.columns, column).id)];
    const formula = editor.formulaText?.(target.id, at(doc.columns, column).id) ?? "";
    // Typing into a cell replaces its text; opening it (Enter, F2, double click) edits the text that is there, which
    // for a cell that holds a formula is the formula.
    flushSync(() => setEditing({ row, column, initial: seed ?? (formula !== "" ? formula : shown(cell?.value)) }));
  };

  /** Ends the typing in a cell; answers false when what was typed was refused and the cell stays open. */
  const finishEdit = (save: boolean, dr = 0, dc = 0): boolean => {
    const current = editing;
    if (!current) {
      return true;
    }
    if (save) {
      const target = at(rows, current.row);
      const text = inputRef.current?.value ?? "";
      const problem = editor.setText(target.id, at(doc.columns, current.column).id, text);
      if (problem) {
        // Stay in the cell: the person keeps what they typed and is told why it was refused.
        return false;
      }
    }
    setEditing(null);
    scrollRef.current?.focus();
    if (dr !== 0 || dc !== 0) {
      moveTo(current.row + dr, current.column + dc, false);
    }
    return true;
  };

  const onKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    if (event.target !== scrollRef.current || editing) {
      return;
    }
    if (event.nativeEvent.isComposing) {
      return;
    }
    const extend = event.shiftKey;
    const modifier = event.ctrlKey || event.metaKey;
    const anchor = anchors.get(`${selection.fr}:${selection.fc}`);
    const down = selection.fr + (anchor ? anchor.r1 - anchor.r0 + 1 : 1);
    const right = selection.fc + (anchor ? anchor.c1 - anchor.c0 + 1 : 1);
    switch (event.key) {
      case "ArrowDown":
        event.preventDefault();
        return moveTo(down, selection.fc, extend);
      case "ArrowUp":
        event.preventDefault();
        return moveTo(selection.fr - 1, selection.fc, extend);
      case "ArrowRight":
        event.preventDefault();
        return moveTo(selection.fr, right, extend);
      case "ArrowLeft":
        event.preventDefault();
        return moveTo(selection.fr, selection.fc - 1, extend);
      case "Tab":
        // The grid is one tab stop; Tab moves inside it until the edge, where it leaves the way it came.
        if ((event.shiftKey && selection.fc === 0 && selection.fr === 0) || (!event.shiftKey && selection.fc === lastColumn && selection.fr === lastRow)) {
          return;
        }
        event.preventDefault();
        return moveTo(selection.fr, selection.fc + (event.shiftKey ? -1 : 1), false);
      case "Home":
        event.preventDefault();
        return moveTo(modifier ? 0 : selection.fr, 0, extend);
      case "End":
        event.preventDefault();
        return moveTo(modifier ? lastRow : selection.fr, lastColumn, extend);
      case "PageDown":
        event.preventDefault();
        return moveTo(selection.fr + 10, selection.fc, extend);
      case "PageUp":
        event.preventDefault();
        return moveTo(selection.fr - 10, selection.fc, extend);
      case "Enter":
      case "F2":
        event.preventDefault();
        return startEdit(selection.fr, selection.fc);
      case "Escape":
        return;
      case "Delete":
      case "Backspace":
        event.preventDefault();
        if (!readOnly) {
          editor.clear(rect);
        }
        return;
      case "Process":
        // An input method editor is composing: its first key opens the cell, and the rest goes to the box.
        if (!readOnly) {
          startEdit(selection.fr, selection.fc, "");
        }
        return;
      default:
    }
    const key = event.key.toLowerCase();
    if (modifier && key === "a") {
      event.preventDefault();
      editor.select({ ar: 0, ac: 0, fr: lastRow, fc: lastColumn });
      return;
    }
    if (readOnly) {
      return;
    }
    if (modifier && key === "z") {
      event.preventDefault();
      return event.shiftKey ? editor.redo() : editor.undo();
    }
    if (modifier && key === "y") {
      event.preventDefault();
      return editor.redo();
    }
    if (modifier && key === "b") {
      event.preventDefault();
      return editor.bold?.();
    }
    if (modifier && key === "i") {
      event.preventDefault();
      return editor.italic?.();
    }
    if (modifier && key === "u") {
      event.preventDefault();
      return editor.underline?.();
    }
    if (!modifier && !event.altKey && event.key.length === 1) {
      event.preventDefault();
      startEdit(selection.fr, selection.fc, event.key);
    }
  };

  const onPaste = (event: ClipboardEvent<HTMLDivElement>) => {
    if (event.target !== scrollRef.current || readOnly) {
      return;
    }
    event.preventDefault();
    editor.paste(rect.r0, rect.c0, parseClipboard(event.clipboardData.getData("text/plain")));
  };

  const onCopy = (event: ClipboardEvent<HTMLDivElement>) => {
    if (event.target !== scrollRef.current) {
      return;
    }
    event.preventDefault();
    const lines: string[] = [];
    for (let r = rect.r0; r <= rect.r1; r++) {
      const line: string[] = [];
      for (let c = rect.c0; c <= rect.c1; c++) {
        const row = at(rows, r);
        line.push(row ? shown(doc.cells[cellKey(row.id, at(doc.columns, c).id)]?.value) : "");
      }
      lines.push(line.join("\t"));
    }
    event.clipboardData.setData("text/plain", lines.join("\n"));
  };

  const positionOf = (event: MouseEvent<HTMLDivElement>): { r: number; c: number } | null => {
    const element = (event.target as HTMLElement).closest<HTMLElement>("[data-r]");
    return element ? { r: Number(element.dataset.r), c: Number(element.dataset.c) } : null;
  };

  // The secondary click, or the context-menu key, on a cell of the sheet (L1): the cell is selected, then the caller acts.
  const onContextMenu = (event: MouseEvent<HTMLDivElement>) => {
    const element = (event.target as HTMLElement).closest<HTMLElement>("[data-r]");
    const r = element ? Number(element.dataset.r) : selection.fr;
    const c = element ? Number(element.dataset.c) : selection.fc;
    const row = rows[r];
    const column = doc.columns[c];
    if (!row || !column || row.zone === "blank") {
      return;
    }
    event.preventDefault();
    if (r < rect.r0 || r > rect.r1 || c < rect.c0 || c > rect.c1) {
      editor.select({ ar: r, ac: c, fr: r, fc: c });
    }
    onCellContext?.(row.id, column.id);
  };

  const onMouseDown = (event: MouseEvent<HTMLDivElement>) => {
    const at = positionOf(event);
    if (!at) {
      return;
    }
    if (editing) {
      if (at.r === editing.row && at.c === editing.column) {
        // A click inside the text box being typed into moves the caret there.
        return;
      }
      // A click on another cell keeps what was typed and selects that cell, as in a spreadsheet (SH5.1). When what was
      // typed is refused the cell stays open with its words, and nothing else is selected.
      event.preventDefault();
      if (!finishEdit(true)) {
        return;
      }
    }
    dragging.current = true;
    editor.select(event.shiftKey ? { ...selection, fr: at.r, fc: at.c } : { ar: at.r, ac: at.c, fr: at.r, fc: at.c });
    scrollRef.current?.focus();
    event.preventDefault();
  };

  const onMouseOver = (event: MouseEvent<HTMLDivElement>) => {
    const at = dragging.current ? positionOf(event) : null;
    if (at) {
      editor.select({ ...selection, fr: at.r, fc: at.c });
    }
  };

  const onPointerUp = (event: React.PointerEvent<HTMLDivElement>) => {
    // A touch screen sends no double click: two taps close together open the cell.
    if (event.pointerType !== "touch") {
      return;
    }
    const element = (event.target as HTMLElement).closest<HTMLElement>("[data-r]");
    if (!element) {
      return;
    }
    const now = Date.now();
    if (now - lastTap.current < 350) {
      startEdit(Number(element.dataset.r), Number(element.dataset.c));
    }
    lastTap.current = now;
  };

  // One click on the paperclip of an attachment cell opens its popup (SH5.1); a drag over cells selects as before.
  const onClick = (event: MouseEvent<HTMLDivElement>) => {
    const element = (event.target as HTMLElement).closest<HTMLElement>("[data-open-cell]");
    if (!element || editing || rect.r0 !== rect.r1 || rect.c0 !== rect.c1) {
      return;
    }
    startEdit(Number(element.dataset.r), Number(element.dataset.c));
  };

  const activeId = rows.length > 0 && doc.columns.length > 0 ? cellId(selection.fr, selection.fc) : undefined;

  /** One cell of the grid, drawn at its display position (the top left cell of a merged area is its anchor). */
  const renderCell = (i: number, j: number) => {
    const row = at(rows, i);
    const column = at(doc.columns, j);
    const key = cellKey(row.id, column.id);
    const cell = doc.cells[key];
    const area = anchors.get(`${i}:${j}`);
    const width = (area ? at(colLeft, area.c1 + 1) : at(colLeft, j + 1)) - at(colLeft, j);
    const height = (area ? at(rowTop, area.r1 + 1) : at(rowTop, i + 1)) - at(rowTop, i);
    const fixed = cellKind(row.zone, cell) === "fixed";
    const inRect = i >= rect.r0 && i <= rect.r1 && j >= rect.c0 && j <= rect.c1;
    const active = i === selection.fr && j === selection.fc;
    const answer = formulaAnswers?.[key];
    let alignment = cell?.style?.alignment ?? "LEFT";
    const own = readLook(doc.sheet?.cells[key]?.look);
    const shownAnswer: Answer | undefined =
      answer === undefined ? undefined : { text: answer, kind: answerKind(formulaKinds?.[key]) };
    const display = displayOf(doc, row.id, column.id, row.zone, cell, own, shownAnswer, onResizeColumn !== undefined);
    const { text, quiet, list } = display;
    const clip = display.attachment === true;
    if (cell?.style?.alignment === undefined && display.number !== null) alignment = "RIGHT";
    const edges: Edges = edgesOf(borderSource, i, j, area);
    const hit = judge(rules, i, j, display.number);
    const described: CellStyleDescription | null = describe(own, edges, hit ?? undefined);
    // A plain white fill of the cell's own counts as no fill for grey and white (SH5.1); a rule's colour still wins.
    const whiteFill = !hit && own.fill !== undefined && /^#f{6}$/i.test(own.fill);
    const words: string | null = hit ? hit.words : null;
    const classes = [
      "sheet-cell",
      fixed ? "sheet-cell-fixed" : "sheet-cell-input",
      row.zone === "header" ? "sheet-cell-header" : "",
      row.zone === "blank" ? "sheet-cell-blank" : "",
      cell?.style?.bold ? "sheet-bold" : "",
      cell?.style?.italic ? "sheet-italic" : "",
      cell?.style?.underline ? "sheet-underline" : "",
      ALIGN_CLASS[alignment],
      COLOUR_CLASS[cell?.style?.colour ?? "DEFAULT"],
      SIZE_CLASS[cell?.style?.fontSize ?? "NORMAL"],
      inRect ? "sheet-selected" : "",
      active ? "sheet-active" : "",
      area ? "sheet-merged" : "",
      quiet ? "sheet-quiet" : "",
      list ? "sheet-list" : "",
      whiteFill ? "sheet-fill-white" : "",
      // a text colour named in the style is the cell's own ink: the automatic one is only for a cell that states none
      ...(described ? described.classes.filter((name) => !(cell?.style?.colour && name.startsWith("sheet-ink-"))) : []),
    ]
      .filter(Boolean)
      .join(" ");
    const editingHere = editing !== null && editing.row === i && editing.column === j;
    if (!editingHere) {
      return (
        <CellView
          key={column.id}
          id={cellId(i, j)}
          r={i}
          c={j}
          className={classes}
          left={at(colLeft, j)}
          width={width}
          height={height}
          props={described ? described.props : undefined}
          selected={inRect}
          readOnlyCell={readOnly || row.zone === "blank"}
          rowSpan={area ? area.r1 - area.r0 + 1 : undefined}
          colSpan={area ? area.c1 - area.c0 + 1 : undefined}
          text={text}
          hint={text === "" && row.zone !== "header" && !fixed}
          list={list}
          words={words}
          clip={clip && row.zone !== "blank"}
          mark={cellMarks?.get(key)?.join("; ")}
        />
      );
    }
    return (
      <div
        key={column.id}
        id={cellId(i, j)}
        role="gridcell"
        data-r={i}
        data-c={j}
        className={classes}
        aria-colindex={j + 1}
        aria-selected={inRect}
        aria-readonly={readOnly || row.zone === "blank"}
        aria-rowspan={area ? area.r1 - area.r0 + 1 : undefined}
        aria-colspan={area ? area.c1 - area.c0 + 1 : undefined}
        style={{ left: at(colLeft, j), width, height, ...(described ? described.props : {}) }}
      >
        {editingHere ? (
          <input
            ref={inputRef}
            type="text"
            className="sheet-input"
            autoComplete="off"
            spellCheck={false}
            aria-label={`${column.label}, ${row.label || `row ${i + 1}`}`}
            defaultValue={editing.initial}
            onChange={liveInput ? (event) => {
              const problem = editor.setText(row.id, column.id, event.target.value);
              if (problem) editor.say(problem, true);
            } : undefined}
            onKeyDown={(event) => {
              if (event.nativeEvent.isComposing) {
                return;
              }
              if (event.key === "Enter") {
                event.preventDefault();
                finishEdit(true, event.shiftKey ? -1 : 1, 0);
              } else if (event.key === "Tab") {
                event.preventDefault();
                finishEdit(true, 0, event.shiftKey ? -1 : 1);
              } else if (event.key === "Escape") {
                event.preventDefault();
                finishEdit(false);
              }
            }}
            onBlur={(event) => {
              if (event.relatedTarget === scrollRef.current) {
                return;
              }
              finishEdit(true);
            }}
          />
        ) : (
          <>
            {text}
            {text === "" && row.zone !== "header" && !fixed ? <span className="visually-hidden">Input cell</span> : null}
            {list ? <span className="sheet-list-mark" aria-hidden="true">{"\u25BE"}</span> : null}
            {list ? <span className="visually-hidden"> ({list})</span> : null}
            {words ? <span className="visually-hidden"> ({words})</span> : null}
          </>
        )}
      </div>
    );
  };

  /** The cells of one row: those in the fixed columns ride in a layer that stays at the left edge; the rest scroll. */
  const renderRow = (i: number, fixedRow: boolean) => {
    const row = at(rows, i);
    const drawn = (j: number) => !covered.has(`${i}:${j}`);
    return (
      <div
        key={row.id}
        role="row"
        aria-rowindex={i + (bare ? 1 : 2)}
        aria-label={row.label || undefined}
        className={fixedRow ? (i === freeze.rows - 1 ? "sheet-row sheet-row-fixed sheet-row-fixed-last" : "sheet-row sheet-row-fixed") : "sheet-row"}
        style={{ top: band + at(rowTop, i), height: heightOf(row), width: totalWidth }}
      >
        {fixedColumns.length > 0 || gutter > 0 ? (
          <div role="presentation" className="sheet-pane-left">
            {gutter > 0 ? (
              // The row's number, counted as the formula bar counts (SH5.1). It rides with the fixed columns, so it stays
              // at the left edge while the rest scrolls, and it is part of the row for a screen reader.
              <div role="rowheader" className="sheet-rownum" style={{ width: gutter, height: heightOf(row) }}>
                {rowNumber(i)}
              </div>
            ) : null}
            {fixedColumns.filter(drawn).map((j) => renderCell(i, j))}
          </div>
        ) : null}
        {scrollingColumns.filter(drawn).map((j) => renderCell(i, j))}
        {onResizeRow && row.zone !== "blank" ? (
          <RowEdge
            label={row.label || `row ${i + 1}`}
            height={heightOf(row)}
            onLive={(height) => setLiveRow(height === undefined ? null : { id: row.id, height })}
            onDone={(height) => {
              setLiveRow(null);
              onResizeRow(row.id, height);
            }}
          />
        ) : null}
      </div>
    );
  };

  const renderLabel = (j: number) => {
    const column = at(doc.columns, j);
    // A sheet is headed by letters, as the formula bar names its columns (SH5.1); the column's own name stays as the
    // tooltip and is said to a screen reader.
    const heading = columnLetters(j);
    return (
      <div
        key={column.id}
        role="columnheader"
        aria-colindex={j + 1}
        aria-label={column.label ? `${heading}, ${column.label}${column.required ? " (required)" : ""}` : undefined}
        title={column.label ? column.label : undefined}
        className="sheet-label sheet-label-letter"
        style={{ left: at(colLeft, j), width: widthOf(column), height: LABEL_BAND_HEIGHT }}
      >
        {heading}
        {column.required ? <span aria-hidden="true"> *</span> : null}
        {column.required ? <span className="visually-hidden"> (required)</span> : null}
        {onResizeColumn ? (
          <ColumnEdge
            label={column.label}
            width={widthOf(column)}
            onLive={(width) => setLive(width === undefined ? null : { id: column.id, width })}
            onDone={(width) => {
              setLive(null);
              onResizeColumn(column.id, width);
            }}
          />
        ) : null}
      </div>
    );
  };

  return (
    <div className="sheet-grid-wrap">
      <div
        ref={scrollRef}
        className="sheet-grid sheet-paper"
        role="grid"
        tabIndex={0}
        aria-label={label}
        aria-rowcount={rows.length + (bare ? 0 : 1) + footerLines.length}
        aria-colcount={doc.columns.length}
        aria-multiselectable="true"
        aria-readonly={readOnly}
        aria-activedescendant={activeId}
        onKeyDown={onKeyDown}
        onPaste={onPaste}
        onCopy={onCopy}
        onMouseDown={onMouseDown}
        onContextMenu={onCellContext ? onContextMenu : undefined}
        onMouseOver={onMouseOver}
        onPointerUp={onPointerUp}
        onClick={onClick}
        onCompositionStart={() => {
          if (!editing && !readOnly) {
            startEdit(selection.fr, selection.fc, "");
          }
        }}
        onDoubleClick={(event) => {
          const element = (event.target as HTMLElement).closest<HTMLElement>("[data-r]");
          if (element) {
            startEdit(Number(element.dataset.r), Number(element.dataset.c));
          }
        }}
      >
        <div className="sheet-canvas" style={{ width: totalWidth, height: band + totalHeight + footerHeight }}>
          {bare ? null : (
            <div role="row" aria-rowindex={1} className="sheet-labels" style={{ height: LABEL_BAND_HEIGHT, width: totalWidth }}>
              {fixedColumns.length > 0 || gutter > 0 ? (
                <div role="presentation" className="sheet-pane-left">
                  {gutter > 0 ? (
                    <div aria-hidden="true" className="sheet-corner" style={{ width: gutter, height: LABEL_BAND_HEIGHT }} />
                  ) : null}
                  {fixedColumns.map(renderLabel)}
                </div>
              ) : null}
              {scrollingColumns.map(renderLabel)}
            </div>
          )}
          {fixedRows.map((i) => renderRow(i, true))}
          {scrollingRows.map((i) => renderRow(i, false))}
          {footerLines.map((line, index) => (
            <div
              key={index}
              role="row"
              aria-rowindex={rows.length + (bare ? 1 : 2) + index}
              className="sheet-footer"
              style={{
                top: band + totalHeight + index * FOOTER_HEIGHT,
                height: FOOTER_HEIGHT,
                width: totalWidth,
              }}
              data-testid={index === 0 ? "sheet-footer" : `sheet-footer-${index + 1}`}
            >
              <span role="gridcell" aria-readonly="true" aria-colindex={doc.columns.length}>
                {line}
              </span>
            </div>
          ))}
        </div>
      </div>
      <p
        className={editor.message?.error ? "form-message sheet-message" : "hint sheet-message"}
        role={editor.message?.error ? "alert" : "status"}
      >
        {editor.message?.text ?? ""}
      </p>
    </div>
  );
}

/**
 * The edge of a column label that is dragged to change the width, like the edge of a column in a spreadsheet; a double click
 * goes back to the default width. It is for a mouse: a person who works with the keyboard sets the width in the Width field
 * of the form view. It only reports widths: `onLive` while dragging, `onDone` once at the end; the grid keeps no width of its own.
 */
function ColumnEdge({
  label,
  width,
  onLive,
  onDone,
}: {
  label: string;
  width: number;
  onLive: (width: number | undefined) => void;
  onDone: (width: number | undefined) => void;
}) {
  const start = (event: MouseEvent<HTMLDivElement>) => {
    if (event.button !== 0) {
      return;
    }
    event.preventDefault();
    event.stopPropagation();
    const x0 = event.clientX;
    const w0 = width;
    let now = w0;
    const move = (e: globalThis.MouseEvent) => {
      now = clampWidth(w0 + e.clientX - x0);
      onLive(now);
    };
    const up = () => {
      document.removeEventListener("mousemove", move);
      document.removeEventListener("mouseup", up);
      if (now === w0) {
        onLive(undefined);
      } else {
        onDone(now);
      }
    };
    document.addEventListener("mousemove", move);
    document.addEventListener("mouseup", up);
  };
  return (
    <div
      role="separator"
      aria-orientation="vertical"
      aria-label={`Width of column ${label}`}
      aria-valuemin={MIN_COLUMN_WIDTH}
      aria-valuemax={MAX_COLUMN_WIDTH}
      aria-valuenow={width}
      className="sheet-edge"
      onMouseDown={start}
      onDoubleClick={(event) => {
        event.stopPropagation();
        onDone(undefined);
      }}
    />
  );
}

/**
 * The bottom edge of a row that is dragged to change its height, like the edge of a row in a spreadsheet; a double click
 * goes back to the default height. It is for a mouse: a person who works with the keyboard sets the height in the Height
 * field of the form view. It only reports heights: `onLive` while dragging, `onDone` once at the end; the grid keeps no
 * height of its own.
 */
function RowEdge({
  label,
  height,
  onLive,
  onDone,
}: {
  label: string;
  height: number;
  onLive: (height: number | undefined) => void;
  onDone: (height: number | undefined) => void;
}) {
  const start = (event: MouseEvent<HTMLDivElement>) => {
    if (event.button !== 0) {
      return;
    }
    event.preventDefault();
    event.stopPropagation();
    const y0 = event.clientY;
    const h0 = height;
    let now = h0;
    const move = (e: globalThis.MouseEvent) => {
      now = clampHeight(h0 + e.clientY - y0);
      onLive(now);
    };
    const up = () => {
      document.removeEventListener("mousemove", move);
      document.removeEventListener("mouseup", up);
      if (now === h0) {
        onLive(undefined);
      } else {
        onDone(now);
      }
    };
    document.addEventListener("mousemove", move);
    document.addEventListener("mouseup", up);
  };
  return (
    <div
      role="separator"
      aria-orientation="horizontal"
      aria-label={`Height of ${label}`}
      aria-valuemin={MIN_ROW_HEIGHT}
      aria-valuemax={MAX_ROW_HEIGHT}
      aria-valuenow={height}
      className="sheet-edge-row"
      onMouseDown={start}
      onDoubleClick={(event) => {
        event.stopPropagation();
        onDone(undefined);
      }}
    />
  );
}

interface CellViewProps {
  id: string;
  r: number;
  c: number;
  className: string;
  left: number;
  width: number;
  height: number;
  /** The custom properties of the cell's look; the same object for the same look, so an unchanged cell is not drawn again. */
  props: Readonly<Record<string, string>> | undefined;
  selected: boolean;
  readOnlyCell: boolean;
  rowSpan: number | undefined;
  colSpan: number | undefined;
  text: string;
  /** Whether to say "Input cell" to a screen reader (an input cell with nothing in it). */
  hint: boolean;
  list: string | null;
  words: string | null;
  /** An attachment cell (SH5.1): a paperclip before the count, and one click opens the cell's popup. */
  clip: boolean;
  /** The display names of the labels this cell carries (L1), or nothing. */
  mark?: string;
}

/**
 * One cell that is not being edited. Everything it draws comes in as plain values, so React skips it when none changed:
 * scrolling or moving the selection redraws only the cells that entered, left or changed, not every cell on the screen.
 */
const CellView = memo(function CellView(p: CellViewProps) {
  const style = useMemo(() => ({ left: p.left, width: p.width, height: p.height, ...(p.props ?? {}) }), [p.left, p.width, p.height, p.props]);
  return (
    <div
      id={p.id}
      role="gridcell"
      data-r={p.r}
      data-c={p.c}
      className={p.className}
      aria-colindex={p.c + 1}
      aria-selected={p.selected}
      aria-readonly={p.readOnlyCell}
      aria-rowspan={p.rowSpan}
      aria-colspan={p.colSpan}
      style={style}
      data-open-cell={p.clip ? "" : undefined}
      title={p.mark ? p.mark.split("; ").map((one) => `Label: ${one}`).join("; ") : undefined}
    >
      {p.clip ? <Icon name="paperclip" className="sheet-clip" /> : null}
      {p.clip ? <span className="visually-hidden">Attachment cell: </span> : null}
      {p.text}
      {p.hint ? <span className="visually-hidden">Input cell</span> : null}
      {p.list ? <span className="sheet-list-mark" aria-hidden="true">{"\u25BE"}</span> : null}
      {p.list ? <span className="visually-hidden"> ({p.list})</span> : null}
      {p.words ? <span className="visually-hidden"> ({p.words})</span> : null}
      {p.mark ? <span className="sheet-label-mark" aria-hidden="true" /> : null}
      {p.mark ? <span className="visually-hidden"> (label: {p.mark})</span> : null}
    </div>
  );
});
