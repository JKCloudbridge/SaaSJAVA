import { describe, expect, it } from "vitest";
import { canonicalText, fromApi, sameDocument, toApi } from "./adapter";
import { LIMITS, sampleDoc } from "./fixtures";
import {
  addTab,
  freezeRoom,
  moveTab,
  nextTabKey,
  removalSummary,
  removeTab,
  renameTab,
  setFreeze,
  setTabInformation,
  suggestTitle,
  titleProblem,
  TITLE_MOST,
  type TabOutcome,
} from "./tabEdit";
import { focusTab, tabNames } from "./tabs";
import type { GridDoc } from "./types";

/** The document of an edit that was accepted, or a failed test. */
function accepted(outcome: TabOutcome): GridDoc {
  if (!outcome.ok) throw new Error(`refused: ${outcome.error}`);
  return outcome.doc;
}

const keysOf = (doc: GridDoc): string[] => toApi(doc).sheets.map((one) => String(one.key));

const SECOND = {
  key: "t2",
  title: "Data",
  dimension: 2,
  rowsMode: "FIXED",
  columns: [{ id: "k1", label: "Supplier", type: "text" }],
  headerRows: [],
  rows: [{ id: "q1" }],
  cells: { "q1:k1": { value: "Bolts" } },
  merges: [],
};

/** A template of two tabs: the sample first, then a second tab of data. */
function twoTabs(): GridDoc {
  return fromApi({ formatVersion: 2, sheets: [toApi(sampleDoc()).sheets[0], SECOND] });
}

const ADD = { title: "Summary", shape: "FIXED" as const, used: [] as string[] };

// ED1 (ADR-0305): the author's edits of the tabs of a template, as pure functions.
describe("adding a tab", () => {
  it("adds a blank tab at the end with the next key, and the editor keeps working on the tab it worked on", () => {
    const doc = sampleDoc();

    const outcome = addTab(doc, ADD, LIMITS);

    expect(outcome.ok && outcome.open).toBe("t2");
    const after = accepted(outcome);
    expect(keysOf(after)).toEqual(["main", "t2"]);
    expect(after.sheet.key).toBe("main");
    expect(tabNames(after).map((one) => one.name)).toEqual(["main", "Summary"]);
  });

  it("starts a fixed form with ten named rows and ten text columns, and says nothing of any other tab's content", () => {
    const added = toApi(accepted(addTab(sampleDoc(), ADD, LIMITS))).sheets[1] as Record<string, unknown>;

    expect(added.dimension).toBe(2);
    expect(added.rowsMode).toBe("FIXED");
    expect(added.columns).toHaveLength(10);
    expect(added.rows).toHaveLength(10);
    expect(added.cells).toEqual({});
    expect(added.fillable).toBeUndefined();
  });

  it("starts a sheet whose filler adds the rows with columns and no named rows", () => {
    const added = toApi(accepted(addTab(sampleDoc(), { ...ADD, shape: "ROWS" }, LIMITS))).sheets[1] as Record<string, unknown>;

    expect(added.dimension).toBe(1);
    expect(added.rowsMode).toBe("REPEATABLE");
    expect(added.rows).toEqual([]);
    expect(added.columns).toHaveLength(10);
  });

  it("starts smaller when the limits of the installation are smaller", () => {
    const added = toApi(accepted(addTab(sampleDoc(), ADD, { ...LIMITS, maxColumns: 4, maxRows: 3 }))).sheets[1] as Record<string, unknown>;

    expect(added.columns).toHaveLength(4);
    expect(added.rows).toHaveLength(3);
  });

  it("refuses a ninth tab with the number the server allows", () => {
    const outcome = addTab(twoTabs(), ADD, { ...LIMITS, maxSheets: 2 });

    expect(outcome).toEqual({ ok: false, error: "A template can have at most 2 sheets." });
  });

  it("gives a key above every key the document and the server have ever had, so a key never comes back", () => {
    expect(nextTabKey(sampleDoc(), [])).toBe("t2");
    expect(nextTabKey(twoTabs(), [])).toBe("t3");
    expect(nextTabKey(twoTabs(), ["main", "t2", "t7"])).toBe("t8");
    // A key that an earlier revision had and this draft no longer has is still taken.
    expect(nextTabKey(sampleDoc(), ["t5"])).toBe("t6");
    expect(keysOf(accepted(addTab(sampleDoc(), { ...ADD, used: ["t2", "t3"] }, LIMITS)))).toEqual(["main", "t4"]);
  });

  it("never gives the key of a tab that was removed from the draft", () => {
    const one = accepted(addTab(sampleDoc(), ADD, LIMITS));
    const none = accepted(removeTab(one, "t2"));

    // The editor passes the keys the server stored; a key only the draft had is the draft's own business, so the document
    // alone would give t2 again. The server's list closes that gap for keys any version stored.
    expect(nextTabKey(none, ["t2"])).toBe("t3");
  });

  it("refuses a title that the server would refuse", () => {
    const doc = twoTabs();

    expect(titleProblem("", [])).toBe("Give the sheet a name.");
    expect(titleProblem("x".repeat(TITLE_MOST + 1), [])).toContain("at most 31");
    for (const bad of ["a:b", "a\\b", "a/b", "a?b", "a*b", "[a]", "'quoted", "quoted'", "<b>x"]) {
      expect(titleProblem(bad, []), bad).not.toBeNull();
    }
    expect(titleProblem("data", ["Data"])).toContain("whatever its capital letters");
    expect(titleProblem("Data", ["main"])).toBeNull();
    expect(addTab(doc, { ...ADD, title: "DATA" }, LIMITS).ok).toBe(false);
    // A tab without a title is known by its key: that name is taken too.
    expect(addTab(sampleDoc(), { ...ADD, title: "MAIN" }, LIMITS).ok).toBe(false);
  });

  it("suggests a name no tab has", () => {
    expect(suggestTitle(sampleDoc())).toBe("Sheet 2");
    const named = accepted(addTab(sampleDoc(), { ...ADD, title: "Sheet 3" }, LIMITS));
    expect(suggestTitle(named)).toBe("Sheet 4");
  });
});

