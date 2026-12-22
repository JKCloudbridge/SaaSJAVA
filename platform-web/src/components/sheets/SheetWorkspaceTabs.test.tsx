import { configure, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { toApi } from "@/lib/sheets/adapter";
import { LIMITS, sampleDoc } from "@/lib/sheets/fixtures";
import type { VersionSummary } from "@/lib/sheets/api";
import { fakeApi, json, type Call } from "@/test/fakeApi";
import { sizeTheGrid } from "@/test/virtualDom";
import { SheetWorkspace } from "./SheetWorkspace";

sizeTheGrid();
configure({ asyncUtilTimeout: 5000 });
vi.setConfig({ testTimeout: 20000 });

const OWNER = { object: "Subject", id: "0198f5c0-0000-7000-8000-000000000001" };
const BASE = `/api/v1/sheets/${OWNER.object}/${OWNER.id}/versions`;

afterEach(() => {
  vi.unstubAllGlobals();
});

function summary(versionNo: number, status: string, version = 0): VersionSummary {
  return {
    versionNo,
    status,
    dimension: 2,
    rowsMode: "FIXED",
    gridBytes: 1234,
    gridHash: "a".repeat(64),
    version,
    createdAt: "2026-10-22T08:00:00Z",
    updatedAt: "2026-10-22T09:00:00Z",
    reviewEdits: 0,
    held: false,
  };
}

/** The second tab: supplier data that is only information. */
const NOTES = {
  key: "t2",
  title: "Notes",
  fillable: false,
  dimension: 2,
  rowsMode: "FIXED",
  columns: [{ id: "k1", label: "Supplier", type: "text" }],
  headerRows: [],
  rows: [{ id: "q1" }],
  cells: { "q1:k1": { value: "Bolts", kind: "fixed" } },
  merges: [],
};

const GRID = { formatVersion: 2, sheets: [toApi(sampleDoc()).sheets[0], NOTES] };
const TABS = [
  { key: "main", fillable: true, reviewer: false },
  { key: "t2", title: "Notes", fillable: false, reviewer: false },
];

function serve(canChange = true) {
  return fakeApi({
    [`GET ${BASE}`]: () => json({ data: { versions: [summary(1, "DRAFT", 7)], canChange, limits: LIMITS } }),
    [`GET ${BASE}/1`]: () => json({ data: { version: summary(1, "DRAFT", 7), grid: GRID, tabs: TABS } }),
    [`PUT ${BASE}/1/grid`]: () => json({ data: summary(1, "DRAFT", 8) }),
  });
}

const bodyOf = (calls: Call[], key: string) => JSON.parse(calls.filter((c) => c.key === key).at(-1)?.body ?? "null") as unknown;

// SH7: the tab strip under the grid of a template of several tabs, in the template's Sheet tab.
describe("a template of several tabs", () => {
  it("draws the tabs under the grid with what the server says about each", async () => {
    serve();

    render(<SheetWorkspace owner={OWNER} label="Fire checks" />);

    const strip = await screen.findByRole("tablist", { name: "Sheets of the template" });
    const tabs = within(strip).getAllByRole("tab");
    expect(tabs).toHaveLength(2);
    expect(tabs[0]).toHaveAttribute("aria-selected", "true");
    expect(within(strip).getByText("Notes")).toBeInTheDocument();
    expect(screen.getByTestId("sheet-tab-tag-t2")).toHaveTextContent("info");
    expect(screen.queryByTestId("sheet-tab-tag-main")).toBeNull();
  });

  it("draws no strip for a template of one tab", async () => {
    fakeApi({
      [`GET ${BASE}`]: () => json({ data: { versions: [summary(1, "DRAFT", 7)], canChange: true, limits: LIMITS } }),
      [`GET ${BASE}/1`]: () => json({ data: { version: summary(1, "DRAFT", 7), grid: sampleDoc() } }),
    });

    render(<SheetWorkspace owner={OWNER} label="Fire checks" />);

    await screen.findByRole("grid");
    expect(screen.queryByTestId("sheet-tabstrip")).toBeNull();
  });

  it("works on another tab when it is chosen, and the print view starts on it", async () => {
    serve();
    vi.spyOn(window, "print").mockImplementation(() => undefined);
    render(<SheetWorkspace owner={OWNER} label="Fire checks" />);
    await screen.findByRole("grid");

    fireEvent.click(screen.getByRole("tab", { name: /Notes/ }));

    await waitFor(() => expect(screen.getByRole("tab", { name: /Notes/ })).toHaveAttribute("aria-selected", "true"));
    fireEvent.click(screen.getByTestId("sheet-view"));
    expect(await screen.findByRole("combobox", { name: "Sheets to print" })).toHaveValue("t2");
  });

  it("keeps what was changed in one tab when another is chosen, and saves every tab in its own place", async () => {
    const calls = serve();
    render(<SheetWorkspace owner={OWNER} label="Fire checks" />);
    await screen.findByRole("grid");
    fireEvent.click(screen.getByRole("button", { name: "Underline" }));
    expect(screen.getByRole("button", { name: "Save" })).toBeEnabled();

    fireEvent.click(screen.getByRole("tab", { name: /Notes/ }));
    await waitFor(() => expect(screen.getByRole("tab", { name: /Notes/ })).toHaveAttribute("aria-selected", "true"));
    expect(screen.getByRole("button", { name: "Save" })).toBeEnabled();
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    await screen.findByText("All changes are saved.");

    const sent = bodyOf(calls, `PUT ${BASE}/1/grid`) as { sheets: { key: string; cells: Record<string, { style?: { underline?: boolean } }> }[] };
    expect(sent.sheets.map((sheet) => sheet.key)).toEqual(["main", "t2"]);
    expect(sent.sheets[0]?.cells["h1:c1"]?.style?.underline).toBe(true);
  });

  it("opens the tab the address names, and tells the page when another is chosen so the page can write it", async () => {
    serve();
    const onSheet = vi.fn();
    render(<SheetWorkspace owner={OWNER} label="Fire checks" sheet="t2" onSheet={onSheet} />);

    await waitFor(() => expect(screen.getByRole("tab", { name: /Notes/ })).toHaveAttribute("aria-selected", "true"));
    const strip = screen.getByRole("tablist", { name: "Sheets of the template" });
    fireEvent.click(within(strip).getAllByRole("tab")[0] as HTMLElement);

    expect(onSheet).toHaveBeenCalledTimes(1);
    expect(onSheet).toHaveBeenCalledWith("main");
  });

  it("opens the first tab for a key the template does not have", async () => {
    serve();

    render(<SheetWorkspace owner={OWNER} label="Fire checks" sheet="gone" onSheet={vi.fn()} />);

    const strip = await screen.findByRole("tablist", { name: "Sheets of the template" });
    expect(within(strip).getAllByRole("tab")[0]).toHaveAttribute("aria-selected", "true");
  });
});

// ED1: the author's popup for the tabs, reached from the toolbar of a draft.
describe("the tabs of a draft", () => {
  it("offers the Tabs button to a person who may change the draft and to no one else", async () => {
    serve(false);
    const { unmount } = render(<SheetWorkspace owner={OWNER} label="Fire checks" />);
    await screen.findByRole("grid");
    expect(screen.queryByTestId("sheet-tabs-open")).toBeNull();
    unmount();

    serve(true);
    render(<SheetWorkspace owner={OWNER} label="Fire checks" />);
    expect(await screen.findByTestId("sheet-tabs-open")).toHaveAccessibleName("Tabs");
  });

  it("adds a first extra tab to a template of one tab, which then has a strip, and saves both in one document", async () => {
    const calls = fakeApi({
      [`GET ${BASE}`]: () => json({ data: { versions: [summary(1, "DRAFT", 7)], canChange: true, limits: LIMITS, usedSheetKeys: ["main"] } }),
      [`GET ${BASE}/1`]: () => json({ data: { version: summary(1, "DRAFT", 7), grid: sampleDoc() } }),
      [`PUT ${BASE}/1/grid`]: () => json({ data: summary(1, "DRAFT", 8) }),
    });
    render(<SheetWorkspace owner={OWNER} label="Fire checks" />);
    await screen.findByRole("grid");
    expect(screen.queryByTestId("sheet-tabstrip")).toBeNull();

    fireEvent.click(screen.getByTestId("sheet-tabs-open"));
    fireEvent.change(screen.getByLabelText("Name of the new sheet"), { target: { value: "Summary" } });
    fireEvent.click(screen.getByRole("button", { name: "Add sheet" }));
    fireEvent.click(screen.getByRole("button", { name: "Done" }));

    const strip = await screen.findByRole("tablist", { name: "Sheets of the template" });
    await waitFor(() => expect(within(strip).getByRole("tab", { name: /Summary/ })).toHaveAttribute("aria-selected", "true"));
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    await screen.findByText("All changes are saved.");
    const sent = bodyOf(calls, `PUT ${BASE}/1/grid`) as { sheets: { key: string; title?: string }[] };
    expect(sent.sheets.map((one) => one.key)).toEqual(["main", "t2"]);
    expect(sent.sheets[1]?.title).toBe("Summary");
  });

  it("makes a tab information only and sends it so", async () => {
    const calls = serve();
    render(<SheetWorkspace owner={OWNER} label="Fire checks" />);
    await screen.findByRole("grid");

    fireEvent.click(screen.getByTestId("sheet-tabs-open"));
    fireEvent.click(screen.getByRole("checkbox", { name: "main: information only" }));
    fireEvent.click(screen.getByRole("button", { name: "Done" }));
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    await screen.findByText("All changes are saved.");

    const sent = bodyOf(calls, `PUT ${BASE}/1/grid`) as { sheets: { key: string; fillable?: boolean }[] };
    expect(sent.sheets.map((one) => one.fillable)).toEqual([false, false]);
  });

  it("moves the address to the tab that is open when the open tab is removed", async () => {
    serve();
    const onSheet = vi.fn();
    render(<SheetWorkspace owner={OWNER} label="Fire checks" sheet="t2" onSheet={onSheet} />);
    await waitFor(() => expect(screen.getByRole("tab", { name: /Notes/ })).toHaveAttribute("aria-selected", "true"));

    fireEvent.click(screen.getByTestId("sheet-tabs-open"));
    fireEvent.click(screen.getByRole("button", { name: "Remove Notes" }));
    fireEvent.click(within(screen.getByRole("group", { name: "Remove Notes" })).getByRole("button", { name: "Remove Notes" }));

    await waitFor(() => expect(onSheet).toHaveBeenCalledWith("main"));
    expect(screen.queryByRole("tab", { name: /Notes/ })).toBeNull();
  });

  it("keeps the order a person gave and saves it, and a visit to a tab is still no change", async () => {
    const calls = serve();
    render(<SheetWorkspace owner={OWNER} label="Fire checks" />);
    await screen.findByRole("grid");

    fireEvent.click(screen.getByTestId("sheet-tabs-open"));
    fireEvent.click(screen.getByRole("button", { name: "Move Notes earlier" }));
    fireEvent.click(screen.getByRole("button", { name: "Done" }));
    const strip = screen.getByRole("tablist", { name: "Sheets of the template" });
    expect(within(strip).getAllByRole("tab").map((tab) => tab.textContent)).toEqual([expect.stringContaining("Notes"), expect.stringContaining("main")]);
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    await screen.findByText("All changes are saved.");

    const sent = bodyOf(calls, `PUT ${BASE}/1/grid`) as { sheets: { key: string }[] };
    expect(sent.sheets.map((one) => one.key)).toEqual(["t2", "main"]);
    fireEvent.click(screen.getByRole("tab", { name: /main/ }));
    await waitFor(() => expect(screen.getByRole("tab", { name: /main/ })).toHaveAttribute("aria-selected", "true"));
    expect(screen.getByRole("button", { name: "Save" })).toBeDisabled();
  });
});
