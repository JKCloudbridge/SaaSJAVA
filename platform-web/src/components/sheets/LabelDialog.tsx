"use client";

import { useId, useMemo, useState } from "react";
import { Modal } from "@/components/ui/Modal";
import {
  labelsAtCell,
  labelsOf,
  newId,
  parseMonth,
  placeWords,
  proposeText,
  slug,
  textAt,
  uniqueName,
  type Label,
} from "@/lib/sheets/labels";
import type { SheetEditor } from "./useSheetEditor";

type Choice = "cell" | "list" | "series-row" | "series-column";

/** What each kind of label is for, with one example (SE-4). */
const CHOICES: { value: Choice; label: string; example: string }[] = [
  { value: "cell", label: "One cell", example: "A single number, such as the overall rating." },
  { value: "list", label: "A column the filler adds rows to", example: "A list of lines the filler adds, such as findings." },
  { value: "series-row", label: "A row of values over months or named points", example: "A KPI with April to March in a row." },
  { value: "series-column", label: "A column of values over named points", example: "One value for each named row, down a column." },
];

const KIND_WORDS = { cell: "One cell", series: "A row or column of values", list: "A column the filler adds rows to" } as const;

/** The rule the server holds for a name, shown at once so the person is not told only when saving (SE-7). */
const NAME_SHAPE = /^[a-z][a-z0-9_]{0,39}$/;
const NAME_RULE = "Use lower case letters, digits and underscores, starting with a letter, at most 40 characters.";

export interface LabelDialogProps {
  editor: SheetEditor;
  /** The cell the person pointed at (right click, or the focus). */
  rowId: string;
  columnId: string;
  onClose(): void;
  /** Opens the Labels panel, the list of every label of the template (SE-4). */
  onSeeAll?(): void;
}

/**
 * Gives a name to what the person pointed at (L1, ADR-0306): the cell, the column of a list, or a row or a column of
 * values (a series). When the cell already carries a label (SE-1) the dialog opens that label first, exactly as whoever made
 * it set it, to rename, change or delete, and offers a new label only after that. It only gathers the choice: the pure
 * model changes the labels, one step of the history for each act, and the server judges the name, the place and the rest on
 * save. The dialog holds no rule of its own beyond showing the shape of a name.
 */
export function LabelDialog({ editor, rowId, columnId, onClose, onSeeAll }: LabelDialogProps) {
  const existing = labelsAtCell(editor.doc, rowId, columnId);
  const [adding, setAdding] = useState(false);
  const showNew = adding || existing.length === 0;
  // Another label on the very cell of a cell label is certain to overlap; every other case is judged by the server.
  const blocked = existing.some((one) => one.kind === "cell" && one.row === rowId && one.column === columnId);

  return (
    <Modal title={showNew ? "Label" : "Labels on this cell"} onClose={onClose} testId="label-dialog">
      <div className="stack">
        {showNew ? (
          <NewLabel editor={editor} rowId={rowId} columnId={columnId} onClose={onClose} />
        ) : (
          <>
            {existing.map((label) => (
              <ExistingLabel key={label.id} editor={editor} label={label} />
            ))}
            {blocked ? (
              <p className="hint">This cell is labelled already. Change that label, or delete it to make another.</p>
            ) : (
              <div className="form-actions">
                <button type="button" className="button button-secondary" onClick={() => setAdding(true)}>
                  Add another label
                </button>
              </div>
            )}
          </>
        )}
        <div className="form-actions">
          {onSeeAll ? (
            <button
              type="button"
              className="link-button"
              onClick={() => {
                onClose();
                onSeeAll();
              }}
            >
              See all labels
            </button>
          ) : null}
          {showNew ? null : (
            <button type="button" className="button button-secondary" onClick={onClose}>
              Close
            </button>
          )}
        </div>
      </div>
    </Modal>
  );
}

