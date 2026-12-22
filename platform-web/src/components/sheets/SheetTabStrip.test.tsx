import { fireEvent, render, screen, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import type { StripTab } from "@/lib/sheets/tabStrip";
import { SheetTabStrip, stripTabId } from "./SheetTabStrip";

const TABS: StripTab[] = [
  { key: "main", name: "Checks", tags: [] },
  { key: "t2", name: "Data", tags: [{ text: "3 to fill in", words: "3 required cells on this sheet are still empty.", tone: "warn" }] },
  { key: "t3", name: "Notes", tags: [{ text: "info", words: "Information only: nothing is filled in on this sheet.", tone: "info" }] },
];

function draw(props: Partial<Parameters<typeof SheetTabStrip>[0]> = {}) {
  const onChange = vi.fn();
  render(
    <SheetTabStrip tabs={TABS} current="main" onChange={onChange} label="Sheets" prefix="x" panelId="panel" {...props} />,
  );
  return onChange;
}

// SH7: the tabs under the grid, as in a spreadsheet program, with the tab-list keys.
describe("the tab strip", () => {
  it("is a tab list with one tab for each sheet and the open one selected", () => {
    draw({ current: "t2" });

    const list = screen.getByRole("tablist", { name: "Sheets" });
    const tabs = within(list).getAllByRole("tab");
    expect(tabs.map((tab) => tab.id)).toEqual(["main", "t2", "t3"].map((key) => stripTabId("x", key)));
    expect(tabs.map((tab) => tab.getAttribute("aria-selected"))).toEqual(["false", "true", "false"]);
    expect(tabs.every((tab) => tab.getAttribute("aria-controls") === "panel")).toBe(true);
  });

  it("draws nothing for a template of one tab", () => {
    draw({ tabs: [TABS[0] as StripTab] });

    expect(screen.queryByTestId("sheet-tabstrip")).toBeNull();
  });

  it("lets Tab reach only the open tab, and the arrow keys move between the others", () => {
    draw({ current: "t2" });

    const tabs = screen.getAllByRole("tab");
    expect(tabs.map((tab) => tab.getAttribute("tabindex"))).toEqual(["-1", "0", "-1"]);
  });

  it("moves the focus with the arrow keys, Home and End, and opens nothing until Enter or a click", () => {
    const onChange = draw();
    const [first, second, third] = screen.getAllByRole("tab") as [HTMLElement, HTMLElement, HTMLElement];

    first.focus();
    fireEvent.keyDown(first, { key: "ArrowRight" });
    expect(second).toHaveFocus();
    fireEvent.keyDown(second, { key: "End" });
    expect(third).toHaveFocus();
    fireEvent.keyDown(third, { key: "ArrowLeft" });
    expect(second).toHaveFocus();
    fireEvent.keyDown(second, { key: "Home" });
    expect(first).toHaveFocus();
    expect(onChange).not.toHaveBeenCalled();

    fireEvent.click(third);
    expect(onChange).toHaveBeenCalledWith("t3");
  });

  it("stops at the first and the last tab", () => {
    draw();
    const [first, , third] = screen.getAllByRole("tab") as [HTMLElement, HTMLElement, HTMLElement];

    first.focus();
    fireEvent.keyDown(first, { key: "ArrowLeft" });
    expect(first).toHaveFocus();
    third.focus();
    fireEvent.keyDown(third, { key: "ArrowRight" });
    expect(third).toHaveFocus();
  });

  it("shows what the server says about a tab, in a short mark and in words for a screen reader", () => {
    draw();

    const mark = screen.getByTestId("sheet-tab-tag-t2");
    expect(mark).toHaveTextContent("3 to fill in");
    expect(mark).toHaveAttribute("title", "3 required cells on this sheet are still empty.");
    expect(within(mark).getByText(/3 required cells on this sheet are still empty/)).toHaveClass("visually-hidden");
    expect(screen.getByTestId("sheet-tab-tag-t3")).toHaveTextContent("info");
  });
});

describe("the tab strip on a phone", () => {
  it("is a list at the top, with the open sheet marked as the current one", () => {
    const onChange = draw({ narrow: true, current: "t2" });

    const nav = screen.getByRole("navigation", { name: "Sheets" });
    const buttons = within(nav).getAllByRole("button");
    expect(buttons).toHaveLength(3);
    expect(buttons.map((button) => button.getAttribute("aria-current"))).toEqual([null, "true", null]);
    expect(screen.queryByRole("tablist")).toBeNull();

    fireEvent.click(buttons[2] as HTMLElement);
    expect(onChange).toHaveBeenCalledWith("t3");
  });
});
