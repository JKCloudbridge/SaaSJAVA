import { describe, expect, it } from "vitest";
import { stringifyBody } from "@/lib/records/json";
import {
  addDimension,
  addMeasure,
  chartOf,
  columnsOf,
  emptyState,
  fits,
  fromView,
  moveDimension,
  moveMeasure,
  reconcileKind,
  removeDimension,
  removeMeasure,
  renameItem,
  toBody,
  valueKindOf,
  type BuilderState,
} from "./builderState";
import type { ReportChartKind, ReportDefinitionView } from "./types";

const kinds: ReportChartKind[] = [
  { key: "ACTUAL_VS_TARGET", label: "Actual against target", minDimensions: 1, maxDimensions: 2, minMeasures: 2, maxMeasures: 2, roles: ["AXIS", "SPLIT", "BARS", "TARGET"] },
  { key: "BAR", label: "Bar", minDimensions: 1, maxDimensions: 2, minMeasures: 1, maxMeasures: 16, roles: ["AXIS", "SPLIT", "BARS"] },
  { key: "LINE", label: "Line", minDimensions: 1, maxDimensions: 2, minMeasures: 1, maxMeasures: 16, roles: ["AXIS", "SPLIT", "LINES"] },
  { key: "BAR_OR_LINE", label: "Bar or line", minDimensions: 1, maxDimensions: 2, minMeasures: 1, maxMeasures: 16, roles: ["AXIS", "SPLIT", "BARS"] },
  { key: "HEAT_MAP", label: "Heat map", minDimensions: 2, maxDimensions: 3, minMeasures: 1, maxMeasures: 16, roles: ["AXIS", "SPLIT", "VALUE", "BANDS", "MARK"] },
  { key: "STACKED_BAR", label: "Stacked bar", minDimensions: 1, maxDimensions: 2, minMeasures: 1, maxMeasures: 16, roles: ["AXIS", "SPLIT", "BARS"] },
  { key: "NUMBER_TILE", label: "Number tile", minDimensions: 0, maxDimensions: 0, minMeasures: 1, maxMeasures: 1, roles: ["VALUE"] },
  { key: "TABLE", label: "Table", minDimensions: 0, maxDimensions: 3, minMeasures: 0, maxMeasures: 16, roles: [] },
];

function template(): BuilderState {
  return {
    ...emptyState({ kind: "TEMPLATE", templateId: "t-1" }),
    name: "Score",
    scope: "SHARED",
    dimensions: [{ field: "MONTH" }, { field: "PLANT" }],
    measures: [{ ref: "lbl1", part: "VALUE", aggregate: "AVERAGE", scale: 100, title: "Actual" }, { ref: "lbl1", part: "TARGET" }],
    filters: { plants: ["plant-01"], fromMonth: "2026-04" },
    order: { column: "m0", descending: true },
    chart: { kind: "ACTUAL_VS_TARGET", title: " Score ", subtitle: "", xTitle: "Month", yTitle: "", axis: "MONTH", colours: { m0: 3 }, decimals: 1, bands: "" },
  };
}

function viewOf(state: BuilderState, templateId?: string): ReportDefinitionView {
  return {
    id: "r-1",
    name: state.name,
    scope: state.scope,
    status: "OK",
    version: 4,
    templateId,
    definition: JSON.parse(stringifyBody(toBody(state, kinds))),
  };
}

describe("a template report", () => {
  it("is written as the body of the API and read back as the same choices", () => {
    const state = template();
    const body = toBody(state, kinds);

    expect(body.dataset).toEqual({ kind: "TEMPLATE" });
    expect(body.dimensions).toEqual(["MONTH", "PLANT"]);
    expect(body.measures).toEqual([
      { label: "lbl1", part: undefined, aggregate: "AVERAGE", scale: 100, title: "Actual" },
      { label: "lbl1", part: "TARGET", aggregate: undefined, scale: undefined, title: undefined },
    ]);
    expect(body.sort).toEqual([{ key: "m0", descending: true }]);

    const again = fromView(viewOf(state, "t-1"));
    expect(again.dataset).toEqual({ kind: "TEMPLATE", templateId: "t-1" });
    expect(again.id).toBe("r-1");
    expect(again.version).toBe(4);
    expect(toBody(again, kinds)).toEqual(JSON.parse(stringifyBody(toBody(state, kinds))));
  });

  it("describes the chart with the roles of its kind and trims what was typed", () => {
    const chart = chartOf(template(), kinds);

    expect(chart).toMatchObject({ kind: "ACTUAL_VS_TARGET", title: "Score", subtitle: undefined, axis: "MONTH", split: "PLANT", bars: ["m0"], target: "m1", decimals: 1 });
    expect(chart?.colours).toEqual({ m0: 3 });
  });
});

