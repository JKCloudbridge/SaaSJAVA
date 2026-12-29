import { describe, expect, it } from "vitest";
import { emptyState, type BuilderState } from "./builderState";
import type { DatasetInfo } from "./datasetFields";
import { filterSentences } from "./filterSentences";

const template: DatasetInfo = { kind: "TEMPLATE", description: {} };
const approval: DatasetInfo = { kind: "APPROVAL", description: {} };
const object: DatasetInfo = { kind: "OBJECT", description: {} };

describe("the conditions in use", () => {
  it("are none for a report that has set none, and none for an object report, whose rows are the editor's own", () => {
    expect(filterSentences(emptyState(), template)).toEqual([]);
    expect(filterSentences({ ...emptyState(), rows: [{ field: "a", op: "EQ", text: "1", text2: "", valueKind: "text" }] }, object)).toEqual([]);
    expect(filterSentences(emptyState(), undefined)).toEqual([]);
  });

  it("are one short sentence for each condition of a template report", () => {
    const state: BuilderState = {
      ...emptyState(),
      filters: { plants: ["P1", "P2"], fromMonth: "2026-04", toMonth: "2027-03", financialYears: ["FY2026"], valueFrom: "10", valueTo: "90", statuses: ["APPROVED"] },
    };

    expect(filterSentences(state, template).map((one) => one.text)).toEqual([
      "Plants: P1, P2",
      "From month 2026-04",
      "To month 2027-03",
      "Financial years: FY2026",
      "Smallest value 10",
      "Largest value 90",
      "States: approved",
    ]);
  });

  it("remove only the condition they name", () => {
    const state: BuilderState = { ...emptyState(), filters: { plants: ["P1"], fromMonth: "2026-04" } };
    const plants = filterSentences(state, template)[0]!;

    expect(plants.remove(state).filters).toEqual({ plants: undefined, fromMonth: "2026-04" });
  });

  it("are the states of an approval report, taken away together", () => {
    const state: BuilderState = { ...emptyState(), statuses: ["PENDING", "APPROVED"] };
    const [states] = filterSentences(state, approval);

    expect(states?.text).toBe("States: pending, approved");
    expect(states?.remove(state).statuses).toEqual([]);
  });
});
