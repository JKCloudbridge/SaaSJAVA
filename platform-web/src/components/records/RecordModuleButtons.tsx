"use client";

import { useState } from "react";
import { Modal } from "@/components/ui/Modal";
import { api } from "@/lib/api/client";
import type { components } from "@/lib/api/generated/schema";
import { call } from "@/lib/records/call";
import { recordValue } from "@/lib/records/fieldValue";
import type { FormField, RecordView } from "@/lib/records/types";
import { LookupPicker } from "./LookupPicker";

type Button = components["schemas"]["RecordButtonView"];

const REASON_MAX = 255;

/** The first cell of a form of the record that a refusal names, as `form.<tab>.<place>`. */
function formCell(fields: Record<string, unknown> | undefined): { tab: string; cell: string } | undefined {
  for (const key of Object.keys(fields ?? {})) {
    const named = /^form\.([A-Za-z0-9_-]+)\.(cells\..+)$/.exec(key);
    if (named?.[1] && named[2]) {
      return { tab: named[1], cell: named[2] };
    }
  }
  return undefined;
}

/**
 * The buttons a module puts on a record (ADR-0334), such as Schedule. The server says which are offered and what each
 * asks, a reason or a new value of a field (ADR-0337); this asks the question, sends the press and shows the server's
 * words.
 */
export function RecordModuleButtons({
  objectApiName,
  record,
  fields,
  buttons,
  disabled = false,
  onDone,
}: {
  objectApiName: string;
  record: RecordView;
  /** The fields of the record as the person's form describes them, for a button that asks for a value. */
  fields: readonly FormField[];
  buttons: readonly Button[];
  disabled?: boolean;
  /** Called with what the person should know once a button did its work. */
  onDone: (notes: string[]) => void;
}) {
  const [asking, setAsking] = useState<Button | undefined>();
  const [reason, setReason] = useState("");
  const [value, setValue] = useState("");
  const [chosen, setChosen] = useState("");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | undefined>();
  // A form of the record a refusal names a cell of: the link leads to it (AP6).
  const [lead, setLead] = useState<{ tab: string; cell: string } | undefined>();

  function open(button: Button) {
    setAsking(button);
    setReason("");
    setValue("");
    setChosen("");
    setProblem(undefined);
    setLead(undefined);
  }

  async function press(button: Button) {
    setBusy(true);
    setProblem(undefined);
    const outcome = await call(() =>
      api.POST("/api/v1/objects/{objectApiName}/records/{id}/buttons/{key}", {
        params: { path: { objectApiName, id: record.id, key: button.key } },
        body: { reason: button.reasonLabel ? reason : undefined, value: button.askField ? value : undefined },
      }),
    );
    setBusy(false);
    if (!outcome.ok) {
      setProblem(outcome.failure.message);
      setLead(formCell(outcome.failure.fields));
      return;
    }
    setAsking(undefined);
    onDone(outcome.data.data.notes);
  }

  const asked = fields.find((field) => field.apiName === asking?.askField);
  // The people of the record above are offered first (ADR-0330).
  const master = fields.find((field) => field.type === "MASTER_DETAIL");
  const above = master ? String(recordValue(record, master.apiName) ?? "") : "";
  const missing = (Boolean(asking?.reasonLabel) && reason.trim() === "") || (Boolean(asking?.askField) && value === "");

  return (
    <>
      {buttons.map((button) => (
        <button
          key={button.key}
          type="button"
          className="button button-secondary"
          disabled={disabled}
          onClick={() => open(button)}
          data-testid={`page-button-${button.key}`}
        >
          {button.label}
        </button>
      ))}
      {asking ? (
        <Modal title={asking.label} onClose={() => setAsking(undefined)}>
          <form
            className="form"
            onSubmit={(event) => {
              event.preventDefault();
              void press(asking);
            }}
          >
            <p>{asking.confirm}</p>
            {asked?.type === "DATE" ? (
              <label className="field">
                New {asked.label.toLowerCase()}
                <input type="date" value={value} required onChange={(event) => setValue(event.target.value)} />
              </label>
            ) : null}
            {asked?.type === "LOOKUP" ? (
              <div className="field">
                <label htmlFor="button-value">New {asked.label.toLowerCase()}</label>
                <LookupPicker
                  objectApiName={objectApiName}
                  field={asked}
                  id="button-value"
                  master={above}
                  value={value}
                  label={chosen}
                  onChange={(next, name) => {
                    setValue(next);
                    setChosen(name);
                  }}
                />
              </div>
            ) : null}
            {asking.reasonLabel ? (
              <label className="field">
                {asking.reasonLabel}
                <textarea value={reason} maxLength={REASON_MAX} required rows={3} onChange={(event) => setReason(event.target.value)} />
              </label>
            ) : null}
            {problem ? (
              <p className="form-message" role="alert">
                {problem}
              </p>
            ) : null}
            {lead ? (
              <p>
                <a href={`?tab=${lead.tab}&cell=${encodeURIComponent(lead.cell)}`}>Show the empty cell</a>
              </p>
            ) : null}
            <div className="form-actions">
              <button type="submit" className="button" disabled={busy || missing}>
                Yes, {asking.label.toLowerCase()}
              </button>
              <button type="button" className="button button-secondary" onClick={() => setAsking(undefined)}>
                Not now
              </button>
            </div>
          </form>
        </Modal>
      ) : null}
    </>
  );
}
