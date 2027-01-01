import { takesNoValue } from "@/lib/records/queryModel";
import { move, removeAt } from "@/lib/builder/reorder";
import { DecimalText } from "@/lib/records/json";
import type {
  DatasetKind,
  ObjectField,
  QueryFilterNode,
  ReportChartDescription,
  ReportChartKind,
  ReportDefinitionBody,
  ReportDefinitionView,
  ReportFilters,
} from "./types";

/**
 * What a person has chosen while building a report (R2, ADR-0315), as a plain value, and the two ways to turn it: into the
 * body a saved report has (the same body the preview and the save take, so there is one shape and no second code path),
 * and back from a saved report. Pure: no React, no router, no API.
 *
 * <p>It holds no rule of the engine. It does not know which comparison a field takes or which totals a kind of dataset
 * has: the screens offer what the dataset descriptions say, and the server judges everything that is sent. What it does
 * know is the convention of the columns of an answer (`m0`, `k0`, `t0`, a key by its name), which the API documents.
 */

export type DatasetRef =
  | { kind: "TEMPLATE"; templateId: string }
  | { kind: "OBJECT"; object: string }
  | { kind: "APPROVAL"; object: string }
  | { kind: "SYSTEM"; object: string };

/** A thing to group by: a dimension of a template, a field of an object (with how a day is cut), a key of the approvals. */
export interface DimensionPick {
  field: string;
  grain?: string;
  /** The words a person gave it ("Rename"), kept in the saved report; none reads it by its own name. */
  title?: string;
}

/**
 * A thing to total: a label of a template (`ref` is its permanent identifier), a field of an object (`ref` is empty for a
 * count of records) or a total of the approvals.
 */
export interface MeasurePick {
  ref: string;
  part?: "VALUE" | "TARGET";
  aggregate?: string;
  scale?: number;
  title?: string;
}

/** One condition on the records of an object, as the text a person typed. */
export interface ConditionRow {
  field: string;
  op: string;
  text: string;
  text2: string;
  /** How the typed text is written to the API: a number keeps its digits, a yes or no is a boolean. */
  valueKind: "number" | "boolean" | "text";
}

export interface ChartChoices {
  kind: string;
  title: string;
  subtitle: string;
  xTitle: string;
  yTitle: string;
  /** The dimension on the axis when there are two (the other makes the series). */
  axis: string;
  colours: Record<string, number>;
  decimals: number | null;
  /** The numbers at which a heat map changes colour, as typed (separated by commas); the server judges them. */
  bands: string;
}

/**
 * A second template added to a template report: its totals are matched to the first template's groups on the plant and the
 * month. `words` also asks for the word that stands with the plan of each plant and month (a dimension named `PLAN`).
 */
export interface JoinChoice {
  templateId: string;
  measures: MeasurePick[];
  words: boolean;
}

/** The name of the dimension that holds the word of the plan; the server names it so. */
export const PLAN_COLUMN = "PLAN";

export interface OrderChoice {
  column: string;
  descending: boolean;
}

/** The table of a system dataset a report shows, with the columns its answer has (the dataset's own description). */
export interface SystemChoice {
  table: string;
  columns: Column[];
}

export interface BuilderState {
  id?: string;
  version?: number;
  dataset: DatasetRef | null;
  name: string;
  scope: "PERSONAL" | "SHARED";
  dimensions: DimensionPick[];
  measures: MeasurePick[];
  /** The conditions of a template report. */
  filters: ReportFilters;
  /** The conditions of an object report, and the ones this screen cannot edit, kept as they were. */
  rows: ConditionRow[];
  rawFilter?: QueryFilterNode;
  /** The states of an approval report. */
  statuses: string[];
  order: OrderChoice | null;
  chart: ChartChoices;
  /** The table of a system report: it has no fields to choose, only a table and a chart. */
  system: SystemChoice | null;
  /** The template added to a template report, none for a report on one template. */
  join: JoinChoice | null;
}

