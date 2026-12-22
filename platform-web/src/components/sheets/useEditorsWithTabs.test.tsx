import { act, renderHook } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { canonicalText, fromApi, toApi } from "@/lib/sheets/adapter";
import { emptyFill } from "@/lib/sheets/fillSet";
import { LIMITS, sampleDoc } from "@/lib/sheets/fixtures";
import type { GridDoc } from "@/lib/sheets/types";
import { useFillSetEditor, type FillTabSpec } from "./useFillEditor";
import { useSheetEditor } from "./useSheetEditor";

const FILL_LIMITS = { maxBytes: 1_000_000, maxRows: 1000, maxCellChars: 1000 };

function dataGrid(key: string): GridDoc {
  return {
    ...sampleDoc(),
    columns: [
      { id: "k1", label: "Supplier", type: "text" },
      { id: "k2", label: "Qty", type: "number" },
    ],
    headerRows: [],
    rows: [{ id: "q1" }, { id: "q2" }],
    cells: {},
    sheet: { key, cells: {} },
  };
}

/** A template of two tabs as the server stores it. */
function twoTabs(): GridDoc {
  const body = (key: string, title: string) => ({
    key,
    title,
    dimension: 2,
    rowsMode: "FIXED",
    columns: [{ id: "c1", label: "Item", type: "text" }],
    headerRows: [],
    rows: [{ id: "r1" }],
    cells: {},
    merges: [],
  });
  return fromApi({ formatVersion: 2, sheets: [body("main", "Checks"), body("t2", "Data")] });
}

// SH7: the author's editor works on one tab at a time and every tab goes back in its own place when it is written.
describe("the author's editor with several tabs", () => {
  it("works on the first tab and says so", () => {
    const { result } = renderHook(() => useSheetEditor(twoTabs(), LIMITS));

    expect(result.current.tabKey).toBe("main");
  });

  it("works on another tab when told to, without that being an unsaved change", () => {
    const { result } = renderHook(() => useSheetEditor(twoTabs(), LIMITS));

    act(() => result.current.focus("t2"));

    expect(result.current.tabKey).toBe("t2");
    expect(result.current.dirty).toBe(false);
    expect(result.current.canUndo).toBe(false);
  });

  it("keeps what was typed in one tab while the other is open, and writes every tab in its own place", () => {
    const { result } = renderHook(() => useSheetEditor(twoTabs(), LIMITS));
    act(() => result.current.focus("t2"));
    act(() => {
      result.current.setText("r1", "c1", "Typed on the second tab");
    });
    expect(result.current.dirty).toBe(true);

    act(() => result.current.focus("main"));

    expect(result.current.dirty).toBe(true);
    expect(toApi(result.current.doc).sheets.map((sheet) => sheet.key)).toEqual(["main", "t2"]);
    expect(JSON.stringify(toApi(result.current.doc).sheets[1])).toContain("Typed on the second tab");
    act(() => result.current.focus("t2"));
    expect(result.current.doc.cells["r1:c1"]?.value).toBe("Typed on the second tab");
  });

  it("is saved as one document whichever tab is open", () => {
    const { result } = renderHook(() => useSheetEditor(twoTabs(), LIMITS));
    act(() => result.current.focus("t2"));
    act(() => {
      result.current.setText("r1", "c1", "x");
    });
    const sent = result.current.doc;

    act(() => result.current.markSaved(sent));
    act(() => result.current.focus("main"));

    expect(result.current.dirty).toBe(false);
    expect(canonicalText(result.current.doc)).toBe(canonicalText(sent));
  });

  it("does nothing for a tab the template does not have", () => {
    const { result } = renderHook(() => useSheetEditor(twoTabs(), LIMITS));

    act(() => result.current.focus("gone"));

    expect(result.current.tabKey).toBe("main");
  });
});

describe("the fill-in editor with several tabs", () => {
  const MAIN = sampleDoc();
  const DATA = dataGrid("t2");
  const INFO = dataGrid("t3");
  const SPECS: FillTabSpec[] = [
    { key: "main", grid: MAIN, fillable: true },
    { key: "t2", grid: DATA, fillable: true },
    { key: "t3", grid: INFO, fillable: false },
  ];
  const INITIAL = { order: ["main", "t2"], fills: { main: emptyFill("main"), t2: emptyFill("t2") } };

  function editor(current = "main") {
    return renderHook(({ open }) => useFillSetEditor(SPECS, INITIAL, FILL_LIMITS, "FILLER", open), {
      initialProps: { open: current },
    });
  }

  it("works on the tab that is open and keeps the cells of every tab", () => {
    const { result, rerender } = editor();
    act(() => {
      result.current.setText("r1", "c2", "12.5");
    });

    rerender({ open: "t2" });
    expect(result.current.tabKey).toBe("t2");
    expect(result.current.fill.rows).toEqual([]);
    act(() => {
      result.current.setText("q1", "k2", "7");
    });

    expect(result.current.set.order).toEqual(["main", "t2"]);
    expect(result.current.set.fills.main?.rows).toEqual([{ id: "r1", cells: { c2: "12.5" } }]);
    expect(result.current.set.fills.t2?.rows).toEqual([{ id: "q1", cells: { k2: "7" } }]);
    expect(result.current.dirty).toBe(true);
  });

  it("undoes the last change whichever tab it was made on, in one history", () => {
    const { result, rerender } = editor();
    act(() => {
      result.current.setText("r1", "c2", "1");
    });
    rerender({ open: "t2" });
    act(() => {
      result.current.setText("q1", "k2", "2");
    });

    act(() => result.current.undo());

    expect(result.current.set.fills.t2?.rows).toEqual([]);
    expect(result.current.set.fills.main?.rows).toEqual([{ id: "r1", cells: { c2: "1" } }]);
  });

  it("is not changed by a visit to a tab", () => {
    const { result, rerender } = editor();

    rerender({ open: "t2" });

    expect(result.current.dirty).toBe(false);
    expect(result.current.canUndo).toBe(false);
  });

  it("opens the first tab for a key the template does not have", () => {
    const { result } = editor("gone");

    expect(result.current.tabKey).toBe("main");
  });

  it("types in no cell of a tab that takes no fill-in, and says why", () => {
    const { result } = editor("t3");

    expect(result.current.canEditCell("q1", "k1")).toBe(false);
    act(() => {
      result.current.setText("q1", "k1", "x");
    });

    expect(result.current.message?.text).toBe("This sheet is for information. Nothing in it is filled in.");
    expect(result.current.set.fills.t3).toBeUndefined();
    expect(result.current.dirty).toBe(false);
  });

  it("starts the selection at the top left on a tab it was not made on", () => {
    const { result, rerender } = editor();
    act(() => result.current.select({ ar: 2, ac: 1, fr: 2, fc: 1 }));
    expect(result.current.selection).toEqual({ ar: 2, ac: 1, fr: 2, fc: 1 });

    rerender({ open: "t2" });

    expect(result.current.selection).toEqual({ ar: 0, ac: 0, fr: 0, fc: 0 });
  });

  it("is a set of one for a template of one tab", () => {
    const one: FillTabSpec[] = [{ key: "main", grid: MAIN, fillable: true }];
    const { result } = renderHook(() =>
      useFillSetEditor(one, { order: ["main"], fills: { main: emptyFill("main") } }, FILL_LIMITS, "FILLER", "main"),
    );

    expect(result.current.set.order).toEqual(["main"]);
    expect(Object.keys(result.current.grids)).toEqual(["main"]);
  });
});
