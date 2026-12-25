"use client";

import { useId, useMemo, useState, type CSSProperties, type KeyboardEvent, type PointerEvent } from "react";
import { markLabel } from "@/lib/reports/decimals";
import { buildChart, defaultTitle, type ChartModel, type ChartSeries } from "@/lib/reports/chartModel";
import { axisScale, scaleValues, stackOf, yOf } from "@/lib/reports/geometry";
import type { ReportChartDescription, ReportTable } from "@/lib/reports/types";
import { ChartCard, ChartPatterns, Swatch } from "@/components/ui/charts/ChartCard";

/**
 * A chart of a report (R2, ADR-0314): a description and the rows of an answer in, the drawing out. It knows nothing of the
 * builder, the router or the API, so a dashboard can place it as it is (R3). Plain SVG and HTML, the series tokens and
 * nothing else for colour, a pattern as well as a colour where series touch, a tooltip that follows the pointer and the
 * arrow keys, and the table of the very numbers drawn.
 *
 * <p>It never rounds an exact number: the tooltip and the table show the digits the server sent, and only the label at a
 * mark follows the description's decimals. A total with no value is a gap. What it leaves out (a seventh series, rows
 * past the drawing bound) it says in words under the chart.
 */

const WIDTH = 640;
const HEIGHT = 260;
const LEFT = 56;
const RIGHT = 12;
const TOP = 14;
const BOTTOM = 40;
const PLOT_WIDTH = WIDTH - LEFT - RIGHT;
const PLOT_HEIGHT = HEIGHT - TOP - BOTTOM;
const MOST_CATEGORY_LABELS = 8;
const MOST_MARK_LABELS = 24;
/** One stroke pattern for each series token, so two lines never differ by colour alone. */
const DASHES = ["", "6 3", "2 3", "8 3 2 3", "1 3", "10 2"];
const TARGET_DASH = "6 4";
/** The kind "table" is its table: the card has no picture to switch to. */
const ALWAYS_TABLE = { current: "table", choices: [], onChange: () => undefined } as const;

export interface ReportChartProps {
  chart?: ReportChartDescription;
  table: ReportTable;
  /** The words for the columns (a title a person typed, or the name of a label). */
  titles?: Record<string, string>;
  /** More to say under the chart, such as "Drawn: the first 1,000 of at least 5,000 groups." */
  notes?: readonly string[];
  /** The columns whose label the Revision in use no longer has: their values are still drawn, marked. */
  missing?: readonly string[];
  loading?: boolean;
  seriesColours?: number;
  testId?: string;
}

export function ReportChart({
  chart,
  table,
  titles,
  notes = [],
  missing = [],
  loading = false,
  seriesColours,
  testId = "report-chart",
}: ReportChartProps) {
  const model = useMemo(() => buildChart(chart, table, titles ?? {}, seriesColours), [chart, table, titles, seriesColours]);
  const words = [...notes, ...model.notes];
  return (
    <div className="report-chart" data-testid={`${testId}-frame`}>
      <ChartCard
        title={model.title ?? "Report"}
        note={model.subtitle}
        table={model.table}
        empty={model.empty}
        loading={loading}
        wide
        views={model.kind === "TABLE" ? ALWAYS_TABLE : undefined}
        testId={testId}
      >
        {model.tile ? <Tile model={model} /> : model.kind === "TABLE" ? null : <Plot model={model} />}
      </ChartCard>
      {missing.length > 0 ? (
        <p className="hint" role="status" data-testid={`${testId}-missing`}>
          Label missing: {missing.map((name) => titles?.[name] ?? defaultTitle(name)).join(", ")}. The values kept for it are still drawn.
        </p>
      ) : null}
      {words.length > 0 ? (
        <ul className="hint report-chart-notes" role="status" data-testid={`${testId}-notes`}>
          {words.map((note) => (
            <li key={note}>{note}</li>
          ))}
        </ul>
      ) : null}
    </div>
  );
}

