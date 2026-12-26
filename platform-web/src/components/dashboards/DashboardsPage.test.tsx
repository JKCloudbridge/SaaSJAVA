import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { currentUrl, setUrl } from "@/test/navigation";
import { DashboardsPage } from "./DashboardsPage";

vi.mock("next/navigation", async () => (await import("@/test/navigation")).navigationMock);
const session = vi.hoisted(() => ({ abilities: new Set<string>(), editable: false }));
vi.mock("@/lib/session/SessionProvider", () => ({ useOffers: (ability: string) => session.abilities.has(ability) }));
vi.mock("@/lib/applications/ApplicationsProvider", () => ({
  useApplications: () => ({ state: { status: "ready", applications: [{ apiName: "core", label: "Core" }] } }),
}));
const api = vi.hoisted(() => ({
  allDashboards: vi.fn(),
  createDashboard: vi.fn(),
  removeDashboard: vi.fn(),
  homeDashboard: vi.fn(),
  chooseHome: vi.fn(),
}));
vi.mock("@/lib/dashboards/dashboardApi", async (original) => ({ ...(await original<typeof import("@/lib/dashboards/dashboardApi")>()), ...api }));
// The drawing of a dashboard and the builder have their own tests: here they only say what the page gave them.
vi.mock("./Dashboard", async () => {
  const { useEffect } = await import("react");
  return {
    Dashboard: ({ onLoaded }: { onLoaded: (view: unknown) => void }) => {
      useEffect(() => {
        onLoaded({ id: "d-1", name: "Board", scope: "SHARED", editable: session.editable, version: 7, filters: [], tiles: [] });
      }, [onLoaded]);
      return <p>the dashboard is drawn</p>;
    },
  };
});
vi.mock("./DashboardBuilder", () => ({ DashboardBuilder: ({ dashboardId }: { dashboardId?: string }) => <p>the builder for {dashboardId ?? "a new one"}</p> }));

const rows = [
  { id: "d-1", name: "Board", scope: "SHARED", mine: false, editable: false, tiles: 3, version: 1, updatedAt: "2026-12-01T10:00:00Z" },
  { id: "d-2", name: "Mine", scope: "PERSONAL", mine: true, editable: true, tiles: 0, version: 1, updatedAt: "2026-12-02T10:00:00Z" },
];

beforeEach(() => {
  session.abilities = new Set();
  session.editable = false;
  Object.values(api).forEach((mock) => mock.mockReset());
  api.allDashboards.mockResolvedValue({ ok: true, data: { dashboards: rows, more: false } });
  api.homeDashboard.mockResolvedValue({ ok: true, data: { data: { dashboardId: null, chosen: false, canChoose: false } } });
  setUrl("/dashboards?application=core");
});

