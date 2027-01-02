"use client";

import { ActionNotice } from "@/components/ui/ActionNotice";

import { useCallback, useEffect, useState, type ReactNode } from "react";
import {
  ApprovalActionForm,
  type ApprovalActionKind,
  type BeforeDecision,
  type RecordChanges,
} from "@/components/approvals/ApprovalActionForm";
import { ActionMenu, type ActionMenuItem } from "@/components/ui/ActionMenu";
import { Modal } from "@/components/ui/Modal";
import { api } from "@/lib/api/client";
import type { components } from "@/lib/api/generated/schema";
import { historyText, personText, reasonText } from "@/lib/approvals/words";
import { humanize } from "@/lib/builder/approvalModel";
import { call } from "@/lib/records/call";
import { log } from "@/lib/log";

type PanelView = components["schemas"]["RecordApprovalView"];
type InstanceView = components["schemas"]["ApprovalInstanceView"];

/** What the record page needs to know about the approval to decide what to draw around it. */
export interface ApprovalState {
  /** The record is locked by a pending request. */
  locked: boolean;
  /** The member may change a locked record anyway (the server's `canCancel` is the ability to override). */
  mayOverride: boolean;
  /** The member holds an open task they may approve now (the server's `canApprove`; FA4 uses it to say what an approval gives). */
  mayApprove: boolean;
  /** What the waiting step lets this member do to the locked record (`yourStep`, ADR-0335); absent when nothing. */
  openFields?: readonly { field: string; requiredToApprove?: boolean }[];
  mayAddFiles?: boolean;
}

export type ApprovalActing = ApprovalActionKind | "submit" | undefined;

/**
 * Everything the approval of one record needs: what the server says (`panel`), the action being filled in, and the calls.
 * The record page draws it as a card ({@link ApprovalPanel}); the template page draws the buttons in its header and the
 * steps in its Details tab ({@link ApprovalHeaderActions}, {@link ApprovalDialogs}, {@link ApprovalCard}), all from one
 * reading of the API. It decides nothing: every button's call is judged again by the API.
 */
