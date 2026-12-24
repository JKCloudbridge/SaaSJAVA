import type { ApiFailure } from "@/lib/api/errors";
import { incompleteNote, type Collected } from "@/lib/reports/reportApi";
import type { DashboardFilterView } from "./shape";

/** The lines of a refusal: each place the server named with its words, or the one message when it named none. */
export function refusalLines(failure: ApiFailure): string[] {
  const fields = Object.entries(failure.fields ?? {}).filter(([place]) => place !== "code");
  if (fields.length === 0) {
    return [failure.message];
  }
  return fields.flatMap(([place, words]) => words.map((word) => `${place.replace(/^definition\./, "")}: ${word}`));
}

/** The words for a filter's key, as the server named it. */
export function filterLabels(offered: readonly DashboardFilterView[]): Record<string, string> {
  const labels: Record<string, string> = {};
  offered.forEach((view) => {
    labels[view.key ?? ""] = view.label ?? view.key ?? "";
  });
  return labels;
}

/**
 * What goes under a tile: the note of an answer that is not whole, and what the dashboard's filters did to it in plain
 * words. Every fact is the server's (`narrowed`); this only says it.
 */
export function tileNotes(collected: Collected | undefined, labels: Record<string, string>): string[] {
  if (!collected) {
    return [];
  }
  const notes: string[] = [];
  const whole = incompleteNote(collected);
  if (whole) {
    notes.push(whole);
  }
  const narrowed = collected.narrowed;
  if (narrowed?.noData) {
    notes.push("Nothing in this report matches the filters you chose.");
  }
  const not = (narrowed?.notApplied ?? []).map((key) => (labels[key] ?? key).toLowerCase());
  if (not.length > 0) {
    notes.push(`This report cannot be narrowed by ${not.join(" or ")}, so it is shown whole.`);
  }
  return notes;
}