describe("an object report", () => {
  function object(): BuilderState {
    return {
      ...emptyState({ kind: "OBJECT", object: "InspectionFill" }),
      name: "Fill-ins",
      dimensions: [{ field: "period", grain: undefined }, { field: "createdAt", grain: "MONTH" }],
      measures: [{ ref: "", aggregate: "COUNT" }, { ref: "score", aggregate: "SUM" }],
      rows: [
        { field: "status", op: "EQ", text: "APPROVED", text2: "", valueKind: "text" },
        { field: "score", op: "BETWEEN", text: "10", text2: "99.5", valueKind: "number" },
        { field: "retired", op: "EQ", text: "false", text2: "", valueKind: "boolean" },
        { field: "note", op: "IS_EMPTY", text: "", text2: "", valueKind: "text" },
      ],
      order: { column: "t0", descending: true },
      chart: { kind: "STACKED_BAR", title: "", subtitle: "", xTitle: "", yTitle: "", axis: "", colours: {}, decimals: null, bands: "" },
    };
  }

  it("keys by k0.., totals by t0.. and keeps the order and the conditions", () => {
    const state = object();
    const body = toBody(state, kinds);

    expect(columnsOf(state).map((column) => column.name)).toEqual(["k0", "k1", "t0", "t1"]);
    expect(body.objectQuestion?.keys).toEqual([{ field: "period", grain: undefined }, { field: "createdAt", grain: "MONTH" }]);
    expect(body.objectQuestion?.totals).toEqual([{ field: undefined, aggregate: "COUNT" }, { field: "score", aggregate: "SUM" }]);
    expect(body.objectQuestion?.order).toEqual([{ total: true, index: 0, descending: true }]);
    expect(body.chart).toMatchObject({ kind: "STACKED_BAR", axis: "k0", split: "k1", bars: ["t0", "t1"].slice(0, 1) });
  });

  it("sends a condition about the person or the day with no value to type", () => {
    const state = object();
    state.rows = [
      { field: "assignedToId", op: "IS_CURRENT_USER", text: "", text2: "", valueKind: "text" },
      { field: "dueDate", op: "BEFORE_TODAY", text: "left over", text2: "", valueKind: "text" },
    ];

    expect(toBody(state, kinds).objectQuestion?.filter).toEqual({
      op: "AND",
      items: [
        { op: "IS_CURRENT_USER", field: "assignedToId", values: [] },
        { op: "BEFORE_TODAY", field: "dueDate", values: [] },
      ],
    });
  });

  it("writes a number in a condition with exactly its digits and a yes or no as a boolean", () => {
    const text = stringifyBody(toBody(object(), kinds));

    expect(text).toContain('"values":[10,99.5]');
    expect(text).toContain('"values":[false]');
    expect(text).toContain('"values":["APPROVED"]');
    expect(text).toContain('"op":"IS_EMPTY"');
    expect(text).toContain('"values":[]');
  });

  it("reads a saved report back into the same conditions, and keeps one it cannot edit", () => {
    const state = object();
    const fields = [{ name: "score", role: "MEASURE" }, { name: "status", role: "DIMENSION" }, { name: "retired", role: "DIMENSION", type: "BOOLEAN" }, { name: "note", role: "DIMENSION" }];
    const again = fromView(viewOf(state), fields);

    expect(again.rows.map((row) => [row.field, row.op, row.text, row.text2, row.valueKind])).toEqual([
      ["status", "EQ", "APPROVED", "", "text"],
      ["score", "BETWEEN", "10", "99.5", "number"],
      ["retired", "EQ", "false", "", "boolean"],
      ["note", "IS_EMPTY", "", "", "text"],
    ]);
    expect(again.order).toEqual({ column: "t0", descending: true });

    const either = viewOf({ ...state, rows: [] });
    either.definition!.objectQuestion!.filter = { op: "OR", items: [{ op: "EQ", field: "a", values: ["x"] }, { op: "EQ", field: "b", values: ["y"] }] };
    const kept = fromView(either);
    expect(kept.rows).toEqual([]);
    expect(kept.rawFilter?.op).toBe("OR");
    expect(toBody(kept, kinds).objectQuestion?.filter?.op).toBe("OR");
  });

  it("knows how to write a typed value from what the dataset says of the field", () => {
    expect(valueKindOf({ role: "MEASURE" })).toBe("number");
    expect(valueKindOf({ role: "DIMENSION", type: "BOOLEAN" })).toBe("boolean");
    expect(valueKindOf({ role: "DIMENSION", type: "TEXT" })).toBe("text");
    expect(valueKindOf(undefined)).toBe("text");
  });
});