export function useRecordApproval({
  objectApiName,
  recordId,
  refresh,
  onState,
  onChanged,
  onDecided,
  labels,
  beforeDecision,
  recordChanges,
}: {
  objectApiName: string;
  recordId: string;
  /** Changes when the page wants the approval read again (for example after the record was saved). */
  refresh: number;
  onState: (state: ApprovalState) => void;
  /** An action may have changed the record (an outcome update) or its lock: read them again. */
  onChanged: () => void;
  /** Told which decision was just made, after `onChanged` (the template page opens Publish after an approval). */
  onDecided?: (kind: ApprovalActionKind) => void;
  /** Other words for approving and rejecting (Accept and Decline for a change request). */
  labels?: Partial<Record<ApprovalActionKind, string>>;
  /**
   * What the page does before it sends an approval, a rejection or a withdrawal (the fill-in page saves the cells typed
   * and not yet saved, SH5.1). A page that has nothing to save passes nothing.
   */
  beforeDecision?: BeforeDecision;
  /** The typed changes of the open fields, sent with an approval or a rejection (ADR-0335). */
  recordChanges?: () => RecordChanges | undefined;
}) {
  const [panel, setPanel] = useState<PanelView | undefined>();
  const [failure, setFailure] = useState<string | undefined>();
  const [notice, setNotice] = useState<string | undefined>();
  const [noticeKey, setNoticeKey] = useState(0);
  const [acting, setActing] = useState<ApprovalActing>();
  const [process, setProcess] = useState("");
  const [comment, setComment] = useState("");
  const [busy, setBusy] = useState(false);

  const load = useCallback(async () => {
    const outcome = await call(() =>
      api.GET("/api/v1/objects/{objectApiName}/records/{id}/approval", {
        params: { path: { objectApiName, id: recordId } },
      }),
    );
    if (!outcome.ok) {
      setFailure(outcome.failure.message);
      return;
    }
    setFailure(undefined);
    setPanel(outcome.data.data);
    const step = outcome.data.data.yourStep;
    onState({
      locked: outcome.data.data.locked,
      mayOverride: outcome.data.data.actions.canCancel,
      mayApprove: outcome.data.data.actions.canApprove,
      // Only when the step opens something to this member.
      ...(step ? { openFields: step.openFields, mayAddFiles: step.mayAddFiles } : {}),
    });
    // Diagnostic (F12 console): which processes the server offers for this record. Names and identifiers only.
    log("info", "approval panel read", {
      objectApiName,
      recordId,
      offeredProcesses: outcome.data.data.processes.map((one) => one.apiName).join(","),
    });
    // Keep a choice only while the server still offers it for THIS record. A choice left over from another record (the
    // page is reused when a fill-in is followed by its Action plan) would be sent by name and refused by the engine.
    setProcess((chosen) => {
      const offered = outcome.data.data.processes.map((one) => one.apiName);
      return offered.includes(chosen) ? chosen : (offered[0] ?? "");
    });
  }, [objectApiName, recordId, onState]);

  useEffect(() => {
    void Promise.resolve().then(load);
  }, [load, refresh]);

  /** Sends the ordinary submit. Says whether it worked, with the API's words when it did not (the page's box uses them). */
  async function submit(): Promise<{ ok: true } | { ok: false; message: string }> {
    setBusy(true);
    setFailure(undefined);
    // Diagnostic (F12 console): the process name this click sends. A name that is not in "offeredProcesses" is the cause of
    // "does not meet the entry criteria".
    log("info", "approval submit sent", {
      objectApiName,
      recordId,
      processSent: process === "" ? "(none: the server chooses)" : process,
      offeredProcesses: panel?.processes.map((one) => one.apiName).join(",") ?? "(panel not read)",
    });
    const outcome = await call(() =>
      api.POST("/api/v1/objects/{objectApiName}/records/{id}/approval", {
        params: { path: { objectApiName, id: recordId } },
        body: { process: process === "" ? undefined : process, comment: comment.trim() === "" ? undefined : comment.trim() },
      }),
    );
    setBusy(false);
    if (outcome.ok) {
      setActing(undefined);
      setComment("");
      setNotice("The record was submitted for approval and is locked until the request ends.");
      setNoticeKey((value) => value + 1);
      await load();
      onChanged();
      return { ok: true };
    }
    log("warn", "approval submit refused", { objectApiName, recordId, message: outcome.failure.message });
    setFailure(outcome.failure.message);
    return { ok: false, message: outcome.failure.message };
  }

  const done =(text: string) => {
    const kind = acting && acting !== "submit" ? acting : undefined;
    setActing(undefined);
    setNotice(text);
    setNoticeKey((value) => value + 1);
    void load();
    onChanged();
    if (kind) {
      onDecided?.(kind);
    }
  };

  // A module's own words for the buttons of its records (ADR-0338); the page's words win.
  const words = {
    ...(panel?.approveLabel ? { approve: panel.approveLabel } : {}),
    ...(panel?.rejectLabel ? { reject: panel.rejectLabel } : {}),
    ...labels,
  };
  return { panel, failure, notice, noticeKey, acting, setActing, process, setProcess, comment, setComment, busy,
    submit, done, labels: words, beforeDecision, recordChanges };
}

export type RecordApproval = ReturnType<typeof useRecordApproval>;

function explain(kind: ApprovalActionKind): string {
  switch (kind) {
    case "approve":
      return "";
    case "reject":
      return "You reject this record. This ends the whole request and unlocks the record.";
    case "recall":
      return "You withdraw the request. The record is unlocked and the process may set fields of it.";
    case "cancel":
      return "You end the request as an administrator. The record is unlocked.";
    case "assign":
      return "You ask one more person to decide the step that is waiting. The step is no longer left without anybody.";
    default:
      return "You hand your task to one other person. You are no longer asked about it.";
  }
}

/**
 * The approval panel of one record (Sprint 24, ADR-0152): whether the record is locked, the request that is pending or the
 * last one that ended with its steps, the people asked and, for those who may see it, the history; and the buttons the
 * server says are open for this member right now (`actions`). The panel draws only when the object has a process or the
 * record has a request. It decides nothing: every button's call is judged again by the API, a refusal is shown in the API's
 * words, and a request that changed while the page was open is answered "changed by someone else" and reloaded.
 */
export function ApprovalPanel({
  objectApiName,
  recordId,
  recordVersion,
  refresh,
  onState,
  onChanged,
  recordChanges,
}: {
  objectApiName: string;
  recordId: string;
  /** The version of the record this page shows; an update made again is judged on it. */
  recordVersion: number;
  refresh: number;
  onState: (state: ApprovalState) => void;
  onChanged: () => void;
  recordChanges?: () => RecordChanges | undefined;
}) {
  const approval = useRecordApproval({ objectApiName, recordId, refresh, onState, onChanged, recordChanges });
  return <ApprovalCard approval={approval} recordVersion={recordVersion} />;
}

