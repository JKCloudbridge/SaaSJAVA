import type { ReportNarrowing } from "@/lib/reports/types";
import { CHOICE_FILTER, FORM_FILTER, PICK_FILTER, RANGE_FILTER, type DashboardFilterStart, type DashboardFilterView } from "./shape";

/**
 * What a person who looks at a dashboard has chosen for its filters (R3, ADR-0316), and what is sent for it. The browser
 * only turns a choice into the words of the request: which filters exist, what they offer and what they do to a tile is
 * the server's. It never filters a number.
 */
export interface FilterValues {
  /** The values of a choice filter, by the filter's key. */
  choices: Record<string, string[]>;
  /** The first and the last month of a range filter, by the filter's key. */
  ranges: Record<string, { from: string; to: string }>;
}

export const NO_FILTERS: FilterValues = { choices: {}, ranges: {} };

/** The values the dashboard starts with. */
export function startingValues(starts: readonly DashboardFilterStart[], offered: readonly DashboardFilterView[]): FilterValues {
  const values: FilterValues = { choices: {}, ranges: {} };
  for (const start of starts) {
    const view = offered.find((one) => one.key === start.dimension);
    if ((view?.kind === CHOICE_FILTER || view?.kind === PICK_FILTER) && (start.plants ?? []).length > 0) {
      values.choices[start.dimension ?? ""] = [...(start.plants ?? [])];
    } else if (view?.kind === RANGE_FILTER && start.fromMonth && start.toMonth) {
      values.ranges[start.dimension ?? ""] = { from: start.fromMonth, to: start.toMonth };
    }
  }
  return values;
}

/**
 * The narrowing a run asks for, or none. A range counts only when both months are chosen (the server asks for both); a
 * half-chosen range is not sent and {@link incompleteRanges} names it so the screen can say so. A filter in `skip` is
 * left out: the server said a report cannot be narrowed by it, so asking again would only repeat the answer.
 */
export function narrowingOf(values: FilterValues, offered: readonly DashboardFilterView[], skip: readonly string[] = []): ReportNarrowing | undefined {
  const narrowing: ReportNarrowing = {};
  for (const view of offered) {
    const key = view.key ?? "";
    if (skip.includes(key)) {
      continue;
    }
    const chosen = values.choices[key] ?? [];
    if (view.kind === CHOICE_FILTER && chosen.length > 0) {
      // The documents are told apart from the plants by the key the server gave their filter; every other choice is
      // a choice of plants, as it was before the documents were offered.
      if (key === FORM_FILTER) {
        narrowing.forms = [...chosen];
      } else {
        narrowing.plants = [...chosen];
      }
    }
    // A single pick travels apart from the plants and the documents: the filter and its one code.
    if (view.kind === PICK_FILTER && chosen.length > 0 && chosen[0]) {
      narrowing.choices = { ...(narrowing.choices ?? {}), [key]: [chosen[0]] };
    }
    const range = values.ranges[key];
    if (view.kind === RANGE_FILTER && range && range.from && range.to) {
      narrowing.fromMonth = range.from;
      narrowing.toMonth = range.to;
    }
  }
  return narrowing.plants || narrowing.forms || narrowing.fromMonth || narrowing.choices ? narrowing : undefined;
}

/** The ranges with one month only. */
export function incompleteRanges(values: FilterValues): string[] {
  return Object.entries(values.ranges).filter(([, range]) => Boolean(range.from) !== Boolean(range.to)).map(([key]) => key);
}

/** Names a question: the same narrowing is the same question, so it is never asked twice. */
export function narrowingKey(narrowing: ReportNarrowing | undefined): string {
  return narrowing
    ? JSON.stringify([
        narrowing.plants ?? [],
        narrowing.fromMonth ?? "",
        narrowing.toMonth ?? "",
        narrowing.forms ?? [],
        Object.entries(narrowing.choices ?? {}).sort(([a], [b]) => a.localeCompare(b)),
      ])
    : "";
}

/** What the starting values of a filter become when the person edits them in the builder. */
export function startOf(key: string, view: DashboardFilterView, values: FilterValues): DashboardFilterStart {
  if (view.kind === RANGE_FILTER) {
    const range = values.ranges[key];
    return { dimension: key, plants: [], ...(range?.from && range.to ? { fromMonth: range.from, toMonth: range.to } : {}) };
  }
  return { dimension: key, plants: values.choices[key] ?? [] };
}

/** The address of a person's choices, and back, so a filtered dashboard can be linked to. */
export function toParams(values: FilterValues): URLSearchParams {
  const params = new URLSearchParams();
  for (const [key, chosen] of Object.entries(values.choices)) {
    if (chosen.length > 0) {
      params.set(`c.${key}`, chosen.join(","));
    }
  }
  for (const [key, range] of Object.entries(values.ranges)) {
    if (range.from || range.to) {
      params.set(`r.${key}`, `${range.from}~${range.to}`);
    }
  }
  return params;
}

export function fromParams(params: URLSearchParams): FilterValues | undefined {
  const values: FilterValues = { choices: {}, ranges: {} };
  let any = false;
  params.forEach((value, name) => {
    if (name.startsWith("c.")) {
      values.choices[name.slice(2)] = value.split(",").filter(Boolean);
      any = true;
    } else if (name.startsWith("r.")) {
      const [from = "", to = ""] = value.split("~");
      values.ranges[name.slice(2)] = { from, to };
      any = true;
    }
  });
  return any ? values : undefined;
}
