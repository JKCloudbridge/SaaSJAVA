import { fireEvent, render, screen, within } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import type { ReportTable } from "@/lib/reports/types";
import { ReportChart } from "./ReportChart";

const columns = (...names: [string, string][]) => names.map(([name, type]) => ({ name, type, role: type === "NUMBER" ? "TOTAL" : "DIMENSION" }));

const monthly: ReportTable = {
  columns: columns(["MONTH", "MONTH"], ["m0", "NUMBER"]),
  rows: [
    ["2026-01", "90.1234567891"],
    ["2026-02", null],
    ["2026-03", "70"],
  ],
};

describe("ReportChart", () => {
  it("draws a bar for each value, none for no value, in the solid colour of the series token", () => {
    const { container } = render(<ReportChart chart={{ kind: "BAR", axis: "MONTH", bars: ["m0"] }} table={monthly} titles={{ m0: "Score" }} />);

    const bars = container.querySelectorAll("rect.report-bar");
    expect(bars).toHaveLength(2);
    expect(bars[0]?.getAttribute("fill")).toBe("var(--series-1)");
    expect(screen.getByRole("heading", { name: "Report" })).toBeInTheDocument();
  });

  it("never draws a pattern: every bar is the solid colour of its series, however many series there are", () => {
    const five: ReportTable = {
      columns: columns(["PLANT", "TEXT"], ["MONTH", "MONTH"], ["m0", "NUMBER"]),
      rows: Array.from({ length: 5 }, (_, at) => [`Plant ${at + 1}`, "2026-01", String(60 + at)]),
    };
    const { container } = render(<ReportChart chart={{ kind: "BAR", axis: "MONTH", split: "PLANT", bars: ["m0"] }} table={five} />);

    const fills = Array.from(container.querySelectorAll("rect.report-bar")).map((bar) => bar.getAttribute("fill"));
    expect(fills).toEqual(["var(--series-1)", "var(--series-2)", "var(--series-3)", "var(--series-4)", "var(--series-5)"]);
    expect(container.querySelector("pattern")).toBeNull();
  });

  it("draws a number tile without a table switch and without a label nobody typed, and a trend line when it groups by one thing", () => {
    const flat: ReportTable = { columns: columns(["m0", "NUMBER"]), rows: [["85.363676"]] };
    const alone = render(<ReportChart chart={{ kind: "NUMBER_TILE", title: "Average score", value: "m0" }} table={flat} />);
    expect(screen.getByTestId("report-tile")).toHaveTextContent("85.36");
    expect(screen.queryByText("Total 1")).toBeNull();
    expect(screen.queryByRole("button", { name: /view as table/i })).toBeNull();
    expect(screen.queryByTestId("report-tile-trend")).toBeNull();
    alone.unmount();

    const over: ReportTable = {
      columns: columns(["MONTH", "MONTH"], ["m0", "NUMBER"]),
      rows: [["2026-01", "80"], ["2026-02", "90"], ["2026-03", null], ["2026-04", "85.5"]],
    };
    render(<ReportChart chart={{ kind: "NUMBER_TILE", title: "Average score", value: "m0", axis: "MONTH" }} table={over} />);
    expect(screen.getByTestId("report-tile")).toHaveTextContent("85.5");
    expect(screen.getByTestId("report-tile-trend")).toHaveAccessibleName(/Trend over 4 values, from 80 to 85.5/);
  });

  it("labels every month of the axis while each has room, and leaves some out only when they would touch", () => {
    const months = (count: number): ReportTable => ({
      columns: columns(["MONTH", "MONTH"], ["m0", "NUMBER"]),
      rows: Array.from({ length: count }, (_, at) => [`${2026 + Math.floor(at / 12)}-${String((at % 12) + 1).padStart(2, "0")}`, String(60 + at)]),
    });
    const ten = render(<ReportChart chart={{ kind: "BAR", axis: "MONTH", bars: ["m0"] }} table={months(10)} />);
    const monthLabel = /^[A-Z][a-z]{2} \d{2}$/;
    const drawn = (root: HTMLElement) => Array.from(root.querySelectorAll("text.chart-axis")).filter((node) => monthLabel.test(node.textContent ?? ""));
    expect(drawn(ten.container)).toHaveLength(10);
    ten.unmount();
    const year = render(<ReportChart chart={{ kind: "BAR", axis: "MONTH", bars: ["m0"] }} table={months(12)} />);
    expect(drawn(year.container)).toHaveLength(12);
    year.unmount();
    const many = render(<ReportChart chart={{ kind: "BAR", axis: "MONTH", bars: ["m0"] }} table={months(30)} />);
    expect(drawn(many.container).length).toBeLessThan(30);
  });

  it("smooths a line through its points and leaves a gap where there is no value", () => {
    const { container } = render(<ReportChart chart={{ kind: "LINE", axis: "MONTH", lines: ["m0"] }} table={monthly} />);

    const drawing = container.querySelector("path.report-line")?.getAttribute("d") ?? "";
    expect(drawing.startsWith("M")).toBe(true);
    expect(drawing.match(/M/g)).toHaveLength(2);
  });

  it("reads a month between as an empty slot on the axis", () => {
    render(<ReportChart chart={{ kind: "LINE", axis: "MONTH", lines: ["m0"] }} table={monthly} />);

    expect(screen.getByText("Feb 26")).toBeInTheDocument();
  });

  it("shows two decimals at most in the tooltip, or the report's own number of decimals, and follows the arrow keys", () => {
    render(<ReportChart chart={{ kind: "BAR", axis: "MONTH", bars: ["m0"], decimals: 1 }} table={monthly} titles={{ m0: "Score" }} />);
    const plot = screen.getByTestId("report-plot");

    fireEvent.keyDown(plot, { key: "ArrowRight" });
    expect(screen.getByTestId("report-tip")).toHaveTextContent("Score: 90.1");
    fireEvent.keyDown(plot, { key: "ArrowRight" });
    expect(screen.getByTestId("report-tip")).toHaveTextContent("Score: no value");
    fireEvent.keyDown(plot, { key: "End" });
    expect(screen.getByTestId("report-tip")).toHaveTextContent("Score: 70");
    fireEvent.keyDown(plot, { key: "Escape" });
    expect(screen.queryByTestId("report-tip")).toBeNull();
  });

  it("rounds to two decimals when the report says nothing, in the tooltip and the label, and never in the table", () => {
    const { container } = render(<ReportChart chart={{ kind: "BAR", axis: "MONTH", bars: ["m0"] }} table={monthly} titles={{ m0: "Score" }} />);

    expect(Array.from(container.querySelectorAll(".report-mark-label")).map((label) => label.textContent)).toEqual(["90.12", "70"]);
    fireEvent.keyDown(screen.getByTestId("report-plot"), { key: "ArrowRight" });
    expect(screen.getByTestId("report-tip")).toHaveTextContent("Score: 90.12");
    fireEvent.click(screen.getByRole("button", { name: /view as table/i }));
    expect(screen.getByRole("cell", { name: "90.1234567891" })).toBeInTheDocument();
  });

  it("rounds only the label at the mark and never the table", () => {
    const { container } = render(<ReportChart chart={{ kind: "BAR", axis: "MONTH", bars: ["m0"], decimals: 1 }} table={monthly} />);

    expect(Array.from(container.querySelectorAll(".report-mark-label")).map((label) => label.textContent)).toEqual(["90.1", "70"]);
    fireEvent.click(screen.getByRole("button", { name: /view as table/i }));
    expect(screen.getByRole("cell", { name: "90.1234567891" })).toBeInTheDocument();
  });

  it("offers the table of the same numbers with a blank for a gap", () => {
    render(<ReportChart chart={{ kind: "BAR", axis: "MONTH", bars: ["m0"] }} table={monthly} titles={{ MONTH: "Month", m0: "Score" }} />);

    fireEvent.click(screen.getByRole("button", { name: /view as table/i }));
    const rows = screen.getAllByRole("row").map((row) => Array.from(row.querySelectorAll("th, td")).map((cell) => cell.textContent));
    expect(rows).toEqual([
      ["Month", "Score"],
      ["Jan 26", "90.1234567891"],
      ["Feb 26", ""],
      ["Mar 26", "70"],
    ]);
  });

  it("says that a seventh series is in the table and not in the drawing", () => {
    const rows = Array.from({ length: 7 }, (_, at) => ["2026-01", `plant-0${at + 1}`, String(at + 1)]);
    const table: ReportTable = { columns: columns(["MONTH", "MONTH"], ["PLANT", "TEXT"], ["m0", "NUMBER"]), rows };

    render(<ReportChart chart={{ kind: "LINE", axis: "MONTH", split: "PLANT", lines: ["m0"] }} table={table} />);

    expect(screen.getByTestId("report-chart-notes")).toHaveTextContent("7 series exist; the chart shows 6; the table shows all.");
    expect(within(screen.getByRole("list", { name: "Series" })).getAllByRole("listitem")).toHaveLength(6);
  });

  it("shows a number tile, the words for nothing to show, and the notes it is given", () => {
    const tile: ReportTable = { columns: columns(["COUNT", "NUMBER"]), rows: [["12"]] };
    const { rerender } = render(<ReportChart chart={{ kind: "NUMBER_TILE", value: "COUNT" }} table={tile} titles={{ COUNT: "Waiting" }} notes={["Drawn: the first 1000 groups, and more exist. Add a condition to narrow it."]} />);

    expect(screen.getByTestId("report-tile")).toHaveTextContent("12");
    expect(screen.getByTestId("report-chart-notes")).toHaveTextContent("Add a condition to narrow it.");

    rerender(<ReportChart chart={{ kind: "NUMBER_TILE", value: "COUNT" }} table={{ columns: tile.columns, rows: [] }} />);
    expect(screen.getByRole("status")).toHaveTextContent(/no value to show/i);
  });

  it("shows the earlier figure with how far the value is from it, the whole it is of and a second figure", () => {
    const wide: ReportTable = {
      columns: columns(["SENT", "NUMBER"], ["PREVIOUS", "NUMBER"], ["PLANTS", "NUMBER"], ["WITHOUT_PLAN", "NUMBER"]),
      rows: [["3", "2", "5", "1"]],
    };
    render(
      <ReportChart
        chart={{ kind: "NUMBER_TILE", value: "SENT", compare: "PREVIOUS", whole: "PLANTS", extra: "WITHOUT_PLAN" }}
        table={wide}
        titles={{ SENT: "Plants that sent", PREVIOUS: "Earlier month", PLANTS: "Plants", WITHOUT_PLAN: "Without a plan" }}
      />,
    );

    expect(screen.getByTestId("report-tile")).toHaveTextContent("3");
    expect(screen.getByTestId("report-tile-whole")).toHaveTextContent("of 5");
    expect(screen.getByTestId("report-tile-compare")).toHaveTextContent("Earlier month: 2 (change +1)");
    expect(screen.getByTestId("report-tile-extra")).toHaveTextContent("Without a plan: 1");
  });

  it("marks a label the Revision no longer has and still draws its values", () => {
    const { container } = render(<ReportChart chart={{ kind: "BAR", axis: "MONTH", bars: ["m0"] }} table={monthly} titles={{ m0: "Score" }} missing={["m0"]} />);

    expect(screen.getByTestId("report-chart-missing")).toHaveTextContent("Label missing: Score");
    expect(container.querySelectorAll("rect.report-bar")).toHaveLength(2);
  });

  it("is only a table for a report with no chart", () => {
    render(<ReportChart table={monthly} titles={{ m0: "Score" }} />);

    expect(screen.getByRole("columnheader", { name: "Score" })).toBeInTheDocument();
    expect(screen.queryByTestId("report-plot")).toBeNull();
  });

  describe("the heat map and the switch between bars and lines", () => {
    const plants: ReportTable = {
      columns: columns(["PLANT", "TEXT"], ["MONTH", "MONTH"], ["m0", "NUMBER"]),
      rows: [
        ["Plant 1", "2026-01", "88.55"],
        ["Plant 1", "2026-02", "79.5"],
        ["Plant 1", "2026-03", "93.4"],
        ["Plant 3", "2026-01", "85"],
        ["Plant 3", "2026-03", "62.05"],
      ],
    };
    const heat = { kind: "HEAT_MAP", axis: "MONTH", split: "PLANT", value: "m0", bands: ["85", "90"] };

    it("colours a cell by the band its number has reached, a number equal to a band having reached it", () => {
      render(<ReportChart chart={heat} table={plants} titles={{ m0: "Score" }} />);

      const cells = screen.getAllByTestId("report-heat-cell");
      // Plant 1: Jan 88.55 (85 to 90), Feb 79.5 (below), Mar 93.4 (90 or more); Plant 3: Jan 85 (reached 85), Feb none, Mar 62.05.
      expect(cells.map((cell) => cell.getAttribute("data-band"))).toEqual(["2", "0", "3", "2", "none", "0"]);
      expect(cells.map((cell) => cell.textContent)).toEqual(["88.55", "79.5", "93.4", "85", "–No value", "62.05"]);
    });

    it("says a month with no value is no value, never a low number, and names every colour in a legend", () => {
      render(<ReportChart chart={heat} table={plants} />);

      const legend = within(screen.getByTestId("report-heat-legend"));
      expect(legend.getByText("Below 85")).toBeInTheDocument();
      expect(legend.getByText("85 up to 90")).toBeInTheDocument();
      expect(legend.getByText("90 or more")).toBeInTheDocument();
      expect(legend.getByText("No value")).toBeInTheDocument();
      expect(screen.getByRole("rowheader", { name: "Plant 3" })).toBeInTheDocument();
      expect(screen.getByRole("columnheader", { name: "Feb 26" })).toBeInTheDocument();
    });

    it("writes the words of a third column under the number, and for a month with no number too", () => {
      const withPlan: ReportTable = {
        columns: columns(["PLANT", "TEXT"], ["MONTH", "MONTH"], ["PLAN", "TEXT"], ["m0", "NUMBER"]),
        rows: [
          ["Plant 1", "2026-01", "", "88.55"],
          ["Plant 1", "2026-02", "Plan owed", "79.5"],
          ["Plant 1", "2026-03", "Plan submitted", "80"],
          ["Plant 3", "2026-01", "In review", null],
        ],
      };
      render(<ReportChart chart={{ ...heat, mark: "PLAN" }} table={withPlan} />);

      expect(screen.getAllByTestId("report-heat-note").map((note) => note.textContent)).toEqual(["Plan owed", "Plan submitted", "In review"]);
      expect(screen.getAllByTestId("report-heat-cell")[1]).toHaveAttribute("title", "Plant 1, Feb 26: 79.5, Plan owed");
      fireEvent.click(screen.getByRole("button", { name: /view as table/i }));
      expect(screen.getByRole("cell", { name: "79.5 (Plan owed)" })).toBeInTheDocument();
    });

    it("uses one colour scale when no band is given", () => {
      render(<ReportChart chart={{ ...heat, bands: undefined }} table={plants} />);

      const cells = screen.getAllByTestId("report-heat-cell");
      expect(cells[0]?.getAttribute("data-band")).toBe("scale");
      expect(cells[4]?.getAttribute("data-band")).toBe("none");
    });

    it("draws a row for every plant, however many there are", () => {
      const many: ReportTable = {
        columns: plants.columns,
        rows: Array.from({ length: 9 }, (_, at) => [`Plant ${at + 1}`, "2026-01", String(70 + at)]),
      };
      render(<ReportChart chart={heat} table={many} />);

      expect(screen.getAllByRole("rowheader")).toHaveLength(9);
    });

    it("lets the person who looks switch the same numbers between bars and lines", () => {
      const { container } = render(<ReportChart chart={{ kind: "BAR_OR_LINE", axis: "MONTH", bars: ["m0"] }} table={monthly} titles={{ m0: "Score" }} />);

      expect(container.querySelectorAll("rect.report-bar")).toHaveLength(2);
      expect(container.querySelectorAll("path.report-line")).toHaveLength(0);
      fireEvent.click(screen.getByRole("button", { name: "Line" }));
      expect(container.querySelectorAll("rect.report-bar")).toHaveLength(0);
      expect(container.querySelectorAll("path.report-line")).toHaveLength(1);
      expect(screen.getByRole("button", { name: "Line" })).toHaveAttribute("aria-pressed", "true");
      fireEvent.click(screen.getByRole("button", { name: "Bar" }));
      expect(container.querySelectorAll("rect.report-bar")).toHaveLength(2);
    });

    it("offers no switch to a plain bar", () => {
      render(<ReportChart chart={{ kind: "BAR", axis: "MONTH", bars: ["m0"] }} table={monthly} />);

      expect(screen.queryByTestId("report-switch")).toBeNull();
    });
  });
});