export interface Column {
  name: string;
  dimension: boolean;
}

export const NO_CHART: ChartChoices = {
  kind: "",
  title: "",
  subtitle: "",
  xTitle: "",
  yTitle: "",
  axis: "",
  colours: {},
  decimals: null,
  bands: "",
};

export function emptyState(dataset: DatasetRef | null = null): BuilderState {
  return {
    dataset,
    name: "",
    scope: "PERSONAL",
    dimensions: [],
    measures: [],
    filters: {},
    rows: [],
    statuses: [],
    order: null,
    chart: { ...NO_CHART },
    system: null,
    join: null,
  };
}

// ---- the columns of the answer ----

/** The columns the answer will have, named as the server names them. */
export function columnsOf(state: BuilderState): Column[] {
  const kind = state.dataset?.kind;
  if (kind === "SYSTEM") {
    return state.system?.columns ?? [];
  }
  if (kind === "OBJECT") {
    return [
      ...state.dimensions.map((_, at) => ({ name: `k${at}`, dimension: true })),
      ...state.measures.map((_, at) => ({ name: `t${at}`, dimension: false })),
    ];
  }
  if (kind === "APPROVAL") {
    return [
      ...state.dimensions.map((pick) => ({ name: pick.field, dimension: true })),
      ...state.measures.map((pick) => ({ name: pick.ref, dimension: false })),
    ];
  }
  return [
    ...state.dimensions.map((pick) => ({ name: pick.field, dimension: true })),
    ...state.measures.map((_, at) => ({ name: `m${at}`, dimension: false })),
    ...(state.join?.measures ?? []).map((_, at) => ({ name: `j${at}`, dimension: false })),
    ...(state.join?.words ? [{ name: PLAN_COLUMN, dimension: true }] : []),
  ];
}

// ---- the chart ----

export function fits(spec: ReportChartKind, columns: readonly Column[]): boolean {
  const dimensions = columns.filter((column) => column.dimension).length;
  const totals = columns.length - dimensions;
  return (
    dimensions >= (spec.minDimensions ?? 0) &&
    dimensions <= (spec.maxDimensions ?? 0) &&
    totals >= (spec.minMeasures ?? 0) &&
    totals <= (spec.maxMeasures ?? 0)
  );
}

function text(value: string): string | undefined {
  const trimmed = value.trim();
  return trimmed === "" ? undefined : trimmed;
}

/**
 * The description of the chart the choices stand for, with its roles given from the kind's own list of parts: the axis is
 * the first dimension (or the one chosen, when there are two), the other dimension makes the series, a total is a bar, a
 * line or the target as the kind says. Undefined when no kind is chosen or the kind is unknown.
 */
export function chartOf(state: BuilderState, kinds: readonly ReportChartKind[]): ReportChartDescription | undefined {
  const choices = state.chart;
  const spec = kinds.find((one) => one.key === choices.kind);
  if (!spec) {
    return undefined;
  }
  const columns = columnsOf(state);
  const dimensions = columns.filter((column) => column.dimension).map((column) => column.name);
  const totals = columns.filter((column) => !column.dimension).map((column) => column.name);
  const roles = spec.roles ?? [];
  const axis = roles.includes("AXIS") ? (dimensions.includes(choices.axis) ? choices.axis : dimensions[0]) : undefined;
  const split = roles.includes("SPLIT") ? dimensions.find((name) => name !== axis) : undefined;
  // A third thing to group by is what a heat map writes in its cells.
  const mark = roles.includes("MARK") ? dimensions.find((name) => name !== axis && name !== split) : undefined;
  const drawn = split ? totals.slice(0, 1) : totals;
  const colours = Object.fromEntries(Object.entries(choices.colours).filter(([name]) => totals.includes(name)));
  return {
    kind: spec.key,
    title: text(choices.title),
    subtitle: text(choices.subtitle),
    xTitle: text(choices.xTitle),
    yTitle: text(choices.yTitle),
    axis,
    split,
    mark,
    bars: roles.includes("BARS") ? (spec.key === "ACTUAL_VS_TARGET" ? totals.slice(0, 1) : drawn) : undefined,
    lines: roles.includes("LINES") ? drawn : undefined,
    target: roles.includes("TARGET") ? totals[1] : undefined,
    value: roles.includes("VALUE") ? totals[0] : undefined,
    colours: Object.keys(colours).length > 0 ? colours : undefined,
    titles: columnTitles(state),
    decimals: choices.decimals ?? undefined,
    bands: roles.includes("BANDS") ? emptyToUndefined(choices.bands.split(/[,\s]+/).filter((band) => band !== "")) : undefined,
  };
}

