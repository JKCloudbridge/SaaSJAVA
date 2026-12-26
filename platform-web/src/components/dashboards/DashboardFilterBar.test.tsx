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

    fireEvent.click(screen.getByRole("button", { name: "Period: Default" }));
    expect(screen.getByRole("radio", { name: "Default" })).toBeChecked();
    expect(screen.getAllByRole("radio")).toHaveLength(3);

    fireEvent.click(screen.getByRole("radio", { name: "Last 7 days" }));
    expect(changed).toHaveBeenCalledWith({ choices: { P: ["7d"] }, ranges: {} });
  });

  it("shows what was chosen and taking the choice back leaves no code", () => {
    const changed = vi.fn();
    render(<DashboardFilterBar offered={offered} shown={["P"]} values={{ choices: { P: ["30d"] }, ranges: {} }} onChange={changed} />);

    fireEvent.click(screen.getByRole("button", { name: "Period: Last 30 days" }));
    expect(screen.getByRole("radio", { name: "Last 30 days" })).toBeChecked();

    fireEvent.click(screen.getByRole("radio", { name: "Default" }));
    expect(changed).toHaveBeenCalledWith({ choices: { P: [] }, ranges: {} });
  });

  it("draws only the filters the dashboard offers", () => {
    render(<DashboardFilterBar offered={offered} shown={[]} values={none} onChange={vi.fn()} />);

    expect(screen.queryByRole("button")).toBeNull();
  });
});

describe("a filter of values that takes several, with a search box", () => {
  const plants: DashboardFilterView[] = [
    {
      key: "PLANT",
      label: "Plant",
      kind: "CHOICE",
      options: [
        { code: "PLANT1", label: "Plant 1" },
        { code: "PLANT2", label: "Plant 2" },
        { code: "PLANT3", label: "Plant 3" },
      ],
    },
  ];

  it("says All when nothing is chosen, the names when two are, and how many beyond that", () => {
    const { rerender } = render(<DashboardFilterBar offered={plants} shown={["PLANT"]} values={none} onChange={vi.fn()} />);
    expect(screen.getByRole("button", { name: "Plant: All" })).toBeInTheDocument();

    rerender(<DashboardFilterBar offered={plants} shown={["PLANT"]} values={{ choices: { PLANT: ["PLANT1", "PLANT3"] }, ranges: {} }} onChange={vi.fn()} />);
    expect(screen.getByRole("button", { name: "Plant: Plant 1, Plant 3" })).toBeInTheDocument();

    rerender(<DashboardFilterBar offered={plants} shown={["PLANT"]} values={{ choices: { PLANT: ["PLANT1", "PLANT2", "PLANT3"] }, ranges: {} }} onChange={vi.fn()} />);
    expect(screen.getByRole("button", { name: "Plant: 3 selected" })).toBeInTheDocument();
  });

  it("adds and takes away one value at a time", () => {
    const changed = vi.fn();
    render(<DashboardFilterBar offered={plants} shown={["PLANT"]} values={{ choices: { PLANT: ["PLANT1"] }, ranges: {} }} onChange={changed} />);

    fireEvent.click(screen.getByRole("button", { name: "Plant: Plant 1" }));
    fireEvent.click(screen.getByRole("checkbox", { name: "Plant 2" }));
    expect(changed).toHaveBeenLastCalledWith({ choices: { PLANT: ["PLANT1", "PLANT2"] }, ranges: {} });
    fireEvent.click(screen.getByRole("checkbox", { name: "Plant 1" }));
    expect(changed).toHaveBeenLastCalledWith({ choices: { PLANT: [] }, ranges: {} });
  });

  it("narrows the list by what is typed, selects what is shown and clears", () => {
    const changed = vi.fn();
    render(<DashboardFilterBar offered={plants} shown={["PLANT"]} values={none} onChange={changed} />);

    fireEvent.click(screen.getByRole("button", { name: "Plant: All" }));
    fireEvent.change(screen.getByRole("searchbox", { name: "Search Plant" }), { target: { value: "3" } });
    expect(screen.getAllByRole("checkbox")).toHaveLength(1);
    fireEvent.click(screen.getByRole("button", { name: "Select shown" }));
    expect(changed).toHaveBeenLastCalledWith({ choices: { PLANT: ["PLANT3"] }, ranges: {} });
    fireEvent.change(screen.getByRole("searchbox", { name: "Search Plant" }), { target: { value: "zzz" } });
    expect(screen.getByText("Nothing matches.")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Clear" }));
    expect(changed).toHaveBeenLastCalledWith({ choices: { PLANT: [] }, ranges: {} });
  });

  it("closes on Escape and gives each filter the width the dashboard chose", () => {
    render(<DashboardFilterBar offered={plants} shown={["PLANT"]} widths={{ PLANT: 6 }} values={none} onChange={vi.fn()} />);

    fireEvent.click(screen.getByRole("button", { name: "Plant: All" }));
    expect(screen.getByRole("searchbox", { name: "Search Plant" })).toBeInTheDocument();
    fireEvent.keyDown(document, { key: "Escape" });
    expect(screen.queryByRole("searchbox")).toBeNull();
    expect(screen.getByRole("group", { name: "Plant" }).style.getPropertyValue("--filter-span")).toBe("6");
  });
});