describe("renaming a tab", () => {
  it("changes the title and nothing else: the key and every formula that names the tab stay", () => {
    const doc = twoTabs();
    const before = toApi(doc).sheets;

    const after = toApi(accepted(renameTab(doc, "t2", "Supplier data"))).sheets;

    expect(after.map((one) => one.key)).toEqual(["main", "t2"]);
    expect(after.map((one) => one.title)).toEqual([before[0]?.title, "Supplier data"]);
    expect({ ...after[1], title: "Data" }).toEqual(before[1]);
    expect(after[0]).toEqual(before[0]);
  });

  it("refuses a name another tab has, whatever the capital letters, and a name of the wrong kind", () => {
    const doc = twoTabs();

    expect(renameTab(doc, "main", "data").ok).toBe(false);
    expect(renameTab(doc, "t2", "bad:name").ok).toBe(false);
    expect(renameTab(doc, "t2", "   ").ok).toBe(false);
    expect(renameTab(doc, "zz", "Anything").ok).toBe(false);
  });

  it("accepts the tab's own name again without a change", () => {
    const doc = twoTabs();

    const outcome = renameTab(doc, "t2", "Data");

    expect(outcome.ok && outcome.doc).toBe(doc);
  });

  it("works on the open tab and on another tab alike", () => {
    const doc = focusTab(twoTabs(), "t2");

    expect(tabNames(accepted(renameTab(doc, "t2", "Renamed"))).map((one) => one.name)).toEqual([
      "main",
      "Renamed",
    ]);
    expect(tabNames(accepted(renameTab(doc, "main", "Checks"))).map((one) => one.name)).toEqual(["Checks", "Data"]);
  });
});

