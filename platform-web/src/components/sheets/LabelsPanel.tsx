"use client";

import { useId, useMemo, useState } from "react";
import { Modal } from "@/components/ui/Modal";
import {
  labelsOf,
  newId,
  parseMonth,
  placeWords,
  proposeRows,
  setsOf,
  slug,
  uniqueName,
  type Proposal,
} from "@/lib/sheets/labels";
import type { SheetEditor } from "./useSheetEditor";

/** A label of the Revision in use, which a label of the draft may continue. */
export interface EarlierLabel {
  id: string;
  name: string;
  display: string;
}

export interface LabelsPanelProps {
  editor: SheetEditor;
  /** False for a version that is not a draft: the labels are listed and nothing is offered. */
  canEdit: boolean;
  /** The labels of the Revision in use, for "continues the label" (the cluster knows them; the editor does not). */
  earlier?: readonly EarlierLabel[];
  /** The unit each label has now, by identifier, for the column of units (the template's reporting details). */
  units?: Readonly<Record<string, string | null | undefined>>;
  /** The first month of the financial year the organization has now, for the helper (1 to 12). */
  startMonth?: number;
  onClose(): void;
}

const KIND_WORDS = { cell: "Cell", series: "Series", list: "List column" } as const;

/**
 * The labels of the template (L1, ADR-0306): one row each, with where it points, its kind and its unit; rename, delete,
 * "continues the label …" (a label of an earlier Revision that stays one series), sets of labels, and the helper that
 * labels many rows at once. Every change is one step of the editor's history; the server judges the draft on save.
 */
