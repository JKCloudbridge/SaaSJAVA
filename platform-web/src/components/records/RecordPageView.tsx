"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { api } from "@/lib/api/client";
import { call } from "@/lib/records/call";
import { stringifyBody } from "@/lib/records/json";
import { useOffers } from "@/lib/session/SessionProvider";
import { cloneHref } from "@/lib/records/paths";
import { useObjectForm, useRecordPage } from "@/lib/records/hooks";
import { formatValue, recordValue } from "@/lib/records/fieldValue";
import type { RecordPageBlock, RecordPageDescriptor, RecordView } from "@/lib/records/types";
import { CustomPageFrame } from "@/components/apps/CustomPageFrame";
import { FieldReadValue } from "./FieldRegistry";
import { RecordDetails } from "./RecordDetails";
import { RecordForm } from "./RecordForm";
import { RecordPageRelatedList } from "./RecordPageRelatedList";
import { ApprovalPanel, type ApprovalState } from "./ApprovalPanel";
import { RecordFiles } from "./RecordFiles";
import { SharePanel } from "./SharePanel";
import { AccessExplanationPanel } from "./AccessExplanationPanel";
import { headingOf, useRecord } from "./RecordFormPage";

const JSON_HEADERS = { "Content-Type": "application/json" };

/** The id of the one form on the page: the header's Save submits it from outside the form. */
const FORM_ID = "record-page-form";

/** The blocks of a page in the order they are drawn: before the tabs, in each tab, after the tabs, the side region. */
function allBlocks(page: RecordPageDescriptor): RecordPageBlock[] {
  return [...page.above, ...page.tabs.flatMap((tab) => tab.blocks), ...page.below, ...page.sidebar];
}

/** A block that is not the details: a related list, the files of the record or a tab of the organization. */
function OtherBlock({ block, objectApiName, recordId, recordHref, mayChangeFiles, onApprovalChanged }: {
  block: RecordPageBlock;
  objectApiName: string;
  recordId: string;
  mayChangeFiles: boolean;
  onApprovalChanged: () => void;
  recordHref: (objectApiName: string, id: string) => string;
}) {
  switch (block.kind) {
    case "RELATED_LIST":
      return (
        <section aria-label={block.label}>
          <h2>{block.label}</h2>
          <RecordPageRelatedList block={block} recordId={recordId} recordHref={recordHref} />
        </section>
      );
    case "ATTACHMENTS":
      return (
        <section aria-label={block.label}>
          <h2>{block.label}</h2>
          <RecordFiles objectApiName={objectApiName} recordId={recordId} mayChange={mayChangeFiles} />
        </section>
      );
    case "TAB":
      return block.customPageApiName ? (
        <CustomPageFrame
          customPage={block.customPageApiName}
          label={block.label}
          assetId={block.assetId}
          record={{ object: objectApiName, id: recordId }}
          onApprovalChanged={onApprovalChanged}
        />
      ) : null;
    default:
      return null;
  }
}

/**
 * The record page of one object (Sprint 20, ADR-0131): a header card with its actions, the page's blocks and tabs and
 * its side panel, built entirely from what the API resolved for this member (`GET .../record-page`) and what it gave
 * for the object's form (`GET .../form`, Sprint 19, asked with the layout the page names). Nothing here decides a
 * layout, a permission or a visibility rule a second time, nor where the record's files go: they are a block like any
 * other (ADR-0325). On a wide screen the side panel stands beside the page.
 *
 * <p>A record is read first and changed on purpose: the details are text until the person chooses Edit, which turns
 * the same layout into the form of Sprint 19 (its own preview, conflict recovery and refusals); Save and Cancel then
 * sit in the header beside where Edit was. The other actions are the ones the server says this member may use: Delete
 * (confirmed), Clone (a new record that starts from this one), Share (the record's own sharing, Sprint 17).
 *
 * <p>A change can end the person's own access (they give a task to someone else, say). The change succeeds; the page
 * then asks for the record once, and when it is no longer theirs says so and offers the list, not "not available".
 *
 * @param newHref where the create form of the object is, for Clone; without it Clone is not offered
 */
