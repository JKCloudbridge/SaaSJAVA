import { describe, expect, it } from "vitest";
import { canonicalText, fromApi, sameDocument, toApi } from "./adapter";
import { sampleDoc } from "./fixtures";
import { focusTab, otherTabDocs, tabDocs, tabNames } from "./tabs";

/** A document of format version 2 with two tabs, as the server stores it. */
function twoTabs() {
  const second = {
    key: "t2",
    title: "Data",
    fillable: false,
    columns: [{ id: "k1", label: "Supplier", type: "text" }],
    rows: [{ id: "q1" }],
    cells: { "q1:k1": { value: "Bolts", kind: "fixed" } },
  };
  const first = { key: "main", title: "Checks", fillable: true, columns: [{ id: "c1", label: "Item", type: "text" }], rows: [{ id: "r1" }], cells: {} };
  return fromApi({ formatVersion: 2, sheets: [first, second] });
}

describe("the tabs of a document (SH7)", () => {
  it("gives the first tab as the document the editor works on, then each other tab read on its own", () => {
    const doc = twoTabs();

    const tabs = tabDocs(doc);

    expect(tabs.map((tab) => tab.key)).toEqual(["main", "t2"]);
    expect(tabs[0]?.doc).toBe(doc);
    expect(tabs[1]?.doc.columns.map((column) => column.label)).toEqual(["Supplier"]);
    expect(tabs[1]?.doc.cells["q1:k1"]?.value).toBe("Bolts");
  });

  it("names a tab by its title, else by its key, and says which tab is only information", () => {
    const tabs = tabDocs(twoTabs());

    expect(tabs.map((tab) => tab.name)).toEqual(["Checks", "Data"]);
    expect(tabs.map((tab) => tab.fillable)).toEqual([true, false]);
    expect(tabDocs(sampleDoc())[0]?.name).toBe("main");
  });

  it("gives one tab for a document of one tab, and none of the others", () => {
    expect(tabDocs(sampleDoc())).toHaveLength(1);
    expect(otherTabDocs(undefined)).toEqual([]);
    expect(otherTabDocs([])).toEqual([]);
  });

  it("does not change what the editor keeps of the other tabs when they are read", () => {
    const doc = twoTabs();
    const before = JSON.stringify(doc.sheet.otherSheets);

    tabDocs(doc);

    expect(JSON.stringify(doc.sheet.otherSheets)).toBe(before);
  });
});

// SH7: the editor works on one tab at a time; choosing another does not change what would be saved.
describe("choosing the tab the editor works on", () => {
  it("makes that tab the first and keeps every tab where the document stores it when it is written", () => {
    const doc = twoTabs();

    const focused = focusTab(doc, "t2");

    expect(focused.sheet.key).toBe("t2");
    expect(focused.columns.map((column) => column.label)).toEqual(["Supplier"]);
    expect(toApi(focused).sheets.map((sheet) => sheet.key)).toEqual(["main", "t2"]);
    expect(tabDocs(focused).map((tab) => tab.key)).toEqual(["main", "t2"]);
  });

  it("changes nothing in what would be saved, so a visit to a tab is never an unsaved change", () => {
    const doc = twoTabs();
    const there = focusTab(doc, "t2");

    // The saved copy is turned the same way as the document (the editor does it), so both sides read the same.
    expect(canonicalText(focusTab(focusTab(there, "main"), "t2"))).toBe(canonicalText(there));
    expect(sameDocument(focusTab(doc, "t2"), there)).toBe(true);
  });

  it("keeps an edit made to a tab when another is chosen and the first is chosen again", () => {
    const doc = twoTabs();
    const edited = { ...doc, cells: { ...doc.cells, "r1:c1": { value: "Typed" } } };

    const there = focusTab(edited, "t2");
    const back = focusTab(there, "main");

    expect(back.cells["r1:c1"]?.value).toBe("Typed");
    expect(canonicalText(focusTab(back, "t2"))).toBe(canonicalText(there));
    expect(toApi(there).sheets.map((sheet) => sheet.key)).toEqual(["main", "t2"]);
  });

  it("leaves the document as it is for the tab it already works on and for a tab it does not have", () => {
    const doc = twoTabs();

    expect(focusTab(doc, "main")).toBe(doc);
    expect(focusTab(doc, "gone")).toBe(doc);
  });

  it("names every tab in the order the document stores them, without opening any", () => {
    const doc = focusTab(twoTabs(), "t2");

    expect(tabNames(doc)).toEqual([
      { key: "main", name: "Checks", fillable: true },
      { key: "t2", name: "Data", fillable: false },
    ]);
  });
});
