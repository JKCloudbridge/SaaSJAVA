import { describe, expect, it } from "vitest";
import type { ReportDefinitionView } from "@/lib/reports/types";
import { addReport, addText, copyOf, editTile, fromOpenView, snapshotOf, startFilter, toRequest, toggleFilter, widenFilter, withGrid } from "./dashboardState";
import { grow, nextKey, type GridBounds } from "./gridModel";
import type { DashboardOpenView } from "./shape";

const bounds: GridBounds = { columns: 12, maxTileRows: 8, maxTiles: 24 };
const report = { id: "r-1", name: "Score", status: "OK", version: 2, problems: [], definition: { chart: { kind: "BAR" } } } as unknown as ReportDefinitionView;

const opened: DashboardOpenView = {
  id: "d-1",
  name: "Management",
  scope: "SHARED",
  mine: true,
  editable: true,
  formatVersion: 1,
  version: 4,
  filters: [
    { dimension: "PLANT", plants: ["plant-01"] },
    { dimension: "PERIOD", plants: [], fromMonth: "2026-01", toMonth: "2026-03" },
  ],
  tiles: [
    { state: "READY", tile: { key: "t1", kind: "TEXT", text: "Plants", style: "HEADING", x: 0, y: 0, w: 12, h: 1 } },
    { state: "READY", tile: { key: "t2", kind: "REPORT", reportId: "r-1", title: "Score", x: 0, y: 1, w: 6, h: 4 }, report },
    { state: "UNAVAILABLE", tile: { key: "t3", kind: "REPORT", reportId: "r-gone", x: 6, y: 1, w: 6, h: 4 } },
  ],
};

describe("the draft of a dashboard", () => {
  it("is written back as it was read: every tile, the unavailable one included, and nothing that is only drawn", () => {
    const request = toRequest(fromOpenView(opened));

    expect(request).toEqual({
      name: "Management",
      scope: "SHARED",
      version: 4,
      definition: {
        formatVersion: 1,
        tiles: [
          { key: "t1", kind: "TEXT", text: "Plants", style: "HEADING", x: 0, y: 0, w: 12, h: 1 },
          { key: "t2", kind: "REPORT", reportId: "r-1", title: "Score", x: 0, y: 1, w: 6, h: 4 },
          { key: "t3", kind: "REPORT", reportId: "r-gone", x: 6, y: 1, w: 6, h: 4 },
        ],
        filters: [
          { dimension: "PLANT", plants: ["plant-01"] },
          { dimension: "PERIOD", fromMonth: "2026-01", toMonth: "2026-03" },
        ],
      },
    });
    expect(JSON.stringify(request)).not.toContain("UNAVAILABLE");
    expect(JSON.stringify(request)).not.toContain("status");
  });

  it("knows what changed from what was read", () => {
    const state = fromOpenView(opened);
    const before = snapshotOf(state);

    expect(snapshotOf(fromOpenView(opened))).toBe(before);
    expect(snapshotOf(editTile(state, "t2", { title: "Other" }))).not.toBe(before);
    expect(snapshotOf({ ...state, name: "Renamed" })).not.toBe(before);
  });

  it("adds a report or a text in the first free place and says why when it cannot", () => {
    const state = fromOpenView(opened);

    const added = addReport(state, report, nextKey(state.tiles), bounds);
    expect(added.reason).toBeUndefined();
    expect(added.state.tiles.at(-1)).toMatchObject({ key: "t4", kind: "REPORT", reportId: "r-1", x: 0, y: 5, w: 6, h: 4 });

    const words = addText(state, false, "t9", bounds);
    expect(words.state.tiles.at(-1)).toMatchObject({ kind: "TEXT", style: "NOTE", text: "Note" });

    const full = { ...state, tiles: Array.from({ length: 24 }, (_, at) => ({ kind: "TEXT", unavailable: false, key: `t${at + 1}`, x: at % 12, y: Math.floor(at / 12), w: 1, h: 1 })) };
    const refused = addText(full, true, "t30", bounds);
    expect(refused.reason).toBe("A dashboard holds at most 24 tiles.");
    expect(refused.state).toBe(full);
  });

  it("keeps the draft as it was when a change of the grid is refused", () => {
    const state = fromOpenView(opened);

    const refused = withGrid(state, grow(state.tiles, "t2", 1, 0, bounds));

    expect(refused.reason).toBe("Another tile is there.");
    expect(refused.state).toBe(state);
  });

  it("offers a filter, sets what it starts with and stops offering it", () => {
    let state = fromOpenView({ ...opened, filters: [] });
    state = toggleFilter(state, "PLANT", true);
    state = startFilter(state, { dimension: "PLANT", plants: ["plant-02"] });
    expect(toRequest(state).definition?.filters).toEqual([{ dimension: "PLANT", plants: ["plant-02"] }]);
    expect(toRequest(toggleFilter(state, "PLANT", false)).definition?.filters).toEqual([]);
  });

  it("copies a dashboard as a new personal one without the tiles the person could not see", () => {
    const copy = copyOf(fromOpenView(opened));

    expect(copy).toMatchObject({ id: undefined, version: undefined, scope: "PERSONAL", name: "Management copy" });
    expect(copy.tiles.map((tile) => tile.key)).toEqual(["t1", "t2"]);
  });
});

describe("the width of a filter", () => {
  it("is kept when the starting values change, and goes into the request only when one was chosen", () => {
    let state = toggleFilter(toggleFilter(emptyForWidth(), "PLANT", true), "PERIOD", true);
    state = widenFilter(state, "PLANT", 6);
    state = startFilter(state, { dimension: "PLANT", plants: ["plant-02"] });

    expect(toRequest(state).definition?.filters).toEqual([
      { dimension: "PLANT", plants: ["plant-02"], width: 6 },
      { dimension: "PERIOD" },
    ]);
    expect(toRequest(widenFilter(state, "PLANT", undefined)).definition?.filters?.[0]).toEqual({ dimension: "PLANT", plants: ["plant-02"] });
  });
});

function emptyForWidth() {
  return { name: "A", scope: "PERSONAL" as const, tiles: [], filters: [] };
}
