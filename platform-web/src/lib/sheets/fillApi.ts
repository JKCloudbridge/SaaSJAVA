import { useCallback, useEffect, useMemo, useState } from "react";
import { api } from "@/lib/api/client";
import type { ApiFailure } from "@/lib/api/errors";
import type { components } from "@/lib/api/generated/schema";
import { call, type Outcome } from "@/lib/records/call";
import { toWireSet, type FillSet } from "./fillSet";
import type { GridDoc } from "./types";

/**
 * The calls of the cells of a fill-in (Functional track FF1, ADR-0192). A fill-in belongs to one header record of one
 * object, named by the address; the browser never names the organization. Every call is made the way the record screens
 * make theirs (`call`: the forgery cookie first, one silent refresh on a 401), and what comes back is the API's own data or
 * its own failure.
 */

export type FillView = components["schemas"]["SheetFillView"];
export type FillSummary = components["schemas"]["SheetFillSummaryView"];
export type FillCalculation = components["schemas"]["SheetCalculationView"];
export type FillTabs = components["schemas"]["SheetFillTabsView"];
export type FillTab = components["schemas"]["SheetFillTabView"];

/** The record a fill-in belongs to. */
export interface FillOwner {
  object: string;
  id: string;
}

/** An answer that is a success but carries no body is not one this screen can use. */
const UNREADABLE: ApiFailure = {
  code: "UNREADABLE_RESPONSE",
  message: "The server answered in a way this application does not understand.",
};

function unwrap<T>(answer: Promise<Outcome<{ data: T } | undefined>>): Promise<Outcome<T>> {
  return answer.then((outcome): Outcome<T> => {
    if (!outcome.ok) {
      return outcome;
    }
    return outcome.data?.data === undefined ? { ok: false, failure: UNREADABLE } : { ok: true, data: outcome.data.data };
  });
}

export function getFill(owner: FillOwner): Promise<Outcome<FillView>> {
  return unwrap(
    call(() =>
      api.GET("/api/v1/sheet-fills/{fillObject}/{fillId}", {
        params: { path: { fillObject: owner.object, fillId: owner.id } },
      }),
    ),
  );
}

/**
 * The answers of the formulas of a fill-in, calculated by the server from the sheet version it is pinned to and its cells
 * (SH5, ADR-0252). Nothing calculated is stored, so asking again after a save gives the answers of what was saved.
 */
export function getFillCalculation(owner: FillOwner, sheet?: string): Promise<Outcome<FillCalculation>> {
  return unwrap(
    call(() =>
      api.GET("/api/v1/sheet-fills/{fillObject}/{fillId}/calculation", {
        params: { path: { fillObject: owner.object, fillId: owner.id }, query: sheet ? { sheet } : {} },
      }),
    ),
  );
}

/**
 * What the server says about each tab of a fill-in (SH7): its title, whether it takes a fill-in, how many required values it
 * still lacks, whether the reviewer types in it, and whether the caller may type in it now. The counts follow the cells as
 * they are stored, so they are asked for again after every save.
 */
export function getFillTabs(owner: FillOwner): Promise<Outcome<FillTabs>> {
  return unwrap(
    call(() =>
      api.GET("/api/v1/sheet-fills/{fillObject}/{fillId}/tabs", {
        params: { path: { fillObject: owner.object, fillId: owner.id } },
      }),
    ),
  );
}

/**
 * Saves the cells of a fill-in: every tab that takes a fill-in, in one document. `version` is the row version that was
 * read; a fill-in changed since is a conflict.
 */
export function saveFillCells(
  owner: FillOwner,
  version: number,
  grids: Readonly<Record<string, GridDoc>>,
  fill: FillSet,
): Promise<Outcome<FillSummary>> {
  return unwrap(
    call(() =>
      api.PUT("/api/v1/sheet-fills/{fillObject}/{fillId}/cells", {
        params: { path: { fillObject: owner.object, fillId: owner.id }, query: { version } },
        body: toWireSet(grids, fill) as never,
      }),
    ),
  );
}

/**
 * The server's answers of a fill-in's formulas, asked for again whenever the saved fill-in changes (`stamp`). Nothing is
 * asked for a sheet with no formula (`wanted` false); a failure shows nothing, and the page never claims more than it has.
 * `pending` is true from the moment the saved fill-in changed until the server has answered (or failed), so that a screen
 * can keep showing its own preview for that moment instead of a blank.
 */
export function useFillCalculation(
  owner: FillOwner,
  stamp: number,
  wanted: boolean,
  sheet?: string,
): { answer: FillCalculation | null; pending: boolean } {
  const [loaded, setLoaded] = useState<{ key: string; answer: FillCalculation | null } | null>(null);
  const key = `${owner.object}|${owner.id}|${stamp}|${sheet ?? ""}`;
  useEffect(() => {
    if (!wanted) {
      return;
    }
    let live = true;
    void getFillCalculation(owner, sheet).then((outcome) => {
      if (live) {
        setLoaded({ key, answer: outcome.ok ? outcome.data : null });
      }
    });
    return () => {
      live = false;
    };
  }, [key, owner, wanted, sheet]);
  const answered = wanted && loaded?.key === key;
  return { answer: answered ? (loaded?.answer ?? null) : null, pending: wanted && !answered };
}

