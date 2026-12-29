"use client";

import type { ReactNode } from "react";
import { columnsOf, type BuilderState, type ChartChoices } from "@/lib/reports/builderState";
import { Swatch } from "@/components/ui/charts/ChartCard";
import type { ReportChartKinds } from "@/lib/reports/types";

/**
 * The properties of the chart (R2, B2), a section under the list of charts that opens and closes: Texts (title, subtitle
 * and the two axis texts), Numbers (decimals, the numbers at which a heat map changes colour), Colours (one for each
 * total), Kind options (what is on the axis) and Order. Only what the chosen kind uses is shown. The bounds of a text, a
 * colour and the decimals come from the server's registry; this holds no list of them. Everything it sets is the same
 * description of the chart a report has always saved.
 *
 * @param order the control that orders the answer, drawn as the last group (it belongs to the question, not the chart)
 */
export function ChartProperties({
  state,
  kinds,
  titles,
  onChange,
  order,
}: {
  state: BuilderState;
  kinds: ReportChartKinds;
  titles: Record<string, string>;
  onChange: (next: BuilderState) => void;
  order?: ReactNode;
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
  const showColours = !splitting && (roles.includes("BARS") || roles.includes("LINES")) && totals.length > 0;

  return (
    <details className="report-properties" data-testid="report-properties" open>
      <summary>Chart properties</summary>
      <div className="stack">
        <section aria-label="Texts" className="stack report-props-group">
          <h4>Texts</h4>
          {(["title", "subtitle", "xTitle", "yTitle"] as const).map((key) => (
            <label key={key} className="field">
              {TEXT_LABELS[key]}
              <input type="text" maxLength={most} value={state.chart[key]} onChange={(event) => change({ [key]: event.target.value })} />
            </label>
          ))}
        </section>
        {roles.length > 0 ? (
          <section aria-label="Numbers" className="stack report-props-group">
            <h4>Numbers</h4>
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
          </section>
        ) : null}
        {showColours ? (
          <section aria-label="Colours" className="stack report-props-group">
            <h4>Colours</h4>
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
        {splitting ? (
          <section aria-label="Kind options" className="stack report-props-group">
            <h4>Kind options</h4>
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
          </section>
        ) : null}
        {order ? (
          <section aria-label="Order" className="stack report-props-group">
            <h4>Order</h4>
            {order}
          </section>
        ) : null}
      </div>
    </details>
  );
}

const TEXT_LABELS = { title: "Title", subtitle: "Subtitle", xTitle: "Text under the axis", yTitle: "Text beside the values" } as const;