export function LabelsPanel({ editor, canEdit, earlier = [], units, startMonth = 1, onClose }: LabelsPanelProps) {
  const id = useId();
  const labels = labelsOf(editor.doc);
  const sets = setsOf(editor.doc);
  const [editing, setEditing] = useState<string | null>(null);
  const [name, setName] = useState("");
  const [display, setDisplay] = useState("");
  const [message, setMessage] = useState<string | null>(null);
  const [helper, setHelper] = useState(false);
  const [setName_, setSetName] = useState("");
  const taken = new Set(labels.map((label) => label.continues).filter(Boolean));

  const say = (problem: string | null) => setMessage(problem);

  return (
    <Modal title="Labels" onClose={onClose} testId="labels-panel" wide>
      <div className="stack">
        <p className="hint">
          A label names a cell, a row or a column that a report will read. Renaming a label breaks nothing: what it points at is
          kept by identifier.
        </p>
        {message ? (
          <p role="alert" className="form-message">
            {message}
          </p>
        ) : null}
        {labels.length === 0 ? (
          <p className="hint">There are no labels yet. Right click a cell and choose Label…, or use Label all rows.</p>
        ) : (
          <table className="table" data-testid="labels-table">
            <thead>
              <tr>
                <th>Label</th>
                <th>Points at</th>
                <th>Kind</th>
                {units ? <th>Unit</th> : null}
                <th>In the header</th>
                {canEdit ? <th>Continues</th> : null}
                {canEdit ? <th>Actions</th> : null}
              </tr>
            </thead>
            <tbody>
              {labels.map((label) => (
                <tr key={label.id}>
                  <td>
                    {editing === label.id ? (
                      <div className="stack">
                        <input aria-label="Text people read" value={display} onChange={(event) => setDisplay(event.target.value)} />
                        <input aria-label="Name" value={name} onChange={(event) => setName(event.target.value)} />
                      </div>
                    ) : (
                      <>
                        <strong>{label.display}</strong> <span className="hint">{label.name}</span>
                      </>
                    )}
                  </td>
                  <td>{placeWords(editor.doc, label)}</td>
                  <td>{KIND_WORDS[label.kind]}</td>
                  {units ? <td>{units[label.id] ?? "—"}</td> : null}
                  <td>
                    {canEdit && label.kind === "cell" ? (
                      <label>
                        <input
                          type="checkbox"
                          aria-label={`Use ${label.display} in the header as the score`}
                          checked={label.header === "score"}
                          onChange={(event) => say(editor.labelEditing.setHeader(label.id, event.target.checked ? "score" : null))}
                        />{" "}
                        Score
                      </label>
                    ) : label.header === "score" ? (
                      "Score"
                    ) : (
                      "—"
                    )}
                  </td>
                  {canEdit ? (
                    <td>
                      <select
                        aria-label={`Continues, for ${label.display}`}
                        value={label.continues ?? ""}
                        onChange={(event) => say(editor.labelEditing.setContinues(label.id, event.target.value || null))}
                      >
                        <option value="">Nothing</option>
                        {earlier
                          .filter((one) => !taken.has(one.id) || one.id === label.continues)
                          .map((one) => (
                            <option key={one.id} value={one.id}>
                              {one.display}
                            </option>
                          ))}
                      </select>
                    </td>
                  ) : null}
                  {canEdit ? (
                    <td>
                      {editing === label.id ? (
                        <>
                          <button
                            type="button"
                            className="link-button"
                            onClick={() => {
                              const problem = editor.labelEditing.rename(label.id, { name, display: display.trim() });
                              say(problem);
                              if (!problem) setEditing(null);
                            }}
                          >
                            Save
                          </button>{" "}
                          <button type="button" className="link-button" onClick={() => setEditing(null)}>
                            Cancel
                          </button>
                        </>
                      ) : (
                        <>
                          <button
                            type="button"
                            className="link-button"
                            onClick={() => {
                              setEditing(label.id);
                              setName(label.name);
                              setDisplay(label.display);
                            }}
                          >
                            Rename
                          </button>{" "}
                          <button
                            type="button"
                            className="link-button"
                            aria-label={`Delete ${label.display}`}
                            onClick={() => say(editor.labelEditing.remove(label.id))}
                          >
                            Delete
                          </button>
                        </>
                      )}
                    </td>
                  ) : null}
                </tr>
              ))}
            </tbody>
          </table>
        )}
        {canEdit ? (
          <div className="form-actions">
            <button type="button" className="button button-secondary" onClick={() => setHelper(true)} aria-haspopup="dialog">
              Label all rows…
            </button>
          </div>
        ) : null}

        <h3>Sets</h3>
        {sets.length === 0 ? <p className="hint">A set groups labels, for example every KPI row. There are none yet.</p> : null}
        {sets.map((set) => (
          <fieldset key={set.id} className="stack">
            <legend>
              {set.display} <span className="hint">{set.name}</span>
            </legend>
            {labels.map((label) => (
              <label key={label.id} className="field-inline">
                <input
                  type="checkbox"
                  disabled={!canEdit}
                  checked={set.members.includes(label.id)}
                  onChange={(event) =>
                    say(
                      editor.labelEditing.changeSet(set.id, {
                        members: event.target.checked
                          ? [...set.members, label.id]
                          : set.members.filter((member) => member !== label.id),
                      }),
                    )
                  }
                />{" "}
                {label.display}
              </label>
            ))}
            {canEdit ? (
              <button type="button" className="link-button" onClick={() => say(editor.labelEditing.removeSet(set.id))}>
                Delete the set {set.display}
              </button>
            ) : null}
          </fieldset>
        ))}
        {canEdit ? (
          <form
            className="form"
            onSubmit={(event) => {
              event.preventDefault();
              const text = setName_.trim();
              if (text === "") return;
              say(
                editor.labelEditing.addSet({
                  id: newId("set"),
                  name: uniqueName(slug(text), sets.map((one) => one.name)),
                  display: text,
                  members: [],
                }),
              );
              setSetName("");
            }}
          >
            <div className="field">
              <label htmlFor={`${id}-set`}>New set</label>
              <input id={`${id}-set`} value={setName_} onChange={(event) => setSetName(event.target.value)} />
            </div>
            <button type="submit" className="button button-secondary" disabled={setName_.trim() === ""}>
              Add set
            </button>
          </form>
        ) : null}
      </div>
      {helper ? <RowsDialog editor={editor} startMonth={startMonth} onClose={() => setHelper(false)} /> : null}
    </Modal>
  );
}

/**
 * "Label all rows": the person points at the column that names the rows, the columns that hold the months, the row that
 * names the months, the first month of the financial year and where the target row is. The pure model proposes one label for
 * each row; the person sees the list and nothing is added until they confirm. The server judges every label on save.
 */
