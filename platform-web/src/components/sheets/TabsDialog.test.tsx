import { fireEvent, render, screen, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { fromApi, toApi } from "@/lib/sheets/adapter";
import { LIMITS, sampleDoc } from "@/lib/sheets/fixtures";
import { tabNames } from "@/lib/sheets/tabs";
import type { GridDoc, SheetLimits } from "@/lib/sheets/types";
import { TabsDialog } from "./TabsDialog";
import { useSheetEditor, type SheetEditor } from "./useSheetEditor";

const SECOND = {
  key: "t2",
  title: "Data",
  dimension: 2,
  rowsMode: "FIXED",
  columns: [{ id: "k1", label: "Supplier", type: "text" }],
  headerRows: [],
  rows: [{ id: "q1" }],
  cells: { "q1:k1": { value: "Bolts", kind: "fixed" } },
  merges: [],
};

function twoTabs(): GridDoc {
  return fromApi({ formatVersion: 2, sheets: [toApi(sampleDoc()).sheets[0], SECOND] });
}

function open(initial: GridDoc, options: { used?: string[]; limits?: SheetLimits } = {}) {
  let latest: SheetEditor | undefined;
  const onOpen = vi.fn();
  const onClose = vi.fn();
  function Harness() {
    const editor = useSheetEditor(initial, options.limits ?? LIMITS);
    latest = editor;
    return <TabsDialog editor={editor} usedKeys={options.used ?? []} onOpen={onOpen} onClose={onClose} />;
  }
  render(<Harness />);
  return { editor: (): SheetEditor => latest as SheetEditor, onOpen, onClose };
}

const names = (editor: SheetEditor): string[] => tabNames(editor.doc).map((one) => one.name);

// ED1 (ADR-0305): the popup in which the author adds, renames, moves, marks and removes the tabs of a template.
describe("the tabs popup", () => {
  it("is a dialog named after what it is for, with one row for each tab and buttons named after their tab", () => {
    open(twoTabs());

    expect(screen.getByRole("dialog")).toHaveAccessibleName("Sheets of the template");
    expect(screen.getAllByRole("row")).toHaveLength(3);
    expect(screen.getByRole("button", { name: "Rename main" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Remove Data" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Move main earlier" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Move Data later" })).toBeDisabled();
    expect(screen.getByRole("checkbox", { name: "Data: information only" })).not.toBeChecked();
  });

  it("adds a blank sheet of the shape chosen, opens it, and starts the next one from a name nobody has", () => {
    const { editor, onOpen } = open(sampleDoc());

    expect((screen.getByLabelText("Name of the new sheet") as HTMLInputElement).value).toBe("Sheet 2");
    fireEvent.change(screen.getByLabelText("Name of the new sheet"), { target: { value: "Summary" } });
    fireEvent.click(screen.getByRole("radio", { name: /Rows the filler adds/ }));
    fireEvent.click(screen.getByRole("button", { name: "Add sheet" }));

    expect(names(editor())).toEqual(["main", "Summary"]);
    expect(toApi(editor().doc).sheets[1]).toMatchObject({ key: "t2", dimension: 1, rowsMode: "REPEATABLE" });
    expect(onOpen).toHaveBeenCalledWith("t2");
    expect(screen.getByRole("status")).toHaveTextContent('Added "Summary"');
    expect((screen.getByLabelText("Name of the new sheet") as HTMLInputElement).value).toBe("Sheet 3");
    expect(screen.getByRole("radio", { name: /A fixed form/ })).toBeChecked();
  });

  it("never gives a new sheet a key the server says was used before", () => {
    const { editor } = open(sampleDoc(), { used: ["t2", "t3"] });

    fireEvent.click(screen.getByRole("button", { name: "Add sheet" }));

    expect(toApi(editor().doc).sheets.map((one) => one.key)).toEqual(["main", "t4"]);
  });

  it("refuses a name another sheet has and says so, and adds nothing", () => {
    const { editor, onOpen } = open(twoTabs());

    fireEvent.change(screen.getByLabelText("Name of the new sheet"), { target: { value: "data" } });
    fireEvent.click(screen.getByRole("button", { name: "Add sheet" }));

    expect(screen.getByRole("alert")).toHaveTextContent("Another sheet already has this name");
    expect(names(editor())).toEqual(["main", "Data"]);
    expect(onOpen).not.toHaveBeenCalled();
  });

  it("does not offer another sheet when the template is full", () => {
    open(twoTabs(), { limits: { ...LIMITS, maxSheets: 2 } });

    expect(screen.getByRole("button", { name: "Add sheet" })).toBeDisabled();
    expect(screen.getByText("A template can have at most 2 sheets.")).toBeInTheDocument();
  });

  it("renames a sheet from its own row and leaves only the rename on Escape, not the popup", () => {
    const { editor, onClose } = open(twoTabs());

    fireEvent.click(screen.getByRole("button", { name: "Rename Data" }));
    const box = screen.getByLabelText("New name of Data");
    fireEvent.keyDown(box, { key: "Escape" });
    expect(screen.queryByLabelText("New name of Data")).toBeNull();
    expect(onClose).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole("button", { name: "Rename Data" }));
    fireEvent.change(screen.getByLabelText("New name of Data"), { target: { value: "Supplier data" } });
    fireEvent.click(screen.getByRole("button", { name: "Save name" }));

    expect(names(editor())).toEqual(["main", "Supplier data"]);
    expect(toApi(editor().doc).sheets.map((one) => one.key)).toEqual(["main", "t2"]);
    expect(screen.getByRole("status")).toHaveTextContent("Renamed");
  });

  it("keeps the rename form open with the reason when the name is refused", () => {
    const { editor } = open(twoTabs());

    fireEvent.click(screen.getByRole("button", { name: "Rename Data" }));
    fireEvent.change(screen.getByLabelText("New name of Data"), { target: { value: "bad/name" } });
    fireEvent.click(screen.getByRole("button", { name: "Save name" }));

    expect(screen.getByRole("alert")).toHaveTextContent("cannot contain");
    expect(screen.getByLabelText("New name of Data")).toBeInTheDocument();
    expect(names(editor())).toEqual(["main", "Data"]);
  });

  it("moves a sheet earlier and later and says so", () => {
    const { editor } = open(twoTabs());

    fireEvent.click(screen.getByRole("button", { name: "Move Data earlier" }));

    expect(toApi(editor().doc).sheets.map((one) => one.key)).toEqual(["t2", "main"]);
    expect(screen.getByRole("status")).toHaveTextContent('Moved "Data" earlier.');
    expect(screen.getByRole("button", { name: "Move Data earlier" })).toBeDisabled();
    fireEvent.click(screen.getByRole("button", { name: "Move Data later" }));
    expect(toApi(editor().doc).sheets.map((one) => one.key)).toEqual(["main", "t2"]);
  });

  it("marks a sheet as information only and as filled in again, and says what the server will refuse", () => {
    const { editor } = open(twoTabs());

    fireEvent.click(screen.getByRole("checkbox", { name: "Data: information only" }));
    expect(tabNames(editor().doc).map((one) => one.fillable)).toEqual([true, false]);
    expect(screen.getByRole("status")).toHaveTextContent("Saving is refused while it has input cells");

    fireEvent.click(screen.getByRole("checkbox", { name: "Data: information only" }));
    expect(tabNames(editor().doc).map((one) => one.fillable)).toEqual([true, true]);
  });

  it("asks before it removes a sheet, says what is lost, and removes it only when told", () => {
    const { editor } = open(twoTabs());

    fireEvent.click(screen.getByRole("button", { name: "Remove Data" }));
    const group = screen.getByRole("group", { name: "Remove Data" });
    expect(group).toHaveTextContent("1 column, 1 named row and 1 cell with content.");
    expect(group).toHaveTextContent("Earlier revisions keep it.");
    fireEvent.click(within(group).getByRole("button", { name: "Keep it" }));
    expect(names(editor())).toEqual(["main", "Data"]);

    fireEvent.click(screen.getByRole("button", { name: "Remove Data" }));
    fireEvent.click(within(screen.getByRole("group", { name: "Remove Data" })).getByRole("button", { name: "Remove Data" }));

    expect(names(editor())).toEqual(["main"]);
    expect(screen.getByRole("status")).toHaveTextContent('Removed "Data"');
  });

  it("says why a sheet cannot be removed when a formula of another sheet reads it", () => {
    const wire = toApi(sampleDoc()).sheets[0] as Record<string, unknown>;
    const reading = fromApi({
      formatVersion: 2,
      sheets: [{ ...wire, cells: { ...(wire.cells as object), "r1:c2": { formula: "=@{k1,q1,,t2}" } } }, SECOND],
    });
    const { editor } = open(reading);

    fireEvent.click(screen.getByRole("button", { name: "Remove Data" }));
    fireEvent.click(within(screen.getByRole("group", { name: "Remove Data" })).getByRole("button", { name: "Remove Data" }));

    expect(screen.getByRole("alert")).toHaveTextContent("A formula on another sheet reads this sheet");
    expect(names(editor())).toEqual(["main", "Data"]);
  });

  it("cannot remove the only sheet", () => {
    open(sampleDoc());

    expect(screen.getByRole("button", { name: "Remove main" })).toBeDisabled();
  });

  it("freezes panes of the open sheet and takes them off again", () => {
    const { editor } = open(sampleDoc());

    fireEvent.change(screen.getByLabelText(/^Rows kept in view/), { target: { value: "2" } });
    fireEvent.change(screen.getByLabelText(/^Columns kept in view/), { target: { value: "1" } });
    fireEvent.click(screen.getByRole("button", { name: "Set frozen panes" }));
    expect(editor().doc.sheet.freeze).toEqual({ rows: 2, columns: 1 });

    fireEvent.change(screen.getByLabelText(/^Rows kept in view/), { target: { value: "0" } });
    fireEvent.change(screen.getByLabelText(/^Columns kept in view/), { target: { value: "0" } });
    fireEvent.click(screen.getByRole("button", { name: "Set frozen panes" }));
    expect(editor().doc.sheet.freeze).toBeUndefined();
  });

  it("closes with Done", () => {
    const { onClose } = open(sampleDoc());

    fireEvent.click(screen.getByRole("button", { name: "Done" }));

    expect(onClose).toHaveBeenCalled();
  });
});