function Tile({ model }: { model: ChartModel }) {
  const text = model.tile?.text ?? null;
  return (
    <div className="report-tile" data-testid="report-tile">
      <strong className="report-tile-value">{text === null ? "No value" : markLabel(text, model.decimals)}</strong>
      <span className="report-tile-label">{model.tile?.label}</span>
      {model.tile?.whole ? (
        <span className="report-tile-detail" data-testid="report-tile-whole">
          of {model.tile.whole.text ?? "no value"}
        </span>
      ) : null}
      {model.tile?.compare ? (
        <span className="report-tile-detail" data-testid="report-tile-compare">
          {model.tile.compare.label}: {model.tile.compare.text ?? "no value"}
          {model.tile.change ? ` (change ${model.tile.change})` : ""}
        </span>
      ) : null}
      {model.tile?.extra ? (
        <span className="report-tile-detail" data-testid="report-tile-extra">
          {model.tile.extra.label}: {model.tile.extra.text ?? "no value"}
        </span>
      ) : null}
      {model.decimals !== null && text !== null && markLabel(text, model.decimals) !== text ? (
        <span className="hint">Exactly {text}</span>
      ) : null}
    </div>
  );
}

function tokenOf(series: ChartSeries): string {
  return `var(--series-${series.token})`;
}

