import { describe, expect, it } from "vitest";
import { fromApi, toApi } from "../adapter";
import { otherTabDocs } from "../tabs";
import type { GridDoc } from "../types";
import { wireFromCases } from "./caseFile";
import { answerSet, barText, othersOf, setCellFormula, specOf } from "./edit";

/**
 * An author types a formula that reads another tab the way a spreadsheet program writes it, and it is kept by identifier
 * (SH7, ADR-0264): renaming a tab or moving a row rewrites nothing, what is drawn back uses the name the tab has now, and the
 * browser calculates it the way the server does.
 */

const spec = specOf(wireFromCases());

/** A template of two tabs: the checks, and a tab of supplier data that the checks read. */
function twoTabs(): GridDoc {
  return fromApi({
    formatVersion: 2,
    sheets: [
      {
        key: "main",
        title: "Checks",
        dimension: 2,
        rowsMode: "FIXED",
        columns: [
          { id: "c1", label: "Item", type: "text" },
          { id: "c2", label: "Total", type: "number" },
        ],
        headerRows: [],
        rows: [{ id: "r1" }, { id: "r2" }],
        cells: {},
        merges: [],
      },
      {
        key: "t2",
        title: "Supplier data",
        dimension: 2,
        rowsMode: "FIXED",
        columns: [
          { id: "k1", label: "Name", type: "text" },
          { id: "k2", label: "Price", type: "number" },
        ],
        headerRows: [],
        rows: [{ id: "q1" }, { id: "q2" }],
        cells: {
          "q1:k2": { value: "10", kind: "fixed" },
          "q2:k2": { value: "5", kind: "fixed" },
        },
        merges: [],
      },
    ],
  });
}

function typed(doc: GridDoc, text: string, row = "r1") {
  const result = setCellFormula(doc, row, "c2", text, spec);
  if (!result.ok) throw new Error(result.error);
  return result.doc;
}

describe("the other tabs as the translators see them", () => {
  it("gives the key, the name an author types and the columns and rows of each other tab", () => {
    expect(othersOf(twoTabs())).toEqual([
      {
        key: "t2",
        name: "Supplier data",
        layout: { columnIds: ["k1", "k2"], rowIds: ["q1", "q2"], growing: false, bodyRows: 1 },
      },
    ]);
  });

  it("names a tab that has no title by its key, and gives none for a template of one tab", () => {
    const doc = twoTabs();
    const raw = { ...(doc.sheet.otherSheets?.[0] as Record<string, unknown>) };
    delete raw.title;

    expect(othersOf({ ...doc, sheet: { ...doc.sheet, otherSheets: [raw] } })[0]?.name).toBe("t2");
    expect(othersOf({ ...doc, sheet: { ...doc.sheet, otherSheets: undefined } })).toEqual([]);
  });
});

describe("typing a formula that reads another tab", () => {
  it("keeps it by the key of the tab and the identifiers of the cell, never by the name or the position", () => {
    const doc = typed(twoTabs(), "='Supplier data'!B2*2");

    const stored = doc.sheet.cells["r1:c2"]?.formula ?? "";
    expect(stored).toContain(",t2}");
    expect(stored).toContain("k2");
    expect(stored).toContain("q2");
    expect(stored).not.toContain("Supplier");
  });

  it("is drawn back the way a spreadsheet program writes it", () => {
    const doc = typed(twoTabs(), "='Supplier data'!B2");

    expect(barText(doc, "r1", "c2")).toBe("='Supplier data'!B2");
  });

  it("is drawn back with the name the tab has now when the tab is renamed, and stores nothing again", () => {
    const doc = typed(twoTabs(), "='Supplier data'!B1");
    const before = doc.sheet.cells["r1:c2"]?.formula;
    const raw = { ...(doc.sheet.otherSheets?.[0] as Record<string, unknown>), title: "Suppliers" };
    const renamed: GridDoc = { ...doc, sheet: { ...doc.sheet, otherSheets: [raw] } };

    expect(barText(renamed, "r1", "c2")).toBe("='Suppliers'!B1");
    expect(renamed.sheet.cells["r1:c2"]?.formula).toBe(before);
  });

  it("is written with the tab in its place in the document that is sent", () => {
    const doc = typed(twoTabs(), "='Supplier data'!B1");

    const sent = toApi(doc);

    expect(sent.sheets.map((sheet) => sheet.key)).toEqual(["main", "t2"]);
    expect(JSON.stringify(sent.sheets[0])).toContain(",t2}");
  });

  it("is refused in the server's words when the tab is not in the template", () => {
    const refused = setCellFormula(twoTabs(), "r1", "c2", "=Nowhere!B1", spec);

    expect(refused).toEqual({ ok: false, error: "A formula points at a sheet that does not exist in this template." });
  });

  it("is refused when it names a cell the other tab does not have", () => {
    const refused = setCellFormula(twoTabs(), "r1", "c2", "='Supplier data'!Z1", spec);

    expect(refused.ok).toBe(false);
  });
});

describe("the answers the browser shows for a formula that reads another tab", () => {
  it("are calculated from the other tab, as the server does", () => {
    const doc = typed(twoTabs(), "='Supplier data'!B1*2");
    const others = otherTabDocs(doc.sheet.otherSheets).map((tab) => ({ key: tab.key, doc: tab.doc }));

    const set = answerSet(doc, spec, undefined, others);

    expect(set.cells["r1:c2"]).toBe("20");
    expect(set.kinds.cells["r1:c2"]).toBe("number");
  });

  it("add up a range of the other tab", () => {
    const doc = typed(twoTabs(), "=SUM('Supplier data'!B1:B2)");
    const others = otherTabDocs(doc.sheet.otherSheets).map((tab) => ({ key: tab.key, doc: tab.doc }));

    expect(answerSet(doc, spec, undefined, others).cells["r1:c2"]).toBe("15");
  });

  it("follow a formula of the other tab, calculated once", () => {
    const first = typed(twoTabs(), "='Supplier data'!B1+1");
    const raw = otherTabDocs(first.sheet.otherSheets)[0]!.doc;
    const withFormula = setCellFormula(raw, "q1", "k2", "=B2+100", spec);
    if (!withFormula.ok) throw new Error(withFormula.error);

    const set = answerSet(first, spec, undefined, [{ key: "t2", doc: withFormula.doc }]);

    expect(set.cells["r1:c2"]).toBe("106");
  });

  it("give a missing sheet as an error and never throw", () => {
    const doc = typed(twoTabs(), "='Supplier data'!B1");

    expect(answerSet(doc, spec, undefined, []).cells["r1:c2"]).toBe("#REF!");
  });
});
