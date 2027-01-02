"use client";

import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { api } from "@/lib/api/client";
import { call, type Outcome } from "@/lib/records/call";
import { formatValue, recordValue } from "@/lib/records/fieldValue";
import { useObjectForm } from "@/lib/records/hooks";
import type { ObjectForm, RecordView } from "@/lib/records/types";
import { NewChoices, type NewStart } from "./NewChoices";
import { RecordForm } from "./RecordForm";

/** What reading the record to edit came to. */
export type RecordState =
  | { status: "loading" }
  | { status: "ready"; record: RecordView }
  | { status: "failed"; message: string };

/** Reads one record by identifier, again whenever the object or the identifier changes. Shared with {@link RecordPageView}. */
export function useRecord(objectApiName: string, recordId: string | undefined, refresh = 0): RecordState {
  const key = `${objectApiName}|${recordId ?? ""}`;
  const [loaded, setLoaded] = useState<{ key: string; outcome: Outcome<{ data: RecordView }> } | null>(null);

  useEffect(() => {
    if (!recordId) {
      return;
    }
    let live = true;
    void call(() =>
      api.GET("/api/v1/objects/{objectApiName}/records/{id}", { params: { path: { objectApiName, id: recordId } } }),
    ).then((outcome) => {
      if (live) {
        setLoaded({ key, outcome });
      }
    });
    return () => {
      live = false;
    };
  }, [key, objectApiName, recordId, refresh]);

  if (!recordId) {
    return { status: "failed", message: "" };
  }
  if (!loaded || loaded.key !== key) {
    return { status: "loading" };
  }
  return loaded.outcome.ok
    ? { status: "ready", record: loaded.outcome.data.data }
    : { status: "failed", message: loaded.outcome.failure.message };
}

/** A record's heading: the value of the field that names it, else the object's label. Shared with {@link RecordPageView}. */
export function headingOf(form: ObjectForm, record: RecordView): string {
  const title = form.fields.find((field) => field.apiName === form.titleField);
  const text = title ? formatValue(title, recordValue(record, title.apiName)) : "";
  return text !== "" ? text : form.label;
}

/**
 * The screen of one record: the create form (no record) or the edit form of any object (Sprint 19, ADR-0129). It reads
 * what the member may see and do from the API (`ObjectForm`, and the record when there is one), hands both to
 * {@link RecordForm}, and goes back to the list when the work is done. An object, a record or a page that the API does
 * not give the member is shown as "not available" in the same words, whether it never existed or is out of reach.
 *
 * @param listHref the list of the object, where Cancel, a saved record and a deleted record lead
 * @param recordHref where a linked record is, by object and identifier
 * @param cloneFromId a record to start the new one from (Sprint 20, "Clone"); the copy is an ordinary new record
 * @param savedHref where a record just created opens (Sprint 20); without it the list does
 * @param dialog the form is inside a popup that gives the title: no heading, and what a save or a cancel leads to is the
 *   popup's own (UI3), not an address
 */
export function RecordFormPage({
  objectApiName,
  recordId,
  listHref,
  recordHref,
  cloneFromId,
  savedHref,
  dialog,
  starting,
}: {
  objectApiName: string;
  recordId?: string;
  listHref: string;
  recordHref: (objectApiName: string, id: string) => string;
  cloneFromId?: string;
  savedHref?: (id: string) => string;
  dialog?: { onSaved: (id: string) => void; onCancel: () => void };
  /** What a new record starts with, when another record offered it (ADR-0337). */
  starting?: Readonly<Record<string, string>>;
}) {
  const router = useRouter();
  const [recordType, setRecordType] = useState<string | undefined>();
  const [start, setStart] = useState<NewStart | undefined>();
  const original = useRecord(objectApiName, cloneFromId);
  // A copy starts in the record type of its original, unless the person picks another.
  const copyType = original.status === "ready" ? (original.record.recordType ?? undefined) : undefined;
  const { state } = useObjectForm(objectApiName, recordType ?? start?.recordType ?? copyType, recordId, undefined, original.status !== "loading" || !cloneFromId);
  const record = useRecord(objectApiName, recordId);
  const form = state.status === "ready" ? state.form : state.status === "loading" ? state.previous : undefined;
  const editing = recordId !== undefined;

  if (state.status === "failed" || (editing && record.status === "failed")) {
    return (
      <div className="empty-state" role="status" data-testid="record-unavailable">
        <p>
          <strong>This page is not available.</strong>
        </p>
        <p>It may have been removed, or it may not be part of your access.</p>
      </div>
    );
  }
  if (!form || (editing && record.status !== "ready") || (cloneFromId && original.status === "loading")) {
    return (
      <div className="custom-page-loading" role="status" aria-live="polite" data-testid="record-loading">
        <span className="skeleton-line" />
        <span className="skeleton-line skeleton-short" />
        <span className="visually-hidden">Loading</span>
      </div>
    );
  }
  const loadedRecord = editing && record.status === "ready" ? record.record : undefined;
  const template = !editing && original.status === "ready" ? original.record : undefined;
  if (!editing && !form.actions.create) {
    return (
      <div className="empty-state" role="status" data-testid="record-not-allowed">
        <p>
          <strong>You cannot create {form.pluralLabel.toLowerCase()}.</strong>
        </p>
      </div>
    );
  }

  // An object may ask what kind of record it is before it shows the form; a copy keeps what its original has.
  if (!editing && !cloneFromId && !start && form.newBoxField) {
    return (
      <NewChoices
        objectApiName={objectApiName}
        form={form}
        onStart={setStart}
        onCancel={() => (dialog ? dialog.onCancel() : router.push(listHref))}
      />
    );
  }

  return (
    <div className="stack">
      {dialog ? null : (
        <h1 className="entry-title">
          {loadedRecord
            ? headingOf(form, loadedRecord)
            : `New ${form.label.toLowerCase()}${template ? " (a copy)" : ""}`}
        </h1>
      )}
      <RecordForm
        key={recordId ?? "new"}
        objectApiName={objectApiName}
        form={form}
        record={loadedRecord}
        template={template}
        starting={start?.values ?? starting}
        recordHref={recordHref}
        onRecordTypeChange={setRecordType}
        onSaved={(saved) =>
          dialog ? dialog.onSaved(saved.id) : router.push(!editing && savedHref ? savedHref(saved.id) : listHref)
        }
        onCancel={() => (dialog ? dialog.onCancel() : router.push(listHref))}
        onDeleted={editing ? () => router.push(listHref) : undefined}
      />
    </div>
  );
}
