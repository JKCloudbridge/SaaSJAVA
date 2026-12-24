import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { dragAndDrop } from "@/test/dragDrop";
import { DashboardBuilder } from "./DashboardBuilder";

const session = vi.hoisted(() => ({ abilities: new Set<string>() }));
vi.mock("@/lib/session/SessionProvider", () => ({ useOffers: (ability: string) => session.abilities.has(ability) }));
const api = vi.hoisted(() => ({ readDashboard: vi.fn(), dashboardFilters: vi.fn(), createDashboard: vi.fn(), changeDashboard: vi.fn() }));
vi.mock("@/lib/dashboards/dashboardApi", async (original) => ({ ...(await original<typeof import("@/lib/dashboards/dashboardApi")>()), ...api }));
const reports = vi.hoisted(() => ({ allReports: vi.fn(), runPage: vi.fn() }));
vi.mock("@/lib/reports/reportApi", async (original) => ({ ...(await original<typeof import("@/lib/reports/reportApi")>()), ...reports }));

const offered = {
  columns: 12,
  maxTileRows: 8,
  maxTiles: 24,
  maxMonthSpan: 36,
  filters: [
    { key: "A", label: "Plant", kind: "CHOICE", options: [{ code: "plant-01", label: "Plant 1" }] },
    { key: "B", label: "Period", kind: "MONTH_RANGE", options: [] },
  ],
};

const saved = (id: string, name: string) => ({
  id,
  name,
  status: "OK",
  version: 1,
  problems: [],
  definition: { measures: [], chart: { kind: "TABLE" } },
});

const answer = {
  ok: true,
  data: { result: { columns: [{ name: "PLANT", role: "DIMENSION", type: "TEXT" }], rows: [["plant-01"]], more: false }, missing: [] },
};

const openView = (tiles: unknown[], extra: Record<string, unknown> = {}) => ({
  ok: true,
  data: { data: { id: "d-1", name: "Board", scope: "PERSONAL", mine: true, editable: true, formatVersion: 1, version: 3, filters: [], tiles, ...extra } },
});

const cell = (key: string) => screen.getByTestId(`dashboard-cell-${key}`);
const place = (key: string) => {
  const style = cell(key).style;
  return [style.getPropertyValue("--tile-col"), style.getPropertyValue("--tile-row"), style.getPropertyValue("--tile-w"), style.getPropertyValue("--tile-h")];
};

beforeEach(() => {
  session.abilities = new Set(["dashboards.build", "dashboards.share"]);
  Object.values(api).forEach((mock) => mock.mockReset());
  Object.values(reports).forEach((mock) => mock.mockReset());
  api.dashboardFilters.mockResolvedValue({ ok: true, data: { data: offered } });
  reports.allReports.mockResolvedValue({ ok: true, data: { reports: [saved("r-1", "Score"), saved("r-2", "Fills")], more: false } });
  reports.runPage.mockResolvedValue(answer);
});

