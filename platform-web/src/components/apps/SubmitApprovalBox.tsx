"use client";

import { useEffect, useRef, useState } from "react";
import { headingOf, useRecord } from "@/components/records/RecordFormPage";
import { useRecordApproval } from "@/components/records/ApprovalPanel";
import { Modal } from "@/components/ui/Modal";
import { useObjectForm } from "@/lib/records/hooks";
import { reasonText } from "@/lib/approvals/words";
import type { ApprovalOutcome } from "@/lib/customPage/protocol.ts";

/** How the box ended, in the shape the host channel sends back to the page. */
export interface BoxResult {
  outcome: ApprovalOutcome;
  /** The API's words, or the host's own; never anything the page wrote. */
  message?: string;
}

const NOTHING = () => undefined;

/**
 * The box a custom page can ask the platform to open: "Submit this record for approval?" (CP1, Slice A). The page only
 * names a record. This box reads the record's title and the process itself, as the signed-in person, and shows nothing the
 * page wrote. The submit is the ordinary one ({@link useRecordApproval}: its process choice, note, refusals): there is no
 * second approval logic here and no rule in the browser, the API decides every time.
 *
 * <p>It is not a trap: Escape and the cross close it as "cancelled"; the first thing to hold the focus is never the Submit
 * button; and the host closes it (unmounts it) when the page goes away.
 */
export function SubmitApprovalBox({
  object,
  record,
  onResult,
  onChanged,
}: {
  object: string;
  record: string;
  onResult: (result: BoxResult) => void;
  /** The approval state of the record changed (it was submitted): the page around the box reads it again. */
  onChanged?: () => void;
}) {
  const approval = useRecordApproval({
    objectApiName: object,
    recordId: record,
    refresh: 0,
    onState: NOTHING,
    onChanged: onChanged ?? NOTHING,
  });
  const form = useObjectForm(object).state;
  const read = useRecord(object, record);
  const [sending, setSending] = useState(false);
  const answered = useRef(false);

  function finish(result: BoxResult) {
    if (!answered.current) {
      answered.current = true;
      onResult(result);
    }
  }

  const { panel, failure, process, setProcess, comment, setComment } = approval;
  const gone = read.status === "failed" ? read.message : undefined;
  const refusal =
    gone ??
    (panel && (!panel.available || !panel.actions.canSubmit)
      ? panel.notSubmittableReason
        ? reasonText(panel.notSubmittableReason)
        : "This record cannot be submitted for approval."
      : undefined) ??
    (!panel && failure ? failure : undefined);
  const ready = !refusal && panel !== undefined && read.status === "ready" && form.status === "ready";
  const title = ready && read.status === "ready" && form.status === "ready" ? headingOf(form.form, read.record) : "";
  const label = panel?.processes.find((one) => one.apiName === process)?.label ?? panel?.processes[0]?.label ?? "";

  async function send() {
    setSending(true);
    const result = await approval.submit();
    setSending(false);
    finish(result.ok ? { outcome: "submitted" } : { outcome: "refused", message: result.message });
  }

  // Only one thing ends the box: the first answer. A page that went away unmounts it without any answer.
  useEffect(() => {
    answered.current = false;
  }, [object, record]);

  return (
    <Modal
      title="Submit this record for approval?"
      onClose={() => finish(refusal ? { outcome: "refused", message: refusal } : { outcome: "cancelled" })}
      testId="submit-approval-box"
    >
      {refusal ? (
        <div className="stack">
          <p role="alert" data-testid="submit-approval-refusal">
            {refusal}
          </p>
          <div className="filters-actions">
            <button type="button" className="button button-secondary" onClick={() => finish({ outcome: "refused", message: refusal })}>
              OK
            </button>
          </div>
        </div>
      ) : !ready ? (
        <div className="stack">
          <p role="status">Loading…</p>
          <div className="filters-actions">
            <button type="button" className="link-button" onClick={() => finish({ outcome: "cancelled" })}>
              Cancel
            </button>
          </div>
        </div>
      ) : (
        <form
          className="stack"
          onSubmit={(event) => {
            event.preventDefault();
            void send();
          }}
        >
          <p data-testid="submit-approval-record">
            <strong>{title}</strong>
          </p>
          <p>
            The record is locked from this moment until the approval ends: nobody can change or remove it, you included.
            The people the process names are asked in turn.
          </p>
          {panel && panel.processes.length > 1 ? (
            <div className="field">
              <label htmlFor="submit-approval-process">Process</label>
              <select id="submit-approval-process" value={process} onChange={(event) => setProcess(event.target.value)}>
                {panel.processes.map((one) => (
                  <option key={one.apiName} value={one.apiName}>
                    {one.label}
                  </option>
                ))}
              </select>
            </div>
          ) : (
            <p data-testid="submit-approval-process">{label}</p>
          )}
          <div className="field">
            <label htmlFor="submit-approval-comment">Note to the people asked (optional)</label>
            <textarea id="submit-approval-comment" rows={3} maxLength={2000} value={comment} onChange={(event) => setComment(event.target.value)} />
          </div>
          <div className="filters-actions">
            <button type="button" className="link-button" disabled={sending} onClick={() => finish({ outcome: "cancelled" })}>
              Cancel
            </button>
            <button type="submit" className="button" disabled={sending}>
              Submit and lock the record
            </button>
          </div>
        </form>
      )}
    </Modal>
  );
}
