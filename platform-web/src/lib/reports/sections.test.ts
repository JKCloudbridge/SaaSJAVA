import { describe, expect, it } from "vitest";
import { chartSections } from "./sections";
import type { ReportChartKinds } from "./types";

const registry: ReportChartKinds = {
  families: [
    { key: "BAR", label: "Bar" },
    { key: "PIE", label: "Pie charts" },
    { key: "OTHER", label: "Other" },
  ],
  kinds: [
    { key: "BAR", label: "Bar", family: "BAR" },
    { key: "STACKED_BAR", label: "Stacked bar", family: "BAR" },
    { key: "TABLE", label: "Table", family: "OTHER" },
  ],
};

describe("the sections of the chart list", () => {
  it("follow the server's order and put each kind under the section it names, in the registry's order", () => {
    const sections = chartSections(registry);

    expect(sections.map((one) => one.label)).toEqual(["Bar", "Pie charts", "Other"]);
    expect(sections[0]?.kinds.map((one) => one.key)).toEqual(["BAR", "STACKED_BAR"]);
    expect(sections[2]?.kinds.map((one) => one.key)).toEqual(["TABLE"]);
  });

  it("keep a section that holds no kind yet", () => {
    expect(chartSections(registry)[1]).toMatchObject({ key: "PIE", kinds: [] });
  });

  it("never leave a kind out: an unlisted or missing section puts it under the last one", () => {
    const sections = chartSections({
      families: registry.families,
      kinds: [...(registry.kinds ?? []), { key: "NEW", label: "New", family: "NOT_LISTED" }, { key: "PLAIN", label: "Plain" }],
    });

    expect(sections[2]?.kinds.map((one) => one.key)).toEqual(["TABLE", "NEW", "PLAIN"]);
  });

  it("make one section for a registry that lists none, and none for no registry", () => {
    expect(chartSections({ kinds: [{ key: "BAR", label: "Bar" }] })).toHaveLength(1);
    expect(chartSections({ kinds: [{ key: "BAR", label: "Bar" }] })[0]?.kinds).toHaveLength(1);
    expect(chartSections(undefined)).toEqual([]);
  });
});