/**
 * The card: the request with its steps, the history. With `actions` (the default) it also holds the buttons and
 * the forms of the actions; the template page leaves them out because they are in its header.
 */
export function ApprovalCard({
  approval,
  recordVersion,
  actions: withActions = true,
  steps: withSteps = true,
}: {
  approval: RecordApproval;
  recordVersion: number;
  actions?: boolean;
  /** Draw the list of steps. The template page leaves it out: its thin flow beside the details says the same, shorter. */
  steps?: boolean;
}) {
  const { panel, failure, notice, setActing } = approval;
  if (failure && !panel) {
    return (
      <p className="form-message" role="alert" data-testid="approval-panel-failed">
        {failure}
      </p>
    );
  }
  if (!panel || !panel.available) {
    return null;
  }
  const current: InstanceView | undefined = panel.current;
  const summary = current?.summary;
  const actions = panel.actions;

  return (
    <section className="card stack" aria-labelledby="approval-heading" data-testid="approval-panel">
      <div className="list-head">
        <h2 id="approval-heading">Approval</h2>
        {summary ? <span className="badge">{humanize(summary.status)}</span> : null}
      </div>

      {notice ? (
        <ActionNotice key={notice} text={notice} testId="approval-notice" occurrence={approval.noticeKey} />
      ) : null}
      {panel.returnedReason ? (
        <p className="form-message" role="status" data-testid="approval-returned">
          Sent back: {panel.returnedReason}
        </p>
      ) : null}
      {failure ? (
        <p className="form-message" role="alert" data-testid="approval-panel-problem">
          {failure}
        </p>
      ) : null}

      {summary?.attention ? (
        <p className="form-message" role="alert" data-testid="approval-attention">
          {reasonText(summary.attention)}
        </p>
      ) : null}
      {summary?.outcomeFailure ? (
        <p className="form-message" role="alert" data-testid="approval-outcome-failed">
          The decision stands, but the record could not be updated: {reasonText(summary.outcomeFailure)}
        </p>
      ) : null}

      {current && summary ? (
        <>
          <p>
            <strong>{summary.processLabel}</strong>
            {summary.currentStepLabel ? ` · waiting at ${summary.currentStepLabel}` : ""} · submitted by{" "}
            {personText(summary.submittedBy)}
          </p>
          {withSteps ? (
            <ol className="stack" data-testid="approval-steps">
              {current.steps.map((step) => (
                <li key={step.position}>
                  <strong>{step.label}</strong> <span className="badge">{humanize(step.status)}</span>
                  {step.assignments.length > 0 ? (
                    <ul>
                      {step.assignments.map((task) => (
                        <li key={task.id}>
                          {personText(task.assignee)}
                          {task.forPerson ? ` (for ${personText(task.forPerson)})` : ""} — {humanize(task.status).toLowerCase()}
                        </li>
                      ))}
                    </ul>
                  ) : null}
                </li>
              ))}
            </ol>
          ) : null}
        </>
      ) : null}

      {withActions ? (
        <>
          <div className="filters-actions" role="group" aria-label="Approval actions">
            {actions.canSubmit ? (
              <button type="button" className="button" onClick={() => setActing("submit")} data-testid="approval-submit">
                Submit for approval
              </button>
            ) : null}
            {actions.canApprove ? (
              <button type="button" className="button" onClick={() => setActing("approve")}>
                {approval.labels?.approve ?? "Approve"}
              </button>
            ) : null}
            {actions.canReject ? (
              <button type="button" className="button button-danger" onClick={() => setActing("reject")}>
                {approval.labels?.reject ?? "Reject"}
              </button>
            ) : null}
            {actions.canReassign ? (
              <button type="button" className="button button-secondary" onClick={() => setActing("reassign")}>
                Hand my task on
              </button>
            ) : null}
            {actions.canAssign ? (
              <button type="button" className="button button-secondary" onClick={() => setActing("assign")}>
                Ask someone as well
              </button>
            ) : null}
            {actions.canRecall ? (
              <button type="button" className="button button-secondary" onClick={() => setActing("recall")}>
                Withdraw the request
              </button>
            ) : null}
            {actions.canCancel ? (
              <button type="button" className="button button-danger" onClick={() => setActing("cancel")}>
                End the request
              </button>
            ) : null}
          </div>
          <ApprovalForms approval={approval} recordVersion={recordVersion} />
        </>
      ) : null}
      {!actions.canSubmit && panel.notSubmittableReason && !panel.locked ? (
        <p className="hint" data-testid="approval-not-submittable">
          {reasonText(panel.notSubmittableReason)}
        </p>
      ) : null}

      {current?.historyVisible ? (
        <details id="approval-history" data-testid="approval-history">
          <summary>History</summary>
          <ol className="stack">
            {current.history.map((line) => (
              <li key={line.id}>
                <strong>{historyText(line.kind)}</strong>
                {line.stepPosition ? ` · step ${line.stepPosition}` : ""}
                {` · ${personText(line.actor)}`}
                {line.onBehalfOf ? ` for ${personText(line.onBehalfOf)}` : ""}
                {line.target ? ` → ${personText(line.target)}` : ""}
                {line.fields?.length ? ` · ${line.fields.join(", ")}` : ""}
                {line.fileName ? ` · ${line.fileName}` : ""}
                {line.reason ? ` · ${reasonText(line.reason)}` : ""} · {new Date(line.at).toLocaleString()}
                {line.comment ? <blockquote data-testid="approval-comment">{line.comment}</blockquote> : null}
              </li>
            ))}
          </ol>
        </details>
      ) : null}
    </section>
  );
}