describe("an approval report", () => {
  it("is the states, the keys and the totals by their own names", () => {
    const state: BuilderState = {
      ...emptyState({ kind: "APPROVAL", object: "InspectionFill" }),
      name: "Waiting",
      dimensions: [{ field: "STATUS" }],
      measures: [{ ref: "COUNT" }],
      statuses: ["PENDING"],
      chart: { kind: "BAR", title: "", subtitle: "", xTitle: "", yTitle: "", axis: "", colours: {}, decimals: null, bands: "" },
    };
    const body = toBody(state, kinds);

    expect(body.approvalQuestion).toEqual({ statuses: ["PENDING"], keys: ["STATUS"], totals: ["COUNT"] });
    expect(body.chart).toMatchObject({ axis: "STATUS", bars: ["COUNT"] });
    expect(toBody(fromView(viewOf(state)), kinds)).toEqual(body);
  });
});

describe("the kind of chart", () => {
  const withCounts = (dimensions: number, measures: number, second?: "TARGET"): BuilderState => ({
    ...emptyState({ kind: "TEMPLATE", templateId: "t" }),
    dimensions: Array.from({ length: dimensions }, (_, at) => ({ field: `D${at}` })),
    measures: Array.from({ length: measures }, (_, at) => ({ ref: `l${at}`, part: at === 1 && second ? second : "VALUE" })),
  });

  it("keeps the one chosen while it fits and changes it, without losing choices, when it does not", () => {
    const state = { ...withCounts(1, 1), chart: { ...emptyState().chart, kind: "LINE" } };
    expect(reconcileKind(state, kinds)).toBe("LINE");
    expect(reconcileKind(withCounts(0, 1), kinds)).toBe("NUMBER_TILE");
    expect(reconcileKind(withCounts(1, 1), kinds)).toBe("BAR");
    expect(reconcileKind(withCounts(1, 2), kinds)).toBe("BAR");
    expect(reconcileKind(withCounts(1, 2, "TARGET"), kinds)).toBe("ACTUAL_VS_TARGET");
    expect(reconcileKind(withCounts(3, 1), kinds)).toBe("TABLE");
    expect(fits(kinds.find((one) => one.key === "NUMBER_TILE")!, columnsOf(withCounts(2, 1)))).toBe(false);
  });

  it("gives a second dimension to the series and lets the person swap the axis", () => {
    const state = { ...withCounts(2, 1), chart: { ...emptyState().chart, kind: "BAR" } };
    expect(chartOf(state, kinds)).toMatchObject({ axis: "D0", split: "D1", bars: ["m0"] });
    expect(chartOf({ ...state, chart: { ...state.chart, axis: "D1" } }, kinds)).toMatchObject({ axis: "D1", split: "D0" });
  });

  it("describes a heat map with the rows by the second thing, the colour by the total and the bands as typed numbers", () => {
    const base = { ...withCounts(2, 1), chart: { ...emptyState().chart, kind: "HEAT_MAP", bands: "85, 90" } };

    expect(chartOf(base, kinds)).toMatchObject({ kind: "HEAT_MAP", axis: "D0", split: "D1", value: "m0", bars: undefined, bands: ["85", "90"] });
    expect(chartOf({ ...base, chart: { ...base.chart, bands: "" } }, kinds)?.bands).toBeUndefined();
    expect(chartOf({ ...base, chart: { ...base.chart, kind: "BAR_OR_LINE" } }, kinds)).toMatchObject({ bars: ["m0"], bands: undefined });
    expect(fits(kinds.find((one) => one.key === "HEAT_MAP")!, columnsOf(withCounts(1, 1)))).toBe(false);
    expect(chartOf({ ...base, ...withCounts(3, 1), chart: base.chart }, kinds)).toMatchObject({ axis: "D0", split: "D1", mark: "D2" });
    expect(chartOf(base, kinds)?.mark).toBeUndefined();
  });

  it("draws several totals side by side when nothing makes the series, and a tile or a table with no axis", () => {
    expect(chartOf({ ...withCounts(1, 2), chart: { ...emptyState().chart, kind: "BAR" } }, kinds)?.bars).toEqual(["m0", "m1"]);
    expect(chartOf({ ...withCounts(0, 1), chart: { ...emptyState().chart, kind: "NUMBER_TILE" } }, kinds)).toMatchObject({ value: "m0", axis: undefined });
    expect(chartOf({ ...withCounts(1, 1), chart: { ...emptyState().chart, kind: "TABLE" } }, kinds)).toMatchObject({ kind: "TABLE", axis: undefined, bars: undefined });
    expect(chartOf(withCounts(1, 1), kinds)).toBeUndefined();
  });
});

