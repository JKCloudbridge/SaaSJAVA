import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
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
  systemDataset: vi.fn(),
}));
vi.mock("@/lib/reports/reportApi", async (original) => ({ ...(await original<typeof import("@/lib/reports/reportApi")>()), ...api }));

const bars = ["AXIS", "SPLIT", "BARS"];
const kinds = {
  seriesColours: 6,
  maxTextChars: 120,
  maxDecimals: 4,
  families: [
    { key: "BAR", label: "Bar" },
    { key: "MAPS", label: "Maps" },
    { key: "LINE", label: "Line" },
    { key: "COMBO", label: "Combo" },
    { key: "PIE", label: "Pie charts" },
    { key: "OTHER", label: "Other" },
  ],
  kinds: [
    { key: "ACTUAL_VS_TARGET", label: "Actual against target", minDimensions: 1, maxDimensions: 2, minMeasures: 2, maxMeasures: 2, roles: ["AXIS", "SPLIT", "BARS", "TARGET"], family: "COMBO" },
    { key: "BAR", label: "Bar", minDimensions: 1, maxDimensions: 2, minMeasures: 1, maxMeasures: 16, roles: bars, family: "BAR" },
    { key: "LINE", label: "Line", minDimensions: 1, maxDimensions: 2, minMeasures: 1, maxMeasures: 16, roles: ["AXIS", "SPLIT", "LINES"], family: "LINE" },
    { key: "STACKED_BAR", label: "Stacked bar", minDimensions: 1, maxDimensions: 2, minMeasures: 1, maxMeasures: 16, roles: bars, family: "BAR" },
    { key: "HEAT_MAP", label: "Heat map", minDimensions: 2, maxDimensions: 3, minMeasures: 1, maxMeasures: 16, roles: ["AXIS", "SPLIT", "VALUE", "BANDS", "MARK"], family: "MAPS" },
    { key: "TABLE", label: "Table", minDimensions: 0, maxDimensions: 3, minMeasures: 0, maxMeasures: 16, roles: [], family: "OTHER" },
    // A kind the server added that the browser has no picture for, and one placed under a section nobody listed.
    { key: "RADAR", label: "Radar", minDimensions: 1, maxDimensions: 1, minMeasures: 1, maxMeasures: 4, roles: bars, family: "OTHER" },
    { key: "SPARK", label: "Spark", minDimensions: 1, maxDimensions: 1, minMeasures: 1, maxMeasures: 1, roles: bars, family: "NOT_LISTED" },
  ],
};

const object = {
  object: "InspectionFill",
  label: "Fill-in",
  pluralLabel: "Fill-ins",
  narrowed: false,
  limits: { maxKeys: 3, maxTotals: 8, maxOrder: 3 },
  fields: [
    { name: "status", label: "Status", type: "PICKLIST", role: "DIMENSION", comparisons: ["EQ", "IN"], grains: [], totals: [] },
    { name: "createdAt", label: "Created", type: "DATETIME", role: "DIMENSION", comparisons: ["BETWEEN"], grains: ["DAY", "MONTH", "YEAR"], totals: [] },
    { name: "score", label: "Score", type: "NUMBER", role: "MEASURE", comparisons: ["BETWEEN", "EQ"], grains: [], totals: ["SUM", "AVERAGE"] },
  ],
};

const template = {
  fields: [
    { name: "PLANT", role: "DIMENSION" },
    { name: "MONTH", role: "DIMENSION" },
    { name: "VALUE", role: "MEASURE" },
    { name: "STATUS", role: "DIMENSION" },
  ],
  labels: [{ id: "lbl1", name: "score", display: "Score" }],
  aggregates: ["SUM", "AVERAGE"],
  statuses: ["APPROVED", "SUBMITTED"],
};

const answer = {
  ok: true,
  data: {
    result: {
      columns: [
        { name: "k0", role: "DIMENSION", type: "TEXT", label: "status" },
        { name: "t0", role: "TOTAL", type: "NUMBER", aggregate: "COUNT" },
      ],
      rows: [["APPROVED", "3"]],
      more: false,
      atLeast: false,
    },
    missing: [],
  },
};

