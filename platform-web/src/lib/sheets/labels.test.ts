import { describe, expect, it } from "vitest";
import { sampleDoc } from "./fixtures";
import {
  addLabel,
  addLabels,
  addSet,
  changeSet,
  labelsAtCell,
  labelsOf,
  markedCells,
  monthsOf,
  newId,
  parseMonth,
  placeWords,
  proposeText,
  proposeRows,
  removeLabel,
  removeSet,
  renameLabel,
  setContinues,
  setHeader,
  setsOf,
  slug,
  uniqueName,
  type Label,
} from "./labels";
import type { GridDoc } from "./types";

function cell(id: string, row: string, column: string): Label {
  return { id, name: id, display: `Display ${id}`, kind: "cell", sheet: "main", row, column };
}

function ok(result: ReturnType<typeof addLabel>): GridDoc {
  if (!result.ok) throw new Error(result.error);
  return result.doc;
}

describe("the labels of a document in the editor", () => {
  it("adds, renames and removes a label and leaves the document without the part when none is left", () => {
    let doc = ok(addLabel(sampleDoc(), cell("lbl00000001", "r1", "c2")));
    expect(labelsOf(doc)).toHaveLength(1);

    doc = ok(renameLabel(doc, "lbl00000001", { name: "kept", display: "Kept" }));
    expect(labelsOf(doc)[0]).toMatchObject({ id: "lbl00000001", name: "kept", display: "Kept", row: "r1" });

    doc = ok(removeLabel(doc, "lbl00000001"));
    expect(doc.sheet.labels).toBeUndefined();
    expect(Object.keys(doc.sheet)).not.toContain("labelSets");
  });

  it("takes a label out of every set that held it, and keeps the set", () => {
    let doc = ok(addLabels(sampleDoc(), [cell("lbl00000001", "r1", "c2"), cell("lbl00000002", "r2", "c2")]));
    doc = ok(addSet(doc, { id: "set000000001", name: "all", display: "All", members: ["lbl00000001", "lbl00000002"] }));

    doc = ok(removeLabel(doc, "lbl00000001"));

    expect(setsOf(doc)[0]?.members).toEqual(["lbl00000002"]);
    doc = ok(changeSet(doc, "set000000001", { display: "Everything" }));
    expect(setsOf(doc)[0]?.display).toBe("Everything");
    doc = ok(removeSet(doc, "set000000001"));
    expect(setsOf(doc)).toEqual([]);
  });

  it("says that a label continues one of an earlier Revision and takes it back", () => {
    let doc = ok(addLabel(sampleDoc(), cell("lbl00000001", "r1", "c2")));
    doc = ok(setContinues(doc, "lbl00000001", "lbl0old00001"));
    expect(labelsOf(doc)[0]?.continues).toBe("lbl0old00001");
    doc = ok(setContinues(doc, "lbl00000001", null));
    expect(labelsOf(doc)[0]).not.toHaveProperty("continues");
  });

  it("uses a cell label in the header as the score, takes that back, and moves the tick to another label", () => {
    let doc = ok(addLabels(sampleDoc(), [cell("lbl00000001", "r1", "c2"), cell("lbl00000002", "r2", "c2")]));

    doc = ok(setHeader(doc, "lbl00000001", "score"));
    expect(labelsOf(doc)[0]?.header).toBe("score");

    // a template has one score: the tick moves, and the earlier label no longer states it
    doc = ok(setHeader(doc, "lbl00000002", "score"));
    expect(labelsOf(doc)[0]).not.toHaveProperty("header");
    expect(labelsOf(doc)[1]?.header).toBe("score");

    doc = ok(setHeader(doc, "lbl00000002", null));
    expect(labelsOf(doc)[1]).not.toHaveProperty("header");
  });

  it("refuses the header for a label that is not one cell, and for one that is not there, in words", () => {
    const series: Label = {
      id: "lbl00000003",
      name: "by_month",
      display: "By month",
      kind: "series",
      sheet: "main",
      row: "r1",
      points: ["c2", "c3"],
      axis: { type: "period", months: [1, 2] },
    };
    const doc = ok(addLabel(sampleDoc(), series));

    expect(setHeader(doc, "lbl00000003", "score")).toEqual({
      ok: false,
      error: "Only a label of one cell can be used in the header.",
    });
    expect(setHeader(doc, "nope", "score")).toEqual({ ok: false, error: "That label does not exist." });
  });

  it("refuses to change a label that is not there, in words", () => {
    expect(renameLabel(sampleDoc(), "nope", { name: "x" })).toEqual({ ok: false, error: "That label does not exist." });
    expect(removeLabel(sampleDoc(), "nope").ok).toBe(false);
    expect(addLabels(sampleDoc(), []).ok).toBe(false);
  });

  it("finds the labels that cover a cell and the cells that carry a marker", () => {
    const series: Label = {
      id: "lbl00000003",
      name: "by_month",
      display: "By month",
      kind: "series",
      sheet: "main",
      row: "r2",
      points: ["c2", "c3"],
      axis: { type: "period", months: [1, 2] },
      target: { row: "r3" },
    };
    const list: Label = { id: "lbl00000004", name: "amounts", display: "Amounts", kind: "list", sheet: "main", column: "c2" };
    const elsewhere: Label = { ...cell("lbl00000005", "r1", "c1"), sheet: "t2" };
    const doc = ok(addLabels(sampleDoc(), [cell("lbl00000001", "r1", "c2"), series, list, elsewhere]));

    expect(labelsAtCell(doc, "r1", "c2").map((one) => one.id)).toEqual(["lbl00000001", "lbl00000004"]);
    expect(labelsAtCell(doc, "r3", "c3").map((one) => one.id)).toEqual(["lbl00000003"]);
    expect(labelsAtCell(doc, "r1", "c1")).toEqual([]);
    const marks = markedCells(doc);
    expect(marks.get("r1:c2")).toEqual(["Display lbl00000001 (name lbl00000001)"]);
    expect(marks.get("r2:c2")).toEqual(["By month (name by_month)"]);
    expect(marks.get("h1:c2")).toEqual(["Amounts (name amounts)"]);
    expect(marks.has("r1:c1")).toBe(false);
  });

  it("describes where a label points in the names the sheet gives", () => {
    const doc = sampleDoc();
    expect(placeWords(doc, cell("lbl00000001", "r1", "c2"))).toBe("First · Amount");
    expect(placeWords(doc, { ...cell("lbl00000001", "r1", "c2"), sheet: "t2" })).toBe("On another sheet (t2)");
  });
});

