import { render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { rememberApplications } from "@/lib/applications/objectRoles";
import { setUrl } from "@/test/navigation";
import { fakeApi, json } from "@/test/fakeApi";
import { HomePage } from "./HomePage";

vi.mock("next/navigation", async () => (await import("@/test/navigation")).navigationMock);
vi.mock("./application", () => ({ useApplication: () => "inspection", useApplicationLabel: () => "Home" }));
vi.mock("@/components/apps/ApplicationOverview", () => ({
  ApplicationOverview: ({ applicationApiName }: { applicationApiName: string }) => (
    <p data-testid="application-overview">{applicationApiName}</p>
  ),
}));

let home: { dashboardId: string | null } = { dashboardId: null };

beforeEach(() => {
  home = { dashboardId: null };
  fakeApi({
    "GET /api/v1/reports/dashboards/home": () => json({ data: { ...home, chosen: home.dashboardId !== null, canChoose: false } }),
    "GET /api/v1/reports/dashboards/d-1": () => json({ data: { id: "d-1", name: "Chosen", scope: "SHARED", tiles: [], filters: [], version: 0 } }),
    "GET /api/v1/reports/dashboards/filters": () => json({ data: { filters: [] } }),
    "GET /api/v1/approvals/inbox/summary": () => json({ data: { openTasks: 0, available: false } }),
  });
});

afterEach(() => {
  rememberApplications([]);
  vi.unstubAllGlobals();
});

describe("the Home page of an application of the kind", () => {
  it("draws the dashboard that is its Home", async () => {
    setUrl("/apps/inspection/s-home");
    home = { dashboardId: "d-1" };

    render(<HomePage />);

    expect(await screen.findByTestId("home-dashboard")).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Home", level: 1, hidden: true })).toBeInTheDocument();
    expect(screen.queryByTestId("application-overview")).toBeNull();
  });

  it("draws the overview of the application's tabs when no dashboard is its Home", async () => {
    setUrl("/apps/inspection/s-home");

    render(<HomePage />);

    expect(await screen.findByTestId("application-overview")).toHaveTextContent("inspection");
    expect(screen.queryByTestId("home-dashboard")).toBeNull();
  });
});
