"use client";

import { useEffect, useRef, useState } from "react";
import type { Outcome } from "@/lib/records/call";
import type { ApiFailure } from "@/lib/api/errors";
import type { Collected } from "./reportApi";

export interface CollectedState {
  /** What the last good answer gave; kept while a newer question is on its way, so the chart does not blink away. */
  collected?: Collected;
  loading: boolean;
  failure?: ApiFailure;
}

/**
 * Asks for the rows of a report whenever `key` changes and keeps the answer of the latest question only: an answer that
 * arrives after a newer question was asked is dropped, so a quick series of clicks can never leave the chart drawn from
 * an older choice. A refusal is kept with the last good rows still showing. `load` null means nothing to ask yet.
 *
 * @param key names the question (its body as text): the same key never asks twice
 * @param delay a pause before asking, so typing a title does not ask once for each letter
 */
export function useCollected(load: (() => Promise<Outcome<Collected>>) | null, key: string, delay = 0): CollectedState {
  const [state, setState] = useState<CollectedState>({ loading: false });
  const asked = useRef(0);

  useEffect(() => {
    const turn = ++asked.current;
    // Everything that sets state happens after a pause (a timer), never while the effect runs.
    const timer = setTimeout(
      async () => {
        if (!load) {
          setState({ loading: false });
          return;
        }
        setState((before) => ({ ...before, loading: true }));
        const answer = await load();
        if (turn !== asked.current) {
          return;
        }
        setState((before) =>
          answer.ok
            ? { collected: answer.data, loading: false }
            : { collected: before.collected, loading: false, failure: answer.failure },
        );
      },
      load ? delay : 0,
    );
    return () => clearTimeout(timer);
    // The question is named by `key`: a new closure with the same key is the same question and is not asked again.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, delay]);

  return state;
}
