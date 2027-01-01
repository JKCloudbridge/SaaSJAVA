"use client";

import { useState } from "react";
import { Modal } from "@/components/ui/Modal";
import { api } from "@/lib/api/client";
import type { components } from "@/lib/api/generated/schema";
import { call } from "@/lib/records/call";

type Button = components["schemas"]["RecordButtonView"];

const REASON_MAX = 255;

/**
 * The buttons a module puts on a record (ADR-0334), such as Schedule. The server says which are offered and what each
 * asks; this asks the question, sends the press and shows the server's words.
 */
export function RecordModuleButtons({
  objectApiName,
  recordId,
  buttons,
  disabled = false,
  onDone,
}: {
  objectApiName: string;
  recordId: string;
  buttons: readonly Button[];
  disabled?: boolean;
  /** Called with what the person should know once a button did its work. */
  onDone: (notes: string[]) => void;
}) {
  const [asking, setAsking] = useState<Button | undefined>();
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | undefined>();

  function open(button: Button) {
    setAsking(button);
    setReason("");
    setProblem(undefined);
  }

  async function press(button: Button) {
    setBusy(true);
    setProblem(undefined);
    const outcome = await call(() =>
      api.POST("/api/v1/objects/{objectApiName}/records/{id}/buttons/{key}", {
        params: { path: { objectApiName, id: recordId, key: button.key } },
        body: button.reasonLabel ? { reason } : {},
      }),
    );
    setBusy(false);
    if (!outcome.ok) {
      setProblem(outcome.failure.message);
      return;
    }
    setAsking(undefined);
    onDone(outcome.data.data.notes);
  }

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
            <div className="form-actions">
              <button type="submit" className="button" disabled={busy || (Boolean(asking.reasonLabel) && reason.trim() === "")}>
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
