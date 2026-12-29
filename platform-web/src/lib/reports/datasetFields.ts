import type { BuilderState, DimensionPick, MeasurePick } from "./builderState";
import { defaultTitle } from "./chartModel";
import type { ApprovalDataset, ObjectDataset, ObjectField, TemplateDataset } from "./types";

/**
 * What a dataset offers a person who builds a report (R2), read from the description the server gave: its dimensions and
 * measures with the roles the server named, the ways of totalling, the words for the columns. Nothing here is a list of
 * the browser's own: a field, a way of totalling or a comparison that the description does not carry is not offered.
 */

export type DatasetInfo =
  | { kind: "TEMPLATE"; description: TemplateDataset }
  | { kind: "OBJECT"; description: ObjectDataset }
  | { kind: "APPROVAL"; description: ApprovalDataset };

/** A chip of the fields panel and what it adds. */
export interface FieldChoice {
  key: string;
  label: string;
  title?: string;
  dimension?: DimensionPick;
  measure?: MeasurePick;
}

export function dimensionChoices(info: DatasetInfo): FieldChoice[] {
  switch (info.kind) {
    case "TEMPLATE":
      return (info.description.fields ?? [])
        .filter((field) => field.role === "DIMENSION" && field.name)
        .map((field) => ({ key: field.name ?? "", label: defaultTitle(field.name ?? ""), dimension: { field: field.name ?? "" } }));
    case "OBJECT":
      return (info.description.fields ?? [])
        .filter((field) => field.role === "DIMENSION" && field.name)
        .map((field) => ({
          key: field.name ?? "",
          label: field.label ?? field.name ?? "",
          title: (field.grains?.length ?? 0) > 0 ? "A day or a time can be cut by day, month or year" : undefined,
          dimension: { field: field.name ?? "", grain: firstGrain(field) },
        }));
    case "APPROVAL":
      return (info.description.keys ?? []).map((key) => ({
        key: key.name ?? "",
        label: key.label ?? key.name ?? "",
        dimension: { field: key.name ?? "" },
      }));
  }
}

/** A month is the cut a chart of a date usually wants; else the first the server lists. */
function firstGrain(field: ObjectField): string | undefined {
  const grains = field.grains ?? [];
  return grains.includes("MONTH") ? "MONTH" : grains[0];
}

export function measureChoices(info: DatasetInfo): FieldChoice[] {
  switch (info.kind) {
    case "TEMPLATE": {
      const choices: FieldChoice[] = [];
      for (const label of info.description.labels ?? []) {
        if (label.removed || !label.id) {
          continue;
        }
        const words = label.display ?? label.name ?? label.id;
        choices.push({ key: label.id, label: words, measure: { ref: label.id, part: "VALUE" } });
        if (label.targetLabel) {
          choices.push({
            key: `${label.id}:target`,
            label: `${words} (target)`,
            measure: { ref: label.id, part: "TARGET" },
          });
        }
      }
      return choices;
    }
    case "OBJECT": {
      const choices: FieldChoice[] = [{ key: "", label: "Count of records", measure: { ref: "", aggregate: "COUNT" } }];
      for (const field of info.description.fields ?? []) {
        const totals = field.totals ?? [];
        if (field.name && totals.length > 0) {
          choices.push({ key: field.name, label: field.label ?? field.name, measure: { ref: field.name, aggregate: totals[0] } });
        }
      }
      return choices;
    }
    case "APPROVAL":
      return (info.description.totals ?? []).map((total) => ({
        key: total.name ?? "",
        label: total.label ?? total.name ?? "",
        measure: { ref: total.name ?? "" },
      }));
  }
}

/** The ways a measure can be totalled, from the description; none to choose for an approval total or a count. */
export function aggregatesFor(info: DatasetInfo, pick: MeasurePick): string[] {
  switch (info.kind) {
    case "TEMPLATE":
      return info.description.aggregates ?? [];
    case "OBJECT": {
      if (pick.ref === "") {
        return [];
      }
      return (info.description.fields ?? []).find((field) => field.name === pick.ref)?.totals ?? [];
    }
    case "APPROVAL":
      return [];
  }
}

/** The ways a day or a time can be cut, for the dimension of an object report. */
export function grainsFor(info: DatasetInfo, pick: DimensionPick): string[] {
  return info.kind === "OBJECT"
    ? ((info.description.fields ?? []).find((field) => field.name === pick.field)?.grains ?? [])
    : [];
}

/** The fields an object report can have a condition on: the ones the server says take at least one comparison. */
export function conditionFields(info: DatasetInfo): ObjectField[] {
  return info.kind === "OBJECT" ? (info.description.fields ?? []).filter((field) => (field.comparisons?.length ?? 0) > 0) : [];
}

/** How many things to group by and to total the dataset takes, when it says (the server judges it either way). */
export function limitsOf(info: DatasetInfo): { dimensions: number; measures: number } {
  if (info.kind === "OBJECT") {
    return { dimensions: info.description.limits?.maxKeys ?? 3, measures: info.description.limits?.maxTotals ?? 8 };
  }
  if (info.kind === "APPROVAL") {
    return { dimensions: info.description.maxKeys ?? 3, measures: 8 };
  }
  return { dimensions: 3, measures: 8 };
}

function lower(text: string): string {
  return text.toLowerCase().replaceAll("_", " ");
}

/**
 * The words for each column of the answer: the title a person typed for a measure, else the name of the label or field,
 * with how it is totalled. A chart uses these for its legend, its table and its tooltip.
 */
export function titlesOf(state: BuilderState, info: DatasetInfo | undefined): Record<string, string> {
  const titles: Record<string, string> = {};
  if (!info) {
    return titles;
  }
  const dimensions = dimensionChoices(info);
  const measures = measureChoices(info);
  state.dimensions.forEach((pick, at) => {
    const name = info.kind === "OBJECT" ? `k${at}` : pick.field;
    const label = dimensions.find((one) => one.dimension?.field === pick.field)?.label ?? defaultTitle(pick.field);
    titles[name] = pick.title?.trim() ? pick.title.trim() : pick.grain ? `${label} (${lower(pick.grain)})` : label;
  });
  state.measures.forEach((pick, at) => {
    const name = info.kind === "OBJECT" ? `t${at}` : info.kind === "APPROVAL" ? pick.ref : `m${at}`;
    const base = measures.find((one) => one.measure?.ref === pick.ref && (one.measure.part ?? "VALUE") === (pick.part ?? "VALUE"))?.label
      ?? (pick.ref === "" ? "Records" : defaultTitle(pick.ref));
    const how = info.kind === "OBJECT" && pick.ref !== "" && pick.aggregate ? ` (${lower(pick.aggregate)})` : "";
    titles[name] = pick.title?.trim() ? pick.title.trim() : `${base}${how}`;
  });
  return titles;
}