describe("names and identifiers the editor proposes", () => {
  it("makes a name from a text and keeps it unique", () => {
    expect(slug("Cost of Poor Quality (%)")).toBe("cost_of_poor_quality");
    expect(slug("12 months")).toBe("l_12_months");
    expect(slug("***")).toBe("label");
    expect(slug("x".repeat(80))).toHaveLength(40);
    expect(uniqueName("kpi", ["kpi", "kpi_2"])).toBe("kpi_3");
    expect(uniqueName("kpi", [])).toBe("kpi");
  });

  it("makes identifiers of the shape the server accepts", () => {
    const id = newId("lbl");
    expect(id).toMatch(/^[a-z][a-z0-9]{7,19}$/);
    expect(newId("set")).toMatch(/^set[a-z0-9]{12}$/);
    expect(newId("lbl")).not.toBe(id);
  });
});

describe("the helper that proposes a label for each row", () => {
  function kpiSheet(): GridDoc {
    const doc = sampleDoc();
    return {
      ...doc,
      columns: [
        { id: "c1", label: "KPI", type: "text" },
        { id: "c2", label: "Apr", type: "number" },
        { id: "c3", label: "May", type: "number" },
        { id: "c4", label: "Jun", type: "number" },
      ],
      headerRows: [{ id: "h1" }],
      rows: [{ id: "r1" }, { id: "r2" }, { id: "r3" }, { id: "r4" }],
      cells: {
        "h1:c2": { value: "Apr" },
        "h1:c3": { value: "May" },
        "h1:c4": { value: "Jun" },
        "r1:c1": { value: "Scrap rate" },
        "r2:c1": { value: "Target" },
        "r3:c1": { value: "Rework rate" },
        "r4:c1": { value: "Target" },
      },
    };
  }

  it("reads month names and maps them to months of the financial year", () => {
    expect(parseMonth("Apr")).toBe(4);
    expect(parseMonth(" April-26 ")).toBe(4);
    expect(parseMonth("07")).toBe(7);
    expect(parseMonth("13")).toBeNull();
    expect(parseMonth("Quarter")).toBeNull();
    const request = { nameColumn: "c1", pointColumns: ["c2", "c3", "c4"], monthRow: "h1", startMonth: 4, targetOffset: 1 };
    expect(monthsOf(kpiSheet(), request)).toEqual([1, 2, 3]);
    expect(monthsOf(kpiSheet(), { ...request, startMonth: 1 })).toEqual([4, 5, 6]);
    expect(monthsOf(kpiSheet(), { ...request, monthRow: null })).toEqual([1, 2, 3]);
  });

  it("proposes one series for each named row, takes the target row below it and labels nothing twice", () => {
    const proposals = proposeRows(kpiSheet(), {
      nameColumn: "c1",
      pointColumns: ["c2", "c3", "c4"],
      monthRow: "h1",
      startMonth: 4,
      targetOffset: 1,
    });

    const labels = proposals.flatMap((one) => (one.label ? [one.label] : []));
    expect(labels.map((one) => [one.name, one.row, one.target?.row])).toEqual([
      ["scrap_rate", "r1", "r2"],
      ["rework_rate", "r3", "r4"],
    ]);
    expect(labels[0]).toMatchObject({ kind: "series", sheet: "main", points: ["c2", "c3", "c4"], axis: { type: "period", months: [1, 2, 3] } });
    expect(new Set(labels.map((one) => one.id)).size).toBe(2);
  });

  it("says why a row cannot have its target and never proposes a name that exists", () => {
    const doc = ok(addLabel(kpiSheet(), { ...cell("lbl00000009", "r1", "c2"), name: "scrap_rate" }));
    const proposals = proposeRows(doc, { nameColumn: "c1", pointColumns: ["c2"], monthRow: null, startMonth: 1, targetOffset: 4 });

    expect(proposals.find((one) => one.display === "Scrap rate")?.label).toBeNull();
    expect(proposals.find((one) => one.display === "Scrap rate")?.skipped).toBe("There is no target row below it.");
    const none = proposeRows(doc, { nameColumn: "c1", pointColumns: ["c2"], monthRow: null, startMonth: 1, targetOffset: 0 });
    expect(none.find((one) => one.display === "Scrap rate")?.label?.name).toBe("scrap_rate_2");
  });
});

