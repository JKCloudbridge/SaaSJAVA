import { describe, expect, it } from "vitest";
import { toWire } from "./fillModel";
import {
  emptyFill,
  explainSetPlace,
  fromApiFillSet,
  initialFillSet,
  problemsByCellOfTab,
  reapplyFillSet,
  sameFillSet,
  splitPlace,
  tabsWithProblems,
  toWireSet,
  withTabs,
  canonicalFillSetText,
  type FillSet,
} from "./fillSet";
import { sampleDoc } from "./fixtures";
import type { GridDoc } from "./types";

/** A second sheet of the template, with its own columns and rows. */
function dataGrid(): GridDoc {
  return {
    ...sampleDoc(),
    columns: [
      { id: "k1", label: "Supplier", type: "text" },
      { id: "k2", label: "Qty", type: "number" },
    ],
    headerRows: [],
    rows: [{ id: "q1", label: "First" }, { id: "q2", label: "Second" }],
    cells: {},
    sheet: { key: "t2", title: "Data", cells: {} },
  };
}

const MAIN = sampleDoc();
const DATA = dataGrid();
const grids = { main: MAIN, t2: DATA };

const two: FillSet = {
  order: ["main", "t2"],
  fills: {
    main: { formatVersion: 3, sheetKey: "main", rows: [{ id: "r1", cells: { c2: "5" } }] },
    t2: { formatVersion: 3, sheetKey: "t2", rows: [{ id: "q2", cells: { k2: "7" } }] },
  },
};

// SH7: a fill-in is one document of every tab that takes a fill-in; one tab is a set of one and is written as it always was.
describe("reading the cells of a fill-in as a set", () => {
  it("keeps one entry for each sheet in the order the server sent them", () => {
    const set = fromApiFillSet({
      formatVersion: 3,
      sheets: [
        { key: "main", rows: [{ id: "r1", cells: { c2: "5" } }] },
        { key: "t2", rows: [] },
      ],
    });

    expect(set.order).toEqual(["main", "t2"]);
    expect(set.fills.main?.rows).toEqual([{ id: "r1", cells: { c2: "5" } }]);
    expect(set.fills.t2).toEqual({ formatVersion: 3, sheetKey: "t2", rows: [] });
  });

  it("names an entry that has no key by the fallback and ignores a repeated key", () => {
    const set = fromApiFillSet({ sheets: [{ rows: [] }, { key: "main", rows: [{ id: "x", cells: {} }] }] }, "main");

    expect(set.order).toEqual(["main"]);
    expect(set.fills.main?.rows).toEqual([]);
  });

  it("reads nothing from an answer that is not a document", () => {
    expect(fromApiFillSet(null)).toEqual({ order: [], fills: {} });
    expect(fromApiFillSet({ sheets: "no" })).toEqual({ order: [], fills: {} });
  });
});

describe("the cells a screen starts from", () => {
  it("names the one tab of a template of one tab by the sheet, whatever key the answer gave", () => {
    const set = initialFillSet({ sheets: [{ key: "old", rows: [{ id: "r1", cells: { c2: "1" } }] }] }, [
      { key: "main", fillable: true },
    ]);

    expect(set.order).toEqual(["main"]);
    expect(set.fills.main?.sheetKey).toBe("main");
    expect(set.fills.main?.rows).toEqual([{ id: "r1", cells: { c2: "1" } }]);
  });

  it("has an entry for each tab the server sent, even one that holds nothing yet, and none for an information tab", () => {
    const set = initialFillSet({ sheets: [{ key: "main", rows: [] }, { key: "t2", rows: [] }] }, [
      { key: "main", fillable: true },
      { key: "t2", fillable: true },
      { key: "t3", fillable: false },
    ]);

    expect(set.order).toEqual(["main", "t2"]);
    expect(Object.keys(set.fills)).toEqual(["main", "t2"]);
  });

  it("never gives an entry to a tab the template says takes no fill-in, whatever the answer holds", () => {
    const set = initialFillSet({ sheets: [{ key: "main", rows: [] }, { key: "t3", rows: [] }] }, [
      { key: "main", fillable: true },
      { key: "t2", fillable: true },
      { key: "t3", fillable: false },
    ]);

    expect(set.order).toEqual(["main"]);
  });

  it("falls back to the tabs that take a fill-in when the answer names none", () => {
    const set = initialFillSet({}, [
      { key: "main", fillable: true },
      { key: "t2", fillable: true },
      { key: "t3", fillable: false },
    ]);

    expect(set.order).toEqual(["main", "t2"]);
  });

  it("puts an empty entry where a tab has none", () => {
    expect(withTabs({ order: ["main"], fills: { main: emptyFill("main") } }, ["main", "t2"]).fills.t2).toEqual(
      emptyFill("t2"),
    );
  });
});

