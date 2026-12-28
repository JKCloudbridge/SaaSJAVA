import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { ReportList } from "./ReportList";

const api = vi.hoisted(() => ({ allReports: vi.fn(), datasetRegistry: vi.fn(), templatesOf: vi.fn(), removeReport: vi.fn() }));
vi.mock("@/lib/reports/reportApi", async (original) => ({ ...(await original<typeof import("@/lib/reports/reportApi")>()), ...api }));

const report = (id: string, name: string, extra: Record<string, unknown> = {}) => ({
  id,
  name,
  scope: "PERSONAL",
  status: "OK",
  version: 1,
  updatedAt: "2026-12-01T10:00:00Z",
  definition: { dataset: { kind: "OBJECT", object: "InspectionFill" } },
  ...extra,
});

const reports = [
  report("r-1", "Fill-ins by status"),
  report("r-2", "Plant scores", { scope: "SHARED", templateId: "t-1", definition: { dataset: { kind: "TEMPLATE" } }, updatedAt: "2026-12-05T10:00:00Z" }),
  report("r-3", "Waiting", { status: "BROKEN", definition: { dataset: { kind: "APPROVAL", object: "InspectionFill" } } }),
];

beforeEach(() => {
  Object.values(api).forEach((mock) => mock.mockReset());
  api.allReports.mockResolvedValue({ ok: true, data: { reports, more: false } });
  api.datasetRegistry.mockResolvedValue({ ok: true, data: { data: [{ kind: "OBJECT", id: "InspectionFill", label: "Fill-ins" }] } });
  api.templatesOf.mockResolvedValue({ ok: true, data: { data: { rows: [{ id: "t-1", name: "Plant activity", number: "PA-1" }] } } });
});

const names = () => within(screen.getByTestId("report-list")).getAllByTestId("report-row").map((row) => within(row).getAllByRole("cell")[0]!.textContent);

function show(canBuild = true, handlers: { onOpen?: () => void; onNew?: () => void } = {}) {
  return render(<ReportList application="core" canBuild={canBuild} onOpen={handlers.onOpen ?? vi.fn()} onNew={handlers.onNew ?? vi.fn()} />);
}

describe("the list of reports", () => {
  it("lists every report with what it is built on in the API's words, who sees it and a tag when it cannot be drawn", async () => {
    show();
    const row = (await screen.findByText("Plant scores")).closest("tr")!;

    expect(names()).toEqual(["Fill-ins by status", "Plant scores", "Waiting"]);
    expect(within(row).getByText("Values of a template: PA-1 Plant activity")).toBeInTheDocument();
    expect(within(row).getByText("Everyone who may read it")).toBeInTheDocument();
    const first = screen.getByText("Fill-ins by status").closest("tr")!;
    expect(within(first).getByText("Records: Fill-ins")).toBeInTheDocument();
    expect(within(first).getByText("Only you")).toBeInTheDocument();
    expect(within(screen.getByText("Waiting").closest("tr")!).getByText("Cannot be drawn")).toBeInTheDocument();
    expect(within(screen.getByText("Waiting").closest("tr")!).getByText("Approval requests: Fill-ins")).toBeInTheDocument();
  });

  it("says so when there are no reports, and shows the server's words when the list cannot be read", async () => {
    api.allReports.mockResolvedValue({ ok: true, data: { reports: [], more: false } });
    const { unmount } = show();
    expect(await screen.findByText("There are no reports yet.")).toBeInTheDocument();
    unmount();

    api.allReports.mockResolvedValue({ ok: false, failure: { code: "FORBIDDEN", message: "You may not read these." } });
    show();
    expect(await screen.findByText("You may not read these.")).toBeInTheDocument();
  });

  it("searches by name and by what the report is built on, and says what matched nothing", async () => {
    show();
    await screen.findByText("Plant scores");

    fireEvent.change(screen.getByLabelText("Search reports"), { target: { value: "plant" } });
    expect(names()).toEqual(["Plant scores"]);
    fireEvent.change(screen.getByLabelText("Search reports"), { target: { value: "approval" } });
    expect(names()).toEqual(["Waiting"]);
    fireEvent.change(screen.getByLabelText("Search reports"), { target: { value: "zzz" } });
    expect(await screen.findByText("Nothing matches “zzz”.")).toBeInTheDocument();
  });

  it("orders by a click on a header, high to low, then low to high, then as read", async () => {
    show();
    await screen.findByText("Plant scores");

    fireEvent.click(screen.getByRole("button", { name: "Name, not ordered" }));
    expect(names()).toEqual(["Waiting", "Plant scores", "Fill-ins by status"]);
    fireEvent.click(screen.getByRole("button", { name: "Name, highest first" }));
    expect(names()).toEqual(["Fill-ins by status", "Plant scores", "Waiting"]);
    fireEvent.click(screen.getByRole("button", { name: "Changed, not ordered" }));
    expect(names()[0]).toBe("Plant scores");
  });

  it("opens the report of a row", async () => {
    const onOpen = vi.fn();
    show(true, { onOpen });
    fireEvent.click(await screen.findByRole("button", { name: "Plant scores" }));

    expect(onOpen).toHaveBeenCalledWith(expect.objectContaining({ id: "r-2" }));
  });

  it("removes a report only after asking, and takes it off the list", async () => {
    api.removeReport.mockResolvedValue({ ok: true, data: undefined });
    show();
    await screen.findByText("Plant scores");

    fireEvent.click(screen.getByRole("button", { name: "Actions for Plant scores" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Remove" }));
    expect(api.removeReport).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Keep it" }));
    expect(api.removeReport).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole("button", { name: "Actions for Plant scores" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Remove" }));
    await act(async () => {
      fireEvent.click(screen.getByRole("button", { name: "Yes, remove" }));
    });

    expect(api.removeReport).toHaveBeenCalledWith("core", "r-2", 1);
    await waitFor(() => expect(names()).toEqual(["Fill-ins by status", "Waiting"]));
  });

  it("keeps the report and shows the server's words when a removal is refused", async () => {
    api.removeReport.mockResolvedValue({ ok: false, failure: { code: "FORBIDDEN", message: "You may not remove this report." } });
    show();
    await screen.findByText("Plant scores");
    fireEvent.click(screen.getByRole("button", { name: "Actions for Plant scores" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Remove" }));
    await act(async () => {
      fireEvent.click(screen.getByRole("button", { name: "Yes, remove" }));
    });

    expect(await screen.findByText("You may not remove this report.")).toBeInTheDocument();
  });

  it("draws New report only for a person who may build, and no removal menu either", async () => {
    const onNew = vi.fn();
    const { unmount } = show(true, { onNew });
    await screen.findByText("Plant scores");
    fireEvent.click(screen.getByRole("button", { name: "New report" }));
    expect(onNew).toHaveBeenCalledTimes(1);
    unmount();

    show(false);
    await screen.findByText("Plant scores");
    expect(screen.queryByRole("button", { name: "New report" })).toBeNull();
    expect(screen.queryByRole("button", { name: /Actions for/ })).toBeNull();
  });

  it("says when only the first reports were listed", async () => {
    api.allReports.mockResolvedValue({ ok: true, data: { reports, more: true } });
    show();
    expect(await screen.findByText(/Only the first reports are listed/)).toBeInTheDocument();
  });
});