/** The name a column of the answer has for a dimension or a total at a position; none for a total of a template (it has its own title). */
function columnName(state: BuilderState, zone: "dimensions" | "measures", at: number): string | undefined {
  const kind = state.dataset?.kind;
  if (zone === "dimensions") {
    return kind === "OBJECT" ? `k${at}` : state.dimensions[at]?.field;
  }
  if (kind === "OBJECT") {
    return `t${at}`;
  }
  return kind === "APPROVAL" ? state.measures[at]?.ref : undefined;
}

/**
 * The words a person gave to columns ("Rename"), by the name the chart gives each column, so a saved report draws them
 * wherever it is placed. A total of a template keeps its own title (the saved shape it always had), so it is not here.
 */
function columnTitles(state: BuilderState): Record<string, string> | undefined {
  const out: Record<string, string> = {};
  state.dimensions.forEach((pick, at) => {
    const name = columnName(state, "dimensions", at);
    if (name && text(pick.title ?? "")) {
      out[name] = text(pick.title ?? "")!;
    }
  });
  state.measures.forEach((pick, at) => {
    const name = columnName(state, "measures", at);
    if (name && text(pick.title ?? "")) {
      out[name] = text(pick.title ?? "")!;
    }
  });
  return Object.keys(out).length > 0 ? out : undefined;
}

/** The words of a saved report's columns given back to what was chosen. */
function applyTitles(state: BuilderState, titles: Readonly<Record<string, string>> | undefined): void {
  if (!titles) {
    return;
  }
  state.dimensions = state.dimensions.map((pick, at) => {
    const words = titles[columnName(state, "dimensions", at) ?? ""];
    return words ? { ...pick, title: words } : pick;
  });
  state.measures = state.measures.map((pick, at) => {
    const words = titles[columnName(state, "measures", at) ?? ""];
    return words ? { ...pick, title: words } : pick;
  });
}

/**
 * The kind to draw when the one chosen does not fit what is chosen now (a person added a second thing to group by): the
 * first kind of the registry that fits, except actual against target, which is chosen only for a second total that is a
 * target. Nothing fits: the table.
 */
export function reconcileKind(state: BuilderState, kinds: readonly ReportChartKind[]): string {
  const columns = columnsOf(state);
  const current = kinds.find((one) => one.key === state.chart.kind);
  if (current && fits(current, columns)) {
    return current.key ?? "";
  }
  const second = state.measures[1];
  // A heat map is chosen by a person, never for them: three things to group by are shown as a table until they choose.
  const choice = kinds.find((one) => one.key !== "TABLE" && one.key !== "HEAT_MAP" && fits(one, columns)
    && (one.key !== "ACTUAL_VS_TARGET" || second?.part === "TARGET"));
  return choice?.key ?? kinds.find((one) => one.key === "TABLE")?.key ?? "";
}

// ---- the body ----

function emptyToUndefined<T>(list: readonly T[]): T[] | undefined {
  return list.length === 0 ? undefined : [...list];
}

