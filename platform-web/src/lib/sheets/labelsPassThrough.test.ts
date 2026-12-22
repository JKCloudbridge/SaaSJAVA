import { describe, expect, it } from "vitest";
import { canonicalText, fromApi, toApi } from "./adapter";
import { LIMITS } from "./fixtures";
import { setCellText } from "./gridModel";
import { addTab, moveTab, removeTab, renameTab } from "./tabEdit";
import { focusTab } from "./tabs";
import type { GridDoc } from "./types";

/**
 * The labels of a template (L1, ADR-0306) are parts of the whole document that the editor does not know. Until the
 * Labels panel exists the editor must carry them through every load, edit, tab change and save exactly as they were,
 * because the server judges them and a save that dropped them would delete a template's measure set without a word.
 */

const LABELS = [
  { id: "lbl00001", name: "plant_score", display: "Plant score", kind: "cell", sheet: "main", row: "r1", column: "c2" },
  {
    id: "lbl00002",
    name: "cost_pct",
    display: "Cost of poor quality",
    kind: "series",
    sheet: "main",
    row: "r2",
    points: ["c2", "c3"],
    axis: { type: "period", months: [1, 2] },
    target: { row: "r3" },
  },
  { id: "lbl00004", name: "amounts", display: "Amounts", kind: "list", sheet: "t2", column: "l1" },
];
const SETS = [{ id: "set00001", name: "all_kpi", display: "All KPIs", members: ["lbl00001", "lbl00002"] }];

/** A document of two sheets with labels in both, as the server stores it. */
function labelled(): Record<string, unknown> {
  return {
    formatVersion: 2,
    sheets: [
      {
        key: "main",
        dimension: 2,
        rowsMode: "FIXED",
        columns: [
          { id: "c1", label: "KPI", type: "text" },
          { id: "c2", label: "April", type: "number" },
          { id: "c3", label: "May", type: "number" },
        ],
        headerRows: [{ id: "h1" }],
        rows: [{ id: "r1" }, { id: "r2" }, { id: "r3" }],
        cells: {},
        merges: [],
      },
      {
        key: "t2",
        dimension: 1,
        rowsMode: "REPEATABLE",
        columns: [{ id: "l1", label: "Amount", type: "number" }],
        headerRows: [{ id: "h1" }],
        rows: [],
        cells: {},
        merges: [],
      },
    ],
    labels: LABELS,
    labelSets: SETS,
  };
}

function accepted(outcome: ReturnType<typeof addTab>): GridDoc {
  if (!outcome.ok) throw new Error(`refused: ${outcome.error}`);
  return outcome.doc;
}

describe("the labels of a document in the editor (L1)", () => {
  it("are written back exactly as they were read", () => {
    const sent = toApi(fromApi(labelled()));

    expect(sent.labels).toEqual(LABELS);
    expect(sent.labelSets).toEqual(SETS);
  });

  it("are not invented: a document with none sends neither part", () => {
    const plain = labelled();
    delete plain.labels;
    delete plain.labelSets;

    const sent = toApi(fromApi(plain));

    expect(sent).not.toHaveProperty("labels");
    expect(sent).not.toHaveProperty("labelSets");
  });

  it("an empty list of labels is no labels", () => {
    expect(toApi(fromApi({ ...labelled(), labels: [], labelSets: [] }))).not.toHaveProperty("labels");
  });

  it("survive an edit of a text", () => {
    const outcome = setCellText(fromApi(labelled()), "r1", "c1", "Fire exit", LIMITS);

    expect(outcome.ok).toBe(true);
    if (outcome.ok) {
      expect(toApi(outcome.doc).labels).toEqual(LABELS);
      expect(toApi(outcome.doc).labelSets).toEqual(SETS);
    }
  });

  it("survive a visit to another tab and the way back", () => {
    const there = focusTab(fromApi(labelled()), "t2");
    const back = focusTab(there, "main");

    expect(toApi(there).labels).toEqual(LABELS);
    expect(canonicalText(back)).toBe(canonicalText(fromApi(labelled())));
  });

  it("survive adding, renaming and moving a tab", () => {
    const doc = fromApi(labelled());

    const added = accepted(addTab(doc, { title: "Notes", shape: "FIXED", used: [] }, LIMITS));
    const renamed = accepted(renameTab(added, "t2", "Amounts"));
    const moved = accepted(moveTab(renamed, "t2", -1));

    for (const step of [added, renamed, moved]) {
      expect(toApi(step).labels).toEqual(LABELS);
      expect(toApi(step).labelSets).toEqual(SETS);
    }
  });

  it("stop a tab being removed while a label points into it, and say so in plain words", () => {
    const outcome = removeTab(fromApi(labelled()), "t2");

    expect(outcome.ok).toBe(false);
    if (!outcome.ok) {
      expect(outcome.error).toBe("Labels point into this sheet. Delete those labels first.");
    }
  });

  it("let a tab go when no label points into it", () => {
    const raw = labelled();
    raw.labels = LABELS.filter((label) => label.sheet === "main");
    raw.labelSets = [];

    const outcome = removeTab(fromApi(raw), "t2");

    expect(outcome.ok).toBe(true);
    if (outcome.ok) {
      expect(toApi(outcome.doc).labels).toEqual(raw.labels);
    }
  });
});
