import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { dragAndDrop } from "@/test/dragDrop";
import { ReportBuilder } from "./ReportBuilder";

const state = vi.hoisted(() => ({ abilities: new Set<string>() }));

vi.mock("@/lib/session/SessionProvider", () => ({ useOffers: (ability: string) => state.abilities.has(ability) }));

const api = vi.hoisted(() => ({
  chartKinds: vi.fn(),
  datasetRegistry: vi.fn(),
  templatesOf: vi.fn(),
  objectDataset: vi.fn(),
  templateDataset: vi.fn(),
  approvalDataset: vi.fn(),
  previewPage: vi.fn(),
  createReport: vi.fn(),
  changeReport: vi.fn(),
  readReport: vi.fn(),
  removeReport: vi.fn(),
  allReports: vi.fn(),
  systemDataset: vi.fn(),
}));

vi.mock("@/lib/reports/reportApi", async (original) => ({ ...(await original<typeof import("@/lib/reports/reportApi")>()), ...api }));

const kinds = {
  seriesColours: 6,
  maxTextChars: 120,
  maxDecimals: 4,
  kinds: [
    { key: "ACTUAL_VS_TARGET", label: "Actual against target", minDimensions: 1, maxDimensions: 2, minMeasures: 2, maxMeasures: 2, roles: ["AXIS", "SPLIT", "BARS", "TARGET"] },
    { key: "BAR", label: "Bar", minDimensions: 1, maxDimensions: 2, minMeasures: 1, maxMeasures: 16, roles: ["AXIS", "SPLIT", "BARS"] },
    { key: "LINE", label: "Line", minDimensions: 1, maxDimensions: 2, minMeasures: 1, maxMeasures: 16, roles: ["AXIS", "SPLIT", "LINES"] },
    { key: "STACKED_BAR", label: "Stacked bar", minDimensions: 1, maxDimensions: 2, minMeasures: 1, maxMeasures: 16, roles: ["AXIS", "SPLIT", "BARS"] },
    { key: "NUMBER_TILE", label: "Number tile", minDimensions: 0, maxDimensions: 0, minMeasures: 1, maxMeasures: 1, roles: ["VALUE"] },
    { key: "TABLE", label: "Table", minDimensions: 0, maxDimensions: 3, minMeasures: 0, maxMeasures: 16, roles: [] },
  ],
};

const object = {
  object: "InspectionFill",
  label: "Fill-in",
  pluralLabel: "Fill-ins",
  narrowed: false,
  limits: { maxKeys: 3, maxTotals: 8, maxOrder: 3 },
  fields: [
    { name: "status", label: "Status", type: "PICKLIST", role: "DIMENSION", comparisons: ["EQ", "IN"], grains: [], totals: ["COUNT_DISTINCT"] },
    { name: "createdAt", label: "Created", type: "DATETIME", role: "DIMENSION", comparisons: ["BETWEEN"], grains: ["DAY", "MONTH", "YEAR"], totals: [] },
    { name: "score", label: "Score", type: "NUMBER", role: "MEASURE", comparisons: ["BETWEEN", "EQ"], grains: [], totals: ["SUM", "AVERAGE"] },
  ],
};

const answer = (rows: string[][] = [["APPROVED", "3"], ["DRAFT", "2"]], extra: Record<string, unknown> = {}) => ({
  ok: true,
  data: {
    result: {
      columns: [
        { name: "k0", role: "DIMENSION", type: "TEXT", label: "status" },
        { name: "t0", role: "TOTAL", type: "NUMBER", aggregate: "COUNT" },
      ],
      rows,
      more: false,
      atLeast: false,
      ...extra,
    },
    missing: [],
  },
});

const saved = (extra: Record<string, unknown> = {}) => ({
  id: "r-1",
  name: "Fill-ins by status",
  scope: "PERSONAL",
  status: "OK",
  version: 1,
  problems: [],
  definition: {
    formatVersion: 1,
    dataset: { kind: "OBJECT", object: "InspectionFill" },
    objectQuestion: { keys: [{ field: "status" }], totals: [{ aggregate: "COUNT" }] },
    chart: { kind: "BAR", axis: "k0", bars: ["t0"] },
  },
  ...extra,
});