/** The conditions of an object report as the closed filter of the API; incomplete rows are left out. */
export function filterOf(state: BuilderState): QueryFilterNode | undefined {
  if (state.rawFilter) {
    return state.rawFilter;
  }
  const items: QueryFilterNode[] = [];
  for (const row of state.rows) {
    const values = valuesOf(row);
    if (values) {
      items.push({ op: row.op, field: row.field, values });
    }
  }
  if (items.length === 0) {
    return undefined;
  }
  return items.length === 1 ? items[0] : { op: "AND", items };
}

function coerce(row: ConditionRow, text: string): unknown {
  const typed = text.trim();
  if (row.valueKind === "number") {
    return /^-?\d+(\.\d+)?$/.test(typed) ? new DecimalText(typed) : typed;
  }
  return row.valueKind === "boolean" ? typed === "true" : typed;
}

function valuesOf(row: ConditionRow): unknown[] | null {
  if (takesNoValue(row.op)) {
    return [];
  }
  switch (row.op) {
    case "BETWEEN":
      return row.text.trim() === "" || row.text2.trim() === "" ? null : [coerce(row, row.text), coerce(row, row.text2)];
    case "IN": {
      const parts = row.text.split(/[\n,]/).map((part) => part.trim()).filter((part) => part !== "");
      return parts.length === 0 ? null : parts.map((part) => coerce(row, part));
    }
    default:
      return row.text.trim() === "" && row.valueKind !== "boolean" ? null : [coerce(row, row.text)];
  }
}

/** The body of the API for what is chosen: what a save keeps and a preview asks. */
export function toBody(state: BuilderState, kinds: readonly ReportChartKind[]): ReportDefinitionBody {
  const chart = chartOf(state, kinds);
  const dataset = state.dataset;
  if (dataset?.kind === "SYSTEM") {
    return {
      formatVersion: 1,
      dataset: { kind: "SYSTEM", object: dataset.object },
      systemQuestion: { table: state.system?.table },
      chart,
    };
  }
  if (dataset?.kind === "OBJECT") {
    const order = state.order;
    return {
      formatVersion: 1,
      dataset: { kind: "OBJECT", object: dataset.object },
      objectQuestion: {
        filter: filterOf(state),
        keys: state.dimensions.map((pick) => ({ field: pick.field, grain: pick.grain })),
        totals: state.measures.map((pick) => ({ field: pick.ref === "" ? undefined : pick.ref, aggregate: pick.aggregate })),
        order: order ? [orderTermOf(order)] : undefined,
      },
      chart,
    };
  }
  if (dataset?.kind === "APPROVAL") {
    return {
      formatVersion: 1,
      dataset: { kind: "APPROVAL", object: dataset.object },
      approvalQuestion: {
        statuses: emptyToUndefined(state.statuses),
        keys: state.dimensions.map((pick) => pick.field),
        totals: state.measures.map((pick) => pick.ref),
      },
      chart,
    };
  }
  return {
    formatVersion: 1,
    dataset: { kind: "TEMPLATE" },
    dimensions: state.dimensions.map((pick) => pick.field),
    measures: state.measures.map((pick) => ({
      label: pick.ref,
      part: pick.part === "TARGET" ? "TARGET" : undefined,
      aggregate: pick.aggregate || undefined,
      scale: pick.scale === 100 ? 100 : undefined,
      title: text(pick.title ?? ""),
    })),
    conditions: state.filters,
    sort: state.order ? [{ key: state.order.column, descending: state.order.descending }] : undefined,
    chart,
    join: joinOf(state.join),
  };
}

/** The added template as the API takes it; none until a template and at least one total are chosen. */
function joinOf(join: JoinChoice | null): ReportDefinitionBody["join"] {
  if (!join || join.templateId === "" || join.measures.length === 0) {
    return undefined;
  }
  return {
    templateId: join.templateId,
    measures: join.measures.map((pick) => ({
      label: pick.ref,
      part: pick.part === "TARGET" ? "TARGET" : undefined,
      aggregate: pick.aggregate || undefined,
      scale: pick.scale === 100 ? 100 : undefined,
      title: text(pick.title ?? ""),
    })),
    words: join.words ? true : undefined,
  };
}

