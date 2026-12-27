"use client";

import { useEffect, useState } from "react";
import { getFillReferences, refreshFillReferences, type FillOwner, type FillReferences } from "@/lib/sheets/fillApi";

export interface FillReferencesProps {
  owner: FillOwner;
  /** Changes whenever the saved fill-in changes, so that what is kept is read again. */
  stamp: number;
  /** Told after a refresh kept new values, so that the page asks for the answers of its formulas again. */
  onRefreshed(): void;
}

/**
 * What a fill-in kept from cells of other templates (X1, ADR-0322): each value with the server's fixed words for its state,
 * where it came from when the server says the person may know, "the other template has changed" when a fresh read would
 * answer differently, and the filler's Refresh. Nothing here reads another template or decides who may see anything: it draws
 * the answer of `GET .../references`. A fill-in that reads nothing draws nothing.
 */
export function FillReferencesPanel({ owner, stamp, onRefreshed }: FillReferencesProps) {
  const [shown, setShown] = useState<FillReferences | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    let live = true;
    void getFillReferences(owner).then((outcome) => {
      if (live) setShown(outcome.ok ? outcome.data : null);
    });
    return () => {
      live = false;
    };
  }, [owner, stamp]);
  if (shown === null || shown.references.length === 0) return null;
  const changed = shown.references.some((one) => one.changed);
  const refresh = async () => {
    setBusy(true);
    setProblem(null);
    const outcome = await refreshFillReferences(owner);
    setBusy(false);
    if (!outcome.ok) {
      setProblem(outcome.failure.message);
      return;
    }
    setShown(outcome.data);
    onRefreshed();
  };
  return (
    <section className="card stack" aria-label="Values read from other templates" data-testid="fill-references">
      <h3>Values read from other templates</h3>
      {changed ? (
        <p className="hint" role="status" data-testid="references-changed">
          Another template has changed since these values were read. Refresh to read them again.
        </p>
      ) : null}
      <ul className="stack">
        {shown.references.map((one) => (
          <li key={`${one.sheetKey}|${one.cell}|${one.ordinal}`} data-testid="fill-reference">
            <span>{one.value ?? ""}</span> <span className="hint">{one.words}</span>
            {one.sourceStatus ? <span className="badge">{one.sourceStatus}</span> : null}
            {one.sourcePeriod ? <span className="hint"> {one.sourcePeriod}</span> : null}
            {one.sourceCount != null ? <span className="hint"> {one.sourceCount} of 12 months</span> : null}
          </li>
        ))}
      </ul>
      {problem ? (
        <p className="form-message" role="alert">
          {problem}
        </p>
      ) : null}
      {shown.canRefresh ? (
        <button type="button" className="button button-secondary" disabled={busy} onClick={() => void refresh()}>
          Refresh
        </button>
      ) : null}
    </section>
  );
}