beforeEach(() => {
  state.abilities = new Set(["reports.build", "reports.share"]);
  Object.values(api).forEach((mock) => mock.mockReset());
  api.chartKinds.mockResolvedValue({ ok: true, data: { data: kinds } });
  api.datasetRegistry.mockResolvedValue({
    ok: true,
    data: { data: [{ kind: "TEMPLATE" }, { kind: "OBJECT", id: "InspectionFill", label: "Fill-ins" }, { kind: "APPROVAL" }] },
  });
  api.templatesOf.mockResolvedValue({ ok: true, data: { data: { rows: [{ id: "t-1", name: "Plant activity", number: "PA-1" }, { id: "t-2", name: "Plans" }] } } });
  api.objectDataset.mockResolvedValue({ ok: true, data: { data: object } });
  api.templateDataset.mockResolvedValue({ ok: true, data: { data: template } });
  api.previewPage.mockResolvedValue(answer);
});

const lastBody = () => api.previewPage.mock.calls.at(-1)?.[1];

async function onObject() {
  render(<ReportBuilder application="core" newOn={{ kind: "OBJECT", object: "InspectionFill" }} delay={0} />);
  await screen.findByRole("button", { name: "Status" });
}

async function onTemplate() {
  render(<ReportBuilder application="core" newOn={{ kind: "TEMPLATE", templateId: "t-1" }} delay={0} />);
  await screen.findByRole("button", { name: "Plant" });
}