function orderTermOf(order: OrderChoice) {
  const total = order.column.startsWith("t");
  return { total, index: Number(order.column.slice(1)), descending: order.descending };
}

// ---- from a saved report ----

function rowsOf(node: QueryFilterNode | undefined, fields: ReadonlyMap<string, ObjectField>): { rows: ConditionRow[]; raw?: QueryFilterNode } {
  if (!node) {
    return { rows: [] };
  }
  const leaves = node.op === "AND" ? (node.items ?? []) : [node];
  const rows: ConditionRow[] = [];
  for (const leaf of leaves) {
    if (!leaf.field || leaf.items) {
      return { rows: [], raw: node };
    }
    const values = (leaf.values ?? []).map((value) => String(value));
    rows.push({
      field: leaf.field,
      op: leaf.op,
      text: leaf.op === "IN" ? values.join(", ") : (values[0] ?? ""),
      text2: values[1] ?? "",
      valueKind: valueKindOf(fields.get(leaf.field)),
    });
  }
  return { rows };
}

/** How a typed value of this field is written to the API, from what the dataset says of it (a number or a yes or no). */
export function valueKindOf(field: ObjectField | undefined): ConditionRow["valueKind"] {
  if (field?.role === "MEASURE") {
    return "number";
  }
  return field?.type === "BOOLEAN" ? "boolean" : "text";
}

/** What is chosen, from a saved report. `fields` are the fields of an object report's dataset, when it is one. */
export function fromView(
  view: ReportDefinitionView,
  fields: readonly ObjectField[] = [],
  systemColumns: readonly Column[] = [],
): BuilderState {
  const body = view.definition ?? {};
  const kind = (body.dataset?.kind ?? "TEMPLATE") as DatasetKind;
  const state = emptyState(
    kind === "TEMPLATE" ? { kind, templateId: view.templateId ?? "" } : { kind, object: body.dataset?.object ?? "" },
  );
  state.id = view.id;
  state.version = view.version;
  state.name = view.name ?? "";
  state.scope = view.scope === "SHARED" ? "SHARED" : "PERSONAL";
  if (kind === "SYSTEM") {
    state.system = { table: body.systemQuestion?.table ?? "", columns: [...systemColumns] };
  } else if (kind === "OBJECT") {
    const question = body.objectQuestion;
    state.dimensions = (question?.keys ?? []).map((key) => ({ field: key.field ?? "", grain: key.grain }));
    state.measures = (question?.totals ?? []).map((total) => ({ ref: total.field ?? "", aggregate: total.aggregate }));
    const parsed = rowsOf(question?.filter, new Map(fields.map((field) => [field.name ?? "", field])));
    state.rows = parsed.rows;
    state.rawFilter = parsed.raw;
    const term = question?.order?.[0];
    state.order = term ? { column: `${term.total ? "t" : "k"}${term.index ?? 0}`, descending: Boolean(term.descending) } : null;
  } else if (kind === "APPROVAL") {
    const question = body.approvalQuestion;
    state.dimensions = (question?.keys ?? []).map((key) => ({ field: key }));
    state.measures = (question?.totals ?? []).map((total) => ({ ref: total }));
    state.statuses = [...(question?.statuses ?? [])];
  } else {
    state.dimensions = (body.dimensions ?? []).map((field) => ({ field }));
    state.measures = (body.measures ?? []).map((measure) => ({
      ref: measure.label ?? "",
      part: measure.part === "TARGET" ? "TARGET" : "VALUE",
      aggregate: measure.aggregate,
      scale: measure.scale,
      title: measure.title,
    }));
    state.filters = body.conditions ?? {};
    state.join = body.join
      ? {
          templateId: body.join.templateId ?? "",
          measures: (body.join.measures ?? []).map((measure) => ({
            ref: measure.label ?? "",
            part: measure.part === "TARGET" ? "TARGET" : "VALUE",
            aggregate: measure.aggregate,
            scale: measure.scale,
            title: measure.title,
          })),
          words: Boolean(body.join.words),
        }
      : null;
    const sort = body.sort?.[0];
    state.order = sort ? { column: sort.key ?? "", descending: Boolean(sort.descending) } : null;
  }
  const chart = body.chart;
  if (chart) {
    state.chart = {
      kind: chart.kind ?? "",
      title: chart.title ?? "",
      subtitle: chart.subtitle ?? "",
      xTitle: chart.xTitle ?? "",
      yTitle: chart.yTitle ?? "",
      axis: chart.axis ?? "",
      colours: { ...(chart.colours ?? {}) },
      decimals: chart.decimals ?? null,
      bands: (chart.bands ?? []).join(", "),
    };
    applyTitles(state, chart.titles);
  }
  return state;
}

