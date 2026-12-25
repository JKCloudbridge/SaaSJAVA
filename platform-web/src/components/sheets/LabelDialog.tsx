"use client";

import { useId, useMemo, useState } from "react";
import { Modal } from "@/components/ui/Modal";
import { labelsOf, newId, parseMonth, slug, textAt, uniqueName, type Label } from "@/lib/sheets/labels";
import type { SheetEditor } from "./useSheetEditor";

type Choice = "cell" | "list" | "series-row" | "series-column";

const CHOICES: { value: Choice; label: string }[] = [
  { value: "cell", label: "One cell" },
  { value: "list", label: "A column the filler adds rows to" },
  { value: "series-row", label: "A row of values over months or named points" },
  { value: "series-column", label: "A column of values over named points" },
];

export interface LabelDialogProps {
  editor: SheetEditor;
  /** The cell the person pointed at (right click, or the focus). */
  rowId: string;
  columnId: string;
  onClose(): void;
}

/**
 * Gives a name to what the person pointed at (L1, ADR-0306): the cell, the column of a list, or a row or a column of
 * values (a series). It only gathers the choice: the label is made by the pure model, added as one step of the history, and
 * the server judges the name, the place and the rest on save and answers in its own words with the label named by
 * identifier. The dialog holds no rule of its own.
 */
