import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { Dashboard } from "./Dashboard";

const api = vi.hoisted(() => ({ readDashboard: vi.fn(), dashboardFilters: vi.fn() }));
vi.mock("@/lib/dashboards/dashboardApi", async (original) => ({ ...(await original<typeof import("@/lib/dashboards/dashboardApi")>()), ...api }));
const runs = vi.hoisted(() => ({ runPage: vi.fn() }));
vi.mock("@/lib/reports/reportApi", async (original) => ({ ...(await original<typeof import("@/lib/reports/reportApi")>()), ...runs }));

// The server's descriptions, written as the test's own doubles of its answers.
const offered = {
  columns: 12,
  maxTileRows: 8,
  maxTiles: 24,
  maxMonthSpan: 36,
  filters: [
    { key: "A", label: "Plant", kind: "CHOICE", options: [{ code: "plant-01", label: "Plant 1" }, { code: "plant-02", label: "Plant 2" }] },
    { key: "B", label: "Period", kind: "MONTH_RANGE", options: [] },
  ],
};

const report = (id: string, extra: Record<string, unknown> = {}) => ({
  id,
  name: `Report ${id}`,
  status: "OK",
  version: 1,
  problems: [],
  definition: { measures: [], chart: { kind: "TABLE", title: `Title ${id}` } },
  ...extra,
});

const reportTile = (key: string, id: string, x: number, y: number) => ({
  state: "READY",
  tile: { key, kind: "REPORT", reportId: id, x, y, w: 6, h: 4 },
  report: report(id),
});

const view = (tiles: unknown[], filters: unknown[] = [{ dimension: "A", plants: [] }, { dimension: "B", plants: [] }]) => ({
  ok: true,
  data: {
    data: {
      id: "d-1",
      name: "Board",
      scope: "SHARED",
      mine: false,
      editable: false,
      formatVersion: 1,
      version: 2,
      filters,
      tiles: [{ state: "READY", tile: { key: "t1", kind: "TEXT", text: "Plants this month", style: "HEADING", x: 0, y: 0, w: 12, h: 1 } }, ...tiles],
    },
  },
});

const answer = (value: string, extra: Record<string, unknown> = {}, narrowed?: Record<string, unknown>) => ({
  ok: true,
  data: {
    result: {
      columns: [
        { name: "PLANT", role: "DIMENSION", type: "TEXT" },
        { name: "m0", role: "TOTAL", type: "NUMBER" },
      ],
      rows: [["plant-01", value]],
      more: false,
      ...extra,
    },
    missing: [],
    narrowed,
  },
});

beforeEach(() => {
  api.readDashboard.mockReset();
  api.dashboardFilters.mockReset();
  runs.runPage.mockReset();
  api.dashboardFilters.mockResolvedValue({ ok: true, data: { data: offered } });
});

