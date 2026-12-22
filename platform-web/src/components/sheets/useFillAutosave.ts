"use client";

import { useEffect, useRef, useState } from "react";
import { saveFillCells, type FillOwner, type FillSummary } from "@/lib/sheets/fillApi";
import { canonicalFillSetText, type FillSet } from "@/lib/sheets/fillSet";
import type { GridDoc } from "@/lib/sheets/types";
import type { ApiFailure } from "@/lib/api/errors";

/**
 * One serialized queue for manual Save, Submit, navigation and the two-second draft debounce. It saves the cells of every
 * tab that takes a fill-in in one document (SH7): the server holds a fill-in as a whole, so a save is never one tab.
 */
export function useFillAutosave(options: {
  owner: FillOwner; grids: Readonly<Record<string, GridDoc>>; fill: FillSet; initial: FillSet; version: number;
  enabled: boolean; dirty: boolean;
  accepted(sent: FillSet, summary: FillSummary): void; refused(sent: FillSet, failure: ApiFailure): void;
}) {
  const latest = useRef(options);
  useEffect(() => { latest.current = options; });
  const version = useRef(options.version);
  const baseline = useRef(options.initial);
  const acknowledged = useRef(canonicalFillSetText(options.grids, options.initial));
  const queue = useRef<Promise<boolean> | null>(null);
  const paused = useRef(false);
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);

  const flush = async (manual = false): Promise<boolean> => {
    if (queue.current) {
      const ok = await queue.current;
      return ok ? flush(manual) : false;
    }
    if (paused.current && !manual) return false;
    if (manual) paused.current = false;
    const now = latest.current;
    const fingerprint = canonicalFillSetText(now.grids, now.fill);
    if (fingerprint === acknowledged.current) return true;
    if (!manual && !now.enabled) return false;
    setSaving(true);
    setSaved(false);
    const run = async () => {
      for (;;) {
        const snapshot = latest.current;
        const sent = snapshot.fill;
        const key = canonicalFillSetText(snapshot.grids, sent);
        if (key === acknowledged.current) return true;
        if (!manual && !snapshot.enabled) return false;
        const answer = await saveFillCells(snapshot.owner, version.current, snapshot.grids, sent);
        if (!answer.ok) {
          paused.current = true;
          latest.current.refused(sent, answer.failure);
          return false;
        }
        version.current = answer.data.version;
        baseline.current = sent;
        acknowledged.current = key;
        latest.current.accepted(sent, answer.data);
        setSaved(true);
      }
    };
    queue.current = run();
    try { return await queue.current; }
    finally { queue.current = null; setSaving(false); }
  };
  const flushRef = useRef(flush);
  useEffect(() => { flushRef.current = flush; });
  useEffect(() => {
    if (!options.enabled || !options.dirty || paused.current) return;
    const timer = setTimeout(() => { void flushRef.current(); }, 2000);
    return () => clearTimeout(timer);
  }, [options.fill, options.enabled, options.dirty, saving]);

  return { saving, saved, baseline, flush,
    rebase(next: FillSet, nextVersion: number) {
      version.current = nextVersion;
      baseline.current = next;
      acknowledged.current = canonicalFillSetText(latest.current.grids, next);
      paused.current = false;
    },
  };
}
