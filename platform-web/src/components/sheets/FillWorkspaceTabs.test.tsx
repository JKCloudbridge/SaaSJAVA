import { configure, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { fakeApi, json, type Call } from "@/test/fakeApi";
import { sizeTheGrid } from "@/test/virtualDom";
import { FillWorkspace } from "./FillWorkspace";

vi.mock("next/navigation", async () => (await import("@/test/navigation")).navigationMock);

sizeTheGrid();
configure({ asyncUtilTimeout: 5000 });
vi.setConfig({ testTimeout: 20000 });

const OWNER = { object: "Subject", id: "0198f5c0-0000-7000-8000-000000000001" };
const URL_OF = `/api/v1/sheet-fills/${OWNER.object}/${OWNER.id}`;

afterEach(() => {
  vi.unstubAllGlobals();
});

function summary(extra: Record<string, unknown> = {}) {
  return {
    fillId: OWNER.id,
    ownerObject: "Template",
    ownerId: "0198f5c0-0000-7000-8000-0000000000aa",
    versionNo: 3,
    versionStatus: "ACTIVE",
    status: "DRAFT",
    version: 4,
    rowCount: 0,
    cellsBytes: 28,
    cellsHash: "a".repeat(64),
    corrections: 0,
    createdAt: "2026-10-23T08:00:00Z",
    updatedAt: "2026-10-23T09:00:00Z",
    ...extra,
  };
}

const sheet = (key: string, title: string, column: { id: string; label: string; type: string }, rows: string[], extra = {}) => ({
  key,
  title,
  dimension: 2,
  rowsMode: "FIXED",
  columns: [column],
  headerRows: [],
  rows: rows.map((id) => ({ id })),
  cells: {},
  merges: [],
  ...extra,
});

/** Three tabs: the checks, the supplier data the reviewer fills in, and a tab of information only. */
const GRID = {
  formatVersion: 2,
  sheets: [
    sheet("main", "Checks", { id: "c1", label: "Amount", type: "number" }, ["r1"]),
    sheet("t2", "Data", { id: "k1", label: "Quantity", type: "number" }, ["q1"]),
    sheet("t3", "Notes", { id: "n1", label: "Note", type: "text" }, ["z1"], { fillable: false }),
  ],
};

const CELLS = {
  formatVersion: 3,
  sheets: [
    { key: "main", rows: [] },
    { key: "t2", rows: [] },
  ],
};

const TABS = {
  tabs: [
    { key: "main", title: "Checks", fillable: true, requiredEmpty: 2, reviewer: false, editable: true },
    {
      key: "t2",
      title: "Data",
      fillable: true,
      requiredEmpty: 0,
      reviewer: true,
      editable: false,
      note: "Only the reviewer fills in this sheet.",
    },
    {
      key: "t3",
      title: "Notes",
      fillable: false,
      requiredEmpty: 0,
      reviewer: false,
      editable: false,
      note: "This sheet is for information. Nothing in it is filled in.",
    },
  ],
};

function serve(cells: unknown = CELLS) {
  return fakeApi({
    [`GET ${URL_OF}`]: () =>
      json({
        data: {
          fill: summary(),
          grid: GRID,
          cells,
          canEdit: true,
          correction: false,
          limits: { maxBytes: 1_000_000, maxRows: 1000, maxCellChars: 1000 },
          editAs: "FILLER",
        },
      }),
    [`GET ${URL_OF}/tabs`]: () => json({ data: TABS }),
    [`PUT ${URL_OF}/cells`]: () => json({ data: summary({ version: 5 }) }),
  });
}

const bodyOf = (calls: Call[], key: string) => JSON.parse(calls.filter((c) => c.key === key).at(-1)?.body ?? "null") as unknown;

// SH7: a fill-in is one document over every tab; the strip says what the server says about each.
describe("a fill-in of several tabs", () => {
  it("draws the tabs under the sheet with the server's counts and marks", async () => {
    serve();

    render(<FillWorkspace owner={OWNER} label="Fire checks" />);

    const strip = await screen.findByRole("tablist", { name: "Sheets of the template" });
    expect(within(strip).getAllByRole("tab")).toHaveLength(3);
    expect(await screen.findByTestId("sheet-tab-tag-main")).toHaveTextContent("2 to fill in");
    expect(screen.getByTestId("sheet-tab-tag-t2")).toHaveTextContent("reviewer");
    expect(screen.getByTestId("sheet-tab-tag-t3")).toHaveTextContent("info");
  });

  it("asks for the answers of the tab that is open by its key", async () => {
    const withFormula = JSON.parse(JSON.stringify(GRID));
    withFormula.sheets[1].cells = { "q1:k1": { formula: "1+1", kind: "fixed" } };
    const asked: string[] = [];
    fakeApi({
      [`GET ${URL_OF}`]: () =>
        json({
          data: {
            fill: summary(),
            grid: withFormula,
            cells: CELLS,
            canEdit: true,
            correction: false,
            limits: { maxBytes: 1_000_000, maxRows: 1000, maxCellChars: 1000 },
            editAs: "FILLER",
          },
        }),
      [`GET ${URL_OF}/tabs`]: () => json({ data: TABS }),
      [`GET ${URL_OF}/calculation`]: (request) => {
        asked.push(new URL(request.url).search);
        return json({ data: { bodyRows: 1, cells: [], columns: [] } });
      },
    });

    render(<FillWorkspace owner={OWNER} label="Fire checks" sheet="t2" onSheet={vi.fn()} />);

    await waitFor(() => expect(asked).toContain("?sheet=t2"));
  });

  it("opens the tab the address names and tells the page when another is chosen", async () => {
    serve();
    const onSheet = vi.fn();
    render(<FillWorkspace owner={OWNER} label="Fire checks" sheet="t2" onSheet={onSheet} />);

    const strip = await screen.findByRole("tablist", { name: "Sheets of the template" });
    await waitFor(() => expect(within(strip).getByRole("tab", { name: /Data/ })).toHaveAttribute("aria-selected", "true"));
    fireEvent.click(within(strip).getByRole("tab", { name: /Checks/ }));

    expect(onSheet).toHaveBeenCalledWith("main");
  });

  it("keeps the choice itself when the page keeps none", async () => {
    serve();
    render(<FillWorkspace owner={OWNER} label="Fire checks" />);
    const strip = await screen.findByRole("tablist", { name: "Sheets of the template" });

    fireEvent.click(within(strip).getByRole("tab", { name: /Data/ }));

    await waitFor(() => expect(within(strip).getByRole("tab", { name: /Data/ })).toHaveAttribute("aria-selected", "true"));
  });

  it("says why a tab is read only when the reason is the tab's own, in the server's words", async () => {
    serve();
    render(<FillWorkspace owner={OWNER} label="Fire checks" sheet="t2" onSheet={vi.fn()} />);

    expect(await screen.findByTestId("fill-tab-note")).toHaveTextContent("Only the reviewer fills in this sheet.");
  });

  it("says an information tab is for information", async () => {
    serve();
    render(<FillWorkspace owner={OWNER} label="Fire checks" sheet="t3" onSheet={vi.fn()} />);

    expect(await screen.findByTestId("fill-tab-note")).toHaveTextContent("This sheet is for information.");
  });

  it("saves the cells of every tab that takes a fill-in in one document, never one for an information tab", async () => {
    const calls = serve();
    render(<FillWorkspace owner={OWNER} label="Fire checks" />);
    fireEvent.click(await screen.findByRole("tab", { name: "Form view" }));

    const box = within((await screen.findAllByTestId("fill-row"))[0] as HTMLElement).getByRole("textbox", { name: /Amount/ });
    fireEvent.change(box, { target: { value: "12.5" } });
    fireEvent.blur(box);
    fireEvent.click(screen.getByRole("button", { name: "Save" }));

    await screen.findByText("Saved");
    expect(bodyOf(calls, `PUT ${URL_OF}/cells`)).toEqual({
      formatVersion: 3,
      sheets: [
        { key: "main", rows: [{ id: "r1", cells: { c1: "12.5" } }] },
        { key: "t2", rows: [] },
      ],
    });
  });

  it("asks nothing of the tabs for a template of one tab", async () => {
    const calls = fakeApi({
      [`GET ${URL_OF}`]: () =>
        json({
          data: {
            fill: summary(),
            grid: { formatVersion: 2, sheets: [GRID.sheets[0]] },
            cells: { formatVersion: 3, sheets: [{ key: "main", rows: [] }] },
            canEdit: true,
            correction: false,
            limits: { maxBytes: 1_000_000, maxRows: 1000, maxCellChars: 1000 },
            editAs: "FILLER",
          },
        }),
    });

    render(<FillWorkspace owner={OWNER} label="Fire checks" />);

    await screen.findByRole("grid");
    expect(screen.queryByTestId("sheet-tabstrip")).toBeNull();
    expect(calls.some((call) => call.key.endsWith("/tabs"))).toBe(false);
  });
});
