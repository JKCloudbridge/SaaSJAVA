import { describe, expect, it } from "vitest";
import type { FillTab } from "./fillApi";
import { addressWithSheet, chooseTab, fillTags, nextKey, tabLabel, versionTags } from "./tabStrip";

const tab = (extra: Partial<FillTab> = {}): FillTab => ({
  key: "t2",
  title: "Data",
  fillable: true,
  requiredEmpty: 0,
  reviewer: false,
  editable: true,
  ...extra,
});

// SH7: the tags of the strip are the server's counts turned into words; nothing here decides anything.
describe("the tags of a tab of a fill-in", () => {
  it("says how many required cells are still empty, in the singular and the plural", () => {
    expect(fillTags(tab({ requiredEmpty: 1 }))).toEqual([
      { text: "1 to fill in", words: "1 required cell on this sheet is still empty.", tone: "warn" },
    ]);
    expect(fillTags(tab({ requiredEmpty: 4 }))[0]).toMatchObject({
      text: "4 to fill in",
      words: "4 required cells on this sheet are still empty.",
    });
  });

  it("has no tag for a tab with nothing to fill in", () => {
    expect(fillTags(tab())).toEqual([]);
  });

  it("marks an information tab and nothing else about it", () => {
    expect(fillTags(tab({ fillable: false, requiredEmpty: 3, reviewer: true }))).toEqual([
      { text: "info", words: "Information only: nothing is filled in on this sheet.", tone: "info" },
    ]);
  });

  it("marks the tab where the reviewer types, and a tab the last save refused", () => {
    expect(fillTags(tab({ reviewer: true })).map((one) => one.text)).toEqual(["reviewer"]);
    expect(fillTags(tab({ requiredEmpty: 2, reviewer: true }), true).map((one) => one.text)).toEqual([
      "2 to fill in",
      "reviewer",
      "refused",
    ]);
  });
});

describe("the tags of a tab of a template", () => {
  it("marks an information tab, and a tab where the reviewer types, and nothing else", () => {
    expect(versionTags({ key: "a", fillable: false, reviewer: false }).map((one) => one.text)).toEqual(["info"]);
    expect(versionTags({ key: "a", fillable: true, reviewer: true }).map((one) => one.text)).toEqual(["reviewer"]);
    expect(versionTags({ key: "a", fillable: true, reviewer: false })).toEqual([]);
  });
});

describe("which tab is open", () => {
  it("is the one the address names when the template has it, else the first", () => {
    expect(chooseTab(["main", "t2"], "t2")).toBe("t2");
    expect(chooseTab(["main", "t2"], "gone")).toBe("main");
    expect(chooseTab(["main", "t2"], undefined)).toBe("main");
    expect(chooseTab([], "t2")).toBe("");
  });

  it("is shown by its title, else by its key", () => {
    expect(tabLabel({ key: "t2", title: "Data" })).toBe("Data");
    expect(tabLabel({ key: "t2", title: "  " })).toBe("t2");
    expect(tabLabel({ key: "t2" })).toBe("t2");
  });
});

describe("the keys of a tab list", () => {
  const keys = ["a", "b", "c"];

  it("move to the next and the previous tab and stop at the ends", () => {
    expect(nextKey(keys, "a", "ArrowRight")).toBe("b");
    expect(nextKey(keys, "b", "ArrowLeft")).toBe("a");
    expect(nextKey(keys, "c", "ArrowRight")).toBe("c");
    expect(nextKey(keys, "a", "ArrowLeft")).toBe("a");
  });

  it("go to the first and the last tab on Home and End", () => {
    expect(nextKey(keys, "b", "Home")).toBe("a");
    expect(nextKey(keys, "b", "End")).toBe("c");
  });

  it("leave every other key and an unknown tab alone", () => {
    expect(nextKey(keys, "b", "x")).toBeNull();
    expect(nextKey(keys, "gone", "Home")).toBeNull();
  });
});

describe("the address of the open tab", () => {
  it("writes the tab and keeps every other part of the address", () => {
    expect(addressWithSheet("/apps/q/templates", "open=abc&tab=sheet", "t2")).toBe(
      "/apps/q/templates?open=abc&tab=sheet&sheet=t2",
    );
  });

  it("changes the tab that was there", () => {
    expect(addressWithSheet("/x", "tab=sheet&sheet=t2", "main")).toBe("/x?tab=sheet&sheet=main");
  });

  it("writes it into an address that had no query", () => {
    expect(addressWithSheet("/x", "", "t3")).toBe("/x?sheet=t3");
  });
});
