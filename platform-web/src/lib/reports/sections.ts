import type { ReportChartKind, ReportChartKinds } from "./types";

/** One section of the chart list: its heading and the kinds the server placed under it (none yet is allowed). */
export interface ChartSection {
  key: string;
  label: string;
  kinds: ReportChartKind[];
}

/** Where a kind goes when the server names no section for it, or one it does not list. */
const FALLBACK = "OTHER";

/**
 * The chart list as sections (B2). The sections, their order and the section of each kind are the server's own
 * (`families` and `family` of the registry): this only groups them, so a new kind is placed by the registry and a new
 * section is one more entry there. A section no kind names is kept, so the screen can say "no charts yet" under it. A
 * kind whose section is not listed is shown under the last section, and one section is made for it only when the registry
 * lists none at all, so no kind is ever left out of the list.
 */
export function chartSections(registry: ReportChartKinds | undefined): ChartSection[] {
  const kinds = registry?.kinds ?? [];
  const sections: ChartSection[] = (registry?.families ?? []).map((family) => ({
    key: family.key ?? "",
    label: family.label ?? family.key ?? "",
    kinds: [],
  }));
  if (sections.length === 0 && kinds.length > 0) {
    sections.push({ key: FALLBACK, label: "Charts", kinds: []});
  }
  for (const kind of kinds) {
    const own = sections.find((section) => section.key === kind.family);
    (own ?? sections.find((section) => section.key === FALLBACK) ?? sections[sections.length - 1])?.kinds.push(kind);
  }
  return sections;
}
