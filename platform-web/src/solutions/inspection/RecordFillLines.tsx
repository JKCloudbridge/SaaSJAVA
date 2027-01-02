"use client";

import { Tag, type TagTone } from "@/components/ui/lists/Tag";
import type { components } from "@/lib/api/generated/schema";
import { formatDay } from "@/lib/records/fieldValue";

export type FillLine = components["schemas"]["RecordFillLine"];
export type FillColumns = components["schemas"]["RecordFillColumns"];

const PROGRESS: Record<FillLine["progress"], { text: string; tone: TagTone }> = {
  NOT_STARTED: { text: "Not started", tone: "quiet" },
  IN_PROGRESS: { text: "In progress", tone: "on" },
  DONE: { text: "Done", tone: "ok" },
};

export function LineState({ progress }: { progress: FillLine["progress"] }) {
  const state = PROGRESS[progress];
  return <Tag tone={state.tone}>{state.text}</Tag>;
}

/**
 * The lines of a tab that has one form for each record below the record (AP3, ADR-0335): every line, also those not
 * started, with its state. The words above the columns are the server's; choosing a line opens its form in the tab.
 */
export function RecordFillLines({ lines, columns, onOpen }: {
  lines: readonly FillLine[];
  columns: FillColumns;
  onOpen: (rowId: string) => void;
}) {
  if (lines.length === 0) {
    return <p className="hint">Nothing is listed yet.</p>;
  }
  return (
    <div className="record-lines">
      <table className="table">
        <thead>
          <tr>
            {columns.number ? <th>{columns.number}</th> : null}
            <th>{columns.title}</th>
            <th>{columns.form}</th>
            <th>{columns.person}</th>
            {columns.date ? <th>{columns.date}</th> : null}
            <th>State</th>
          </tr>
        </thead>
        <tbody>
          {lines.map((line) => (
            <tr key={line.rowId}>
              {columns.number ? <td>{line.number ?? "—"}</td> : null}
              <td>
                <button type="button" className="link-button" onClick={() => onOpen(line.rowId)}>
                  {line.title || "Open"}
                </button>
              </td>
              <td>{line.formName ?? "Not chosen"}</td>
              <td>{line.person ?? "—"}</td>
              {columns.date ? <td>{line.date ? formatDay(line.date) : "—"}</td> : null}
              <td>
                <LineState progress={line.progress} />
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