function Plot({ model }: { model: ChartModel }) {
  const prefix = `rp${useId().replace(/[^a-zA-Z0-9]/g, "")}`;
  const [active, setActive] = useState<number | null>(null);
  const count = model.categories.length;
  const scale = useMemo(() => axisScale(scaleValues(model)), [model]);
  const stacked = model.kind === "STACKED_BAR";
  const bars = model.series.map((one, at) => ({ one, at })).filter(({ one }) => one.shown && one.role === "bar");
  const lines = model.series.filter((one) => one.shown && one.role !== "bar");
  const shown = model.series.filter((one) => one.shown);
  const band = count === 0 ? PLOT_WIDTH : PLOT_WIDTH / count;
  const slots = stacked ? 1 : Math.max(1, bars.length);
  const barWidth = Math.max(2, (band * 0.7) / slots);
  const centre = (category: number) => band * category + band / 2;
  const stacks = useMemo(() => (stacked ? stackOf(model) : []), [model, stacked]);
  const labelled = count * Math.max(1, bars.length) <= MOST_MARK_LABELS;
  const step = Math.max(1, Math.ceil(count / MOST_CATEGORY_LABELS));
  const zero = yOf(0, scale, PLOT_HEIGHT);

  const sentence = (category: number): string => {
    const label = model.categories[category]?.label ?? "";
    const parts = shown.map((one) => `${one.label}: ${one.marks[category]?.text ?? "no value"}`);
    return `${label}. ${parts.join("; ")}`;
  };

  function onKey(event: KeyboardEvent<HTMLDivElement>) {
    const last = count - 1;
    const next =
      event.key === "ArrowRight" ? Math.min(last, (active ?? -1) + 1)
      : event.key === "ArrowLeft" ? Math.max(0, (active ?? count) - 1)
      : event.key === "Home" ? 0
      : event.key === "End" ? last
      : null;
    if (next !== null) {
      event.preventDefault();
      setActive(next);
    }
    if (event.key === "Escape") {
      setActive(null);
    }
  }

  function onPointer(event: PointerEvent<HTMLDivElement>) {
    const box = event.currentTarget.getBoundingClientRect();
    const x = ((event.clientX - box.left) / box.width) * WIDTH - LEFT;
    setActive(Math.min(count - 1, Math.max(0, Math.floor(x / band))));
  }

  function path(series: ChartSeries): string {
    let drawing = "";
    let open = false;
    series.marks.forEach((mark, category) => {
      if (mark.value === null) {
        open = false;
        return;
      }
      drawing += `${open ? "L" : "M"}${centre(category)} ${yOf(mark.value, scale, PLOT_HEIGHT)} `;
      open = true;
    });
    return drawing.trim();
  }

  return (
    <div
      className="chart-area report-plot"
      tabIndex={0}
      role="group"
      aria-label={`${model.title ?? "Chart"}. Use the left and right arrow keys to read one place at a time.`}
      onKeyDown={onKey}
      onPointerMove={onPointer}
      onPointerLeave={() => setActive(null)}
      onBlur={() => setActive(null)}
      data-testid="report-plot"
    >
      <svg viewBox={`0 0 ${WIDTH} ${HEIGHT}`} className="chart-svg" role="img" aria-label={model.title ?? "A chart of the report"}>
        <ChartPatterns prefix={prefix} />
        {scale.ticks.map((tick) => {
          const y = TOP + yOf(tick, scale, PLOT_HEIGHT);
          return (
            <g key={tick}>
              <line x1={LEFT} x2={WIDTH - RIGHT} y1={y} y2={y} className="chart-grid" />
              <text x={LEFT - 8} y={y + 4} textAnchor="end" className="chart-axis">
                {tick}
              </text>
            </g>
          );
        })}
        <g transform={`translate(${LEFT} ${TOP})`}>
          {active !== null ? (
            <line x1={centre(active)} x2={centre(active)} y1={0} y2={PLOT_HEIGHT} className="chart-guide" />
          ) : null}
          {stacked
            ? stacks.map((segments, category) =>
                segments.map((segment) => {
                  const series = model.series[segment.series] as ChartSeries;
                  const top = yOf(Math.max(segment.from, segment.to), scale, PLOT_HEIGHT);
                  const bottom = yOf(Math.min(segment.from, segment.to), scale, PLOT_HEIGHT);
                  return (
                    <rect
                      key={`${category}-${segment.series}`}
                      x={centre(category) - barWidth / 2}
                      y={top}
                      width={barWidth}
                      height={Math.max(0, bottom - top - 1)}
                      fill={`url(#${prefix}-${series.token - 1})`}
                      className="report-bar"
                    />
                  );
                }),
              )
            : bars.flatMap(({ one }, slot) =>
                one.marks.map((mark, category) => {
                  if (mark.value === null) {
                    return null;
                  }
                  const y = yOf(mark.value, scale, PLOT_HEIGHT);
                  const x = centre(category) - (barWidth * slots) / 2 + barWidth * slot;
                  return (
                    <g key={`${one.key}-${category}`}>
                      <rect
                        x={x}
                        y={Math.min(y, zero)}
                        width={barWidth - 1}
                        height={Math.abs(zero - y)}
                        fill={`url(#${prefix}-${one.token - 1})`}
                        className="report-bar"
                      />
                      {labelled ? (
                        <text
                          x={x + barWidth / 2}
                          y={mark.value >= 0 ? y - 4 : y + 12}
                          textAnchor="middle"
                          className="chart-axis report-mark-label"
                        >
                          {markLabel(mark.text, model.decimals)}
                        </text>
                      ) : null}
                    </g>
                  );
                }),
              )}
          {lines.map((one) => (
            <g key={one.key}>
              <path
                d={path(one)}
                fill="none"
                className="chart-line report-line"
                style={{ stroke: tokenOf(one) } as CSSProperties}
                strokeDasharray={one.role === "target" ? TARGET_DASH : DASHES[one.token - 1]}
              />
              {one.marks.map((mark, category) =>
                mark.value === null ? null : (
                  <circle
                    key={category}
                    cx={centre(category)}
                    cy={yOf(mark.value, scale, PLOT_HEIGHT)}
                    r={one.role === "target" ? 3 : 3.5}
                    className="chart-dot report-dot"
                    style={{ fill: tokenOf(one) } as CSSProperties}
                  />
                ),
              )}
            </g>
          ))}
        </g>
        {model.categories.map((category, at) =>
          at % step === 0 ? (
            <text key={category.key} x={LEFT + centre(at)} y={HEIGHT - 20} textAnchor="middle" className="chart-axis">
              {category.label}
            </text>
          ) : null,
        )}
        {model.xTitle ? (
          <text x={LEFT + PLOT_WIDTH / 2} y={HEIGHT - 4} textAnchor="middle" className="chart-axis report-axis-title">
            {model.xTitle}
          </text>
        ) : null}
        {model.yTitle ? (
          <text
            transform={`translate(12 ${TOP + PLOT_HEIGHT / 2}) rotate(-90)`}
            textAnchor="middle"
            className="chart-axis report-axis-title"
          >
            {model.yTitle}
          </text>
        ) : null}
      </svg>
      {active !== null && count > 0 ? (
        <div
          className="chart-tip chart-tip-float report-tip"
          style={{ left: `${((LEFT + centre(active)) / WIDTH) * 100}%`, top: `${(TOP / HEIGHT) * 100}%` } as CSSProperties}
          aria-hidden="true"
          data-testid="report-tip"
        >
          <strong>{model.categories[active]?.label}</strong>
          {shown.map((one) => (
            <span key={one.key} className="report-tip-row">
              {one.label}: {one.marks[active]?.text ?? "no value"}
            </span>
          ))}
        </div>
      ) : null}
      {shown.length > 1 ? (
        <ul className="chart-legend chart-legend-inline" aria-label="Series">
          {shown.map((one) => (
            <li key={one.key}>
              <span className="chart-legend-row">
                <Swatch index={one.token - 1} />
                <span className="chart-legend-name">{one.label}</span>
              </span>
            </li>
          ))}
        </ul>
      ) : null}
      <p className="visually-hidden" role="status" aria-live="polite">
        {active === null ? "" : sentence(active)}
      </p>
    </div>
  );
}