/** The form of the action being filled in (submit, approve, reject, ...) and the button that makes the update again. */
function ApprovalForms({ approval, recordVersion }: { approval: RecordApproval; recordVersion: number }) {
  const { panel, acting, setActing, process, setProcess, comment, setComment, busy, submit, done } = approval;
  if (!panel || !panel.available) {
    return null;
  }
  const summary = panel.current?.summary;
  return (
    <>
      {acting === "submit" ? (
        <form
          className="stack card"
          aria-label="Submit for approval"
          onSubmit={(event) => {
            event.preventDefault();
            void submit();
          }}
        >
          <p data-testid="approval-explain">
            The record is locked from this moment until the approval ends: nobody can change or remove it, you included.
            The people the process names are asked in turn.
          </p>
          {panel.processes.length > 1 ? (
            <div className="field">
              <label htmlFor="approval-process">Process</label>
              <select id="approval-process" value={process} onChange={(event) => setProcess(event.target.value)}>
                {panel.processes.map((one) => (
                  <option key={one.apiName} value={one.apiName}>
                    {one.label}
                  </option>
                ))}
              </select>
            </div>
          ) : (
            <p>{panel.processes[0]?.label}</p>
          )}
          <div className="field">
            <label htmlFor="approval-comment">Note to the people asked (optional)</label>
            <textarea
              id="approval-comment"
              rows={3}
              maxLength={2000}
              value={comment}
              onChange={(event) => setComment(event.target.value)}
            />
          </div>
          <div className="filters-actions">
            <button type="submit" className="button" disabled={busy}>
              Submit and lock the record
            </button>
            <button type="button" className="link-button" disabled={busy} onClick={() => setActing(undefined)}>
              Not now
            </button>
          </div>
        </form>
      ) : null}
      {acting && acting !== "submit" && summary ? (
        <ApprovalActionForm
          kind={acting}
          requestId={summary.id}
          version={summary.version}
          explain={explain(acting)}
          labels={approval.labels}
          asksForChoice={summary.currentStepAsksForChoice}
          lastStep={summary.currentStep !== undefined && summary.currentStep !== null && summary.currentStep === summary.stepCount}
          objectApiName={summary.objectApiName}
          recordId={summary.recordId}
          beforeDecision={approval.beforeDecision}
          recordChanges={approval.recordChanges}
          onClose={() => setActing(undefined)}
          onDone={done}
        />
      ) : null}
      {panel.actions.canReapply && summary ? (
        <ReapplyButton requestId={summary.id} version={summary.version} recordVersion={recordVersion} onDone={done} />
      ) : null}
    </>
  );
}

/**
 * The approval buttons for a page header: the step that fits the person (Submit for approval, Approve, Reject) as buttons,
 * and the rare ones (hand on, ask someone as well, withdraw, end the request) with the page's own extra entries in a "more"
 * menu. Nothing is drawn while the server offers nothing and there are no extras.
 */