export function LabelDialog({ editor, rowId, columnId, onClose }: LabelDialogProps) {
  const id = useId();
  const { doc, rect } = editor;
  const row = [...doc.headerRows, ...doc.rows].find((one) => one.id === rowId);
  const column = doc.columns.find((one) => one.id === columnId);
  const guess = (textAt(doc, rowId, columnId) || row?.label || column?.label || "").trim();
  const [choice, setChoice] = useState<Choice>(doc.dimension === 1 ? "list" : "cell");
  const [display, setDisplay] = useState(guess);
  const [name, setName] = useState(() => uniqueName(slug(guess), labelsOf(doc).map((label) => label.name)));
  const [axis, setAxis] = useState<"months" | "names">("months");
  const [monthRow, setMonthRow] = useState("");
  const [start, setStart] = useState("1");
  const [names, setNames] = useState("");
  const [target, setTarget] = useState("");
  const [inHeader, setInHeader] = useState(false);
  const [refused, setRefused] = useState<string | null>(null);

  // The points of a series: the columns (or rows) of the selection, or, for one cell, from it to the end of the line.
  const points = useMemo(() => {
    if (choice === "series-row") {
      const last = rect.c0 === rect.c1 ? doc.columns.length - 1 : rect.c1;
      return doc.columns.slice(rect.c0, last + 1).map((one) => one.id);
    }
    if (choice === "series-column") {
      const last = rect.r0 === rect.r1 ? doc.rows.length - 1 : rect.r1 - doc.headerRows.length;
      const first = Math.max(0, rect.r0 - doc.headerRows.length);
      return doc.rows.slice(first, last + 1).map((one) => one.id);
    }
    return [];
  }, [choice, rect, doc.columns, doc.rows, doc.headerRows.length]);

  const lines = [...doc.headerRows, ...doc.rows];

  const make = () => {
    const base = { id: newId("lbl"), name, display: display.trim(), sheet: doc.sheet.key };
    let label: Label;
    if (choice === "cell") {
      label = { ...base, kind: "cell", row: rowId, column: columnId };
    } else if (choice === "list") {
      label = { ...base, kind: "list", column: columnId };
    } else {
      const along = choice === "series-row";
      const months =
        axis === "months"
          ? points.map((_, i) => {
              const calendar = monthRow === "" ? null : parseMonth(textAt(doc, monthRow, points[i] ?? ""));
              return calendar === null ? (i % 12) + 1 : ((calendar - Number(start) + 12) % 12) + 1;
            })
          : [];
      label = {
        ...base,
        kind: "series",
        ...(along ? { row: rowId } : { column: columnId }),
        points,
        axis: axis === "months" ? { type: "period", months } : { type: "dimension", names },
        ...(target ? { target: along ? { row: target } : { column: target } } : {}),
      };
    }
    const problem = editor.labelEditing.add(label);
    if (problem) {
      setRefused(problem);
      return;
    }
    // The tick moves from any other label that had it, so it is its own step; the server judges the cell on save.
    const ticked = choice === "cell" && inHeader ? editor.labelEditing.setHeader(label.id, "score") : null;
    if (ticked) {
      setRefused(ticked);
      return;
    }
    onClose();
  };

  return (
    <Modal title="Label" onClose={onClose} testId="label-dialog">
      <form
        className="form stack"
        onSubmit={(event) => {
          event.preventDefault();
          make();
        }}
      >
        <p className="hint">
          A label gives a name to what a report will read. Its name and its text can change later; what it points at is
          kept by identifier.
        </p>
        <div className="field">
          <label htmlFor={`${id}-kind`}>What the label names</label>
          <select id={`${id}-kind`} value={choice} onChange={(event) => setChoice(event.target.value as Choice)}>
            {CHOICES.map((one) => (
              <option key={one.value} value={one.value}>
                {one.label}
              </option>
            ))}
          </select>
        </div>
        <div className="field">
          <label htmlFor={`${id}-display`}>Text people read</label>
          <input id={`${id}-display`} value={display} onChange={(event) => setDisplay(event.target.value)} />
        </div>
        <div className="field">
          <label htmlFor={`${id}-name`}>Name</label>
          <input id={`${id}-name`} value={name} onChange={(event) => setName(event.target.value)} />
          <p className="hint">Lower case letters, digits and underscores, starting with a letter.</p>
        </div>
        {choice === "cell" ? (
          <div className="field">
            <label htmlFor={`${id}-header`}>
              <input
                id={`${id}-header`}
                type="checkbox"
                checked={inHeader}
                onChange={(event) => setInHeader(event.target.checked)}
              />{" "}
              Use in header as the score
            </label>
            <p className="hint">
              At every approval the number in this cell is copied to the header of the fill-in as its score, which lists and
              dashboards read. A template has one score.
            </p>
          </div>
        ) : null}
        {choice === "series-row" || choice === "series-column" ? (
          <>
            <p className="hint" data-testid="label-points">
              {points.length} {choice === "series-row" ? "column" : "row"}
              {points.length === 1 ? "" : "s"} of the selection. Select the cells first to choose which.
            </p>
            <div className="field">
              <label htmlFor={`${id}-axis`}>The points are</label>
              <select id={`${id}-axis`} value={axis} onChange={(event) => setAxis(event.target.value as "months" | "names")}>
                <option value="months">The months of the period</option>
                <option value="names">Named by {choice === "series-row" ? "a row" : "a column"}</option>
              </select>
            </div>
            {axis === "months" ? (
              <>
                <div className="field">
                  <label htmlFor={`${id}-month-row`}>The row that names the months</label>
                  <select id={`${id}-month-row`} value={monthRow} onChange={(event) => setMonthRow(event.target.value)}>
                    <option value="">None: number the points 1, 2, 3 …</option>
                    {lines.map((one) => (
                      <option key={one.id} value={one.id}>
                        {one.label || one.id}
                      </option>
                    ))}
                  </select>
                </div>
                <div className="field">
                  <label htmlFor={`${id}-start`}>First month of the financial year (1 to 12)</label>
                  <input id={`${id}-start`} type="number" min={1} max={12} value={start}
                    onChange={(event) => setStart(event.target.value)} />
                </div>
              </>
            ) : (
              <div className="field">
                <label htmlFor={`${id}-names`}>{choice === "series-row" ? "The row" : "The column"} that names the points</label>
                <select id={`${id}-names`} value={names} onChange={(event) => setNames(event.target.value)}>
                  <option value="">Choose</option>
                  {(choice === "series-row" ? lines : doc.columns).map((one) => (
                    <option key={one.id} value={one.id}>
                      {one.label || one.id}
                    </option>
                  ))}
                </select>
              </div>
            )}
            <div className="field">
              <label htmlFor={`${id}-target`}>Target {choice === "series-row" ? "row" : "column"} (optional)</label>
              <select id={`${id}-target`} value={target} onChange={(event) => setTarget(event.target.value)}>
                <option value="">None</option>
                {(choice === "series-row" ? lines : doc.columns).map((one) => (
                  <option key={one.id} value={one.id}>
                    {one.label || one.id}
                  </option>
                ))}
              </select>
            </div>
          </>
        ) : null}
        {refused ? (
          <p role="alert" className="form-message">
            {refused}
          </p>
        ) : null}
        <div className="form-actions">
          <button type="submit" className="button" disabled={display.trim() === "" || name === ""}>
            Add label
          </button>
          <button type="button" className="button button-secondary" onClick={onClose}>
            Cancel
          </button>
        </div>
      </form>
    </Modal>
  );
}
