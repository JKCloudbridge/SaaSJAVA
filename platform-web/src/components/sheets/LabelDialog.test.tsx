import { fireEvent, render, screen, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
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
  return { grid: screen.getByRole("grid"), editor: () => latest as SheetEditor, doc: (): GridDoc => (latest as SheetEditor).doc };
}

const cell = (grid: HTMLElement, r: number, c: number) => grid.querySelector<HTMLElement>(`[data-r="${r}"][data-c="${c}"]`) as HTMLElement;

/** The sample sheet with one label on the amount of the first row, as a first person made it. */
function labelled(extra: GridDoc["sheet"]["labels"] = []): GridDoc {
  const doc = sampleDoc();
  return {
    ...doc,
    sheet: {
      ...doc.sheet,
      labels: [
        { id: "lbl00000001", name: "overall", display: "Overall rating", kind: "cell", sheet: "main", row: "r1", column: "c2" },
        ...(extra ?? []),
      ],
    },
  };
}

describe("a new label with the tick for the header (SE-7)", () => {
  it("adds the label and the tick in one step, closes, and shows the tick in the Labels panel", () => {
    const { grid, doc } = draw();
    fireEvent.contextMenu(cell(grid, 2, 1));
    const dialog = screen.getByTestId("label-dialog");
    fireEvent.change(within(dialog).getByLabelText("Name"), { target: { value: "score" } });
    fireEvent.click(within(dialog).getByLabelText(/Use in header as the score/));

    fireEvent.click(within(dialog).getByRole("button", { name: "Add label" }));

    expect(screen.queryByTestId("label-dialog")).toBeNull();
    expect(labelsOf(doc())).toHaveLength(1);
    expect(labelsOf(doc())[0]).toMatchObject({ name: "score", kind: "cell", header: "score" });
    // One step of the history: one undo takes the label and its tick away together.
    fireEvent.click(screen.getByRole("button", { name: "Undo" }));
    expect(labelsOf(doc())).toHaveLength(0);
  });

  it("shows the tick in the Labels panel", () => {
    const doc = labelled();
    const ticked: GridDoc = { ...doc, sheet: { ...doc.sheet, labels: [{ ...(doc.sheet.labels?.[0] as object), header: "score" }] as never } };
    function Panel() {
      const editor = useSheetEditor(ticked, LIMITS);
      return <LabelsPanel editor={editor} canEdit onClose={() => undefined} />;
    }
    render(<Panel />);

    expect(screen.getByLabelText("Use Overall rating in the header as the score")).toBeChecked();
  });

  it("shows the rule for a name with a capital letter at once and does not change what was typed", () => {
    const { grid } = draw();
    fireEvent.contextMenu(cell(grid, 2, 1));
    const dialog = screen.getByTestId("label-dialog");

    fireEvent.change(within(dialog).getByLabelText("Name"), { target: { value: "Score" } });

    expect(within(dialog).getByLabelText("Name")).toHaveValue("Score");
    expect(within(dialog).getByText(/Use lower case letters, digits and underscores/)).toBeInTheDocument();
    expect(within(dialog).getByRole("button", { name: "Add label" })).toBeDisabled();
  });
});

