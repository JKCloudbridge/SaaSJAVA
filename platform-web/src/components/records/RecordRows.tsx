"use client";

import Link from "next/link";
import { useEffect, useMemo, useState } from "react";
import { Modal } from "@/components/ui/Modal";
import { api } from "@/lib/api/client";
import type { components } from "@/lib/api/generated/schema";
import { call } from "@/lib/records/call";
import { useLookupLabels, useObjectForm } from "@/lib/records/hooks";
import { stringifyBody } from "@/lib/records/json";
import type { RecordPageBlock, RecordView } from "@/lib/records/types";
import { FieldReadValue } from "./FieldRegistry";
import { RecordForm } from "./RecordForm";
import { useRecord } from "./RecordFormPage";
import { useColumns } from "./RecordPageRelatedList";

type ListView = components["schemas"]["RecordListView"];

/** The most rows read at once; a record keeps a short list. */
const MOST = 200;
const JSON_HEADERS = { "Content-Type": "application/json" };

/** A row and the place its number gives it; a row with none stands last. */
function placeOf(record: RecordView, orderField: string): number {
  const value = Number(record.fields[orderField] ?? Number.MAX_SAFE_INTEGER);
  return Number.isFinite(value) ? value : Number.MAX_SAFE_INTEGER;
}

/**
 * The rows kept on a record (AP2, ADR-0333): added and changed in a popup with the ordinary form, moved up and down,
 * removed, and whatever buttons and warnings the server offers for them. Every change is an ordinary write of the row,
 * judged by the server; this screen only asks.
 */
