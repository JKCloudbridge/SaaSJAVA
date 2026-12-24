import { render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { SavedReportChart } from "./SavedReportChart";

const api = vi.hoisted(() => ({ readReport: vi.fn(), runPage: vi.fn() }));
vi.mock("@/lib/reports/reportApi", async (original) => ({ ...(await original<typeof import("@/lib/reports/reportApi")>()), ...api }));

const run = (rows: string[][], extra: Record<string, unknown> = {}) => ({
  ok: true,
  data: {
    result: {
      columns: [
        { name: "PLANT", role: "DIMENSION", type: "TEXT" },
        { name: "m0", role: "TOTAL", type: "NUMBER" },
      ],
      rows,
      more: false,
      ...extra,
    },
    missing: [],
  },
});

const report = (extra: Record<string, unknown> = {}) => ({
  id: "r-1",
  name: "Score",
  status: "OK",
  version: 3,
  problems: [],
  definition: { measures: [{ label: "l1", title: "Score" }], chart: { kind: "BAR", title: "Score by plant", axis: "PLANT", bars: ["m0"] } },
  ...extra,
});

beforeEach(() => {
  api.readReport.mockReset();
  api.runPage.mockReset();
});

describe("SavedReportChart (what a dashboard places)", () => {
  it("reads the report, runs it for the viewer and draws the chart it keeps, with the title the person typed", async () => {
    api.readReport.mockResolvedValue({ ok: true, data: { data: report() } });
    api.runPage.mockResolvedValue(run([["plant-01", "90"], ["plant-02", "70"]]));

    render(<SavedReportChart application="core" reportId="r-1" />);

    expect(await screen.findByTestId("saved-report-frame")).toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole("heading", { name: "Score by plant" })).toBeInTheDocument());
    expect(await screen.findByTestId("report-plot")).toBeInTheDocument();
    expect(api.runPage).toHaveBeenCalledWith("core", "r-1", undefined);
  });

  it("never runs a report that no longer passes the server's checks and says why", async () => {
    api.readReport.mockResolvedValue({
      ok: true,
      data: { data: report({ status: "BROKEN", problems: [{ code: "unknown_label", place: "definition.measures[0].label", words: "This label does not exist." }] }) },
    });

    render(<SavedReportChart application="core" reportId="r-1" />);

    expect(await screen.findByText(/This report cannot be drawn now. This label does not exist./)).toBeInTheDocument();
    expect(api.runPage).not.toHaveBeenCalled();
  });

  it("shows the server's words when the report cannot be read or run", async () => {
    api.readReport.mockResolvedValue({ ok: false, failure: { code: "NOT_FOUND", message: "This report definition does not exist." } });
    const { unmount } = render(<SavedReportChart application="core" reportId="gone" />);
    expect(await screen.findByText("This report definition does not exist.")).toBeInTheDocument();
    unmount();

    api.readReport.mockResolvedValue({ ok: true, data: { data: report() } });
    api.runPage.mockResolvedValue({ ok: false, failure: { code: "FORBIDDEN", message: "You may not do that." } });
    render(<SavedReportChart application="core" reportId="r-1" />);
    expect(await screen.findByText("You may not do that.")).toBeInTheDocument();
  });

  it("says when it drew only part of what exists", async () => {
    api.readReport.mockResolvedValue({ ok: true, data: { data: report() } });
    api.runPage.mockResolvedValue(run([["plant-01", "90"]], { atLeast: true }));

    render(<SavedReportChart application="core" reportId="r-1" />);

    expect(await screen.findByTestId("saved-report-notes")).toHaveTextContent("more than a report can give at once");
  });
});