describe("DashboardBuilder", () => {
  it("adds reports and texts by button, each in the first free place", async () => {
    render(<DashboardBuilder application="core" />);

    fireEvent.click(await screen.findByRole("button", { name: "Add Score" }));
    fireEvent.click(screen.getByRole("button", { name: "Add Fills" }));
    fireEvent.click(screen.getByRole("button", { name: "Add a heading" }));

    expect(place("t1")).toEqual(["1", "1", "6", "4"]);
    expect(place("t2")).toEqual(["7", "1", "6", "4"]);
    expect(place("t3")).toEqual(["1", "5", "12", "1"]);
    expect(within(cell("t3")).getByRole("heading", { name: "Heading" })).toBeInTheDocument();
  });

  it("offers every way to add as a real button a keyboard reaches", async () => {
    render(<DashboardBuilder application="core" />);

    const buttons = [await screen.findByRole("button", { name: "Add Score" }), screen.getByRole("button", { name: "Add a note" })];

    buttons.forEach((button) => {
      expect(button.tagName).toBe("BUTTON");
      expect(button).not.toHaveAttribute("tabindex", "-1");
    });
  });

  it("adds what is dropped on the canvas", async () => {
    render(<DashboardBuilder application="core" />);
    const chip = await screen.findByRole("button", { name: "Add Fills" });

    dragAndDrop(chip, screen.getByTestId("dashboard-canvas"));

    await waitFor(() => expect(place("t1")).toEqual(["1", "1", "6", "4"]));
  });

  it("moves and resizes a tile by the arrow keys, with Shift for the size, and takes it out with Delete", async () => {
    render(<DashboardBuilder application="core" />);
    fireEvent.click(await screen.findByRole("button", { name: "Add Score" }));

    fireEvent.keyDown(cell("t1"), { key: "ArrowRight" });
    expect(place("t1")).toEqual(["2", "1", "6", "4"]);
    fireEvent.keyDown(cell("t1"), { key: "ArrowDown" });
    expect(place("t1")).toEqual(["2", "2", "6", "4"]);
    fireEvent.keyDown(cell("t1"), { key: "ArrowLeft", shiftKey: true });
    expect(place("t1")).toEqual(["2", "2", "5", "4"]);
    fireEvent.keyDown(cell("t1"), { key: "ArrowDown", shiftKey: true });
    expect(place("t1")).toEqual(["2", "2", "5", "5"]);
    fireEvent.keyDown(cell("t1"), { key: "Delete" });
    expect(screen.queryByTestId("dashboard-cell-t1")).toBeNull();
  });

  it("does the same by buttons that name the tile, and says why a move is refused", async () => {
    render(<DashboardBuilder application="core" />);
    fireEvent.click(await screen.findByRole("button", { name: "Add Score" }));
    fireEvent.click(screen.getByRole("button", { name: "Add Fills" }));

    fireEvent.click(screen.getByRole("button", { name: "Move right Score" }));
    expect(await screen.findByTestId("dashboard-notice")).toHaveTextContent("Another tile is there.");
    expect(place("t1")).toEqual(["1", "1", "6", "4"]);

    fireEvent.click(screen.getByRole("button", { name: "Make taller Score" }));
    expect(place("t1")).toEqual(["1", "1", "6", "5"]);
    fireEvent.click(screen.getByRole("button", { name: "Take out Fills" }));
    expect(screen.queryByTestId("dashboard-cell-t2")).toBeNull();
  });

  it("saves the whole of what was arranged as the server's shape and keeps the work", async () => {
    api.createDashboard.mockResolvedValue(openView([], { id: "d-9", name: "Mine", version: 0 }));
    const onSaved = vi.fn();
    render(<DashboardBuilder application="core" onSaved={onSaved} />);
    fireEvent.change(await screen.findByLabelText("Name"), { target: { value: "Mine" } });
    fireEvent.click(screen.getByRole("button", { name: "Add Score" }));
    fireEvent.click(screen.getByRole("button", { name: "Add a note" }));
    fireEvent.click(screen.getByRole("checkbox", { name: "Plant" }));

    fireEvent.click(screen.getByRole("button", { name: "Save dashboard" }));

    await waitFor(() => expect(api.createDashboard).toHaveBeenCalledTimes(1));
    const request = api.createDashboard.mock.calls[0]?.[1];
    expect(request).toEqual({
      name: "Mine",
      scope: "PERSONAL",
      version: undefined,
      definition: {
        formatVersion: 1,
        tiles: [
          { key: "t1", kind: "REPORT", reportId: "r-1", x: 0, y: 0, w: 6, h: 4 },
          { key: "t2", kind: "TEXT", text: "Note", style: "NOTE", x: 0, y: 4, w: 12, h: 1 },
        ],
        filters: [{ dimension: "A" }],
      },
    });
    await waitFor(() => expect(onSaved).toHaveBeenCalledWith("d-9"));
  });

  it("shows the server's words with their places on a refusal and keeps what was arranged", async () => {
    api.createDashboard.mockResolvedValue({
      ok: false,
      failure: { code: "VALIDATION_ERROR", message: "x", fields: { code: ["dash_tile_overlap"], "definition.tiles[1]": ["A tile does not cover another."] } },
    });
    render(<DashboardBuilder application="core" />);
    fireEvent.change(await screen.findByLabelText("Name"), { target: { value: "Mine" } });
    fireEvent.click(screen.getByRole("button", { name: "Add Score" }));

    fireEvent.click(screen.getByRole("button", { name: "Save dashboard" }));

    expect(await screen.findByText("tiles[1]: A tile does not cover another.")).toBeInTheDocument();
    expect(screen.getByLabelText("Name")).toHaveValue("Mine");
    expect(screen.getByTestId("dashboard-cell-t1")).toBeInTheDocument();
  });

  it("changes a dashboard that was opened with the version it read, and keeps a tile it could not read", async () => {
    api.readDashboard.mockResolvedValue(
      openView([
        { state: "READY", tile: { key: "t1", kind: "REPORT", reportId: "r-1", x: 0, y: 0, w: 6, h: 4 }, report: saved("r-1", "Score") },
        { state: "UNAVAILABLE", tile: { key: "t2", kind: "REPORT", reportId: "r-gone", x: 6, y: 0, w: 6, h: 4 } },
      ]),
    );
    api.changeDashboard.mockResolvedValue(openView([], { version: 4 }));
    render(<DashboardBuilder application="core" dashboardId="d-1" />);
    expect(await screen.findByText("This report is not available. It was removed, or you cannot open it.")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Name"), { target: { value: "Renamed" } });

    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    await waitFor(() => expect(api.changeDashboard).toHaveBeenCalledTimes(1));
    expect(api.changeDashboard.mock.calls[0]?.[1]).toBe("d-1");
    const request = api.changeDashboard.mock.calls[0]?.[2];
    expect(request?.version).toBe(3);
    expect(request?.definition.tiles.map((tile: { reportId?: string }) => tile.reportId)).toEqual(["r-1", "r-gone"]);
  });

  it("changes the title and the size of the chosen tile", async () => {
    render(<DashboardBuilder application="core" />);
    fireEvent.click(await screen.findByRole("button", { name: "Add Score" }));
    fireEvent.focus(cell("t1"));

    fireEvent.change(screen.getByLabelText("Title shown on this dashboard"), { target: { value: "Plants" } });
    fireEvent.change(screen.getByLabelText("Columns wide"), { target: { value: "4" } });

    expect(place("t1")).toEqual(["1", "1", "4", "4"]);
    expect(cell("t1")).toHaveAttribute("aria-label", "Plants");
  });

  it("offers sharing and saving only to a person the API's list of abilities does not rule out", async () => {
    session.abilities = new Set(["dashboards.build"]);
    const view = render(<DashboardBuilder application="core" />);
    await screen.findByRole("button", { name: "Add Score" });

    expect(screen.getByRole("option", { name: "Everyone in the application" })).toBeDisabled();
    view.unmount();

    session.abilities = new Set();
    render(<DashboardBuilder application="core" />);
    await screen.findByRole("button", { name: "Add Score" });
    expect(screen.queryByRole("button", { name: "Save dashboard" })).toBeNull();
  });
});
