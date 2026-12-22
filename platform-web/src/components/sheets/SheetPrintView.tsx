"use client";

import { useEffect, useMemo, useRef, useState, type CSSProperties } from "react";
import { createPortal } from "react-dom";
import type { AnswerMaps } from "@/lib/sheets/look/sheetLook";
import { ALIGN_CLASS, COLOUR_CLASS, printModel, SIZE_CLASS, type PrintCell } from "@/lib/sheets/print";
import type { GridDoc } from "@/lib/sheets/types";

/** The class a cell gets from its style: the same fixed classes as the grid on the screen. */
function classesOf(cell: PrintCell): string {
  const style = cell.style;
  return [
    "sheet-print-cell",
    cell.header ? "sheet-print-header" : "",
    style.bold ? "sheet-bold" : "",
    style.italic ? "sheet-italic" : "",
    style.underline ? "sheet-underline" : "",
    ALIGN_CLASS[cell.look ? cell.look.alignment : (style.alignment ?? "LEFT")],
    COLOUR_CLASS[style.colour ?? "DEFAULT"],
    SIZE_CLASS[style.fontSize ?? "NORMAL"],
    // a text colour named in the style is the cell's own ink: the automatic one is only for a cell that states none
    ...(cell.look ? cell.look.classes.filter((name) => !(style.colour && name.startsWith("sheet-ink-"))) : []),
  ]
    .filter(Boolean)
    .join(" ");
}

/** The choice that prints every tab, one after another. */
const ALL = "all";

/** One tab to draw: its key, what it is called, its document, and the answers of its formulas (SH7). */
export interface PrintTab {
  key: string;
  name: string;
  doc: GridDoc;
  answers?: AnswerMaps;
}

/**
 * One sheet of the print view: its table and its footer. Each sheet is drawn from its own document, with its own columns,
 * its own repeated header rows and its own fit to the page.
 */
