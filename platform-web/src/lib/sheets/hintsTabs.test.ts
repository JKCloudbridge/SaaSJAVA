import { describe, expect, it } from "vitest";
import { fromApi } from "./adapter";
import { explainPlace } from "./hints";
import { focusTab } from "./tabs";

const sheet = (key: string, title: string, labels: string[]) => ({
  key,
  title,
  dimension: 2,
  rowsMode: "FIXED",
  columns: labels.map((label, i) => ({ id: `${key}c${i}`, label, type: "text" })),
  headerRows: [],
  rows: [{ id: `${key}r1` }],
  cells: {},
  merges: [],
});

const two = () => fromApi({ formatVersion: 2, sheets: [sheet("main", "Checks", ["A", "B"]), sheet("t2", "Data", ["C"])] });

// SH7: the server numbers the sheets in the stored order; the words must name the tab that number means.
describe("the words for a place of a template of several tabs", () => {
  it("names the tab the number means, with the tab's own column", () => {
    expect(explainPlace(two(), "grid.sheets[1].columns[0].label")).toBe("Data, column 1, label");
    expect(explainPlace(two(), "grid.sheets[0].columns[1]")).toBe("Checks, column 2");
  });

  it("means the same tab whichever tab the editor holds first", () => {
    const focused = focusTab(two(), "t2");

    expect(focused.sheet.key).toBe("t2");
    expect(explainPlace(focused, "grid.sheets[1].columns[0].label")).toBe("Data, column 1, label");
    expect(explainPlace(focused, "grid.sheets[0].columns[1]")).toBe("Checks, column 2");
  });

  it("explains a cell by its position in its own tab", () => {
    expect(explainPlace(two(), "grid.sheets[1].cells.t2r1:t2c0.formula")).toBe("Data, row 1, column 1");
  });

  it("shows a sheet that is not there as it is, and gives no tab name for a template of one tab", () => {
    expect(explainPlace(two(), "grid.sheets[5].columns[0]")).toBe("sheets[5].columns[0]");
    const one = fromApi({ formatVersion: 2, sheets: [sheet("main", "Checks", ["A"])] });
    expect(explainPlace(one, "grid.sheets[0].columns[0].label")).toBe("Column 1, label");
  });

  it("still explains the older places without a sheet", () => {
    expect(explainPlace(two(), "grid.columns[2].label")).toBe("Column 3, label");
  });
});
