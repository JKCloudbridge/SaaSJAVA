"use client";

import { Suspense, useCallback, useEffect, useState } from "react";
import { Modal } from "@/components/ui/Modal";
import { api } from "@/lib/api/client";
import type { components } from "@/lib/api/generated/schema";
import { call } from "@/lib/records/call";
import { RecordScopeContext } from "./application";
import { FillInDetail } from "./FillInDetail";
import { FILL_PART, REQUEST_PART, TEMPLATE_PART } from "./objects";
import { setScope } from "./scope";

type FillTabView = components["schemas"]["RecordFillView"];

/**
 * One fill-in tab of a record (AP2, ADR-0333): the fill-in screen a template's Fill-ins tab opens, used again inside the
 * record, so a person starts, fills in, saves, views, prints and attaches files without leaving it. The server says what
 * the tab shows and why; nothing here decides who may do anything.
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
  registerLeave: (leave: (next: () => void) => Promise<void>) => void;
}) {
  const [loaded, setLoaded] = useState<{ key: string; view?: FillTabView; message?: string } | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<string | undefined>();
  const [handing, setHanding] = useState(false);
  const [person, setPerson] = useState("");
  const key = `${objectApiName}|${recordId}|${tab}|${attempt}`;
  const path = { objectApiName, id: recordId, tab };

  useEffect(() => {
    let live = true;
    void call(() =>
      api.GET("/api/v1/objects/{objectApiName}/records/{id}/fill-tabs/{tab}", {
        params: { path: { objectApiName, id: recordId, tab } },
      }),
    ).then((outcome) => {
      if (live) {
        setLoaded(outcome.ok ? { key, view: outcome.data.data } : { key, message: outcome.failure.message });
      }
    });
    return () => {
      live = false;
    };
  }, [key, objectApiName, recordId, tab]);

  const noop = useCallback(() => {}, []);
  // The fill-in of the last answer stays drawn while a newer one is on its way, so typed cells are not torn down.
  const view = loaded?.view;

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

  if (loaded?.message) {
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
      {view.message ? <p className="hint">{view.message}</p> : null}
      {failure ? (
        <p className="form-message" role="alert">
          {failure}
        </p>
      ) : null}
      {view.state === "CAN_START" ? (
        <div>
          <button
            type="button"
            className="button"
            disabled={busy}
            onClick={() => void act(() => call(() => api.POST("/api/v1/objects/{objectApiName}/records/{id}/fill-tabs/{tab}/start", { params: { path } })))}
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
            <FillInDetail key={view.fillId} id={view.fillId} onBack={noop} embedded={{ registerLeave }} />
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
                onClick={() => void act(() => call(() => api.POST("/api/v1/objects/{objectApiName}/records/{id}/fill-tabs/{tab}/hand-over", { params: { path }, body: { userId: person } })))}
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