describe("the first guess for a label's text (SE-2)", () => {
  function plain(): GridDoc {
    const doc = sampleDoc();
    return {
      ...doc,
      columns: doc.columns.map((column, i) => ({ ...column, label: `column_${i + 1}` })),
      headerRows: [{ id: "h1" }],
      rows: [{ id: "r1" }, { id: "r2" }],
      cells: { "r1:c1": { value: "Overall Rating %" }, "h1:c3": { value: "Result of the month" } },
    };
  }

  it("is the words at the left of the same row", () => {
    expect(proposeText(plain(), "r1", "c2")).toBe("Overall Rating %");
    expect(proposeText(plain(), "r1", "c3")).toBe("Overall Rating %");
  });

  it("is the cell's own text first, then the nearest text above when nothing is at the left", () => {
    expect(proposeText(plain(), "r1", "c1")).toBe("Overall Rating %");
    expect(proposeText(plain(), "r2", "c3")).toBe("Result of the month");
  });

  it("never proposes a heading the sheet generated, and uses a heading a person wrote", () => {
    expect(proposeText(plain(), "r2", "c2")).toBe("");
    const written: GridDoc = { ...plain(), columns: plain().columns.map((column) => ({ ...column, label: "Amount" })) };
    expect(proposeText(written, "r2", "c2")).toBe("Amount");
  });
});