/**
 * The server's answers of the formulas of the tabs of a fill-in other than the one that is open (SH7), by the key of the tab:
 * the print view of all the tabs draws them. Asked for only while `wanted` (the print view is open), again whenever the saved
 * fill-in changes, and a tab whose answers could not be had is simply not in the answer, so it is drawn without them.
 */
export function useOtherFillAnswers(
  owner: FillOwner,
  stamp: number,
  keys: readonly string[],
  wanted: boolean,
): Record<string, FillCalculation> {
  const [loaded, setLoaded] = useState<{ key: string; answers: Record<string, FillCalculation> } | null>(null);
  const list = keys.join(",");
  const key = `${owner.object}|${owner.id}|${stamp}|${list}`;
  useEffect(() => {
    if (!wanted || list === "") {
      return;
    }
    let live = true;
    void Promise.all(list.split(",").map((one) => getFillCalculation(owner, one).then((outcome) => [one, outcome] as const))).then(
      (all) => {
        if (!live) {
          return;
        }
        const answers: Record<string, FillCalculation> = {};
        for (const [one, outcome] of all) {
          if (outcome.ok) {
            answers[one] = outcome.data;
          }
        }
        setLoaded({ key, answers });
      },
    );
    return () => {
      live = false;
    };
  }, [key, list, owner, wanted]);
  return wanted && loaded?.key === key ? loaded.answers : NO_ANSWERS;
}

const NO_ANSWERS: Record<string, FillCalculation> = {};

/**
 * What the server says about each tab of a fill-in, asked for again whenever the saved fill-in changes (`stamp`). Nothing is
 * asked for a template of one tab (`wanted` false: it has no strip). A failure shows nothing: the strip is then drawn from the
 * template's own tabs without counts, and the page never claims more than it has.
 */
export function useFillTabs(owner: FillOwner, stamp: number, wanted: boolean): FillTab[] | null {
  const [loaded, setLoaded] = useState<{ key: string; tabs: FillTab[] | null } | null>(null);
  const key = `${owner.object}|${owner.id}|${stamp}`;
  useEffect(() => {
    if (!wanted) {
      return;
    }
    let live = true;
    void getFillTabs(owner).then((outcome) => {
      if (live) {
        setLoaded({ key, tabs: outcome.ok ? outcome.data.tabs : null });
      }
    });
    return () => {
      live = false;
    };
  }, [key, owner, wanted]);
  return wanted && loaded?.key === key ? loaded.tabs : null;
}

/** What a fill-in came to, with a way to ask again. */
export type FillState =
  | { status: "loading" }
  | { status: "ready"; view: FillView }
  | { status: "failed"; failure: ApiFailure };

/** One fill-in with its sheet and cells, read again whenever `refresh` or `reload` changes. */
export function useFill(owner: FillOwner, refresh = 0): { state: FillState; reload: () => void } {
  const [attempt, setAttempt] = useState(0);
  const [loaded, setLoaded] = useState<{ key: string; state: FillState } | null>(null);
  const stable = useMemo<FillOwner>(() => ({ object: owner.object, id: owner.id }), [owner.object, owner.id]);
  const key = `${stable.object}|${stable.id}|${refresh}|${attempt}`;

  useEffect(() => {
    let live = true;
    void getFill(stable).then((outcome) => {
      if (live) {
        setLoaded({
          key,
          state: outcome.ok ? { status: "ready", view: outcome.data } : { status: "failed", failure: outcome.failure },
        });
      }
    });
    return () => {
      live = false;
    };
  }, [key, stable]);

  const reload = useCallback(() => setAttempt((value) => value + 1), []);
  return { state: loaded?.key === key ? loaded.state : { status: "loading" }, reload };
}

export type FillReferences = components["schemas"]["SheetFillReferencesView"];
export type FillReference = components["schemas"]["SheetFillReferenceView"];

/** What a fill-in holds for each cell it reads from another template (X1, ADR-0322); asking changes nothing. */
export function getFillReferences(owner: FillOwner): Promise<Outcome<FillReferences>> {
  return unwrap(
    call(() =>
      api.GET("/api/v1/sheet-fills/{fillObject}/{fillId}/references", {
        params: { path: { fillObject: owner.object, fillId: owner.id } },
      }),
    ),
  );
}

/** The filler's own act: read the cells of other templates again and keep what is read. */
export function refreshFillReferences(owner: FillOwner): Promise<Outcome<FillReferences>> {
  return unwrap(
    call(() =>
      api.POST("/api/v1/sheet-fills/{fillObject}/{fillId}/references/refresh", {
        params: { path: { fillObject: owner.object, fillId: owner.id } },
      }),
    ),
  );
}