beforeEach(() => {
  state.abilities = new Set(["reports.build", "reports.share"]);
  Object.values(api).forEach((mock) => mock.mockReset());
  api.chartKinds.mockResolvedValue({ ok: true, data: { data: kinds } });
  api.datasetRegistry.mockResolvedValue({ ok: true, data: { data: [{ kind: "TEMPLATE" }, { kind: "OBJECT", id: "InspectionFill", label: "Fill-ins" }, { kind: "APPROVAL" }] } });
  api.templatesOf.mockResolvedValue({ ok: true, data: { data: { rows: [{ id: "t-1", name: "Plant activity", number: "PA-1" }] } } });
  api.objectDataset.mockResolvedValue({ ok: true, data: { data: object } });
  api.previewPage.mockResolvedValue(answer());
  api.allReports.mockResolvedValue({ ok: true, data: { reports: [saved()], more: false } });
  api.readReport.mockResolvedValue({ ok: true, data: { data: saved() } });
});

async function open() {
  render(<ReportBuilder application="core" delay={0} />);
  await screen.findByRole("option", { name: "Fill-ins" });
  fireEvent.change(screen.getByLabelText("Object"), { target: { value: "InspectionFill" } });
  await screen.findByRole("button", { name: "Status" });
}

const lastBody = () => api.previewPage.mock.calls.at(-1)?.[1];