export function RecordRows({ objectApiName, recordId, block, recordHref }: {
  objectApiName: string;
  recordId: string;
  block: RecordPageBlock;
  recordHref: (objectApiName: string, id: string) => string;
}) {
  const object = block.object ?? "";
  const link = block.field ?? "";
  const orderField = block.rows?.orderField ?? "";
  const names = useMemo(() => block.columns ?? [], [block.columns]);
  const columns = useColumns(object, names);
  const [refresh, setRefresh] = useState(0);
  const [rows, setRows] = useState<RecordView[] | undefined>();
  const [offered, setOffered] = useState<ListView | undefined>();
  const [editing, setEditing] = useState<string | undefined>();
  const [removing, setRemoving] = useState<string | undefined>();
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<string | undefined>();
  const [notes, setNotes] = useState<string[]>([]);

  useEffect(() => {
    let live = true;
    void call(() =>
      api.POST("/api/v1/objects/{objectApiName}/records/query", {
        params: { path: { objectApiName: object } },
        body: { filter: { op: "EQ", field: link, values: [recordId] }, fields: [...names, orderField], limit: MOST },
      }),
    ).then((outcome) => {
      if (!live) {
        return;
      }
      if (outcome.ok) {
        const found = outcome.data.data.map((entry) => entry.record);
        setRows(found.sort((a, b) => placeOf(a, orderField) - placeOf(b, orderField)));
      } else {
        setRows([]);
        setFailure(outcome.failure.message);
      }
    });
    void call(() =>
      api.GET("/api/v1/objects/{objectApiName}/records/{id}/lists/{rows}", {
        params: { path: { objectApiName, id: recordId, rows: object } },
      }),
    ).then((outcome) => {
      if (live && outcome.ok) {
        setOffered(outcome.data.data);
      }
    });
    return () => {
      live = false;
    };
  }, [objectApiName, recordId, object, link, names, orderField, refresh]);

  const { labels, links } = useLookupLabels(object, columns ?? [], rows ?? []);

  function changed() {
    setEditing(undefined);
    setRemoving(undefined);
    setRefresh((now) => now + 1);
  }

  async function remove(id: string) {
    setBusy(true);
    setFailure(undefined);
    const outcome = await call(() =>
      api.DELETE("/api/v1/objects/{objectApiName}/records/{id}", { params: { path: { objectApiName: object, id } } }),
    );
    setBusy(false);
    if (!outcome.ok) {
      setFailure(outcome.failure.message);
    }
    changed();
  }

  /** Swaps a row with its neighbour and writes the places of the rows that changed. */
  async function move(index: number, by: -1 | 1) {
    const order = [...(rows ?? [])];
    const other = index + by;
    if (other < 0 || other >= order.length) {
      return;
    }
    order.splice(other, 0, ...order.splice(index, 1));
    setBusy(true);
    setFailure(undefined);
    for (const [at, row] of order.entries()) {
      const place = (at + 1) * 10;
      if (placeOf(row, orderField) === place) {
        continue;
      }
      const outcome = await call(() =>
        api.PATCH("/api/v1/objects/{objectApiName}/records/{id}", {
          params: { path: { objectApiName: object, id: row.id } },
          body: { version: row.version, fields: { [orderField]: place }, clear: [] },
          bodySerializer: stringifyBody,
          headers: JSON_HEADERS,
        }),
      );
      if (!outcome.ok) {
        setFailure(outcome.failure.message);
        break;
      }
    }
    setBusy(false);
    changed();
  }

  async function press(key: string) {
    setBusy(true);
    setFailure(undefined);
    setNotes([]);
    const outcome = await call(() =>
      api.POST("/api/v1/objects/{objectApiName}/records/{id}/lists/{rows}/actions/{key}", {
        params: { path: { objectApiName, id: recordId, rows: object, key } },
      }),
    );
    setBusy(false);
    if (outcome.ok) {
      const result = outcome.data.data;
      setNotes([`${result.added} added.`, ...result.notes]);
    } else {
      setFailure(outcome.failure.message);
    }
    changed();
  }

  const warnings = offered?.warnings ?? [];
  return (
    <div className="stack" data-testid={`rows-${object}`}>
      <p className="hint">{block.rows?.words}</p>
      <div className="filters-actions">
        {block.rows?.mayAdd ? (
          <button type="button" className="button" onClick={() => setEditing("")} disabled={busy}>
            Add
          </button>
        ) : null}
        {offered?.actions.map((action) => (
          <button key={action.key} type="button" className="button button-secondary" onClick={() => void press(action.key)} disabled={busy}>
            {action.label}
          </button>
        ))}
      </div>
      {failure ? (
        <p className="form-message" role="alert">
          {failure}
        </p>
      ) : null}
      {notes.length > 0 ? (
        <ul className="hint" role="status">
          {notes.map((note) => (
            <li key={note}>{note}</li>
          ))}
        </ul>
      ) : null}
      {warnings.length > 0 ? (
        <ul className="form-message" aria-label="Warnings">
          {warnings.map((warning) => (
            <li key={warning}>{warning}</li>
          ))}
        </ul>
      ) : null}
      {!rows || !columns ? (
        <p role="status" className="hint">
          Loading…
        </p>
      ) : rows.length === 0 ? (
        <p className="hint">Nothing in the list yet.</p>
      ) : (
        <table className="table">
          <thead>
            <tr>
              {columns.map((column) => (
                <th key={column.apiName}>{column.label}</th>
              ))}
              <th>
                <span className="visually-hidden">Changes</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {rows.map((row, index) => (
              <tr key={row.id}>
                {columns.map((column, at) => (
                  <td key={column.apiName}>
                    {at === 0 ? (
                      <Link href={recordHref(object, row.id)}>
                        <FieldReadValue field={column} value={row.fields[column.apiName]} labels={labels[column.apiName]} />
                        {row.fields[column.apiName] ? null : "Open"}
                      </Link>
                    ) : (
                      <FieldReadValue
                        field={column}
                        value={row.fields[column.apiName]}
                        labels={labels[column.apiName]}
                        links={links}
                        recordHref={recordHref}
                      />
                    )}
                  </td>
                ))}
                <td>
                  {removing === row.id ? (
                    <span className="inline-confirm" role="group" aria-label="Confirm remove">
                      Remove this row?
                      <button type="button" className="link-button" onClick={() => void remove(row.id)} disabled={busy}>
                        Yes, remove
                      </button>
                      <button type="button" className="link-button" onClick={() => setRemoving(undefined)}>
                        Keep it
                      </button>
                    </span>
                  ) : (
                    <span className="inline-confirm">
                      <button type="button" className="link-button" onClick={() => setEditing(row.id)} aria-label={`Change row ${index + 1}`}>
                        Change
                      </button>
                      <button type="button" className="link-button" onClick={() => void move(index, -1)} disabled={busy || index === 0} aria-label={`Move row ${index + 1} up`}>
                        ↑
                      </button>
                      <button type="button" className="link-button" onClick={() => void move(index, 1)} disabled={busy || index === rows.length - 1} aria-label={`Move row ${index + 1} down`}>
                        ↓
                      </button>
                      <button type="button" className="link-button" onClick={() => setRemoving(row.id)} aria-label={`Remove row ${index + 1}`}>
                        Remove
                      </button>
                    </span>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {editing !== undefined ? (
        <RowPopup
          object={object}
          link={link}
          parentId={recordId}
          rowId={editing || undefined}
          title={editing ? "Change the row" : "Add a row"}
          onClose={() => setEditing(undefined)}
          onSaved={changed}
        />
      ) : null}
    </div>
  );
}

/** The ordinary form of a row, in a popup, with the record above already chosen. */
function RowPopup({ object, link, parentId, rowId, title, onClose, onSaved }: {
  object: string;
  link: string;
  parentId: string;
  rowId?: string;
  title: string;
  onClose: () => void;
  onSaved: () => void;
}) {
  const [recordType, setRecordType] = useState<string | undefined>();
  const { state } = useObjectForm(object, recordType, rowId);
  const record = useRecord(object, rowId);
  const form = state.status === "ready" ? state.form : state.status === "loading" ? state.previous : undefined;
  const ready = form && (!rowId || record.status === "ready");
  const starting = useMemo(() => (rowId ? undefined : { [link]: parentId }), [rowId, link, parentId]);
  return (
    <Modal title={title} onClose={onClose} wide>
      {state.status === "failed" ? (
        <p className="form-message" role="alert">
          {state.message}
        </p>
      ) : ready ? (
        <RecordForm
          objectApiName={object}
          form={form}
          record={rowId && record.status === "ready" ? record.record : undefined}
          starting={starting}
          hide={[link]}
          onRecordTypeChange={setRecordType}
          onSaved={onSaved}
          onCancel={onClose}
        />
      ) : (
        <p role="status" className="hint">
          Loading…
        </p>
      )}
    </Modal>
  );
}
