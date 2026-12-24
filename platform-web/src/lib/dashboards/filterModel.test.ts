import { describe, expect, it } from "vitest";
import { fromParams, incompleteRanges, narrowingKey, narrowingOf, startOf, startingValues, toParams, type FilterValues } from "./filterModel";
import type { DashboardFilterView } from "./shape";


// The words below are what the server describes, written as the test's own double of its answer.
const offered: DashboardFilterView[] = [
  { key: "A", label: "First", kind: "CHOICE", options: [{ code: "x", label: "X" }, { code: "y", label: "Y" }] },
  { key: "B", label: "Second", kind: "MONTH_RANGE", options: [] },
];

describe("what a viewer chose for a dashboard's filters", () => {
  it("starts with what the dashboard starts with, for the filters the server describes", () => {
    const values = startingValues(
      [
        { dimension: "A", plants: ["x"] },
        { dimension: "B", plants: [], fromMonth: "2026-01", toMonth: "2026-02" },
        { dimension: "C", plants: ["z"] },
      ],
      offered,
    );

    expect(values).toEqual({ choices: { A: ["x"] }, ranges: { B: { from: "2026-01", to: "2026-02" } } });
  });

  it("sends what was chosen as the server's narrowing, and nothing when nothing was chosen", () => {
    expect(narrowingOf({ choices: {}, ranges: {} }, offered)).toBeUndefined();
    expect(narrowingOf({ choices: { A: ["x", "y"] }, ranges: { B: { from: "2026-01", to: "2026-03" } } }, offered)).toEqual({
      plants: ["x", "y"],
      fromMonth: "2026-01",
      toMonth: "2026-03",
    });
    expect(narrowingOf({ choices: { A: [] }, ranges: {} }, offered)).toBeUndefined();
  });

  it("does not send a period of one month only, and says which is half chosen", () => {
    const half: FilterValues = { choices: {}, ranges: { B: { from: "2026-01", to: "" } } };

    expect(narrowingOf(half, offered)).toBeUndefined();
    expect(incompleteRanges(half)).toEqual(["B"]);
    expect(incompleteRanges({ choices: {}, ranges: { B: { from: "", to: "" } } })).toEqual([]);
  });

  it("names a question so that the same one is never asked twice", () => {
    expect(narrowingKey(undefined)).toBe("");
    expect(narrowingKey({ plants: ["x"] })).toBe(narrowingKey({ plants: ["x"] }));
    expect(narrowingKey({ plants: ["x"] })).not.toBe(narrowingKey({ plants: ["y"] }));
    expect(narrowingKey({ fromMonth: "2026-01", toMonth: "2026-02" })).not.toBe(narrowingKey({ plants: [] }));
  });

  it("turns edited starting values back into what the dashboard keeps", () => {
    const values: FilterValues = { choices: { A: ["y"] }, ranges: { B: { from: "2026-02", to: "2026-04" } } };

    expect(startOf("A", choice, values)).toEqual({ dimension: "A", plants: ["y"] });
    expect(startOf("B", range, values)).toEqual({ dimension: "B", plants: [], fromMonth: "2026-02", toMonth: "2026-04" });
    expect(startOf("B", range, { choices: {}, ranges: {} })).toEqual({ dimension: "B", plants: [] });
  });

  it("lives in the address and comes back from it", () => {
    const values: FilterValues = { choices: { A: ["x", "y"] }, ranges: { B: { from: "2026-02", to: "2026-04" } } };

    expect(fromParams(toParams(values))).toEqual(values);
    expect(fromParams(new URLSearchParams("application=core&dashboard=d-1"))).toBeUndefined();
  });
});
const [choice, range] = offered as [DashboardFilterView, DashboardFilterView];