describe("Dashboard (what the home pages place)", () => {
  it("draws the text as text and runs every report tile for the person who looks", async () => {
    api.readDashboard.mockResolvedValue(view([reportTile("t2", "r-1", 0, 1), reportTile("t3", "r-2", 6, 1)]));
    runs.runPage.mockImplementation(async (_app: string, id: string) => answer(id === "r-1" ? "111" : "222"));

    render(<Dashboard application="core" dashboardId="d-1" />);

    expect(await screen.findByRole("heading", { name: "Plants this month" })).toBeInTheDocument();
    expect(await screen.findByRole("cell", { name: "111" })).toBeInTheDocument();
    expect(await screen.findByRole("cell", { name: "222" })).toBeInTheDocument();
    expect(runs.runPage).toHaveBeenCalledTimes(2);
    expect(runs.runPage.mock.calls.map((call) => call[3])).toEqual([undefined, undefined]);
    expect(screen.queryByRole("button", { name: /save|edit|take out/i })).toBeNull();
  });

  it("sends a filter to every report tile, and each tile says what the server said it did to it", async () => {
    api.readDashboard.mockResolvedValue(view([reportTile("t2", "r-1", 0, 1), reportTile("t3", "r-2", 6, 1)]));
    runs.runPage.mockImplementation(async (_app: string, id: string, _cursor: unknown, narrowing: unknown) =>
      id === "r-1"
        ? answer(narrowing ? "11" : "111", {}, { applied: narrowing ? ["A"] : [], notApplied: [], noData: false })
        : answer("222", {}, { applied: [], notApplied: narrowing ? ["A"] : [], noData: false }),
    );
    render(<Dashboard application="core" dashboardId="d-1" />);
    await screen.findByRole("cell", { name: "111" });

    fireEvent.click(await screen.findByRole("button", { name: /^Plant:/ }));
    fireEvent.click(await screen.findByRole("checkbox", { name: "Plant 1" }));

    expect(await screen.findByRole("cell", { name: "11" })).toBeInTheDocument();
    expect(screen.queryByRole("cell", { name: "111" })).toBeNull();
    const second = await screen.findByTestId("dashboard-tile-t3-frame");
    expect(await within(second).findByText("This report cannot be narrowed by plant, so it is shown whole.")).toBeInTheDocument();
    expect(within(await screen.findByTestId("dashboard-tile-t2-frame")).queryByText(/cannot be narrowed/)).toBeNull();
    const narrowed = runs.runPage.mock.calls.filter((call) => call[3]);
    expect(narrowed.map((call) => [call[1], call[3]])).toEqual([
      ["r-1", { plants: ["plant-01"] }],
      ["r-2", { plants: ["plant-01"] }],
    ]);
  });

  it("says in words when nothing matches the filters, never showing an older answer for it", async () => {
    api.readDashboard.mockResolvedValue(view([reportTile("t2", "r-1", 0, 1)]));
    runs.runPage.mockImplementation(async (_app: string, _id: string, _cursor: unknown, narrowing: unknown) =>
      narrowing ? answer("", { rows: [] }, { applied: ["A"], notApplied: [], noData: true }) : answer("111"),
    );
    render(<Dashboard application="core" dashboardId="d-1" />);
    await screen.findByRole("cell", { name: "111" });

    fireEvent.click(await screen.findByRole("button", { name: /^Plant:/ }));
    fireEvent.click(await screen.findByRole("checkbox", { name: "Plant 2" }));

    expect(await screen.findByText("Nothing in this report matches the filters you chose.")).toBeInTheDocument();
    expect(screen.queryByRole("cell", { name: "111" })).toBeNull();
  });

  it("opens the list of the records behind each number, with the filter the server counted with", async () => {
    api.readDashboard.mockResolvedValue(
      view([{
        ...reportTile("t2", "r-1", 0, 1),
        report: report("r-1", { definition: { measures: [], chart: { kind: "TABLE" }, dataset: { kind: "OBJECT", object: "NonConformity" } } }),
      }]),
    );
    const filter = { op: "EQ", field: "plant", values: ["plant-01"] };
    runs.runPage.mockImplementation(async () => ({ ...answer("3"), data: { ...answer("3").data, opens: [filter] } }));
    render(<Dashboard application="core" dashboardId="d-1" />);

    expect(await screen.findByRole("link", { name: "plant-01: 3" })).toHaveAttribute(
      "href",
      `/records/NonConformity?filter=${encodeURIComponent(JSON.stringify(filter))}`,
    );
  });

  it("does not ask for a period until both months are chosen", async () => {
    api.readDashboard.mockResolvedValue(view([reportTile("t2", "r-1", 0, 1)]));
    runs.runPage.mockResolvedValue(answer("111"));
    render(<Dashboard application="core" dashboardId="d-1" />);
    await screen.findByRole("cell", { name: "111" });

    fireEvent.change(screen.getByLabelText("First month"), { target: { value: "2026-01" } });

    expect(await screen.findByText("Choose both months for the period to count.")).toBeInTheDocument();
    expect(runs.runPage).toHaveBeenCalledTimes(1);
    fireEvent.change(screen.getByLabelText("Last month"), { target: { value: "2026-03" } });
    await waitFor(() => expect(runs.runPage).toHaveBeenCalledTimes(2));
    expect(runs.runPage.mock.calls[1]?.[3]).toEqual({ fromMonth: "2026-01", toMonth: "2026-03" });
  });

  it("lets one tile fail with its own words and a retry while the others stay drawn", async () => {
    api.readDashboard.mockResolvedValue(view([reportTile("t2", "r-1", 0, 1), reportTile("t3", "r-2", 6, 1)]));
    let attempts = 0;
    runs.runPage.mockImplementation(async (_app: string, id: string) => {
      if (id === "r-1" && attempts++ === 0) {
        return { ok: false, failure: { code: "INTERNAL_ERROR", message: "This tile could not be worked out." } };
      }
      return answer(id === "r-1" ? "111" : "222");
    });

    render(<Dashboard application="core" dashboardId="d-1" />);

    expect(await screen.findByText("This tile could not be worked out.")).toBeInTheDocument();
    expect(await screen.findByRole("cell", { name: "222" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Try this tile again" }));
    expect(await screen.findByRole("cell", { name: "111" })).toBeInTheDocument();
    expect(screen.queryByText("This tile could not be worked out.")).toBeNull();
    expect(runs.runPage.mock.calls.filter((call) => call[1] === "r-2")).toHaveLength(1);
  });

  it("drops an answer to an older filter when a newer one has been asked", async () => {
    api.readDashboard.mockResolvedValue(view([reportTile("t2", "r-1", 0, 1)]));
    const waiting: Array<(value: unknown) => void> = [];
    runs.runPage.mockImplementation(() => new Promise((resolve) => waiting.push(resolve)));
    render(<Dashboard application="core" dashboardId="d-1" />);
    await waitFor(() => expect(waiting).toHaveLength(1));

    fireEvent.click(await screen.findByRole("button", { name: /^Plant:/ }));
    fireEvent.click(await screen.findByRole("checkbox", { name: "Plant 1" }));
    await waitFor(() => expect(waiting).toHaveLength(2));
    await act(async () => {
      waiting[1]?.(answer("NEW"));
    });
    expect(await screen.findByRole("cell", { name: "NEW" })).toBeInTheDocument();
    await act(async () => {
      waiting[0]?.(answer("OLD"));
    });

    expect(screen.queryByRole("cell", { name: "OLD" })).toBeNull();
    expect(screen.getByRole("cell", { name: "NEW" })).toBeInTheDocument();
  });

  it("runs at most four tiles at a time and every tile in the end", async () => {
    const tiles = Array.from({ length: 8 }, (_, at) => reportTile(`t${at + 2}`, `r-${at}`, (at % 2) * 6, 1 + Math.floor(at / 2) * 4));
    api.readDashboard.mockResolvedValue(view(tiles));
    let inflight = 0;
    let peak = 0;
    runs.runPage.mockImplementation(async (_app: string, id: string) => {
      inflight++;
      peak = Math.max(peak, inflight);
      await new Promise((resolve) => setTimeout(resolve, 10));
      inflight--;
      return answer(`v-${id}`);
    });

    render(<Dashboard application="core" dashboardId="d-1" />);

    expect(await screen.findByRole("cell", { name: "v-r-7" })).toBeInTheDocument();
    expect(runs.runPage).toHaveBeenCalledTimes(8);
    expect(peak).toBeLessThanOrEqual(4);
  });

  it("shows a report that no longer passes with its reasons and never runs it", async () => {
    const broken = {
      state: "READY",
      tile: { key: "t2", kind: "REPORT", reportId: "r-1", x: 0, y: 1, w: 6, h: 4 },
      report: report("r-1", { status: "BROKEN", problems: [{ code: "x", place: "definition.measures[0]", words: "This label does not exist." }] }),
    };
    api.readDashboard.mockResolvedValue(view([broken]));

    render(<Dashboard application="core" dashboardId="d-1" />);

    expect(await screen.findByText(/This report cannot be drawn now. This label does not exist./)).toBeInTheDocument();
    expect(runs.runPage).not.toHaveBeenCalled();
  });

  it("draws a tile the person may mend as one plain sentence, the same whatever the cause", async () => {
    api.readDashboard.mockResolvedValue(view([{ state: "UNAVAILABLE", tile: { key: "t2", kind: "REPORT", reportId: "r-gone", x: 0, y: 1, w: 6, h: 4 } }]));

    render(<Dashboard application="core" dashboardId="d-1" />);

    expect(await screen.findByText("This report is not available. It was removed, or you cannot open it.")).toBeInTheDocument();
    expect(runs.runPage).not.toHaveBeenCalled();
  });

  it("starts with the values the dashboard keeps, and draws the tiles in reading order", async () => {
    api.readDashboard.mockResolvedValue(
      view([reportTile("t3", "r-2", 6, 1), reportTile("t2", "r-1", 0, 1)], [{ dimension: "A", plants: ["plant-02"] }]),
    );
    runs.runPage.mockResolvedValue(answer("1"));

    render(<Dashboard application="core" dashboardId="d-1" />);

    await waitFor(() => expect(runs.runPage).toHaveBeenCalledTimes(2));
    expect(runs.runPage.mock.calls[0]?.[3]).toEqual({ plants: ["plant-02"] });
    fireEvent.click(screen.getByRole("button", { name: /^Plant:/ }));
    expect(screen.getByRole("checkbox", { name: "Plant 2" })).toBeChecked();
    expect(screen.queryByLabelText("First month")).toBeNull();
    const order = screen.getAllByTestId(/^dashboard-cell-/).map((cell) => cell.getAttribute("data-testid"));
    expect(order).toEqual(["dashboard-cell-t1", "dashboard-cell-t2", "dashboard-cell-t3"]);
  });

  it("shows the server's words when the dashboard cannot be read", async () => {
    api.readDashboard.mockResolvedValue({ ok: false, failure: { code: "NOT_FOUND", message: "This dashboard does not exist." } });

    render(<Dashboard application="core" dashboardId="gone" />);

    expect(await screen.findByText("This dashboard does not exist.")).toBeInTheDocument();
  });
});