function PrintSheet({
  tab,
  showInput,
  footer,
  label,
  index,
}: {
  tab: PrintTab;
  showInput: boolean;
  footer: string;
  label: string;
  /** The place of the sheet among those drawn: the first keeps the original test ids. */
  index: number;
}) {
  const model = useMemo(() => printModel(tab.doc, { showInput, answers: tab.answers }), [tab.doc, showInput, tab.answers]);
  // The width the sheet really has, so the screen shows all of it and scrolls; printing fits it to the page instead.
  const naturalWidth = model.columns.reduce((sum, column) => sum + column.width, 0);
  const count = model.columns.length;
  const prefix = index === 0 ? "sheet-print-footer" : `sheet-print-footer-t${index + 1}`;
  const headRow = (row: (typeof model.head)[number]) => (
    <tr key={row.id} style={{ height: row.height }}>
      {row.cells.map((cell) => (
        <th key={cell.key} scope={row.zone === "labels" ? "col" : undefined} rowSpan={cell.rowSpan}
          colSpan={cell.colSpan} className={classesOf(cell)}
          style={cell.look ? (cell.look.props as CSSProperties) : undefined}>
          {cell.text}
          {cell.look?.words ? <span className="visually-hidden"> ({cell.look.words})</span> : null}
        </th>
      ))}
    </tr>
  );
  return (
    <div className="sheet-print-page" data-testid={index === 0 ? undefined : `sheet-print-sheet-${index + 1}`}>
      <table
        className={[
          "sheet-print-table",
          "sheet-print-looked",
          model.fitToWidth ? "sheet-print-fit" : "",
        ].filter(Boolean).join(" ")}
        style={{ "--table-px": `${naturalWidth}px` } as CSSProperties}
        aria-label={label}
      >
        <colgroup>
          {model.columns.map((column) => (
            <col key={column.id} style={{ "--col-px": `${column.width}px`, "--col-pct": `${column.percent}%` } as CSSProperties} />
          ))}
        </colgroup>
        {/* A sheet whose header rows do not repeat shows them once, at the top of the first page. */}
        <thead>{model.repeatHeaderRows ? model.head.map(headRow) : null}</thead>
        <tbody>
          {model.repeatHeaderRows ? null : model.head.map(headRow)}
          {model.body.map((row) => (
            <tr key={row.id} style={{ height: row.height }}>
              {row.cells.map((cell) => (
                <td key={cell.key} rowSpan={cell.rowSpan} colSpan={cell.colSpan} className={classesOf(cell)}
                  style={cell.look ? (cell.look.props as CSSProperties) : undefined}>
                  {cell.text}
                  {cell.look?.words ? <span className="visually-hidden"> ({cell.look.words})</span> : null}
                </td>
              ))}
            </tr>
          ))}
          {footer.split("\n").map((line, line_index) => (
            <tr
              key={line_index}
              className="sheet-print-footer-row"
              data-testid={line_index === 0 ? prefix : `${prefix}-${line_index + 1}`}
            >
              <td colSpan={Math.max(1, count)} className="sheet-print-cell sheet-print-right sheet-print-footer">
                {line}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

/**
 * The view of a sheet (FA7, ADR-0201, changed in SH5.1 and SH7): the whole sheet at the width it really has, however big
 * it is, in a view that shows a horizontal or a vertical scroll bar only when the sheet does not fit. Merged cells, column
 * widths, row heights, bold, italic, underline, sizes, alignment and text colours are as the sheet has them, the input
 * cells are empty in a template, and one footer row ends it. The Print button opens the browser's print dialog, where the
 * person chooses the paper size and Portrait or Landscape (and the scale), and which also saves a PDF; the sheet is fitted
 * to the width of the page chosen, and the band of column labels and the header rows repeat on every page.
 *
 * <p>A template of several tabs is given as `tabs` (SH7): the view prints the current tab, with a choice of every tab or
 * all of them, one after another with a new page for each. Each tab keeps its own columns, its own repeated rows and its
 * own footer.
 *
 * It is drawn from the sheet the person already reads and makes no request. It knows no business word: what the footer
 * says is the caller's. While it is open, printing shows only this view (a class on the body hides the rest of the page).
 */
export function SheetPrintView({
  doc,
  tabs,
  current,
  footer,
  label,
  showInput = false,
  answers,
  note,
  onClose,
}: {
  doc: GridDoc;
  /** Every tab of the template in order, each with its document and answers; left out, the view draws `doc` alone. */
  tabs?: PrintTab[];
  /** The key of the tab the person is on: the choice starts there. Left out, the first tab. */
  current?: string;
  /** A fill-in shows what was typed into the input cells; a template shows them empty (the default). */
  showInput?: boolean;
  /** The answers of the formulas by cell key with their kinds (SH4): written in their number formats and judged by the colour rules. */
  answers?: AnswerMaps;
  /** The text at the right of the footer row; empty leaves the row blank (the row is always there). */
  footer: string;
  /** What the sheet is called for a screen reader. */
  label: string;
  /** A sentence under the buttons, for what the caller knows the view cannot say (for example answers that are not up to date). */
  note?: string;
  onClose: () => void;
}) {
  const all: PrintTab[] = useMemo(
    () => (tabs && tabs.length > 0 ? tabs : [{ key: "", name: label, doc, answers }]),
    [tabs, doc, answers, label],
  );
  const several = all.length > 1;
  const [choice, setChoice] = useState<string>(() =>
    current !== undefined && all.some((tab) => tab.key === current) ? current : (all[0]?.key ?? ""),
  );
  const shown = choice === ALL ? all : all.filter((tab) => tab.key === choice);
  const selectBox = useRef<HTMLSelectElement>(null);
  const printButton = useRef<HTMLButtonElement>(null);
  const closeButton = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    const before = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    document.body.classList.add("sheet-printing");
    printButton.current?.focus();
    return () => {
      document.body.classList.remove("sheet-printing");
      before?.focus();
    };
  }, []);

  useEffect(() => {
    const key = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        onClose();
      } else if (event.key === "Tab") {
        // What there is to reach, in order: the choice of sheets when there is one, then the two buttons. Tab goes round.
        const items: HTMLElement[] = [];
        for (const item of [selectBox.current, printButton.current, closeButton.current]) {
          if (item) {
            items.push(item);
          }
        }
        const first = items[0];
        const last = items[items.length - 1];
        if (event.shiftKey && document.activeElement === first) {
          event.preventDefault();
          last?.focus();
        } else if (!event.shiftKey && document.activeElement === last) {
          event.preventDefault();
          first?.focus();
        }
      }
    };
    document.addEventListener("keydown", key);
    return () => document.removeEventListener("keydown", key);
  }, [onClose]);

  const page = (
    <div className="sheet-print-root" role="dialog" aria-modal="true" aria-label={`View of ${label}`} data-testid="sheet-print-view">
      <div className="sheet-print-bar">
        {several ? (
          <label className="field" data-testid="sheet-print-choice">
            <span>Sheets to print</span>
            <select ref={selectBox} value={choice} onChange={(event) => setChoice(event.target.value)}>
              {all.map((tab) => (
                <option key={tab.key} value={tab.key}>
                  {tab.name}
                </option>
              ))}
              <option value={ALL}>All sheets</option>
            </select>
          </label>
        ) : null}
        <button type="button" className="button" ref={printButton} onClick={() => window.print()}>
          Print
        </button>
        <button type="button" className="button button-secondary" ref={closeButton} onClick={onClose}>
          Close
        </button>
        <span className="hint">
          The whole sheet is shown; scroll if it is big. In the print window choose the paper size and Portrait or Landscape;
          it also saves a PDF.
          {showInput ? "" : " Cells a person fills in are shown empty."}
          {choice === ALL ? " Each sheet starts a new page." : ""}
        </span>
        {note ? (
          <span className="hint" role="status" data-testid="sheet-print-note">
            {note}
          </span>
        ) : null}
      </div>
      {shown.map((tab, index) => (
        <PrintSheet
          key={tab.key}
          tab={tab}
          showInput={showInput}
          footer={footer}
          label={several ? `${label}, ${tab.name}` : label}
          index={index}
        />
      ))}
    </div>
  );
  return createPortal(page, document.body);
}