export function ApprovalHeaderActions({
  approval,
  extra = [],
  submitButton = true,
  submitDisabled,
  children,
}: {
  approval: RecordApproval;
  extra?: readonly ActionMenuItem[];
  /** False when the page has its own Submit (the fill-in's, which sends it for good when no process applies). */
  submitButton?: boolean;
  /**
   * The page knows the record cannot be sent now (a template that is published, retired or has nothing to send): Submit is
   * drawn greyed out and unusable, with this short sentence only as its hover text. The server still decides every send.
   */
  submitDisabled?: { title?: string };
  /** The page's own buttons (Publish), drawn after the approval's and before the menu. */
  children?: ReactNode;
}) {
  const { panel, setActing } = approval;
  const actions = panel?.available ? panel.actions : undefined;
  const more: ActionMenuItem[] = [
    ...(actions?.canReassign ? [{ label: "Hand my task on", onSelect: () => setActing("reassign") }] : []),
    ...(actions?.canAssign ? [{ label: "Ask someone as well", onSelect: () => setActing("assign") }] : []),
    ...(actions?.canRecall ? [{ label: "Withdraw the request", onSelect: () => setActing("recall") }] : []),
    ...(actions?.canCancel ? [{ label: "End the request", onSelect: () => setActing("cancel"), danger: true }] : []),
    ...extra,
  ];
  // One thing in this place at a time (SH_UI): a usable Submit for approval, or the decision (Approve and Reject) for a person
  // who holds a task. A creation is sent once, so the place is never taken by a button nobody can use.
  const drawSubmit = submitButton && actions?.canSubmit === true;
  const decide = !(drawSubmit && submitDisabled === undefined);
  return (
    <>
      {drawSubmit ? (
        <button
          type="button"
          className="button"
          onClick={() => setActing("submit")}
          disabled={submitDisabled !== undefined}
          title={submitDisabled?.title}
          data-testid="approval-submit"
        >
          Submit for approval
        </button>
      ) : null}
      {decide && actions?.canApprove ? (
        <button type="button" className="button" onClick={() => setActing("approve")} data-testid="approval-approve">
          {approval.labels?.approve ?? "Approve"}
        </button>
      ) : null}
      {decide && actions?.canReject ? (
        <button type="button" className="button button-danger" onClick={() => setActing("reject")}>
          {approval.labels?.reject ?? "Reject"}
        </button>
      ) : null}
      {children}
      <ActionMenu label="More actions" items={more} />
    </>
  );
}

const DIALOG_TITLES: Record<ApprovalActionKind | "submit", string> = {
  submit: "Submit for approval",
  approve: "Approve",
  reject: "Reject",
  recall: "Withdraw the request",
  cancel: "End the request",
  assign: "Ask someone as well",
  reassign: "Hand my task on",
};

/** The action being filled in, as a popup over the page (the header's buttons open it). Messages stay in the page. */
export function ApprovalDialogs({ approval, recordVersion }: { approval: RecordApproval; recordVersion: number }) {
  const { acting, setActing, notice, failure } = approval;
  return (
    <>
      {notice ? (
        <ActionNotice key={notice} text={notice} className="hint" testId="approval-notice" occurrence={approval.noticeKey} />
      ) : null}
      {failure ? (
        <p className="form-message" role="alert" data-testid="approval-panel-problem">
          {failure}
        </p>
      ) : null}
      {acting ? (
        <Modal title={(acting !== "submit" ? approval.labels?.[acting] : undefined) ?? DIALOG_TITLES[acting]} onClose={() => setActing(undefined)}>
          <ApprovalForms approval={approval} recordVersion={recordVersion} />
        </Modal>
      ) : null}
    </>
  );
}

/** Makes the outcome updates again, on the record version this page shows: a record that changed since is refused (ADR-0149). */
function ReapplyButton({
  requestId,
  version,
  recordVersion,
  onDone,
}: {
  requestId: string;
  version: number;
  recordVersion: number;
  onDone: (text: string) => void;
}) {
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<string | undefined>();
  return (
    <div className="stack" data-testid="approval-reapply">
      <p className="hint">
        The update is made on the record as it is now. If someone changed the record since this page was read, it is refused.
      </p>
      {failure ? (
        <p className="form-message" role="alert">
          {failure}
        </p>
      ) : null}
      <button
        type="button"
        className="button button-secondary"
        disabled={busy}
        onClick={async () => {
          setBusy(true);
          setFailure(undefined);
          const outcome = await call(() =>
            api.POST("/api/v1/approvals/instances/{id}/outcome", {
              params: { path: { id: requestId } },
              body: { recordVersion, version },
            }),
          );
          setBusy(false);
          if (outcome.ok) {
            onDone("The update was made again.");
          } else {
            setFailure(outcome.failure.message);
          }
        }}
      >
        Make the update again
      </button>
    </div>
  );
}