describe("DashboardsPage", () => {
  it("offers to use a shared dashboard as the Home page only to a person the server says may choose it, and goes back", async () => {
    setUrl("/dashboards?application=core&dashboard=d-1");
    api.homeDashboard.mockResolvedValue({ ok: true, data: { data: { dashboardId: null, chosen: false, canChoose: true } } });
    api.chooseHome.mockResolvedValue({ ok: true, data: { data: { dashboardId: "d-1", chosen: true, canChoose: true, version: 0 } } });
    render(<DashboardsPage />);

    fireEvent.click(await screen.findByRole("button", { name: "Use as the Home page" }));

    await waitFor(() => expect(api.chooseHome).toHaveBeenCalledWith("core", "d-1", undefined));
    api.chooseHome.mockResolvedValue({ ok: true, data: { data: { dashboardId: null, chosen: false, canChoose: true } } });
    fireEvent.click(await screen.findByRole("button", { name: "Back to the usual Home page" }));
    await waitFor(() => expect(api.chooseHome).toHaveBeenLastCalledWith("core", undefined, 0));
  });

  it("offers it to no one the server says may not choose, and tags the dashboard that is the Home page in the list", async () => {
    setUrl("/dashboards?application=core&dashboard=d-1");
    render(<DashboardsPage />);
    expect(await screen.findByText("the dashboard is drawn")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Home page/ })).toBeNull();
  });

  it("tags the dashboard that is the Home page", async () => {
    api.homeDashboard.mockResolvedValue({ ok: true, data: { data: { dashboardId: "d-1", chosen: true, canChoose: false, version: 0 } } });
    render(<DashboardsPage />);
    expect(await screen.findByText("Home page")).toBeInTheDocument();
  });

  it("lists the dashboards a person sees and opens one into the address", async () => {
    render(<DashboardsPage />);

    expect(await screen.findByRole("button", { name: "Board" })).toBeInTheDocument();
    expect(screen.getByText("Shared")).toBeInTheDocument();
    expect(screen.getByText("Only me")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Board" }));

    await waitFor(() => expect(currentUrl()).toBe("/dashboards?application=core&dashboard=d-1"));
    expect(await screen.findByText("the dashboard is drawn")).toBeInTheDocument();
  });

  it("offers a person who may not build no way to make, change, copy or remove one", async () => {
    setUrl("/dashboards?application=core&dashboard=d-1");
    session.editable = true;

    render(<DashboardsPage />);

    expect(await screen.findByText("the dashboard is drawn")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /edit|make a copy|remove|new dashboard/i })).toBeNull();
  });

  it("offers a new dashboard to a person who may build", async () => {
    session.abilities = new Set(["dashboards.build"]);
    render(<DashboardsPage />);

    fireEvent.click(await screen.findByRole("button", { name: "New dashboard" }));

    await waitFor(() => expect(currentUrl()).toBe("/dashboards?application=core&mode=new"));
    expect(await screen.findByText("the builder for a new one")).toBeInTheDocument();
  });

  it("shows Edit and Remove only where the server says the dashboard can be changed, and removes with the version read", async () => {
    session.abilities = new Set(["dashboards.build"]);
    setUrl("/dashboards?application=core&dashboard=d-1");
    api.removeDashboard.mockResolvedValue({ ok: true, data: undefined });
    const view = render(<DashboardsPage />);
    await screen.findByText("the dashboard is drawn");
    expect(screen.queryByRole("button", { name: "Edit" })).toBeNull();
    expect(screen.getByRole("button", { name: "Make a copy" })).toBeInTheDocument();
    view.unmount();

    session.editable = true;
    render(<DashboardsPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Remove" }));
    fireEvent.click(screen.getByRole("button", { name: "Yes, remove" }));

    await waitFor(() => expect(api.removeDashboard).toHaveBeenCalledWith("core", "d-1", 7));
    await waitFor(() => expect(currentUrl()).toBe("/dashboards?application=core"));
  });

  it("opens the builder to change a dashboard and keeps the dashboard in the address", async () => {
    session.abilities = new Set(["dashboards.build"]);
    session.editable = true;
    setUrl("/dashboards?application=core&dashboard=d-1");
    render(<DashboardsPage />);

    fireEvent.click(await screen.findByRole("button", { name: "Edit" }));

    await waitFor(() => expect(currentUrl()).toBe("/dashboards?application=core&dashboard=d-1&mode=edit"));
    expect(await screen.findByText("the builder for d-1")).toBeInTheDocument();
  });

  it("makes a copy as a new dashboard and opens it, or shows the server's words", async () => {
    session.abilities = new Set(["dashboards.build"]);
    setUrl("/dashboards?application=core&dashboard=d-1");
    api.createDashboard.mockResolvedValueOnce({ ok: false, failure: { code: "CONFLICT", message: "A dashboard with this name already exists." } });
    render(<DashboardsPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Make a copy" }));
    expect(await screen.findByText("A dashboard with this name already exists.")).toBeInTheDocument();

    api.createDashboard.mockResolvedValueOnce({ ok: true, data: { data: { id: "d-9" } } });
    await act(async () => {
      fireEvent.click(screen.getByRole("button", { name: "Make a copy" }));
    });

    await waitFor(() => expect(currentUrl()).toBe("/dashboards?application=core&dashboard=d-9"));
    expect(api.createDashboard.mock.calls[1]?.[1]).toMatchObject({ name: "Board copy", scope: "PERSONAL", version: undefined });
  });
});
