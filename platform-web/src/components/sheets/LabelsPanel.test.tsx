import { fireEvent, render, screen, within } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { sampleDoc } from "@/lib/sheets/fixtures";
import { labelsOf } from "@/lib/sheets/labels";
import type { GridDoc } from "@/lib/sheets/types";
import { sizeTheGrid } from "@/test/virtualDom";
import { GridHost } from "./harness";
import { LabelsPanel } from "./LabelsPanel";
import { useSheetEditor, type SheetEditor } from "./useSheetEditor";
import { LIMITS } from "@/lib/sheets/fixtures";

sizeTheGrid();

function draw(props: Parameters<typeof GridHost>[0] = {}) {
  let latest: SheetEditor | undefined;
  render(<GridHost toolbar {...props} onEditor={(editor) => (latest = editor)} />);
  return { grid: screen.getByRole("grid"), doc: (): GridDoc => (latest as SheetEditor).doc };
}

function seeded(): GridDoc {
  const doc = sampleDoc();
  return {
    ...doc,
    sheet: {
      ...doc.sheet,
      labels: [
        { id: "lbl00000001", name: "first", display: "First", kind: "cell", sheet: "main", row: "r1", column: "c2" },
        { id: "lbl00000002", name: "second", display: "Second", kind: "cell", sheet: "main", row: "r2", column: "c2" },
      ],
      labelSets: [{ id: "set000000001", name: "all", display: "All", members: ["lbl00000001", "lbl00000002"] }],
    },
  };
}

function Panel({ canEdit = true, onEditor }: { canEdit?: boolean; onEditor?: (editor: SheetEditor) => void }) {
  const editor = useSheetEditor(seeded(), LIMITS);
  onEditor?.(editor);
  return (
    <LabelsPanel
      editor={editor}
      canEdit={canEdit}
      earlier={[{ id: "lbl0old00001", name: "old", display: "Old label" }]}
      units={{ lbl00000001: "%" }}
      onClose={() => undefined}
    />
  );
}

describe("labelling from the grid", () => {
  it("opens the label dialog for the cell that was right clicked and adds a label with a corner mark", () => {
    const { grid, doc } = draw();
    const cell = grid.querySelector<HTMLElement>('[data-r="2"][data-c="1"]') as HTMLElement;

    fireEvent.contextMenu(cell);
    const dialog = screen.getByTestId("label-dialog");
    expect(within(dialog).getByLabelText("Text people read")).toHaveValue("Fire exit");
    fireEvent.change(within(dialog).getByLabelText("Text people read"), { target: { value: "Fire exit check" } });
    fireEvent.change(within(dialog).getByLabelText("Name"), { target: { value: "fire_exit" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Add label" }));

    expect(labelsOf(doc())).toHaveLength(1);
    expect(labelsOf(doc())[0]).toMatchObject({ kind: "cell", name: "fire_exit", display: "Fire exit check", sheet: "main", row: "r1", column: "c2" });
    expect(grid.querySelector('[data-r="2"][data-c="1"] .sheet-label-mark')).not.toBeNull();
    expect(screen.queryByTestId("label-dialog")).toBeNull();
  });

  it("is also reachable from the toolbar, for the keyboard", () => {
    draw();

    fireEvent.click(screen.getByRole("button", { name: "Label…" }));

    expect(screen.getByTestId("label-dialog")).toBeInTheDocument();
  });

  it("offers no label to a grid that may only be looked at", () => {
    const { grid } = draw({ readOnly: true });

    expect(screen.queryByRole("button", { name: "Label…" })).toBeNull();
    fireEvent.contextMenu(grid.querySelector('[data-r="2"][data-c="1"]') as HTMLElement);
    expect(screen.queryByTestId("label-dialog")).toBeNull();
  });
});

describe("the Labels panel", () => {
  it("lists each label with where it points, its kind and its unit", () => {
    render(<Panel />);

    const table = screen.getByTestId("labels-table");
    expect(within(table).getByText("First · Amount")).toBeInTheDocument();
    expect(within(table).getAllByText("Cell")).toHaveLength(2);
    expect(within(table).getByText("%")).toBeInTheDocument();
  });

  it("renames a label, which changes its name and text and nothing it points at", () => {
    let editor: SheetEditor | undefined;
    render(<Panel onEditor={(e) => (editor = e)} />);

    fireEvent.click(screen.getAllByRole("button", { name: "Rename" })[0] as HTMLElement);
    fireEvent.change(screen.getByLabelText("Text people read"), { target: { value: "Opening" } });
    fireEvent.change(screen.getByLabelText("Name"), { target: { value: "opening" } });
    fireEvent.click(screen.getByRole("button", { name: "Save" }));

    expect(labelsOf((editor as SheetEditor).doc)[0]).toMatchObject({ id: "lbl00000001", name: "opening", display: "Opening", row: "r1" });
  });

  it("says what a label continues and deletes a label out of its sets", () => {
    let editor: SheetEditor | undefined;
    render(<Panel onEditor={(e) => (editor = e)} />);

    fireEvent.change(screen.getByLabelText("Continues, for First"), { target: { value: "lbl0old00001" } });
    expect(labelsOf((editor as SheetEditor).doc)[0]?.continues).toBe("lbl0old00001");

    fireEvent.click(screen.getByRole("button", { name: "Delete First" }));
    expect(labelsOf((editor as SheetEditor).doc).map((one) => one.id)).toEqual(["lbl00000002"]);
    expect(((editor as SheetEditor).doc.sheet.labelSets as { members: string[] }[])[0]?.members).toEqual(["lbl00000002"]);
  });

  it("offers nothing to change when the version is not a draft", () => {
    render(<Panel canEdit={false} />);

    expect(screen.queryByRole("button", { name: "Rename" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Label all rows…" })).toBeNull();
  });

  it("proposes labels for the rows and adds none until the person confirms", () => {
    let editor: SheetEditor | undefined;
    render(<Panel onEditor={(e) => (editor = e)} />);

    fireEvent.click(screen.getByRole("button", { name: "Label all rows…" }));
    const dialog = screen.getByTestId("label-rows-dialog");
    fireEvent.click(within(dialog).getByRole("button", { name: "Show what would be labelled" }));

    expect(within(dialog).getByTestId("label-proposals").textContent).toContain("Fire exit");
    expect(labelsOf((editor as SheetEditor).doc)).toHaveLength(2);
    fireEvent.click(within(dialog).getByRole("button", { name: /^Add \d+ labels?$/ }));
    expect(labelsOf((editor as SheetEditor).doc).length).toBeGreaterThan(2);
  });
});
