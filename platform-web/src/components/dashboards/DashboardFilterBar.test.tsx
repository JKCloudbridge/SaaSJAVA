import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import type { FilterValues } from "@/lib/dashboards/filterModel";
import type { DashboardFilterView } from "@/lib/dashboards/shape";
import { DashboardFilterBar } from "./DashboardFilterBar";

// The server's description of a filter that takes one choice, written as the test's own double of its answer.
const offered: DashboardFilterView[] = [
  { key: "P", label: "Period", kind: "PICK", options: [{ code: "7d", label: "Last 7 days" }, { code: "30d", label: "Last 30 days" }] },
];
const none: FilterValues = { choices: {}, ranges: {} };

describe("a filter that takes one choice from a list", () => {
  it("is a list with a default, and choosing one tells the page that one code", () => {
    const changed = vi.fn();
    render(<DashboardFilterBar offered={offered} shown={["P"]} values={none} onChange={changed} />);

    const list = screen.getByRole("combobox", { name: "Period" });
    expect(screen.getByRole("option", { name: "Default" })).toBeInTheDocument();
    expect(screen.getAllByRole("option")).toHaveLength(3);

    fireEvent.change(list, { target: { value: "7d" } });
    expect(changed).toHaveBeenCalledWith({ choices: { P: ["7d"] }, ranges: {} });
  });

  it("shows what was chosen and taking the choice back leaves no code", () => {
    const changed = vi.fn();
    render(<DashboardFilterBar offered={offered} shown={["P"]} values={{ choices: { P: ["30d"] }, ranges: {} }} onChange={changed} />);

    const list = screen.getByRole("combobox", { name: "Period" }) as HTMLSelectElement;
    expect(list.value).toBe("30d");

    fireEvent.change(list, { target: { value: "" } });
    expect(changed).toHaveBeenCalledWith({ choices: { P: [] }, ranges: {} });
  });

  it("draws only the filters the dashboard offers", () => {
    render(<DashboardFilterBar offered={offered} shown={[]} values={none} onChange={vi.fn()} />);

    expect(screen.queryByRole("combobox")).toBeNull();
  });
});
