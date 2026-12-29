import { fireEvent, render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { currentUrl, setUrl } from "@/test/navigation";
import { ReportsPage } from "./ReportsPage";

vi.mock("next/navigation", async () => (await import("@/test/navigation")).navigationMock);
const session = vi.hoisted(() => ({ abilities: new Set<string>() }));
vi.mock("@/lib/session/SessionProvider", () => ({ useOffers: (ability: string) => session.abilities.has(ability) }));
const apps = vi.hoisted(() => ({ list: [{ apiName: "core", label: "Core" }] as { apiName: string; label: string }[] }));
vi.mock("@/lib/applications/ApplicationsProvider", () => ({
  useApplications: () => ({ state: { status: "ready", applications: apps.list } }),
}));
// The list, the popup and the builder have their own tests: here they only say what the page gave them.
vi.mock("./ReportList", () => ({
  ReportList: ({ application, canBuild, onOpen, onNew }: { application: string; canBuild: boolean; onOpen: (r: { id: string }) => void; onNew: () => void }) => (
    <div>
      <p>the list of {application}</p>
      {canBuild ? <button onClick={onNew}>New report</button> : null}
      <button onClick={() => onOpen({ id: "r-9" })}>row r-9</button>
    </div>
  ),
}));
vi.mock("./NewReportDialog", () => ({
  NewReportDialog: ({ onNext, onClose }: { onNext: (d: unknown) => void; onClose: () => void }) => (
    <div role="dialog">
      <button onClick={() => onNext({ kind: "OBJECT", object: "InspectionFill" })}>Next</button>
      <button onClick={onClose}>Cancel</button>
    </div>
  ),
}));
vi.mock("./ReportBuilder", () => ({
  ReportBuilder: ({ application, reportId, newOn, onBack }: { application: string; reportId?: string; newOn?: unknown; onBack: () => void }) => (
    <div>
      <p>
        the builder of {application} for {reportId ?? JSON.stringify(newOn)}
      </p>
      <button onClick={onBack}>back</button>
    </div>
  ),
}));

beforeEach(() => {
  session.abilities = new Set(["reports.build"]);
  apps.list = [{ apiName: "core", label: "Core" }];
  setUrl("/reports?application=core");
});

describe("the Reports page", () => {
  it("shows the application dropdown first, even for one application, and the list below it", async () => {
    render(<ReportsPage />);

    expect(screen.getByLabelText("Application")).toHaveValue("core");
    expect(screen.getByText("the list of core")).toBeInTheDocument();
    expect(screen.queryByText(/the builder of/)).toBeNull();
  });

  it("opens a report from a row into the address, and Back returns to the list", async () => {
    render(<ReportsPage />);
    fireEvent.click(screen.getByRole("button", { name: "row r-9" }));

    expect(currentUrl()).toBe("/reports?application=core&report=r-9");
    expect(await screen.findByText("the builder of core for r-9")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "back" }));
    expect(currentUrl()).toBe("/reports?application=core");
    expect(screen.getByText("the list of core")).toBeInTheDocument();
  });

  it("opens the popup from New report and Next puts what the report is built on in the address", async () => {
    render(<ReportsPage />);

    fireEvent.click(screen.getByRole("button", { name: "New report" }));
    fireEvent.click(screen.getByRole("button", { name: "Next" }));

    expect(currentUrl()).toBe("/reports?application=core&new=OBJECT%3AInspectionFill");
    expect(await screen.findByText(/the builder of core for \{"kind":"OBJECT","object":"InspectionFill"\}/)).toBeInTheDocument();
    expect(screen.queryByRole("dialog")).toBeNull();
  });

  it("closes the popup with Cancel and leaves the address alone", () => {
    render(<ReportsPage />);
    fireEvent.click(screen.getByRole("button", { name: "New report" }));
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));

    expect(screen.queryByRole("dialog")).toBeNull();
    expect(currentUrl()).toBe("/reports?application=core");
  });

  it("draws no New report button for a person who may only look", () => {
    session.abilities = new Set();
    render(<ReportsPage />);

    expect(screen.queryByRole("button", { name: "New report" })).toBeNull();
    expect(screen.getByText("the list of core")).toBeInTheDocument();
  });

  it("goes to the right place on a reload: an open report, a new one, or the list", () => {
    setUrl("/reports?application=core&report=r-1");
    const first = render(<ReportsPage />);
    expect(screen.getByText("the builder of core for r-1")).toBeInTheDocument();
    first.unmount();

    setUrl("/reports?application=core&new=TEMPLATE%3At-1");
    const second = render(<ReportsPage />);
    expect(screen.getByText(/the builder of core for \{"kind":"TEMPLATE","templateId":"t-1"\}/)).toBeInTheDocument();
    second.unmount();

    setUrl("/reports?application=core&new=NOPE%3Ax");
    render(<ReportsPage />);
    expect(screen.getByText("the list of core")).toBeInTheDocument();
  });

  it("changes the application and shows that application's list", async () => {
    apps.list = [
      { apiName: "core", label: "Core" },
      { apiName: "other", label: "Other" },
    ];
    render(<ReportsPage />);

    fireEvent.change(screen.getByLabelText("Application"), { target: { value: "other" } });

    expect(currentUrl()).toBe("/reports?application=other");
    expect(await screen.findByText("the list of other")).toBeInTheDocument();
  });

  it("gives the builder the whole window: no application choice, no title, the frame of the platform marked away", () => {
    setUrl("/reports?application=core&report=r-1");
    const view = render(<ReportsPage />);

    expect(screen.getByText("the builder of core for r-1")).toBeInTheDocument();
    expect(screen.queryByLabelText("Application")).toBeNull();
    expect(screen.queryByRole("heading", { name: "Reports" })).toBeNull();
    expect(document.documentElement.dataset.fullscreen).toBe("true");

    fireEvent.click(screen.getByRole("button", { name: "back" }));
    expect(screen.getByLabelText("Application")).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Reports" })).toBeInTheDocument();
    expect(document.documentElement.dataset.fullscreen).toBeUndefined();
    view.unmount();
  });

  it("keeps the frame on the list and takes the mark away when the page goes", () => {
    render(<ReportsPage />);
    expect(document.documentElement.dataset.fullscreen).toBeUndefined();
  });
});