// ---- changing the choices ----

export function addDimension(state: BuilderState, pick: DimensionPick, most: number): BuilderState {
  if (state.dimensions.length >= most || state.dimensions.some((one) => one.field === pick.field && one.grain === pick.grain)) {
    return state;
  }
  return { ...state, dimensions: [...state.dimensions, pick] };
}

export function addMeasure(state: BuilderState, pick: MeasurePick, most: number): BuilderState {
  if (state.measures.length >= most) {
    return state;
  }
  return { ...state, measures: [...state.measures, pick] };
}

/** Takes a dimension out; an order or an axis that named it goes with it, and the columns after it are named again. */
export function removeDimension(state: BuilderState, at: number): BuilderState {
  const before = columnsOf(state);
  const next = { ...state, dimensions: removeAt(state.dimensions, at) };
  return keepNamesSound(before, next);
}

export function removeMeasure(state: BuilderState, at: number): BuilderState {
  const before = columnsOf(state);
  const next = { ...state, measures: removeAt(state.measures, at) };
  return keepNamesSound(before, next);
}

/** Gives a dimension or a total the words a person typed; an empty text gives it back its own name. */
export function renameItem(state: BuilderState, zone: "dimensions" | "measures", at: number, title: string): BuilderState {
  const words = title.trim() === "" ? undefined : title;
  return zone === "dimensions"
    ? { ...state, dimensions: state.dimensions.map((pick, index) => (index === at ? { ...pick, title: words } : pick)) }
    : { ...state, measures: state.measures.map((pick, index) => (index === at ? { ...pick, title: words } : pick)) };
}

export function moveDimension(state: BuilderState, from: number, to: number): BuilderState {
  const before = columnsOf(state);
  return keepNamesSound(before, { ...state, dimensions: move(state.dimensions, from, to) });
}

export function moveMeasure(state: BuilderState, from: number, to: number): BuilderState {
  const before = columnsOf(state);
  return keepNamesSound(before, { ...state, measures: move(state.measures, from, to) });
}

/**
 * Positions name the columns of an object or template report (`m0`, `k1`), so removing or moving something renames the
 * ones after it. A choice that named a column which is gone is dropped (the order, the axis, a colour); one that named a
 * column that moved is left alone, which is why only a name that no longer exists is removed.
 */
function keepNamesSound(before: readonly Column[], next: BuilderState): BuilderState {
  const names = new Set(columnsOf(next).map((column) => column.name));
  const order = next.order && names.has(next.order.column) ? next.order : null;
  const colours = Object.fromEntries(Object.entries(next.chart.colours).filter(([name]) => names.has(name)));
  const axis = names.has(next.chart.axis) ? next.chart.axis : "";
  return before.length === 0 ? next : { ...next, order, chart: { ...next.chart, colours, axis } };
}