/** A label the cell has already: its text and name to change, its tick for the header, and Delete. */
function ExistingLabel({ editor, label }: { editor: SheetEditor; label: Label }) {
  const id = useId();
  const [display, setDisplay] = useState(label.display);
  const [name, setName] = useState(label.name);
  const [inHeader, setInHeader] = useState(label.header === "score");
  const [refused, setRefused] = useState<string | null>(null);
  const [saved, setSaved] = useState(false);
  const valid = NAME_SHAPE.test(name) && display.trim() !== "";

  const save = () => {
    setSaved(false);
    const renamed = editor.labelEditing.rename(label.id, { name, display: display.trim() });
    const ticked =
      renamed === null && label.kind === "cell" && inHeader !== (label.header === "score")
        ? editor.labelEditing.setHeader(label.id, inHeader ? "score" : null)
        : null;
    const problem = renamed ?? ticked;
    setRefused(problem);
    setSaved(problem === null);
  };

  return (
    <form
      className="form stack"
      aria-label={`Label ${label.display}`}
      onSubmit={(event) => {
        event.preventDefault();
        save();
      }}
    >
      <p className="hint">
        {KIND_WORDS[label.kind]}: {placeWords(editor.doc, label)}
      </p>
      <div className="field">
        <label htmlFor={`${id}-display`}>Text people read</label>
        <input id={`${id}-display`} value={display} onChange={(event) => setDisplay(event.target.value)} />
        <p className="hint">The name shown in reports and charts. You can change it at any time.</p>
      </div>
      <div className="field">
        <label htmlFor={`${id}-name`}>Name</label>
        <input
          id={`${id}-name`}
          value={name}
          aria-invalid={!NAME_SHAPE.test(name)}
          onChange={(event) => setName(event.target.value)}
        />
        {NAME_SHAPE.test(name) ? (
          <p className="hint">The permanent short name. Reports keep working when the text changes.</p>
        ) : (
          <p className="field-error">{NAME_RULE}</p>
        )}
      </div>
      {label.kind === "cell" ? (
        <label className="field-inline">
          <input type="checkbox" checked={inHeader} onChange={(event) => setInHeader(event.target.checked)} /> Use in header as
          the score
        </label>
      ) : null}
      {refused ? (
        <p role="alert" className="form-message">
          {refused}
        </p>
      ) : null}
      {saved ? <p role="status">The label was changed.</p> : null}
      <div className="form-actions">
        <button type="submit" className="button" disabled={!valid}>
          Save changes
        </button>
        <button
          type="button"
          className="button button-danger"
          aria-label={`Delete ${label.display}`}
          onClick={() => {
            const problem = editor.labelEditing.remove(label.id);
            if (problem) setRefused(problem);
          }}
        >
          Delete
        </button>
      </div>
    </form>
  );
}

/** The form of a new label. */
function NewLabel({ editor, rowId, columnId, onClose }: { editor: SheetEditor; rowId: string; columnId: string; onClose(): void }) {
  const id = useId();
  const { doc, rect } = editor;
  const guess = proposeText(doc, rowId, columnId);
  const [choice, setChoice] = useState<Choice>(doc.dimension === 1 ? "list" : "cell");
  const [display, setDisplay] = useState(guess);
  const [name, setName] = useState(() => (guess === "" ? "" : uniqueName(slug(guess), labelsOf(doc).map((label) => label.name))));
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
  const nameOk = NAME_SHAPE.test(name);

  const make = () => {
    const base = { id: newId("lbl"), name, display: display.trim(), sheet: doc.sheet.key };
    let label: Label;
    if (choice === "cell") {
      // The tick is part of the label, so adding and ticking are one step of the history (SE-7).
      label = { ...base, kind: "cell", row: rowId, column: columnId, ...(inHeader ? { header: "score" as const } : {}) };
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
    onClose();
  };

  return (
    <form
      className="form stack"
      onSubmit={(event) => {
        event.preventDefault();
        make();
      }}
    >
      <p className="hint">
        A label gives a name to what a report will read. Its name and its text can change later; what it points at is kept by
        identifier.
      </p>
      <fieldset className="stack">
        <legend>What the label names</legend>
        {CHOICES.map((one) => (
          <label key={one.value} className="field-inline">
            <input
              type="radio"
              name={`${id}-kind`}
              checked={choice === one.value}
              onChange={() => setChoice(one.value)}
            />{" "}
            <span>
              {one.label} <span className="hint">{one.example}</span>
            </span>
          </label>
        ))}
      </fieldset>
      <div className="field">
        <label htmlFor={`${id}-display`}>Text people read</label>
        <input id={`${id}-display`} value={display} onChange={(event) => setDisplay(event.target.value)} />
        <p className="hint">The name shown in reports and charts, written as people read it. You can change it at any time.</p>
      </div>
      <div className="field">
        <label htmlFor={`${id}-name`}>Name</label>
        <input
          id={`${id}-name`}
          value={name}
          aria-invalid={name !== "" && !nameOk}
          onChange={(event) => setName(event.target.value)}
        />
        {name === "" || nameOk ? (
          <p className="hint">The permanent short name. Reports keep working when the text changes.</p>
        ) : (
          <p className="field-error">{NAME_RULE}</p>
        )}
      </div>
      {choice === "cell" ? (
        <div className="field">
          <label htmlFor={`${id}-header`}>
            <input id={`${id}-header`} type="checkbox" checked={inHeader} onChange={(event) => setInHeader(event.target.checked)} />{" "}
            Use in header as the score
          </label>
          <p className="hint">
            For a cell that holds a number. At every approval the number in this cell is copied to the header of the fill-in as its
            score, which lists and dashboards read. A template has one score.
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
                <input id={`${id}-start`} type="number" min={1} max={12} value={start} onChange={(event) => setStart(event.target.value)} />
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
        <button type="submit" className="button" disabled={display.trim() === "" || !nameOk}>
          Add label
        </button>
        <button type="button" className="button button-secondary" onClick={onClose}>
          Cancel
        </button>
      </div>
    </form>
  );
}