describe("moving a tab", () => {
  it("changes the order the template stores and nothing about the tabs themselves", () => {
    const doc = twoTabs();

    const moved = accepted(moveTab(doc, "t2", -1));

    expect(keysOf(moved)).toEqual(["t2", "main"]);
    expect(tabNames(moved).map((one) => one.key)).toEqual(["t2", "main"]);
    expect(moved.sheet.key).toBe("main");
    expect(sameDocument(moved, doc)).toBe(false);
    expect(keysOf(accepted(moveTab(moved, "t2", 1)))).toEqual(["main", "t2"]);
    expect(canonicalText(accepted(moveTab(moved, "t2", 1)))).toBe(canonicalText(doc));
  });

  it("refuses to move the first tab earlier and the last later", () => {
    const doc = twoTabs();

    expect(moveTab(doc, "main", -1)).toEqual({ ok: false, error: "This sheet is already the first." });
    expect(moveTab(doc, "t2", 1)).toEqual({ ok: false, error: "This sheet is already the last." });
  });

  it("keeps the order when another tab is chosen afterwards, so choosing a tab is still no unsaved change", () => {
    const moved = accepted(moveTab(twoTabs(), "t2", -1));

    const there = focusTab(moved, "t2");
    const back = focusTab(there, "main");

    expect(keysOf(there)).toEqual(["t2", "main"]);
    expect(canonicalText(there)).toBe(canonicalText(moved));
    expect(canonicalText(back)).toBe(canonicalText(moved));
  });
});

describe("marking a tab as information", () => {
  it("writes fillable false, and takes it away again so that the stored form is the default", () => {
    const doc = twoTabs();

    const info = accepted(setTabInformation(doc, "t2", true));
    const again = accepted(setTabInformation(info, "t2", false));

    expect(toApi(info).sheets[1]?.fillable).toBe(false);
    expect(tabNames(info).map((one) => one.fillable)).toEqual([true, false]);
    expect("fillable" in (toApi(again).sheets[1] ?? {})).toBe(false);
    expect(canonicalText(again)).toBe(canonicalText(doc));
  });

  it("works on the tab the editor holds first as well", () => {
    const doc = sampleDoc();

    const info = accepted(setTabInformation(doc, "main", true));

    expect(info.sheet.fillable).toBe(false);
  });
});

describe("removing a tab", () => {
  it("takes the tab out and leaves the others as they were", () => {
    const doc = twoTabs();

    const after = accepted(removeTab(doc, "t2"));

    expect(keysOf(after)).toEqual(["main"]);
    expect(canonicalText(after)).toBe(canonicalText(fromApi({ formatVersion: 2, sheets: [toApi(sampleDoc()).sheets[0]] })));
  });

  it("opens the tab after the one removed, else the one before, when the open tab is removed", () => {
    const three = accepted(addTab(twoTabs(), { ...ADD, title: "Third" }, LIMITS));

    const afterFirst = removeTab(three, "main");
    const afterLast = removeTab(focusTab(three, "t3"), "t3");
    const elsewhere = removeTab(three, "t3");

    expect(afterFirst.ok && afterFirst.open).toBe("t2");
    expect(afterLast.ok && afterLast.open).toBe("t2");
    expect(elsewhere.ok && elsewhere.open).toBe("main");
    expect(afterFirst.ok && keysOf(afterFirst.doc)).toEqual(["t2", "t3"]);
  });

  it("refuses the last tab", () => {
    expect(removeTab(sampleDoc(), "main")).toEqual({ ok: false, error: "A template needs at least one sheet." });
  });

  it("refuses a tab that holds the score, and says what to do", () => {
    const wire = toApi(twoTabs()).sheets;
    const scored = fromApi({
      formatVersion: 2,
      sheets: [wire[0], { ...wire[1], cells: { ...(wire[1]?.cells as object), "q1:k1": { formula: "=1" } }, score: "q1:k1" }],
    });

    const outcome = removeTab(scored, "t2");

    expect(outcome.ok).toBe(false);
    expect(!outcome.ok && outcome.error).toContain("holds the score");
  });

  it("refuses a tab with a reportable column", () => {
    const wire = toApi(twoTabs()).sheets;
    const reportable = fromApi({
      formatVersion: 2,
      sheets: [wire[0], { ...wire[1], columns: [{ id: "k1", label: "Supplier", type: "text", reportable: true }] }],
    });

    const outcome = removeTab(reportable, "t2");

    expect(!outcome.ok && outcome.error).toContain("reportable");
  });

  it("refuses a tab that a formula of another tab reads, and allows it once the formula is gone", () => {
    const wire = toApi(twoTabs()).sheets;
    const first = wire[0] as Record<string, unknown>;
    const reading = fromApi({
      formatVersion: 2,
      sheets: [{ ...first, cells: { ...(first.cells as object), "r1:c2": { formula: "=@{k1,q1,,t2}" } } }, wire[1]],
    });

    const refused = removeTab(reading, "t2");
    const without = fromApi({ formatVersion: 2, sheets: [first, wire[1]] });

    expect(!refused.ok && refused.error).toContain("formula");
    expect(removeTab(without, "t2").ok).toBe(true);
    // A formula that reads its own tab names no sheet: it never blocks the removal of that tab.
    const own = fromApi({
      formatVersion: 2,
      sheets: [first, { ...wire[1], cells: { "q1:k1": { formula: "=@{k1,q1}" } } }],
    });
    expect(removeTab(own, "t2").ok).toBe(true);
  });

  it("says in words what is lost", () => {
    expect(removalSummary(twoTabs(), "t2")).toBe("1 column, 1 named row and 1 cell with content.");
    expect(removalSummary(twoTabs(), "gone")).toBe("");
  });
});