describe("changing what is chosen", () => {
  it("adds up to the most and never twice the same dimension", () => {
    let state = emptyState({ kind: "TEMPLATE", templateId: "t" });
    state = addDimension(state, { field: "PLANT" }, 2);
    state = addDimension(state, { field: "PLANT" }, 2);
    state = addDimension(state, { field: "MONTH" }, 2);
    state = addDimension(state, { field: "LABEL" }, 2);
    expect(state.dimensions.map((pick) => pick.field)).toEqual(["PLANT", "MONTH"]);
    state = addMeasure(state, { ref: "a" }, 1);
    state = addMeasure(state, { ref: "a" }, 1);
    expect(state.measures).toHaveLength(1);
  });

  it("drops an order, an axis and a colour that named a column that is gone, and keeps the others", () => {
    const state = { ...template(), measures: [...template().measures, { ref: "lbl2" }], order: { column: "m2", descending: false }, chart: { ...template().chart, colours: { m0: 1, m2: 4 } } };

    const without = removeMeasure(state, 2);
    expect(without.order).toBeNull();
    expect(without.chart.colours).toEqual({ m0: 1 });

    const moved = moveMeasure(state, 0, 1);
    expect(moved.measures[1]?.title).toBe("Actual");
    expect(moved.order).toEqual({ column: "m2", descending: false });

    const lessDimensions = removeDimension({ ...template(), chart: { ...template().chart, axis: "k5" } }, 0);
    expect(lessDimensions.chart.axis).toBe("");
  });
});

describe("a table of a system dataset", () => {
  const columns = [
    { name: "PLANT_LABEL", dimension: true },
    { name: "SCORE", dimension: false },
  ];

  it("is written as the table alone, with the chart naming the columns the table has", () => {
    const state = {
      ...emptyState({ kind: "SYSTEM", object: "MANAGEMENT" }),
      name: "Scores",
      system: { table: "SCORES_BY_PLANT", columns },
      chart: { ...emptyState().chart, kind: "BAR" },
    };

    expect(columnsOf(state)).toEqual(columns);
    expect(toBody(state, kinds)).toMatchObject({
      formatVersion: 1,
      dataset: { kind: "SYSTEM", object: "MANAGEMENT" },
      systemQuestion: { table: "SCORES_BY_PLANT" },
      chart: { kind: "BAR", axis: "PLANT_LABEL", bars: ["SCORE"] },
    });
    expect(toBody(state, kinds)).not.toHaveProperty("measures");
    expect(JSON.stringify(toBody(state, kinds))).not.toContain("objectQuestion");
  });

  it("is read back from a saved report with the columns the description gave", () => {
    const view: ReportDefinitionView = {
      id: "r-9",
      name: "Scores",
      scope: "PERSONAL",
      version: 2,
      definition: {
        formatVersion: 1,
        dataset: { kind: "SYSTEM", object: "MANAGEMENT" },
        systemQuestion: { table: "SCORES_BY_PLANT" },
        chart: { kind: "BAR", axis: "PLANT_LABEL", bars: ["SCORE"] },
      },
    };

    const state = fromView(view, [], columns);

    expect(state.dataset).toEqual({ kind: "SYSTEM", object: "MANAGEMENT" });
    expect(state.system).toEqual({ table: "SCORES_BY_PLANT", columns });
    expect(state.chart.kind).toBe("BAR");
  });

  it("has no columns before a table is chosen, so no chart kind is claimed", () => {
    const state = emptyState({ kind: "SYSTEM", object: "QUALITY" });

    expect(columnsOf(state)).toEqual([]);
    expect(state.system).toBeNull();
  });
});

