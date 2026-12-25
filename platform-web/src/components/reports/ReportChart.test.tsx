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
  it("draws a bar for each value, none for no value, in a pattern of the series token", () => {
    const { container } = render(<ReportChart chart={{ kind: "BAR", axis: "MONTH", bars: ["m0"] }} table={monthly} titles={{ m0: "Score" }} />);

    const bars = container.querySelectorAll("rect.report-bar");
    expect(bars).toHaveLength(2);
    expect(bars[0]?.getAttribute("fill")).toMatch(/^url\(#rp.*-0\)$/);
    expect(screen.getByRole("heading", { name: "Report" })).toBeInTheDocument();
  });

  it("reads a month between as an empty slot on the axis", () => {
    render(<ReportChart chart={{ kind: "LINE", axis: "MONTH", lines: ["m0"] }} table={monthly} />);

    expect(screen.getByText("Feb 26")).toBeInTheDocument();
  });

  it("shows every digit the server sent in the tooltip, and follows the arrow keys", () => {
    render(<ReportChart chart={{ kind: "BAR", axis: "MONTH", bars: ["m0"], decimals: 1 }} table={monthly} titles={{ m0: "Score" }} />);
    const plot = screen.getByTestId("report-plot");

    fireEvent.keyDown(plot, { key: "ArrowRight" });
    expect(within(screen.getByTestId("report-tip")).getByText("Score: 90.1234567891")).toBeInTheDocument();
    fireEvent.keyDown(plot, { key: "ArrowRight" });
    expect(within(screen.getByTestId("report-tip")).getByText("Score: no value")).toBeInTheDocument();
    fireEvent.keyDown(plot, { key: "End" });
    expect(within(screen.getByTestId("report-tip")).getByText("Score: 70")).toBeInTheDocument();
    fireEvent.keyDown(plot, { key: "Escape" });
    expect(screen.queryByTestId("report-tip")).toBeNull();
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
});