describe("freezing panes", () => {
  it("states the rows and columns kept in view, and leaves the part out when nothing is frozen", () => {
    const doc = sampleDoc();

    const frozen = accepted(setFreeze(doc, 2, 1));
    const thawed = accepted(setFreeze(frozen, 0, 0));

    expect(toApi(frozen).sheets[0]?.freeze).toEqual({ rows: 2, columns: 1 });
    expect("freeze" in (toApi(thawed).sheets[0] ?? {})).toBe(false);
    expect(canonicalText(thawed)).toBe(canonicalText(doc));
  });

  it("reads a count that is not a whole number above zero as none", () => {
    expect(toApi(accepted(setFreeze(sampleDoc(), -3, Number.NaN))).sheets[0]).not.toHaveProperty("freeze");
    expect(toApi(accepted(setFreeze(sampleDoc(), 1.9, 0))).sheets[0]?.freeze).toEqual({ rows: 1, columns: 0 });
  });

  it("says how many rows and columns there are to freeze", () => {
    expect(freezeRoom(sampleDoc())).toEqual({ rows: 5, columns: 3 });
  });
});

describe("a round trip", () => {
  it("leaves a document of one tab byte for byte as it was after a tab is added and removed", () => {
    const doc = sampleDoc();
    const before = JSON.stringify(toApi(doc));

    const there = accepted(addTab(doc, ADD, LIMITS));
    const back = accepted(removeTab(there, "t2"));

    expect(JSON.stringify(toApi(back))).toBe(before);
    expect(canonicalText(back)).toBe(canonicalText(doc));
    expect(sameDocument(back, doc)).toBe(true);
  });

  it("leaves it as it was after a rename and a rename back, and after an information switch and back", () => {
    const doc = twoTabs();
    const renamed = accepted(renameTab(accepted(renameTab(doc, "t2", "Elsewhere")), "t2", "Data"));
    const switched = accepted(setTabInformation(accepted(setTabInformation(doc, "t2", true)), "t2", false));

    expect(canonicalText(renamed)).toBe(canonicalText(doc));
    expect(canonicalText(switched)).toBe(canonicalText(doc));
  });

  it("keeps the other tabs byte for byte through every edit of one", () => {
    const doc = twoTabs();
    const before = toApi(doc).sheets;

    const after = toApi(accepted(addTab(accepted(moveTab(doc, "t2", -1)), ADD, LIMITS))).sheets;

    expect(after.find((one) => one.key === "main")).toEqual(before[0]);
    expect(after.find((one) => one.key === "t2")).toEqual(before[1]);
    expect(after.map((one) => one.key)).toEqual(["t2", "main", "t3"]);
  });
});
