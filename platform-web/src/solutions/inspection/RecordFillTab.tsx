"use client";

import { Suspense, useCallback, useEffect, useMemo, useRef, useState } from "react";
import { NewFromRecord } from "@/components/records/NewFromRecord";
import { RecordPageRelatedList } from "@/components/records/RecordPageRelatedList";
import { Modal } from "@/components/ui/Modal";
import { api } from "@/lib/api/client";
import type { components } from "@/lib/api/generated/schema";
import { call } from "@/lib/records/call";
import type { Problem } from "@/lib/sheets/types";
import { formatDay, formatInstant } from "@/lib/records/fieldValue";
import { recordHref } from "@/lib/records/paths";
import { RecordScopeContext } from "./application";
import { FillInDetail } from "./FillInDetail";
import { FILL_PART, REQUEST_PART, TEMPLATE_PART } from "./objects";
import { LineState, RecordFillLines } from "./RecordFillLines";
import { setScope } from "./scope";

type FillTabView = components["schemas"]["RecordFillView"];
type Leave = (next: () => void) => Promise<void>;
const STAY: Leave = async (next) => next();

/** The line the address names, when it is this tab's. */
function lineInAddress(tab: string): string | null {
  if (typeof window === "undefined") {
    return null;
  }
  const params = new URLSearchParams(window.location.search);
  return params.get("tab") === tab ? params.get("row") : null;
}

/** The empty cell the address names for this tab (AP6): an act of the record was refused for it. */
function cellInAddress(tab: string): Problem[] | undefined {
  if (typeof window === "undefined") {
    return undefined;
  }
  const params = new URLSearchParams(window.location.search);
  const place = params.get("tab") === tab ? params.get("cell") : null;
  return place ? [{ place, message: "A value that is required is missing." }] : undefined;
}

function noteLine(row: string | null) {
  const address = new URL(window.location.href);
  if (row) {
    address.searchParams.set("row", row);
  } else {
    address.searchParams.delete("row");
  }
  window.history.replaceState(window.history.state, "", address);
}

/** The records below the record that are listed above its form, to copy from without changing tabs. */
function Below({ below, recordId }: { below: NonNullable<FillTabView["below"]>; recordId: string }) {
  const block = useMemo(
    () => ({ kind: "RELATED_LIST" as const, label: below.label, object: below.object, field: below.link, columns: below.columns, limit: 50 }),
    [below],
  );
  return (
    <section aria-label={below.label}>
      <h3>{below.label}</h3>
      <RecordPageRelatedList block={block} recordId={recordId} recordHref={recordHref} />
    </section>
  );
}

/**
 * One fill-in tab of a record (AP2, ADR-0333): the fill-in screen a template's Fill-ins tab opens, used again inside the
 * record, so a person starts, fills in, saves, views, prints and attaches files without leaving it. The server says what
 * the tab shows and why; nothing here decides who may do anything.
 *
 * <p>A tab with a form for each line (AP3, ADR-0335) shows the lines and opens one in place, with Back to the list. The
 * open line is in the address, so a link opens it; a person who asked for none is taken to the line the server names.
 *
 * @param onChanged told after a start or a hand-over, which change the record (its link, its owner's rights)
 * @param registerLeave given the sheet's own way of leaving, which saves what was typed first
 */
