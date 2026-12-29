"use client";

import { columnsOf, fits, type BuilderState } from "@/lib/reports/builderState";
import { chartSections } from "@/lib/reports/sections";
import type { ReportChartKinds } from "@/lib/reports/types";
import { ChartKindIcon } from "./ChartKindIcon";

/**
 * The charts to choose from (B2), in the sections the server's registry names (Bar, Maps, Line, Combo, Pie charts, Other):
 * a small picture and the name under it for each kind. A section with no kind yet still shows its heading and says so, and
 * a kind that does not fit what is chosen now is dimmed with the reason. The kind can be changed at any time without
 * losing a choice, because a saved report keeps our own description of the chart and never the drawing.
 */
export function ChartGallery({
  state,
  kinds,
  onChange,
}: {
  state: BuilderState;
  kinds: ReportChartKinds;
  onChange: (next: BuilderState) => void;
}) {
  const columns = columnsOf(state);
  return (
    <section className="stack report-sections" aria-label="Charts" data-testid="chart-list">
      <h3>Charts</h3>
      {chartSections(kinds).map((section) => (
        <section key={section.key} className="report-section" aria-label={section.label}>
          <h4>{section.label}</h4>
          {section.kinds.length === 0 ? (
            <p className="hint">No charts yet.</p>
          ) : (
            <div className="report-kind-grid" role="group" aria-label={`${section.label} charts`}>
              {section.kinds.map((kind) => {
                const ok = fits(kind, columns);
                return (
                  <button
                    key={kind.key}
                    type="button"
                    className="report-kind"
                    aria-pressed={state.chart.kind === kind.key}
                    disabled={!ok}
                    title={ok ? undefined : `${kind.label} needs ${range(kind.minDimensions, kind.maxDimensions)} to group by and ${range(kind.minMeasures, kind.maxMeasures)} to total`}
                    onClick={() => onChange({ ...state, chart: { ...state.chart, kind: kind.key ?? "" } })}
                  >
                    <ChartKindIcon kind={kind.key ?? ""} />
                    <span className="report-kind-name">{kind.label}</span>
                  </button>
                );
              })}
            </div>
          )}
        </section>
      ))}
    </section>
  );
}

function range(least?: number, most?: number): string {
  return least === most ? String(least ?? 0) : `${least ?? 0} to ${most ?? 0}`;
}