describe("Label… on a cell that already has a label (SE-1)", () => {
  it("opens the label as it was set, renames it and changes its text", () => {
    const { grid, doc } = draw({ initial: labelled() });

    fireEvent.contextMenu(cell(grid, 2, 1));

    const dialog = screen.getByTestId("label-dialog");
    expect(within(dialog).getByLabelText("Text people read")).toHaveValue("Overall rating");
    expect(within(dialog).getByLabelText("Name")).toHaveValue("overall");
    fireEvent.change(within(dialog).getByLabelText("Text people read"), { target: { value: "Overall rating %" } });
    fireEvent.change(within(dialog).getByLabelText("Name"), { target: { value: "overall_pct" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Save changes" }));

    expect(labelsOf(doc())[0]).toMatchObject({ id: "lbl00000001", name: "overall_pct", display: "Overall rating %" });
  });

  it("ticks the header on an existing cell label and takes the tick back", () => {
    const { grid, doc } = draw({ initial: labelled() });
    fireEvent.contextMenu(cell(grid, 2, 1));

    fireEvent.click(screen.getByLabelText(/Use in header as the score/));
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    expect(labelsOf(doc())[0]?.header).toBe("score");

    fireEvent.click(screen.getByLabelText(/Use in header as the score/));
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    expect(labelsOf(doc())[0]).not.toHaveProperty("header");
  });

  it("deletes the label and then offers the empty form", () => {
    const { grid, doc } = draw({ initial: labelled() });
    fireEvent.contextMenu(cell(grid, 2, 1));

    fireEvent.click(screen.getByRole("button", { name: "Delete Overall rating" }));

    expect(labelsOf(doc())).toHaveLength(0);
    expect(screen.getByRole("button", { name: "Add label" })).toBeInTheDocument();
  });

  it("says that the cell is labelled when another one-cell label would only be refused", () => {
    const { grid } = draw({ initial: labelled() });
    fireEvent.contextMenu(cell(grid, 2, 1));

    expect(screen.getByText(/This cell is labelled already/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Add another label" })).toBeNull();
  });

  it("shows every label of a cell that has two, and offers a new one where it is not certain to overlap", () => {
    const list = { id: "lbl00000002", name: "amounts", display: "Amounts", kind: "list" as const, sheet: "main", column: "c2" };
    const doc = labelled([list]);
    // The first label is taken off this cell's own place so that only the list covers the cell.
    const only = { ...doc, sheet: { ...doc.sheet, labels: [{ ...(doc.sheet.labels?.[0] as object), row: "r3" }, list] } } as GridDoc;
    const { grid } = draw({ initial: only });

    fireEvent.contextMenu(cell(grid, 2, 1));

    expect(screen.getByRole("form", { name: "Label Amounts" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Add another label" }));
    expect(screen.getByRole("button", { name: "Add label" })).toBeInTheDocument();
  });

  it("still opens the empty form for a cell with no label", () => {
    const { grid } = draw({ initial: labelled() });

    fireEvent.contextMenu(cell(grid, 3, 1));

    expect(screen.getByRole("button", { name: "Add label" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Save changes" })).toBeNull();
  });

  it("offers no Label… to a version that is not a draft", () => {
    draw({ initial: labelled(), readOnly: true });

    expect(screen.queryByRole("button", { name: "Label…" })).toBeNull();
  });
});

describe("the first guess for the text and the name (SE-2)", () => {
  it("is the words at the left of the row, never a generated heading", () => {
    const doc = sampleDoc();
    const generated: GridDoc = {
      ...doc,
      columns: doc.columns.map((column, i) => ({ ...column, label: `column_${i + 1}` })),
      rows: doc.rows.map((row) => ({ ...row, label: undefined })),
      cells: { "r1:c1": { value: "Overall Rating %" } },
    };
    const { grid } = draw({ initial: generated });

    fireEvent.contextMenu(cell(grid, 2, 2));

    expect(screen.getByLabelText("Text people read")).toHaveValue("Overall Rating %");
    expect(screen.getByLabelText("Name")).toHaveValue("overall_rating");
  });

  it("proposes nothing when the sheet has only generated headings", () => {
    const doc = sampleDoc();
    const bare: GridDoc = {
      ...doc,
      columns: doc.columns.map((column, i) => ({ ...column, label: `column_${i + 1}` })),
      rows: doc.rows.map((row) => ({ ...row, label: undefined })),
      cells: {},
    };
    const { grid } = draw({ initial: bare });

    fireEvent.contextMenu(cell(grid, 3, 2));

    expect(screen.getByLabelText("Text people read")).toHaveValue("");
    expect(screen.getByRole("button", { name: "Add label" })).toBeDisabled();
  });
});

describe("help in the dialog and the way to the Labels panel (SE-4)", () => {
  it("says in one line what each kind is for, what the text and the name are, and offers the tick for one cell only", () => {
    const { grid } = draw();
    fireEvent.contextMenu(cell(grid, 2, 1));
    const dialog = screen.getByTestId("label-dialog");

    expect(within(dialog).getByText(/A single number, such as the overall rating/)).toBeInTheDocument();
    expect(within(dialog).getByText(/A list of lines the filler adds/)).toBeInTheDocument();
    expect(within(dialog).getByText(/A KPI with April to March in a row/)).toBeInTheDocument();
    expect(within(dialog).getByText(/One value for each named row, down a column/)).toBeInTheDocument();
    expect(within(dialog).getByText(/The name shown in reports and charts/)).toBeInTheDocument();
    expect(within(dialog).getByText(/The permanent short name/)).toBeInTheDocument();
    expect(within(dialog).getByLabelText(/Use in header as the score/)).toBeInTheDocument();
    fireEvent.click(within(dialog).getByLabelText(/A column the filler adds rows to/));
    expect(within(dialog).queryByLabelText(/Use in header as the score/)).toBeNull();
  });

  it("closes the dialog and opens the Labels panel from See all labels", () => {
    const seeAll = vi.fn();
    const { grid } = draw({ onSeeLabels: seeAll });
    fireEvent.contextMenu(cell(grid, 2, 1));

    fireEvent.click(screen.getByRole("button", { name: "See all labels" }));

    expect(seeAll).toHaveBeenCalledTimes(1);
    expect(screen.queryByTestId("label-dialog")).toBeNull();
  });
});