describe("a template added to a template report", () => {
  const joined = (): BuilderState => ({
    ...template(),
    order: null,
    join: { templateId: "t-2", measures: [{ ref: "lblPlan", part: "VALUE", aggregate: "SUM" }], words: true },
  });

  it("adds its totals as j0, j1... and the word of the plan as one more dimension", () => {
    expect(columnsOf(joined()).map((column) => `${column.name}:${column.dimension ? "d" : "t"}`)).toEqual([
      "MONTH:d",
      "PLANT:d",
      "m0:t",
      "m1:t",
      "j0:t",
      "PLAN:d",
    ]);
  });

  it("writes the added template into the body and reads it back unchanged", () => {
    const body = toBody(joined(), kinds);
    expect(body.join).toEqual({
      templateId: "t-2",
      measures: [{ label: "lblPlan", part: undefined, aggregate: "SUM", scale: undefined, title: undefined }],
      words: true,
    });
    const again = fromView({ id: "r-1", version: 1, name: "x", scope: "PERSONAL", templateId: "t-1", definition: JSON.parse(stringifyBody(body)) });
    expect(again.join).toEqual({ templateId: "t-2", measures: [{ ref: "lblPlan", part: "VALUE", aggregate: "SUM", scale: undefined, title: undefined }], words: true });
  });

  it("sends no join until a template and a total are chosen", () => {
    expect(toBody({ ...joined(), join: { templateId: "t-2", measures: [], words: true } }, kinds).join).toBeUndefined();
    expect(toBody({ ...joined(), join: null }, kinds).join).toBeUndefined();
  });

  it("makes the word of the plan the mark of a heat map", () => {
    const state = { ...joined(), measures: [{ ref: "lbl1", part: "VALUE" as const }], chart: { ...joined().chart, kind: "HEAT_MAP" } };
    expect(chartOf(state, kinds)?.mark).toBe("PLAN");
  });

  it("keeps the heat map available when the added template brings a second total (the first total is drawn, the rest are in the table)", () => {
    const state = { ...joined(), measures: [{ ref: "lbl1", part: "VALUE" as const }], chart: { ...joined().chart, kind: "HEAT_MAP" } };
    expect(reconcileKind(state, kinds)).toBe("HEAT_MAP");
    expect(chartOf(state, kinds)?.value).toBe("m0");
  });
});

describe("the words a person gives to a column (B2)", () => {
  const object = (): BuilderState => ({
    ...emptyState({ kind: "OBJECT", object: "InspectionFill" }),
    dimensions: [{ field: "status" }, { field: "createdAt", grain: "MONTH" }],
    measures: [{ ref: "", aggregate: "COUNT" }],
    chart: { kind: "BAR", title: "", subtitle: "", xTitle: "", yTitle: "", axis: "k0", colours: {}, decimals: null, bands: "" },
  });

  it("are renamed with the text typed, and an empty text gives the name back", () => {
    const named = renameItem(object(), "dimensions", 1, "Month of the fill-in");

    expect(named.dimensions[1]?.title).toBe("Month of the fill-in");
    expect(renameItem(named, "dimensions", 1, "  ").dimensions[1]?.title).toBeUndefined();
    expect(renameItem(object(), "measures", 0, "Fill-ins").measures[0]?.title).toBe("Fill-ins");
  });

  it("are written into the chart by the name of the column and read back onto the same dimension and total", () => {
    let state = renameItem(object(), "dimensions", 0, "State");
    state = renameItem(state, "measures", 0, "How many");
    const body = toBody(state, kinds);

    expect(body.chart?.titles).toEqual({ k0: "State", t0: "How many" });
    const back = fromView({ id: "r", name: "n", scope: "PERSONAL", status: "OK", version: 1, definition: JSON.parse(stringifyBody(body)) }, []);
    expect(back.dimensions.map((one) => one.title)).toEqual(["State", undefined]);
    expect(back.measures[0]?.title).toBe("How many");
  });

  it("follow the dimension when it moves, because they belong to it and not to a position", () => {
    const named = renameItem(object(), "dimensions", 0, "State");
    const moved = moveDimension(named, 0, 1);

    expect(moved.dimensions.map((one) => one.title)).toEqual([undefined, "State"]);
    expect(toBody(moved, kinds).chart?.titles).toEqual({ k1: "State" });
  });

  it("name a template report's dimension by its field and keep a total's title where it always was", () => {
    let state = renameItem(template(), "dimensions", 0, "Which month");
    state = renameItem(state, "measures", 1, "Target of the month");
    const body = toBody(state, kinds);

    expect(body.chart?.titles).toEqual({ MONTH: "Which month" });
    expect(body.measures?.[1]?.title).toBe("Target of the month");
    expect(fromView(viewOf(state, "t-1"), []).dimensions[0]?.title).toBe("Which month");
  });

  it("are not sent at all when nothing was renamed", () => {
    expect(toBody(object(), kinds).chart?.titles).toBeUndefined();
  });
});