export function RecordPageView({ objectApiName, recordId, listHref, recordHref, newHref }: {
  objectApiName: string;
  recordId: string;
  listHref: string;
  recordHref: (objectApiName: string, id: string) => string;
  newHref?: string;
}) {
  const router = useRouter();
  const [recordType, setRecordType] = useState<string | undefined>();
  const [activeTab, setActiveTab] = useState(0);
  const [opened, setOpened] = useState<ReadonlySet<number>>(new Set([0]));
  const [sharing, setSharing] = useState(false);
  const [explaining, setExplaining] = useState(false);
  const mayManageSharing = useOffers("sharing.manage");
  const [editing, setEditing] = useState(false);
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<string | undefined>();
  const [overriddenRecord, setOverriddenRecord] = useState<RecordView | undefined>();
  const [approval, setApproval] = useState<ApprovalState>({ locked: false, mayOverride: false, mayApprove: false });
  const [refresh, setRefresh] = useState(0);
  const [lost, setLost] = useState<string | undefined>();
  const { state: pageState, reload: reloadPage } = useRecordPage(objectApiName, recordType, recordId);
  const page = pageState.status === "ready" ? pageState.page : pageState.status === "loading" ? pageState.previous : undefined;
  // The form is asked once the page has named its layout; while another page is on its way the last good one stays.
  const { state } = useObjectForm(objectApiName, recordType, recordId, page?.layout ?? undefined, page !== undefined);
  const recordState = useRecord(objectApiName, recordId, refresh);
  const form = state.status === "ready" ? state.form : state.status === "loading" ? state.previous : undefined;

  if (lost) {
    return (
      <div className="empty-state" role="status" data-testid="record-access-lost">
        <p>
          <strong>{lost}</strong>
        </p>
        <p>You no longer have access to this record.</p>
        <p>
          <Link className="button" href={listHref}>
            Back to the list
          </Link>
        </p>
      </div>
    );
  }
  if (state.status === "failed" || pageState.status === "failed" || recordState.status === "failed") {
    return (
      <div className="empty-state" role="status" data-testid="record-unavailable">
        <p>
          <strong>This page is not available.</strong>
        </p>
        <p>It may have been removed, or it may not be part of your access.</p>
      </div>
    );
  }
  if (!form || !page || recordState.status !== "ready") {
    return (
      <div className="custom-page-loading" role="status" aria-live="polite">
        <span className="skeleton-line" />
        <span className="skeleton-line skeleton-short" />
        <span className="visually-hidden">Loading</span>
      </div>
    );
  }
  const record = overriddenRecord ?? recordState.record;
  const ownerField = form.fields.find((field) => field.apiName === "ownerId");
  const offered = (action: string) => page.actions.find((candidate) => candidate.action === action);
  const mayEdit = offered("EDIT") !== undefined && form.actions.update;
  const mayDelete = offered("DELETE") !== undefined && form.actions.delete;
  const mayClone = offered("CLONE") !== undefined && form.actions.create && newHref !== undefined;
  const mayShare = offered("SHARE") !== undefined && form.actions.update && ownerField !== undefined;
  // A record that is being approved cannot be changed or removed (ADR-0148); the lock comes from the approval panel, which
  // reads it from the API. Someone who may override it is not held back here: the API decides again on every call.
  const lockedForMe = approval.locked && !approval.mayOverride;
  const lockedWords = "This record is locked while it is being approved.";

  // A page whose every block was left out for this member still shows the record; its files alone do not count. A page
  // with no details part at all gets the form while it is being edited, so Edit always has something to edit.
  const blocks = allBlocks(page);
  const placed = blocks.find((block) => block.kind === "DETAILS");
  const details: RecordPageBlock = placed ?? { kind: "DETAILS", label: "Details", columns: [] };
  const empty = blocks.every((block) => block.kind === "ATTACHMENTS");
  const above = empty || (editing && !placed) ? [details, ...page.above] : page.above;
  const tabs = page.tabs;
  const current = Math.min(activeTab, Math.max(tabs.length - 1, 0));
  const tabOfDetails = tabs.findIndex((tab) => tab.blocks.includes(details));

  function startEditing() {
    setFailure(undefined);
    setSharing(false);
    if (tabOfDetails >= 0) {
      setActiveTab(tabOfDetails);
      setOpened((previous) => new Set(previous).add(tabOfDetails));
    }
    setEditing(true);
  }

  function stopEditing() {
    setEditing(false);
    // The record's own type decides again: a type picked while editing is only a proposal until it is saved.
    setRecordType(undefined);
  }

  async function remove() {
    setBusy(true);
    const outcome = await call(() =>
      api.DELETE("/api/v1/objects/{objectApiName}/records/{id}", { params: { path: { objectApiName, id: record.id } } }),
    );
    setBusy(false);
    if (outcome.ok) {
      router.push(listHref);
    } else {
      setConfirmingDelete(false);
      setFailure(outcome.failure.message);
    }
  }

  /** After a change that succeeded: whether the record is still this person's to see. Says so when it is not. */
  async function stillMine(changed: RecordView, done: string): Promise<boolean> {
    const outcome = await call(() =>
      api.GET("/api/v1/objects/{objectApiName}/records/{id}", { params: { path: { objectApiName, id: changed.id } } }),
    );
    if (!outcome.ok && outcome.failure.code === "NOT_FOUND") {
      setLost(done);
      return false;
    }
    return true;
  }

  /** A declared button saves its values like any change of the record: the same checks, the version it read. */
  async function run(set: Record<string, unknown>) {
    setFailure(undefined);
    setBusy(true);
    const outcome = await call(() =>
      api.PATCH("/api/v1/objects/{objectApiName}/records/{id}", {
        params: { path: { objectApiName, id: record.id } },
        body: { version: record.version, fields: set, clear: [] },
        bodySerializer: stringifyBody,
        headers: JSON_HEADERS,
      }),
    );
    setBusy(false);
    if (!outcome.ok) {
      setFailure(outcome.failure.message);
      return;
    }
    const saved = outcome.data.data;
    if (await stillMine(saved, "Your change was saved.")) {
      setOverriddenRecord(saved);
      reloadPage();
    }
  }

  function draw(block: RecordPageBlock, key: string) {
    if (block.kind !== "DETAILS") {
      return (
        <OtherBlock
          key={key}
          block={block}
          objectApiName={objectApiName}
          recordId={recordId}
          recordHref={recordHref}
          mayChangeFiles={(page as NonNullable<typeof page>).mayChangeFiles === true}
          onApprovalChanged={() => setRefresh((now) => now + 1)}
        />
      );
    }
    return block === details && editing ? (
      <RecordForm
        key={key}
        formId={FORM_ID}
        hideActions
        objectApiName={objectApiName}
        form={form as NonNullable<typeof form>}
        record={record}
        recordHref={recordHref}
        onRecordTypeChange={setRecordType}
        onSaved={(saved) => {
          void stillMine(saved, "Your change was saved.").then((mine) => {
            if (mine) {
              setOverriddenRecord(saved);
              setEditing(false);
              setRecordType(undefined);
              reloadPage();
            }
          });
        }}
        onCancel={stopEditing}
      />
    ) : (
      <RecordDetails key={key} objectApiName={objectApiName} form={form as NonNullable<typeof form>} record={record} recordHref={recordHref} />
    );
  }

  return (
    <div className="stack">
      <div className="card">
        <div className="list-head">
          <h1 className="entry-title">{headingOf(form, record)}</h1>
          <div className="filters-actions" role="group" aria-label="Record actions" data-testid="record-actions">
            {editing ? (
              <>
                <button type="submit" form={FORM_ID} className="button" data-testid="page-save">
                  Save
                </button>
                <button type="button" className="button button-secondary" onClick={stopEditing} data-testid="page-cancel">
                  Cancel
                </button>
              </>
            ) : (
              <>
                {mayEdit ? (
                  <button
                    type="button"
                    className="button"
                    onClick={startEditing}
                    disabled={lockedForMe}
                    title={lockedForMe ? lockedWords : undefined}
                    data-testid="page-edit"
                  >
                    {offered("EDIT")?.label ?? "Edit"}
                  </button>
                ) : null}
                {page.recordActions.map((action) => (
                  <button
                    key={action.key}
                    type="button"
                    className="button button-secondary"
                    onClick={() => void run(action.set)}
                    disabled={busy || lockedForMe}
                    title={lockedForMe ? lockedWords : undefined}
                    data-testid={`page-action-${action.key}`}
                  >
                    {action.label}
                  </button>
                ))}
                {mayClone && newHref ? (
                  <Link className="button button-secondary" href={cloneHref(newHref, record.id)} data-testid="page-clone">
                    {offered("CLONE")?.label ?? "Clone"}
                  </Link>
                ) : null}
                {mayShare ? (
                  <button type="button" className="button button-secondary" onClick={() => setSharing(true)} data-testid="page-share">
                    {offered("SHARE")?.label ?? "Share"}
                  </button>
                ) : null}
                {mayManageSharing && ownerField ? (
                  <button type="button" className="button button-secondary" onClick={() => setExplaining(true)}>
                    Explain access
                  </button>
                ) : null}
                {mayDelete ? (
                  confirmingDelete ? (
                    <span className="inline-confirm" role="group" aria-label="Confirm delete">
                      Move this record to the recycle bin?
                      <button type="button" className="button button-danger" onClick={() => void remove()} disabled={busy}>
                        Yes, delete
                      </button>
                      <button type="button" className="link-button" onClick={() => setConfirmingDelete(false)}>
                        Keep it
                      </button>
                    </span>
                  ) : (
                    <button
                      type="button"
                      className="button button-danger"
                      onClick={() => setConfirmingDelete(true)}
                      disabled={lockedForMe}
                      title={lockedForMe ? lockedWords : undefined}
                      data-testid="page-delete"
                    >
                      {offered("DELETE")?.label ?? "Delete"}
                    </button>
                  )
                ) : null}
              </>
            )}
          </div>
        </div>
        {failure ? (
          <p className="form-message" role="alert" data-testid="page-failure">
            {failure}
          </p>
        ) : null}
        {page.header.highlightFields.length > 0 ? (
          <div className="record-grid record-grid-two">
            {page.header.highlightFields.map((name) => {
              const field = form.fields.find((candidate) => candidate.apiName === name);
              if (!field) {
                return null;
              }
              const value = recordValue(record, name);
              const text = formatValue(field, value);
              return (
                <div key={name} className="detail-item">
                  <div className="dl-label">{field.label}</div>
                  <div className={`dl-value${text === "" ? " muted" : ""}`}>
                    {text === "" ? "—" : <FieldReadValue field={field} value={value} recordHref={recordHref} />}
                  </div>
                </div>
              );
            })}
          </div>
        ) : null}
      </div>

      <ApprovalPanel
        objectApiName={objectApiName}
        recordId={recordId}
        recordVersion={record.version}
        refresh={refresh}
        onState={setApproval}
        onChanged={() => {
          setOverriddenRecord(undefined);
          setRefresh((now) => now + 1);
          reloadPage();
        }}
      />

      {sharing && ownerField ? (
        <SharePanel
          objectApiName={objectApiName}
          record={record}
          ownerField={ownerField}
          onClose={() => setSharing(false)}
          onOwnerChanged={(saved) => {
            void stillMine(saved, "The owner was changed.").then((mine) => {
              if (mine) {
                setOverriddenRecord(saved);
                setSharing(false);
              }
            });
          }}
        />
      ) : null}

      {explaining && ownerField ? (
        <AccessExplanationPanel
          objectApiName={objectApiName}
          recordId={recordId}
          ownerField={ownerField}
          onClose={() => setExplaining(false)}
        />
      ) : null}

      <div className={page.sidebar.length > 0 ? "record-body record-body-side" : "record-body"}>
        <div className="stack record-main">
          {above.map((block, index) => draw(block, `above-${index}`))}

          {tabs.length > 1 ? (
            <div className="control-tabs" role="tablist">
              {tabs.map((tab, index) => (
                <button
                  key={`${tab.label}-${index}`}
                  type="button"
                  role="tab"
                  aria-selected={index === current}
                  onClick={() => {
                    setActiveTab(index);
                    setOpened((previous) => new Set(previous).add(index));
                  }}
                >
                  {tab.label}
                </button>
              ))}
            </div>
          ) : null}

          {/* A tab that was opened stays drawn (hidden), so a form half filled in is not lost by looking at another. */}
          {tabs.map((tab, index) =>
            opened.has(index) || index === current ? (
              <div key={`${tab.label}-${index}`} role="tabpanel" aria-label={tab.label} hidden={index !== current}>
                {tab.blocks.map((block, at) => draw(block, `tab-${index}-${at}`))}
              </div>
            ) : null,
          )}

          {page.below.map((block, index) => draw(block, `below-${index}`))}
        </div>

        {page.sidebar.length > 0 ? (
          <aside className="stack record-side" aria-label="Side">
            {page.sidebar.map((block, index) => draw(block, `side-${index}`))}
          </aside>
        ) : null}
      </div>
    </div>
  );
}