function RowsDialog({ editor, startMonth, onClose }: { editor: SheetEditor; startMonth: number; onClose(): void }) {
  const id = useId();
  const { doc } = editor;
  const [nameColumn, setNameColumn] = useState(doc.columns[0]?.id ?? "");
  const [first, setFirst] = useState(doc.columns[1]?.id ?? "");
  const [last, setLast] = useState(doc.columns[doc.columns.length - 1]?.id ?? "");
  const [monthRow, setMonthRow] = useState(doc.headerRows[0]?.id ?? "");
  const [start, setStart] = useState(String(startMonth));
  const [offset, setOffset] = useState("0");
  const [proposals, setProposals] = useState<Proposal[] | null>(null);
  const [refused, setRefused] = useState<string | null>(null);

  const pointColumns = useMemo(() => {
    const from = doc.columns.findIndex((column) => column.id === first);
    const to = doc.columns.findIndex((column) => column.id === last);
    return from < 0 || to < from ? [] : doc.columns.slice(from, to + 1).map((column) => column.id);
  }, [doc.columns, first, last]);

  const lines = [...doc.headerRows, ...doc.rows];
  const readable = monthRow !== "" && pointColumns.every((column) => parseMonth(textOf(editor, monthRow, column)) !== null);

  const propose = () =>
    setProposals(
      proposeRows(doc, {
        nameColumn,
        pointColumns,
        monthRow: monthRow === "" ? null : monthRow,
        startMonth: Number(start),
        targetOffset: Number(offset),
      }),
    );
  const proposed = (proposals ?? []).flatMap((one) => (one.label ? [one.label] : []));

  return (
    <Modal title="Label all rows" onClose={onClose} testId="label-rows-dialog" wide>
      <div className="form stack">
        <div className="field">
          <label htmlFor={`${id}-name`}>The column that names each row</label>
          <select id={`${id}-name`} value={nameColumn} onChange={(event) => setNameColumn(event.target.value)}>
            {doc.columns.map((column) => (
              <option key={column.id} value={column.id}>
                {column.label || column.id}
              </option>
            ))}
          </select>
        </div>
        <div className="field">
          <label htmlFor={`${id}-first`}>First column of values</label>
          <select id={`${id}-first`} value={first} onChange={(event) => setFirst(event.target.value)}>
            {doc.columns.map((column) => (
              <option key={column.id} value={column.id}>
                {column.label || column.id}
              </option>
            ))}
          </select>
        </div>
        <div className="field">
          <label htmlFor={`${id}-last`}>Last column of values</label>
          <select id={`${id}-last`} value={last} onChange={(event) => setLast(event.target.value)}>
            {doc.columns.map((column) => (
              <option key={column.id} value={column.id}>
                {column.label || column.id}
              </option>
            ))}
          </select>
        </div>
        <div className="field">
          <label htmlFor={`${id}-months`}>The row that names the months</label>
          <select id={`${id}-months`} value={monthRow} onChange={(event) => setMonthRow(event.target.value)}>
            <option value="">None: number the columns 1, 2, 3 …</option>
            {lines.map((one) => (
              <option key={one.id} value={one.id}>
                {one.label || one.id}
              </option>
            ))}
          </select>
          {monthRow !== "" && !readable ? (
            <p className="hint">Some of those cells are not month names, so the columns are numbered in order.</p>
          ) : null}
        </div>
        <div className="field">
          <label htmlFor={`${id}-start`}>First month of the financial year (1 to 12)</label>
          <input id={`${id}-start`} type="number" min={1} max={12} value={start} onChange={(event) => setStart(event.target.value)} />
        </div>
        <div className="field">
          <label htmlFor={`${id}-offset`}>Where the target row is</label>
          <select id={`${id}-offset`} value={offset} onChange={(event) => setOffset(event.target.value)}>
            <option value="0">There is none</option>
            <option value="1">The row below each name</option>
            <option value="2">Two rows below each name</option>
          </select>
        </div>
        <p className="hint">The unit, how to total and which way is better are set on the template once this revision is approved.</p>
        <div className="form-actions">
          <button type="button" className="button button-secondary" onClick={propose} disabled={pointColumns.length === 0}>
            Show what would be labelled
          </button>
        </div>
        {proposals ? (
          <>
            <ul data-testid="label-proposals">
              {proposals.map((one, index) => (
                <li key={`${one.display}-${index}`}>
                  {one.display}
                  {one.skipped ? <span className="hint"> — not labelled: {one.skipped}</span> : null}
                </li>
              ))}
            </ul>
            {refused ? (
              <p role="alert" className="form-message">
                {refused}
              </p>
            ) : null}
            <div className="form-actions">
              <button
                type="button"
                className="button"
                disabled={proposed.length === 0}
                onClick={() => {
                  const problem = editor.labelEditing.addMany(proposed);
                  if (problem) setRefused(problem);
                  else onClose();
                }}
              >
                Add {proposed.length} label{proposed.length === 1 ? "" : "s"}
              </button>
            </div>
          </>
        ) : null}
      </div>
    </Modal>
  );
}

function textOf(editor: SheetEditor, rowId: string, columnId: string): string {
  const value = editor.doc.cells[`${rowId}:${columnId}`]?.value;
  return typeof value === "string" ? value : "";
}