describe("the left pane", () => {
  it("names the dataset and its kind at the top and offers a way to change it", async () => {
    await onObject();
    const block = screen.getByRole("region", { name: "Dataset" });

    expect(within(block).getByText("Fill-ins")).toBeInTheDocument();
    expect(within(block).getByText(/Records/)).toBeInTheDocument();
    expect(screen.queryByLabelText("Built on")).toBeNull();
    fireEvent.click(within(block).getByRole("button", { name: "Change dataset" }));
    expect(screen.getByLabelText("Built on")).toBeInTheDocument();
  });

  it("has Add dataset as a button, and says plainly that another dataset cannot be added to a report on records", async () => {
    await onObject();
    const add = screen.getByRole("region", { name: "Add dataset" });
    expect(within(add).queryByText("Another dataset cannot be added to this kind of report yet.")).toBeNull();

    fireEvent.click(within(add).getByRole("button", { name: "Add dataset" }));

    expect(within(add).getByText("Another dataset cannot be added to this kind of report yet.")).toBeInTheDocument();
  });

  it("offers the second template to a template report when Add dataset is pressed", async () => {
    await onTemplate();
    const add = screen.getByRole("region", { name: "Add dataset" });
    expect(within(add).queryByRole("region", { name: "Add template" })).toBeNull();
    fireEvent.click(within(add).getByRole("button", { name: "Add dataset" }));

    expect(within(add).getByRole("region", { name: "Add template" })).toBeInTheDocument();
    expect(within(add).getByRole("option", { name: "Plans" })).toBeInTheDocument();
  });

  it("has two tabs, Fields and Filters, that the arrow keys move between", async () => {
    await onObject();
    const fields = screen.getByRole("tab", { name: "Fields" });
    const filters = screen.getByRole("tab", { name: "Filters" });
    expect(fields).toHaveAttribute("aria-selected", "true");
    expect(screen.getByTestId("field-list")).toBeInTheDocument();

    fireEvent.keyDown(fields, { key: "ArrowRight" });

    expect(filters).toHaveAttribute("aria-selected", "true");
    expect(screen.getByRole("tabpanel")).toHaveAttribute("aria-labelledby", filters.id);
    expect(screen.getByTestId("filters-tab")).toBeInTheDocument();
    expect(screen.queryByTestId("field-list")).toBeNull();
    fireEvent.keyDown(filters, { key: "Home" });
    expect(fields).toHaveAttribute("aria-selected", "true");
  });

  it("lists the measures and the dimensions as two lists, and a search narrows both", async () => {
    await onObject();
    expect(within(screen.getByTestId("list-measures")).getByText("Count of records")).toBeInTheDocument();
    expect(within(screen.getByTestId("list-measures")).getByText("Score")).toBeInTheDocument();
    expect(within(screen.getByTestId("list-dimensions")).getByText("Created")).toBeInTheDocument();
    fireEvent.change(screen.getByPlaceholderText("Search fields…"), { target: { value: "stat" } });
    expect(within(screen.getByTestId("list-dimensions")).getByText("Status")).toBeInTheDocument();
    expect(within(screen.getByTestId("list-dimensions")).queryByText("Created")).toBeNull();
  });

  it("adds a field from the down-arrow menu of the list, and offers Remove for one that is in the report", async () => {
    await onObject();

    fireEvent.click(screen.getByRole("button", { name: "Actions for the field Status" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Add to the report" }));
    expect(within(screen.getByTestId("zone-dimensions")).getByText("Status")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Actions for the field Status" }));
    expect(screen.queryByRole("menuitem", { name: "Add to the report" })).toBeNull();
    expect(screen.queryByRole("menuitem", { name: "Move later" })).toBeNull();
    fireEvent.click(screen.getByRole("menuitem", { name: "Remove from the report" }));
    expect(within(screen.getByTestId("zone-dimensions")).queryByText("Status")).toBeNull();
  });

  it("adds a condition on a dimension or a measure in the Filters tab, and the preview asks with it", async () => {
    await onObject();
    fireEvent.click(screen.getByRole("button", { name: "Status" }));
    fireEvent.click(screen.getByRole("button", { name: "Count of records" }));
    fireEvent.click(screen.getByRole("tab", { name: "Filters" }));

    fireEvent.click(screen.getByRole("button", { name: "Add a condition" }));
    fireEvent.change(screen.getByLabelText("Field of condition 1"), { target: { value: "score" } });
    fireEvent.change(screen.getByLabelText("Comparison of condition 1"), { target: { value: "EQ" } });
    fireEvent.change(screen.getByLabelText("Value of condition 1"), { target: { value: "5" } });

    await waitFor(() => expect(lastBody()?.objectQuestion?.filter).toMatchObject({ field: "score" }));
    fireEvent.click(screen.getByRole("button", { name: "Remove condition 1" }));
    await waitFor(() => expect(lastBody()?.objectQuestion?.filter).toBeUndefined());
  });

  it("lists the conditions of a template report in use as sentences, each removable", async () => {
    await onTemplate();
    fireEvent.click(screen.getByRole("tab", { name: "Filters" }));
    expect(screen.queryByRole("list", { name: "Filters in use" })).toBeNull();

    fireEvent.change(screen.getByLabelText("Plants (separated by commas)"), { target: { value: "P1, P2" } });
    fireEvent.change(screen.getByLabelText("From month"), { target: { value: "2026-04" } });

    const inUse = screen.getByRole("list", { name: "Filters in use" });
    expect(within(inUse).getByText("Plants: P1, P2")).toBeInTheDocument();
    expect(within(inUse).getByText("From month 2026-04")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Remove the filter Plants: P1, P2" }));
    expect(screen.queryByText("Plants: P1, P2")).toBeNull();
    expect(screen.getByLabelText("Plants (separated by commas)")).toHaveValue("");
    expect(screen.getByText("From month 2026-04")).toBeInTheDocument();
  });
});

describe("the chart list", () => {
  it("is in the owner's sections in order, with the kinds the registry places under each", async () => {
    await onObject();
    const list = screen.getByTestId("chart-list");
    const headings = within(list).getAllByRole("heading", { level: 4 }).map((one) => one.textContent);

    expect(headings).toEqual(["Bar", "Maps", "Line", "Combo", "Pie charts", "Other"]);
    expect(within(within(list).getByRole("region", { name: "Bar" })).getAllByRole("button").map((one) => one.textContent)).toEqual(["Bar", "Stacked bar"]);
    expect(within(within(list).getByRole("region", { name: "Maps" })).getByRole("button", { name: "Heat map" })).toBeInTheDocument();
    expect(within(within(list).getByRole("region", { name: "Combo" })).getByRole("button", { name: "Actual against target" })).toBeInTheDocument();
  });

  it("shows the section with no chart yet and says so, with nothing to choose", async () => {
    await onObject();
    const pie = within(screen.getByTestId("chart-list")).getByRole("region", { name: "Pie charts" });

    expect(within(pie).getByText("No charts yet.")).toBeInTheDocument();
    expect(within(pie).queryByRole("button")).toBeNull();
  });

  it("still shows a kind with no picture, and one placed under a section nobody listed", async () => {
    await onObject();
    const other = within(screen.getByTestId("chart-list")).getByRole("region", { name: "Other" });

    expect(within(other).getByRole("button", { name: "Radar" })).toBeInTheDocument();
    expect(within(other).getByRole("button", { name: "Spark" })).toBeInTheDocument();
  });

  it("chooses a kind, and dims one that does not fit with the reason", async () => {
    await onObject();
    fireEvent.click(screen.getByRole("button", { name: "Status" }));
    fireEvent.click(screen.getByRole("button", { name: "Count of records" }));
    const list = screen.getByTestId("chart-list");

    expect(within(list).getByRole("button", { name: "Heat map" })).toBeDisabled();
    expect(within(list).getByRole("button", { name: "Heat map" })).toHaveAttribute("title", expect.stringContaining("needs 2 to 3 to group by"));
    fireEvent.click(within(list).getByRole("button", { name: "Stacked bar" }));
    await waitFor(() => expect(lastBody()?.chart?.kind).toBe("STACKED_BAR"));
    expect(within(list).getByRole("button", { name: "Stacked bar" })).toHaveAttribute("aria-pressed", "true");
  });
});

describe("the layout", () => {
  it("lists the fields, then the selection and chart, then the chart list, so a narrow screen stacks them in that order", async () => {
    await onObject();
    const fields = screen.getByRole("region", { name: "Fields" });
    const middle = screen.getByRole("region", { name: "Chart" });
    const right = screen.getByRole("region", { name: "Chart list and properties" });

    expect(fields.compareDocumentPosition(middle) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(middle.compareDocumentPosition(right) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    const properties = within(right).getByTestId("report-properties");
    expect(within(right).getByTestId("chart-list").compareDocumentPosition(properties) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });

  it("shows the Dimensions row above the Measures row", async () => {
    await onObject();
    const dimensions = screen.getByTestId("zone-dimensions");
    const measures = screen.getByTestId("zone-measures");

    expect(dimensions.compareDocumentPosition(measures) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });
});

describe("the inventory of the old builder", () => {
  it("reaches every text, number, colour, kind option, order and condition the old screen could set", async () => {
    await onObject();
    fireEvent.click(screen.getByRole("button", { name: "Status" }));
    fireEvent.click(screen.getByRole("button", { name: "Count of records" }));
    const properties = screen.getByTestId("report-properties");

    expect(properties).toHaveAttribute("open");
    for (const label of ["Title", "Subtitle", "Text under the axis", "Text beside the values"]) {
      expect(within(properties).getByLabelText(label)).toBeInTheDocument();
    }
    expect(within(properties).getByLabelText(/Decimals on the labels/)).toBeInTheDocument();
    for (const group of ["Texts", "Numbers", "Colours", "Order"]) {
      expect(within(properties).getByRole("region", { name: group })).toBeInTheDocument();
    }
    expect(within(properties).getByLabelText("Order by")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Created" }));
    expect(within(properties).getByLabelText(/On the axis/)).toBeInTheDocument();
    expect(within(properties).getByRole("region", { name: "Kind options" })).toBeInTheDocument();
    fireEvent.click(within(screen.getByTestId("chart-list")).getByRole("button", { name: "Heat map" }));
    expect(await within(properties).findByLabelText(/Colour changes at/)).toBeInTheDocument();
  });

  it("keeps the texts of the chart in the saved description exactly as before", async () => {
    await onObject();
    fireEvent.click(screen.getByRole("button", { name: "Status" }));
    fireEvent.click(screen.getByRole("button", { name: "Count of records" }));
    const properties = screen.getByTestId("report-properties");

    fireEvent.change(within(properties).getByLabelText("Title"), { target: { value: "By status" } });
    fireEvent.change(within(properties).getByLabelText("Subtitle"), { target: { value: "This year" } });
    fireEvent.change(within(properties).getByLabelText("Text under the axis"), { target: { value: "Status" } });
    fireEvent.change(within(properties).getByLabelText("Text beside the values"), { target: { value: "Fill-ins" } });

    await waitFor(() =>
      expect(lastBody()?.chart).toMatchObject({ title: "By status", subtitle: "This year", xTitle: "Status", yTitle: "Fill-ins" }),
    );
  });

  it("keeps the rename of a template report's total as the title it always was", async () => {
    await onTemplate();
    fireEvent.click(screen.getByRole("button", { name: "Plant" }));
    fireEvent.click(screen.getByRole("button", { name: "Score" }));

    fireEvent.click(within(screen.getByTestId("zone-measures")).getByRole("button", { name: /^Actions for / }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Rename" }));
    fireEvent.change(screen.getByLabelText(/^New name of /), { target: { value: "Plant score" } });
    fireEvent.keyDown(screen.getByLabelText(/^New name of /), { key: "Enter" });

    await waitFor(() => expect(lastBody()?.measures?.[0]?.title).toBe("Plant score"));
    expect(lastBody()?.chart?.titles).toBeUndefined();
  });
});
