import { fireEvent, render, screen, within } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { sampleDoc } from "@/lib/sheets/fixtures";
import type { GridDoc } from "@/lib/sheets/types";
import { SheetPrintView, type PrintTab } from "./SheetPrintView";

afterEach(() => {
  vi.restoreAllMocks();
});

/** A second tab: a sheet of its own columns and rows, so what is drawn tells which tab it is. */
function dataDoc(): GridDoc {
  return {
    ...sampleDoc(),
    columns: [{ id: "k1", label: "Supplier", type: "text" }, { id: "k2", label: "Qty", type: "number" }],
    headerRows: [],
    rows: [{ id: "q1", label: "One" }],
    cells: { "q1:k1": { value: "Bolts" } },
    sheet: { key: "t2", cells: {}, title: "Data" } as GridDoc["sheet"],
  };
}

const CHECKS: PrintTab = { key: "main", name: "Checks", doc: sampleDoc() };
const TABS: PrintTab[] = [CHECKS, { key: "t2", name: "Data", doc: dataDoc() }];

function draw(props: { current?: string; tabs?: PrintTab[]; note?: string } = {}) {
  const onClose = vi.fn();
  render(
    <SheetPrintView
      doc={sampleDoc()}
      tabs={props.tabs ?? TABS}
      current={props.current}
      note={props.note}
      footer="F/MR/16  Rev No.'01'"
      label="Fire checks, revision 01"
      onClose={onClose}
    />,
  );
  return onClose;
}

// SH7: a template of several tabs prints the current tab, with a choice of every tab or all of them.
describe("the print view of a template of several tabs", () => {
  it("starts on the tab the person is on and draws only that tab, with its own name for a screen reader", () => {
    draw({ current: "t2" });

    expect(screen.getByRole("combobox", { name: "Sheets to print" })).toHaveValue("t2");
    expect(screen.getByRole("table", { name: "Fire checks, revision 01, Data" })).toBeInTheDocument();
    expect(screen.queryByRole("table", { name: "Fire checks, revision 01, Checks" })).toBeNull();
    expect(screen.getByText("Bolts")).toBeInTheDocument();
    expect(screen.queryByText("Fire exit")).toBeNull();
  });

  it("starts on the first tab when it is told none, or one the template does not have", () => {
    draw({ current: "gone" });

    expect(screen.getByRole("combobox", { name: "Sheets to print" })).toHaveValue("main");
    expect(screen.getByText("Fire exit")).toBeInTheDocument();
  });

  it("changes to another tab on the choice and lists every tab and then All sheets", () => {
    draw();

    const choice = screen.getByRole("combobox", { name: "Sheets to print" });
    expect(within(choice).getAllByRole("option").map((option) => option.textContent)).toEqual(["Checks", "Data", "All sheets"]);
    fireEvent.change(choice, { target: { value: "t2" } });

    expect(screen.getByText("Bolts")).toBeInTheDocument();
    expect(screen.queryByText("Fire exit")).toBeNull();
  });

  it("draws every tab one after another, each with its own footer, when All sheets is chosen", () => {
    draw();

    fireEvent.change(screen.getByRole("combobox", { name: "Sheets to print" }), { target: { value: "all" } });

    expect(screen.getByText("Fire exit")).toBeInTheDocument();
    expect(screen.getByText("Bolts")).toBeInTheDocument();
    expect(screen.getAllByRole("table")).toHaveLength(2);
    expect(screen.getByTestId("sheet-print-footer")).toHaveTextContent("Rev No.'01'");
    expect(screen.getByTestId("sheet-print-footer-t2")).toHaveTextContent("Rev No.'01'");
    expect(screen.getByTestId("sheet-print-sheet-2")).toHaveClass("sheet-print-page");
    expect(screen.getByText(/Each sheet starts a new page/)).toBeInTheDocument();
  });

  it("offers no choice for a template of one tab, and draws as it always did", () => {
    draw({ tabs: [CHECKS] });

    expect(screen.queryByRole("combobox")).toBeNull();
    expect(screen.getByRole("table", { name: "Fire checks, revision 01" })).toBeInTheDocument();
    expect(screen.getByTestId("sheet-print-footer")).toBeInTheDocument();
  });

  it("says what the caller knows the view cannot", () => {
    draw({ note: "The other sheets show the answers of the last saved copy." });

    expect(screen.getByTestId("sheet-print-note")).toHaveTextContent("last saved copy");
  });

  it("keeps Tab going round the choice and the two buttons, and Escape closes", () => {
    const onClose = draw();
    const choice = screen.getByRole("combobox", { name: "Sheets to print" });
    const close = screen.getByRole("button", { name: "Close" });

    close.focus();
    fireEvent.keyDown(document, { key: "Tab" });
    expect(choice).toHaveFocus();
    fireEvent.keyDown(document, { key: "Tab", shiftKey: true });
    expect(close).toHaveFocus();
    fireEvent.keyDown(document, { key: "Escape" });
    expect(onClose).toHaveBeenCalled();
  });
});
