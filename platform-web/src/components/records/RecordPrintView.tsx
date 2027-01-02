"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { api } from "@/lib/api/client";
import type { components } from "@/lib/api/generated/schema";
import { personText } from "@/lib/approvals/words";
import { call } from "@/lib/records/call";
import { formatInstant, recordValue } from "@/lib/records/fieldValue";
import { useLookupLabels } from "@/lib/records/hooks";
import type { FormField, ObjectForm, RecordPageBlock, RecordView } from "@/lib/records/types";
import { FieldReadValue } from "./FieldRegistry";
import { useColumns } from "./RecordPageRelatedList";

const MOST = 200;

/**
 * The record in one page for reading and printing (AP2, ADR-0333): every field the person's form shows, in its blocks,
 * with a dash where nothing is written, and the rows kept on the record; then, when there are any, who submitted and
 * approved it, in place of signatures, and its files (AP5). It draws what the API already answered for this member, so
 * a field they may not read is not here.
 */
export function RecordPrintView({ title, objectApiName, form, record, blocks, onClose }: {
  title: string;
  objectApiName: string;
  form: ObjectForm;
  record: RecordView;
  blocks: readonly RecordPageBlock[];
  onClose: () => void;
}) {
  const print = useRef<HTMLButtonElement>(null);
  useEffect(() => {
    const before = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    document.body.classList.add("sheet-printing");
    print.current?.focus();
    const key = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        onClose();
      }
    };
    window.addEventListener("keydown", key);
    return () => {
      window.removeEventListener("keydown", key);
      document.body.classList.remove("sheet-printing");
      before?.focus();
    };
  }, [onClose]);

  const byName = useMemo(() => new Map(form.fields.map((field) => [field.apiName, field])), [form.fields]);
  const source = useMemo(() => [record], [record]);
  const { labels } = useLookupLabels(objectApiName, form.fields, source);
  const lists = blocks.filter((block) => block.kind === "RELATED_LIST" && block.rows);

  return createPortal(
    <div className="sheet-print-root" role="dialog" aria-modal="true" aria-label={`View of ${title}`} data-testid="record-print-view">
      <div className="sheet-print-bar">
        <button type="button" className="button" ref={print} onClick={() => window.print()}>
          Print
        </button>
        <button type="button" className="button button-secondary" onClick={onClose}>
          Back
        </button>
      </div>
      <div className="record-print">
        <h1>{title}</h1>
        {form.layout.sections.map((section, index) => (
          <section key={`${section.label}-${index}`}>
            <h2>{section.label}</h2>
            <dl className={section.columns === 1 ? "record-print-fields record-print-one" : "record-print-fields"}>
              {section.fields
                .map((name) => byName.get(name))
                .filter((field): field is FormField => field !== undefined)
                .map((field) => (
                  <div key={field.apiName}>
                    <dt>{field.label}</dt>
                    <dd>
                      <Value field={field} value={recordValue(record, field.apiName)} labels={labels[field.apiName]} />
                    </dd>
                  </div>
                ))}
            </dl>
          </section>
        ))}
        {lists.map((block) => (
          <PrintedRows key={`${block.object}-${block.field}`} block={block} recordId={record.id} />
        ))}
        <PrintedApproval objectApiName={objectApiName} recordId={record.id} />
        <PrintedFiles objectApiName={objectApiName} recordId={record.id} />
      </div>
    </div>,
    document.body,
  );
}

function Value({ field, value, labels }: { field: FormField; value: unknown; labels?: Record<string, string> }) {
  if (value === undefined || value === null || value === "") {
    return <>—</>;
  }
  return <FieldReadValue field={field} value={value} labels={labels} />;
}

/** Who submitted the latest request and who approved it, with the days: the signatures of a paper form. */
function PrintedApproval({ objectApiName, recordId }: { objectApiName: string; recordId: string }) {
  const [current, setCurrent] = useState<components["schemas"]["ApprovalInstanceView"] | undefined>();
  useEffect(() => {
    let live = true;
    void call(() =>
      api.GET("/api/v1/objects/{objectApiName}/records/{id}/approval", { params: { path: { objectApiName, id: recordId } } }),
    ).then((outcome) => {
      if (live && outcome.ok) {
        setCurrent(outcome.data.data.current);
      }
    });
    return () => {
      live = false;
    };
  }, [objectApiName, recordId]);
  if (!current) {
    return null;
  }
  const approved = current.steps.flatMap((step) =>
    step.assignments.filter((task) => task.status === "APPROVED").map((task) => ({ step: step.label, task })),
  );
  return (
    <section>
      <h2>Submitted and approved</h2>
      <dl className="record-print-fields">
        <div>
          <dt>Submitted by</dt>
          <dd>
            {personText(current.summary.submittedBy)}, {formatInstant(current.summary.startedAt)}
          </dd>
        </div>
        {approved.map(({ step, task }) => (
          <div key={task.id}>
            <dt>Approved by ({step})</dt>
            <dd>
              {personText(task.assignee)}
              {task.decidedAt ? `, ${formatInstant(task.decidedAt)}` : ""}
            </dd>
          </div>
        ))}
      </dl>
    </section>
  );
}

function PrintedFiles({ objectApiName, recordId }: { objectApiName: string; recordId: string }) {
  const [names, setNames] = useState<{ id: string; name: string }[]>([]);
  useEffect(() => {
    let live = true;
    void call(() =>
      api.GET("/api/v1/objects/{objectApiName}/records/{id}/files", { params: { path: { objectApiName, id: recordId } } }),
    ).then((outcome) => {
      if (live && outcome.ok) {
        setNames(outcome.data.data);
      }
    });
    return () => {
      live = false;
    };
  }, [objectApiName, recordId]);
  if (names.length === 0) {
    return null;
  }
  return (
    <section>
      <h2>Files</h2>
      <ul>
        {names.map((file) => (
          <li key={file.id}>{file.name}</li>
        ))}
      </ul>
    </section>
  );
}

function PrintedRows({ block, recordId }: { block: RecordPageBlock; recordId: string }) {
  const object = block.object ?? "";
  const link = block.field ?? "";
  const orderField = block.rows?.orderField ?? "";
  const names = useMemo(() => block.columns ?? [], [block.columns]);
  const columns = useColumns(object, names);
  const [rows, setRows] = useState<RecordView[] | undefined>();

  useEffect(() => {
    let live = true;
    void call(() =>
      api.POST("/api/v1/objects/{objectApiName}/records/query", {
        params: { path: { objectApiName: object } },
        body: { filter: { op: "EQ", field: link, values: [recordId] }, fields: [...names, orderField], limit: MOST },
      }),
    ).then((outcome) => {
      if (live && outcome.ok) {
        setRows(
          outcome.data.data
            .map((entry) => entry.record)
            .sort((a, b) => Number(a.fields[orderField] ?? 0) - Number(b.fields[orderField] ?? 0)),
        );
      }
    });
    return () => {
      live = false;
    };
  }, [object, link, recordId, names, orderField]);

  const { labels } = useLookupLabels(object, columns ?? [], rows ?? []);
  return (
    <section>
      <h2>{block.label}</h2>
      {!rows || !columns ? (
        <p>Loading…</p>
      ) : rows.length === 0 ? (
        <p>—</p>
      ) : (
        <table className="table">
          <thead>
            <tr>
              {columns.map((column) => (
                <th key={column.apiName}>{column.label}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {rows.map((row) => (
              <tr key={row.id}>
                {columns.map((column) => (
                  <td key={column.apiName}>
                    <Value field={column} value={row.fields[column.apiName]} labels={labels[column.apiName]} />
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  );
}