export function RecordFillTab({ objectApiName, recordId, tab, label, onChanged, registerLeave }: {
  objectApiName: string;
  recordId: string;
  tab: string;
  label: string;
  onChanged: () => void;
  registerLeave: (leave: Leave) => void;
}) {
  const [row, setRow] = useState<string | null>(() => lineInAddress(tab));
  const [openAt] = useState(() => cellInAddress(tab));
  // Only the first answer takes a person to their line; after Back to the list they stay on the list.
  const landed = useRef(row !== null);
  const handUp = useRef(registerLeave);
  const leave = useRef<Leave>(STAY);
  useEffect(() => {
    handUp.current = registerLeave;
  });
  const register = useCallback((next: Leave) => {
    leave.current = next;
    handUp.current(next);
  }, []);
  const [loaded, setLoaded] = useState<{ subject: string; view?: FillTabView; message?: string } | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<string | undefined>();
  const [handing, setHanding] = useState(false);
  const [person, setPerson] = useState("");
  const subject = `${objectApiName}|${recordId}|${tab}|${row ?? ""}`;
  const path = { objectApiName, id: recordId, tab };
  const query = row ? { row } : {};

  useEffect(() => {
    let live = true;
    void call(() =>
      api.GET("/api/v1/objects/{objectApiName}/records/{id}/fill-tabs/{tab}", {
        params: { path: { objectApiName, id: recordId, tab }, query: row ? { row } : {} },
      }),
    ).then((outcome) => {
      if (!live) {
        return;
      }
      if (!outcome.ok) {
        setLoaded({ subject, message: outcome.failure.message });
        return;
      }
      const answer = outcome.data.data;
      const first = !landed.current;
      landed.current = true;
      if (first && answer.state === "LIST" && answer.landOn) {
        noteLine(answer.landOn);
        setRow(answer.landOn);
        return;
      }
      setLoaded({ subject, view: answer });
    });
    return () => {
      live = false;
    };
  }, [subject, attempt, objectApiName, recordId, tab, row]);

  const noop = useCallback(() => {}, []);
  // A saved form may change what stands above it (the count compared with it), so the tab is asked again.
  const refresh = useCallback(() => setAttempt((now) => now + 1), []);
  // The fill-in of the last answer stays drawn while a newer one is on its way, so typed cells are not torn down; an
  // answer about another line is never drawn.
  const view = loaded?.subject === subject ? loaded.view : undefined;

  function open(next: string | null) {
    void leave.current(() => {
      register(STAY);
      setFailure(undefined);
      noteLine(next);
      setRow(next);
    });
  }

  async function act(run: () => ReturnType<typeof call<{ data: FillTabView }>>) {
    setBusy(true);
    setFailure(undefined);
    const outcome = await run();
    setBusy(false);
    if (!outcome.ok) {
      setFailure(outcome.failure.message);
      return;
    }
    setHanding(false);
    setAttempt((now) => now + 1);
    onChanged();
  }

  if (loaded?.subject === subject && loaded.message) {
    return (
      <p className="form-message" role="alert">
        {loaded.message}
      </p>
    );
  }
  if (!view) {
    return (
      <p role="status" className="hint">
        Loading…
      </p>
    );
  }
  if (view.application) {
    // The calls of the fill-in screens name their application; it is set before they are made, as for a page.
    setScope(view.application);
  }
  return (
    <section aria-label={label} className="stack" data-testid={`record-fill-${tab}`}>
      {row ? (
        <div className="filters-actions">
          <button type="button" className="button button-secondary" onClick={() => open(null)}>
            Back to the list
          </button>
          {view.line ? (
            <>
              <strong>{[view.line.number, view.line.title].filter(Boolean).join(" ")}</strong>
              {view.line.formName ? <span className="hint">{view.line.formName}</span> : null}
              <LineState progress={view.line.progress} />
            </>
          ) : null}
        </div>
      ) : null}
      {view.starts.map((start) => (
        <NewFromRecord key={start.label} start={start} recordHref={recordHref} />
      ))}
      {view.line?.early && view.line.date && view.line.progress !== "DONE" ? (
        <p className="hint">This is planned for {formatDay(view.line.date)}. You can prepare the {label.toLowerCase()} now.</p>
      ) : null}
      {view.message ? <p className="hint">{view.message}</p> : null}
      {view.note ? (
        <p className="hint">
          {view.note}
          {view.savedAt ? ` Last saved on ${formatInstant(view.savedAt)}.` : ""}
        </p>
      ) : null}
      {view.warning ? (
        <p className="form-message" role="status" data-testid="record-fill-warning">
          {view.warning}
        </p>
      ) : null}
      {view.hint ? <p className="hint">{view.hint}</p> : null}
      {view.below ? <Below below={view.below} recordId={recordId} /> : null}
      {failure ? (
        <p className="form-message" role="alert">
          {failure}
        </p>
      ) : null}
      {view.state === "LIST" && view.columns ? (
        <RecordFillLines lines={view.lines} columns={view.columns} onOpen={(next) => open(next)} />
      ) : null}
      {view.state === "CAN_START" ? (
        <div>
          <button
            type="button"
            className="button"
            disabled={busy}
            onClick={() => void act(() => call(() => api.POST("/api/v1/objects/{objectApiName}/records/{id}/fill-tabs/{tab}/start", { params: { path, query } })))}
          >
            Start the {label.toLowerCase()}
          </button>
        </div>
      ) : null}
      {view.state === "STARTED" && (view.filledBy || view.handOverTo.length > 0) ? (
        <div className="filters-actions">
          {view.filledBy ? <span className="hint">Filled in by {view.filledBy}</span> : null}
          {view.handOverTo.length > 0 ? (
            <button type="button" className="button button-secondary" onClick={() => setHanding(true)}>
              Hand over
            </button>
          ) : null}
        </div>
      ) : null}
      {view.fillId && view.application ? (
        <RecordScopeContext.Provider
          value={{
            application: view.application,
            roles: { [TEMPLATE_PART]: view.templateObject, [FILL_PART]: view.fillObject, [REQUEST_PART]: view.requestObject },
          }}
        >
          <Suspense fallback={null}>
            <FillInDetail
              key={view.fillId}
              id={view.fillId}
              onBack={noop}
              embedded={{ registerLeave: register, submit: view.submit === true, label, onSaved: view.note ? refresh : undefined, openAt }}
            />
          </Suspense>
        </RecordScopeContext.Provider>
      ) : null}
      {handing ? (
        <Modal title={`Hand over the ${label.toLowerCase()}`} onClose={() => setHanding(false)}>
          <div className="stack">
            <p className="hint">The person you choose fills it in from now on. What was typed stays.</p>
            <label className="field">
              <span>Person</span>
              <select value={person} onChange={(event) => setPerson(event.target.value)}>
                <option value="">Choose a person</option>
                {view.handOverTo.map((one) => (
                  <option key={one.userId} value={one.userId}>
                    {one.name}
                  </option>
                ))}
              </select>
            </label>
            <div className="filters-actions">
              <button
                type="button"
                className="button"
                disabled={busy || person === ""}
                onClick={() => void act(() => call(() => api.POST("/api/v1/objects/{objectApiName}/records/{id}/fill-tabs/{tab}/hand-over", { params: { path, query }, body: { userId: person } })))}
              >
                Hand over
              </button>
              <button type="button" className="button button-secondary" onClick={() => setHanding(false)}>
                Cancel
              </button>
            </div>
          </div>
        </Modal>
      ) : null}
    </section>
  );
}