describe("the report builder", () => {
  it("adds a dimension with the keyboard and a measure with a button and draws the chart the server counted", async () => {
    await open();

    fireEvent.keyDown(screen.getByRole("button", { name: "Status" }), { key: "Enter" });
    fireEvent.click(screen.getByRole("button", { name: "Measures" }));
    fireEvent.click(screen.getByRole("button", { name: "Count of records" }));

    await waitFor(() => expect(lastBody()?.objectQuestion?.totals).toEqual([{ aggregate: "COUNT" }]));
    expect(lastBody()?.objectQuestion?.keys).toEqual([{ field: "status" }]);
    expect(lastBody()?.chart).toMatchObject({ kind: "BAR", axis: "k0", bars: ["t0"] });
    expect(await screen.findByTestId("report-plot")).toBeInTheDocument();
    const groupBy = screen.getByTestId("zone-dimensions");
    expect(within(groupBy).getByText("Status")).toBeInTheDocument();
    expect(screen.getByText("The numbers count only what you may read.")).toBeInTheDocument();
  });

  it("adds a field dropped on its list and not one dropped on the wrong list", async () => {
    await open();
    const chip = screen.getByRole("button", { name: "Status" });

    dragAndDrop(chip, screen.getByTestId("zone-measures"));
    expect(within(screen.getByTestId("zone-dimensions")).queryByText("Status")).toBeNull();
    dragAndDrop(chip, screen.getByTestId("zone-dimensions"));
    expect(within(screen.getByTestId("zone-dimensions")).getByText("Status")).toBeInTheDocument();
  });

  it("takes a field out and moves one, each button named after what it moves", async () => {
    await open();
    fireEvent.click(screen.getByRole("button", { name: "Status" }));
    fireEvent.click(screen.getByRole("button", { name: "Created" }));
    expect(screen.getByRole("button", { name: "Move Status down" })).toBeEnabled();
    fireEvent.click(screen.getByRole("button", { name: "Move Status down" }));
    const items = within(screen.getByTestId("zone-dimensions")).getAllByRole("listitem").map((item) => item.textContent);
    expect(items[0]).toContain("Created");
    fireEvent.click(screen.getByRole("button", { name: "Take out Created (month)" }));
    expect(within(screen.getByTestId("zone-dimensions")).queryByText(/Created/)).toBeNull();
  });

  it("changes the kind of chart at any time, keeping what was chosen", async () => {
    await open();
    fireEvent.click(screen.getByRole("button", { name: "Status" }));
    fireEvent.click(screen.getByRole("button", { name: "Measures" }));
    fireEvent.click(screen.getByRole("button", { name: "Count of records" }));
    fireEvent.change(await screen.findByLabelText("Title"), { target: { value: "By status" } });

    fireEvent.click(screen.getByRole("button", { name: "Line" }));

    await waitFor(() => expect(lastBody()?.chart).toMatchObject({ kind: "LINE", lines: ["t0"], title: "By status" }));
    expect(screen.getByRole("button", { name: "Line" })).toHaveAttribute("aria-pressed", "true");
    expect(screen.getByRole("button", { name: "Number tile" })).toBeDisabled();
  });

  it("keeps the person's work and shows the server's words with the place when a question is refused", async () => {
    api.previewPage.mockResolvedValue({ ok: false, failure: { code: "VALIDATION_ERROR", message: "The request is invalid.", fields: { "definition.objectQuestion.keys[0]": ["This field cannot be used."], code: ["unknown_field"] } } });
    await open();
    fireEvent.click(screen.getByRole("button", { name: "Status" }));
    fireEvent.click(screen.getByRole("button", { name: "Measures" }));
    fireEvent.click(screen.getByRole("button", { name: "Count of records" }));

    await waitFor(() => expect(api.previewPage).toHaveBeenCalled());
    api.createReport.mockResolvedValue({ ok: false, failure: { code: "VALIDATION_ERROR", message: "The request is invalid.", fields: { "definition.chart.axis": ["Choose a column the report has, of the right sort."], code: ["chart_column"] } } });
    await act(async () => {
      fireEvent.click(screen.getByRole("button", { name: /Save report/ }));
    });

    expect(await screen.findByText("chart.axis: Choose a column the report has, of the right sort.")).toBeInTheDocument();
    expect(within(screen.getByTestId("zone-dimensions")).getByText("Status")).toBeInTheDocument();
    expect(screen.getByTestId("unsaved")).toBeInTheDocument();
  });

  it("saves as a new report with the body the preview asked and says it is saved", async () => {
    api.createReport.mockResolvedValue({ ok: true, data: { data: saved({ name: "Mine" }) } });
    await open();
    fireEvent.click(screen.getByRole("button", { name: "Status" }));
    fireEvent.click(screen.getByRole("button", { name: "Measures" }));
    fireEvent.click(screen.getByRole("button", { name: "Count of records" }));
    fireEvent.change(screen.getByLabelText("Name"), { target: { value: "Mine" } });
    await waitFor(() => expect(lastBody()?.objectQuestion?.totals).toHaveLength(1));

    await act(async () => {
      fireEvent.click(screen.getByRole("button", { name: /Save report/ }));
    });

    expect(api.createReport).toHaveBeenCalledTimes(1);
    const [application, request, templateId] = api.createReport.mock.calls[0]!;
    expect(application).toBe("core");
    expect(templateId).toBeUndefined();
    expect(request).toMatchObject({ name: "Mine", scope: "PERSONAL", definition: lastBody() });
    expect(await screen.findByText("Saved.")).toBeInTheDocument();
    expect(screen.queryByTestId("unsaved")).toBeNull();
    expect(screen.getByRole("button", { name: /Save changes/ })).toBeInTheDocument();
  });

  it("opens a saved report from the list and changes it with the version it read", async () => {
    api.changeReport.mockResolvedValue({ ok: true, data: { data: saved({ version: 2 }) } });
    render(<ReportBuilder application="core" delay={0} />);
    await screen.findByRole("option", { name: "Fill-ins" });

    fireEvent.click(screen.getByRole("button", { name: "Open a report" }));
    fireEvent.click(await screen.findByRole("button", { name: "Open Fill-ins by status" }));

    expect(await screen.findByDisplayValue("Fill-ins by status")).toBeInTheDocument();
    expect(within(await screen.findByTestId("zone-dimensions")).getByText("Status")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Name"), { target: { value: "Renamed" } });
    await act(async () => {
      fireEvent.click(screen.getByRole("button", { name: /Save changes/ }));
    });
    expect(api.changeReport).toHaveBeenCalledWith("core", "r-1", expect.objectContaining({ name: "Renamed", version: 1 }));
  });

  it("removes a report from the list only after asking", async () => {
    api.removeReport.mockResolvedValue({ ok: true, data: undefined });
    render(<ReportBuilder application="core" delay={0} />);
    await screen.findByRole("option", { name: "Fill-ins" });
    fireEvent.click(screen.getByRole("button", { name: "Open a report" }));

    fireEvent.click(await screen.findByRole("button", { name: "Remove Fill-ins by status" }));
    expect(api.removeReport).not.toHaveBeenCalled();
    await act(async () => {
      fireEvent.click(screen.getByRole("button", { name: "Yes, remove" }));
    });

    expect(api.removeReport).toHaveBeenCalledWith("core", "r-1", 1);
    expect(await screen.findByText("There are no saved reports yet.")).toBeInTheDocument();
  });

  it("lets a person who may only read look and explore, and offers them no save, new or remove", async () => {
    state.abilities = new Set();
    api.readReport.mockResolvedValue({ ok: true, data: { data: saved({ scope: "SHARED" }) } });
    render(<ReportBuilder application="core" reportId="r-1" delay={0} />);

    expect(await screen.findByDisplayValue("Fill-ins by status")).toBeInTheDocument();
    expect(await screen.findByTestId("report-plot")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Save/ })).toBeNull();
    expect(screen.queryByRole("button", { name: "New report" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Remove" })).toBeNull();
    expect(screen.getByRole("button", { name: "Open a report" })).toBeInTheDocument();
    expect(api.previewPage).toHaveBeenCalled();
  });

  it("offers sharing only to a person the list of abilities allows", async () => {
    state.abilities = new Set(["reports.build"]);
    await open();

    expect(screen.getByRole("option", { name: "Everyone who may read it" })).toBeDisabled();
  });

  it("shows why a report that no longer passes cannot be drawn, in the server's words", async () => {
    api.readReport.mockResolvedValue({
      ok: true,
      data: { data: saved({ status: "BROKEN", problems: [{ code: "unknown_field", place: "definition.objectQuestion.keys[0]", words: "This field does not exist." }] }) },
    });
    api.previewPage.mockResolvedValue({ ok: false, failure: { code: "VALIDATION_ERROR", message: "This field does not exist." } });
    render(<ReportBuilder application="core" reportId="r-1" delay={0} />);

    expect(await screen.findByText("objectQuestion.keys[0]: This field does not exist.")).toBeInTheDocument();
  });

  it("says when a label is missing and when not everything was drawn", async () => {
    api.previewPage.mockResolvedValue({
      ok: true,
      data: { result: { ...answer().data.result, more: false, atLeast: true }, missing: ["t0"] },
    });
    await open();
    fireEvent.click(screen.getByRole("button", { name: "Status" }));
    fireEvent.click(screen.getByRole("button", { name: "Measures" }));
    fireEvent.click(screen.getByRole("button", { name: "Count of records" }));

    expect(await screen.findByTestId("report-chart-missing")).toHaveTextContent("Label missing");
    expect(screen.getByTestId("report-chart-notes")).toHaveTextContent("more than a report can give at once");
  });

  it("builds a report on a table the platform works out: a table is chosen, and the chart follows its columns", async () => {
    api.datasetRegistry.mockResolvedValue({ ok: true, data: { data: [{ kind: "OBJECT", id: "InspectionFill", label: "Fill-ins" }, { kind: "SYSTEM", id: "QUALITY", label: "Quality tables" }] } });
    api.systemDataset.mockResolvedValue({
      ok: true,
      data: {
        data: {
          name: "QUALITY",
          label: "Quality tables",
          tables: [
            { name: "TEMPLATES_BY_STATUS", label: "Templates by status", columns: [{ name: "STATUS_LABEL", role: "DIMENSION", type: "TEXT", label: "Status label" }, { name: "COUNT", role: "TOTAL", type: "NUMBER", label: "Count" }] },
          ],
        },
      },
    });
    api.previewPage.mockResolvedValue({
      ok: true,
      data: {
        result: { columns: [{ name: "STATUS_LABEL", role: "DIMENSION", type: "TEXT" }, { name: "COUNT", role: "TOTAL", type: "NUMBER" }], rows: [["Active", "4"]], more: false, atLeast: false },
        missing: [],
      },
    });
    render(<ReportBuilder application="core" delay={0} />);
    await screen.findByRole("option", { name: "A table the platform works out" });

    fireEvent.change(screen.getByLabelText("Built on"), { target: { value: "SYSTEM" } });
    fireEvent.change(screen.getByLabelText("Tables of"), { target: { value: "QUALITY" } });
    expect(await screen.findByTestId("system-tables")).toBeInTheDocument();
    expect(api.previewPage).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Templates by status" }));

    await waitFor(() => expect(lastBody()?.systemQuestion).toEqual({ table: "TEMPLATES_BY_STATUS" }));
    expect(lastBody()?.dataset).toEqual({ kind: "SYSTEM", object: "QUALITY" });
    expect(lastBody()?.chart).toMatchObject({ kind: "BAR", axis: "STATUS_LABEL", bars: ["COUNT"] });
    expect(lastBody()).not.toHaveProperty("measures");

    api.createReport.mockResolvedValue({ ok: true, data: { data: { id: "r-5", name: "By status", scope: "PERSONAL", status: "OK", version: 1, problems: [], definition: lastBody() } } });
    fireEvent.change(screen.getByLabelText("Name"), { target: { value: "By status" } });
    await act(async () => {
      fireEvent.click(screen.getByRole("button", { name: /Save report/ }));
    });
    expect(api.createReport.mock.calls.at(-1)?.[2]).toBeUndefined();
    expect(await screen.findByText("Saved.")).toBeInTheDocument();
  });
});
