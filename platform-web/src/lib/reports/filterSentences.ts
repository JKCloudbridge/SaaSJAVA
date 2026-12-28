import type { BuilderState } from "./builderState";
import type { DatasetInfo } from "./datasetFields";

/** One condition in use as the short sentence a person reads, and what removing it does to the choices. */
export interface FilterSentence {
  key: string;
  text: string;
  remove: (state: BuilderState) => BuilderState;
}

function words(list: readonly string[]): string {
  return list.join(", ");
}

/**
 * The conditions of a template or approval report that are in use, one short sentence each (B2, "Plants: A, B"), so the
 * Filters tab lists them and each can be taken away. The conditions of an object report are rows of the editor itself and
 * are not repeated here. Pure: it reads the choices and says nothing the dataset did not offer.
 */
export function filterSentences(state: BuilderState, info: DatasetInfo | undefined): FilterSentence[] {
  if (!info || info.kind === "OBJECT") {
    return [];
  }
  if (info.kind === "APPROVAL") {
    return state.statuses.length === 0
      ? []
      : [{ key: "statuses", text: `States: ${words(state.statuses.map((one) => one.toLowerCase()))}`, remove: (s) => ({ ...s, statuses: [] }) }];
  }
  const f = state.filters;
  const out: FilterSentence[] = [];
  const clear = (patch: Partial<BuilderState["filters"]>) => (s: BuilderState): BuilderState => ({ ...s, filters: { ...s.filters, ...patch } });
  if ((f.plants ?? []).length > 0) {
    out.push({ key: "plants", text: `Plants: ${words(f.plants ?? [])}`, remove: clear({ plants: undefined }) });
  }
  if (f.fromMonth) {
    out.push({ key: "fromMonth", text: `From month ${f.fromMonth}`, remove: clear({ fromMonth: undefined }) });
  }
  if (f.toMonth) {
    out.push({ key: "toMonth", text: `To month ${f.toMonth}`, remove: clear({ toMonth: undefined }) });
  }
  if ((f.financialYears ?? []).length > 0) {
    out.push({ key: "financialYears", text: `Financial years: ${words(f.financialYears ?? [])}`, remove: clear({ financialYears: undefined }) });
  }
  if (f.valueFrom) {
    out.push({ key: "valueFrom", text: `Smallest value ${f.valueFrom}`, remove: clear({ valueFrom: undefined }) });
  }
  if (f.valueTo) {
    out.push({ key: "valueTo", text: `Largest value ${f.valueTo}`, remove: clear({ valueTo: undefined }) });
  }
  if ((f.statuses ?? []).length > 0) {
    out.push({ key: "statuses", text: `States: ${words((f.statuses ?? []).map((one) => one.toLowerCase()))}`, remove: clear({ statuses: undefined }) });
  }
  return out;
}
