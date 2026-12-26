"use client";

import { columnsOf, fits, type BuilderState, type ChartChoices } from "@/lib/reports/builderState";
import { Swatch } from "@/components/ui/charts/ChartCard";
import type { ReportChartKinds } from "@/lib/reports/types";

/**
 * The right pane of the builder (R2): the gallery of chart kinds and the properties of the chart. The kinds, how many
 * things each takes and the bounds of a text, a colour and the decimals all come from the server's registry; this pane
 * holds no list of them. A kind can be changed at any time: the report keeps the choices (titles, colours) and only the
 * drawing changes, because a saved report holds our own description of a chart and never what a library draws.
 */
export function ChartProperties({
  state,
  kinds,
  titles,
  onChange,
}: {
  state: BuilderState;
  kinds: ReportChartKinds;
  titles: Record<string, string>;
  onChange: (next: BuilderState) => void;
}) {
  const columns = columnsOf(state);
  const dimensions = columns.filter((column) => column.dimension);
  const totals = columns.filter((column) => !column.dimension);
  const spec = (kinds.kinds ?? []).find((one) => one.key === state.chart.kind);
  const roles = spec?.roles ?? [];
  const splitting = roles.includes("SPLIT") && dimensions.length > 1;
  const change = (patch: Partial<ChartChoices>) => onChange({ ...state, chart: { ...state.chart, ...patch } });
  const most = kinds.maxTextChars ?? 120;
  const colours = kinds.seriesColours ?? 6;

  return (
    <div className="report-properties" data-testid="report-properties">
      <section aria-label="Chart kinds">
        <h3>Chart</h3>
        <div className="report-gallery" role="group" aria-label="Kind of chart">
          {(kinds.kinds ?? []).map((kind) => {
            const ok = fits(kind, columns);
            return (
              <button
                key={kind.key}
                type="button"
                className="report-kind"
                aria-pressed={state.chart.kind === kind.key}
                disabled={!ok}
                title={ok ? undefined : `${kind.label} needs ${range(kind.minDimensions, kind.maxDimensions)} to group by and ${range(kind.minMeasures, kind.maxMeasures)} to total`}
                onClick={() => change({ kind: kind.key ?? "" })}
              >
                {kind.label}
              </button>
            );
          })}
        </div>
      </section>
      <section aria-label="Texts" className="stack">
        {(["title", "subtitle", "xTitle", "yTitle"] as const).map((key) => (
          <label key={key} className="field">
            {TEXT_LABELS[key]}
            <input type="text" maxLength={most} value={state.chart[key]} onChange={(event) => change({ [key]: event.target.value })} />
          </label>
        ))}
        {roles.length > 0 ? (
          <label className="field">
            Decimals on the labels
            <select value={state.chart.decimals === null ? "" : String(state.chart.decimals)} onChange={(event) => change({ decimals: event.target.value === "" ? null : Number(event.target.value) })}>
              <option value="">As counted</option>
              {Array.from({ length: (kinds.maxDecimals ?? 4) + 1 }, (_, at) => (
                <option key={at} value={at}>
                  {at}
                </option>
              ))}
            </select>
            <span className="hint">Only the labels at the marks are rounded. The tooltip and the table keep every digit.</span>
          </label>
        ) : null}
        {roles.includes("BANDS") ? (
          <label className="field">
            Colour changes at
            <input
              type="text"
              inputMode="decimal"
              value={state.chart.bands}
              placeholder="85, 90"
              onChange={(event) => change({ bands: event.target.value })}
            />
            <span className="hint">
              Numbers, lowest first, separated by commas. Below the first is red. Leave empty for one colour scale from the lowest to
              the highest number.
            </span>
          </label>
        ) : null}
        {splitting ? (
          <label className="field">
            On the axis
            <select value={state.chart.axis || dimensions[0]?.name} onChange={(event) => change({ axis: event.target.value })}>
              {dimensions.map((column) => (
                <option key={column.name} value={column.name}>
                  {titles[column.name] ?? column.name}
                </option>
              ))}
            </select>
            <span className="hint">The other thing you group by makes the series.</span>
          </label>
        ) : null}
      </section>
      {!splitting && (roles.includes("BARS") || roles.includes("LINES")) && totals.length > 0 ? (
        <section aria-label="Colours" className="stack">
          <h3>Colours</h3>
          {totals.map((column) => (
            <label key={column.name} className="field report-colour">
              {titles[column.name] ?? column.name}
              <select
                value={state.chart.colours[column.name] ?? ""}
                onChange={(event) => {
                  const next = { ...state.chart.colours };
                  if (event.target.value === "") {
                    delete next[column.name];
                  } else {
                    next[column.name] = Number(event.target.value);
                  }
                  change({ colours: next });
                }}
              >
                <option value="">Automatic</option>
                {Array.from({ length: colours }, (_, at) => (
                  <option key={at} value={at + 1}>
                    Colour {at + 1}
                  </option>
                ))}
              </select>
              {state.chart.colours[column.name] ? <Swatch index={state.chart.colours[column.name]! - 1} /> : null}
            </label>
          ))}
        </section>
      ) : null}
    </div>
  );
}

const TEXT_LABELS = { title: "Title", subtitle: "Subtitle", xTitle: "Text under the axis", yTitle: "Text beside the values" } as const;

function range(least?: number, most?: number): string {
  return least === most ? String(least ?? 0) : `${least ?? 0} to ${most ?? 0}`;
}