describe("writing the cells of a fill-in", () => {
  it("writes a template of one tab exactly as the one-sheet form did", () => {
    const fill = { formatVersion: 3 as const, sheetKey: "main", rows: [{ id: "r1", cells: { c2: "5" } }] };

    expect(toWireSet({ main: MAIN }, { order: ["main"], fills: { main: fill } })).toEqual(toWire(MAIN, fill));
  });

  it("writes every tab that takes a fill-in, in the order of the set, each with its key", () => {
    expect(toWireSet(grids, two)).toEqual({
      formatVersion: 3,
      sheets: [
        { key: "main", rows: [{ id: "r1", cells: { c2: "5" } }] },
        { key: "t2", rows: [{ id: "q2", cells: { k2: "7" } }] },
      ],
    });
  });

  it("writes an empty entry for a tab that holds nothing, so the server always has one for each", () => {
    const set = { order: ["main", "t2"], fills: { main: two.fills.main! } };

    expect(toWireSet(grids, set as FillSet)).toMatchObject({ sheets: [{ key: "main" }, { key: "t2", rows: [] }] });
  });
});

describe("whether two sets mean the same thing", () => {
  it("compares tab by tab, and treats a value that is not there as nothing", () => {
    const same: FillSet = {
      order: ["main", "t2"],
      fills: { main: { ...two.fills.main!, rows: [...two.fills.main!.rows] }, t2: { ...two.fills.t2!, rows: [...two.fills.t2!.rows] } },
    };

    expect(sameFillSet(grids, two, same)).toBe(true);
    expect(canonicalFillSetText(grids, two)).toBe(canonicalFillSetText(grids, same));
  });

  it("sees a change in any tab", () => {
    const changed: FillSet = {
      order: two.order,
      fills: { ...two.fills, t2: { formatVersion: 3, sheetKey: "t2", rows: [{ id: "q2", cells: { k2: "8" } }] } },
    };

    expect(sameFillSet(grids, two, changed)).toBe(false);
  });

  it("sees a different list of tabs", () => {
    expect(sameFillSet(grids, two, { order: ["main"], fills: { main: two.fills.main! } })).toBe(false);
  });
});

describe("reapplying what a person typed over what the server now holds", () => {
  it("keeps the local change of a tab and the remote change of another", () => {
    const base = withTabs({ order: [], fills: {} }, ["main", "t2"]);
    const local: FillSet = { order: ["main", "t2"], fills: { ...base.fills, main: two.fills.main! } };
    const remote: FillSet = {
      order: ["main", "t2"],
      fills: { ...base.fills, t2: { formatVersion: 3, sheetKey: "t2", rows: [{ id: "q1", cells: { k1: "Bolts" } }] } },
    };

    const merged = reapplyFillSet(grids, base, local, remote);

    expect(merged.fills.main?.rows).toEqual([{ id: "r1", cells: { c2: "5" } }]);
    expect(merged.fills.t2?.rows).toEqual([{ id: "q1", cells: { k1: "Bolts" } }]);
  });
});

describe("the places of the server's refusals", () => {
  it("name the tab when there are several, and are read without it when there is one", () => {
    expect(splitPlace("cells.sheets.t2.rows[1].cells.k2")).toEqual({ key: "t2", place: "cells.rows[1].cells.k2" });
    expect(splitPlace("cells.sheets.t2")).toEqual({ key: "t2", place: "cells" });
    expect(splitPlace("cells.rows[1].cells.c2")).toEqual({ key: null, place: "cells.rows[1].cells.c2" });
  });

  it("are explained with the tab first when there are several", () => {
    const tabs = [
      { key: "main", name: "Checks", grid: MAIN },
      { key: "t2", name: "Data", grid: DATA },
    ];

    expect(explainSetPlace(tabs, two, "cells.sheets.t2.rows.q2.cells.k2")).toBe("Data, Second, Qty");
    expect(explainSetPlace(tabs, two, "cells.sheets.main.rows.r1.cells.c2")).toBe("Checks, First, Amount");
  });

  it("are explained without the tab when there is only one", () => {
    const one: FillSet = { order: ["main"], fills: { main: two.fills.main! } };

    expect(explainSetPlace([{ key: "main", name: "Checks", grid: MAIN }], one, "cells.rows.r1.cells.c2")).toBe(
      "First, Amount",
    );
  });

  it("are shown as they are when they are about no cell", () => {
    expect(explainSetPlace([], two, "cells")).toBe("The fill-in");
    expect(explainSetPlace([], two, "cells.sheets")).toBe("sheets");
  });

  it("are gathered for the tab that is open, and the rest are returned apart", () => {
    const found = problemsByCellOfTab(
      grids,
      two,
      [
        { place: "cells.sheets.t2.rows.q2.cells.k2", message: "Not a number." },
        { place: "cells.sheets.main.rows.r1.cells.c2", message: "Too long." },
        { place: "cells", message: "Whole." },
      ],
      "t2",
    );

    expect([...found.cells.entries()]).toEqual([["q2:k2", ["Not a number."]]]);
    expect(found.other.map((one) => one.message)).toEqual(["Too long.", "Whole."]);
  });

  it("say which tabs hold a refusal", () => {
    expect([
      ...tabsWithProblems(two, [{ place: "cells.sheets.t2.rows.q2.cells.k2" }, { place: "cells" }]),
    ]).toEqual(["t2"]);
  });
});
