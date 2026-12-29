"use client";

import { useMemo, useState, type CSSProperties, type KeyboardEvent, type PointerEvent } from "react";
import { markLabel, placing } from "@/lib/reports/decimals";
import { buildChart, defaultTitle, type ChartModel, type ChartSeries } from "@/lib/reports/chartModel";
import { axisScale, scaleValues, stackOf, yOf } from "@/lib/reports/geometry";
import type { ReportChartDescription, ReportTable } from "@/lib/reports/types";
import { ChartCard, Swatch } from "@/components/ui/charts/ChartCard";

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
/** What a label on the axis needs, in drawing units: a letter and a little room either side. */
const LABEL_LETTER = 7;
const LABEL_ROOM = 8;
/** The smallest the axis words are made, as a share of the usual size, before some are left out (owner, 2026-12-26). */
const LABEL_FLOOR = 0.6;
const MOST_MARK_LABELS = 24;
const BAR_RADIUS = 3;
/** What a tooltip, a label at a mark and a heat map cell show when the report does not say: two decimals at most. The table keeps every digit. */
const DEFAULT_DECIMALS = 2;

function decimalsOf(model: ChartModel): number {
  return model.decimals ?? DEFAULT_DECIMALS;
}
const TARGET_DASH = "6 4";
/** The kind "table" is its table: the card has no picture to switch to. */
const ALWAYS_TABLE = { current: "table", choices: [], onChange: () => undefined } as const;
/** A number tile has no "View as table": its few numbers are on the tile itself. */
const NO_SWITCH = { current: "chart", choices: [], onChange: () => undefined } as const;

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
  // The words a person gave to columns are part of the saved chart, so they are used wherever the chart is drawn.
  const named = useMemo(() => ({ ...titles, ...chart?.titles }), [titles, chart]);
  const built = useMemo(() => buildChart(chart, table, named, seriesColours), [chart, table, named, seriesColours]);
  // The kind "bar or line" is drawn as bars or as lines by what the person who looks chooses; nothing is saved.
  const [view, setView] = useState<"bar" | "line">("bar");
  const switching = built.kind === "BAR_OR_LINE" && !built.empty;
  const model = useMemo(
    () =>
      switching && view === "line"
        ? { ...built, series: built.series.map((one) => (one.role === "bar" ? { ...one, role: "line" as const } : one)) }
        : built,
    [built, switching, view],
  );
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
        views={model.kind === "TABLE" ? ALWAYS_TABLE : model.tile ? NO_SWITCH : undefined}
        fitTitle={Boolean(model.tile)}
        testId={testId}
      >
        {model.tile ? (
          <Tile model={model} />
        ) : model.kind === "TABLE" ? null : model.kind === "HEAT_MAP" ? (
          <HeatMap model={model} />
        ) : (
          <>
            {switching ? (
              <div className="report-switch" role="group" aria-label="Draw as" data-testid="report-switch">
                {(["bar", "line"] as const).map((one) => (
                  <button key={one} type="button" aria-pressed={view === one} onClick={() => setView(one)}>
                    {one === "bar" ? "Bar" : "Line"}
                  </button>
                ))}
              </div>
            ) : null}
            <Plot model={model} />
          </>
        )}
      </ChartCard>
      {missing.length > 0 ? (
        <p className="hint" role="status" data-testid={`${testId}-missing`}>
          Label missing: {missing.map((name) => named[name] ?? defaultTitle(name)).join(", ")}. The values kept for it are still drawn.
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
      <strong className="report-tile-value">{text === null ? "No value" : markLabel(text, decimalsOf(model))}</strong>
      {model.tile?.trend ? <Trend points={model.tile.trend} /> : null}
      {model.tile?.label ? <span className="report-tile-label">{model.tile.label}</span> : null}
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
    </div>
  );
}

const TREND_WIDTH = 120;
const TREND_HEIGHT = 28;

/**
 * The small line behind a number tile: the earlier values of the same figure, with no axes and no numbers. A month with no
 * value is a break in the line, never zero. Its words are in the label for a screen reader.
 */
function Trend({ points }: { points: readonly { text: string | null }[] }) {
  const numbers = points.map((point) => (point.text === null ? null : placing(point.text)));
  const known = numbers.filter((value): value is number => value !== null);
  if (known.length < 2) {
    return null;
  }
  const low = Math.min(...known);
  const high = Math.max(...known);
  const span = high - low || 1;
  const x = (at: number) => (points.length === 1 ? 0 : (at / (points.length - 1)) * TREND_WIDTH);
  const y = (value: number) => TREND_HEIGHT - 2 - ((value - low) / span) * (TREND_HEIGHT - 4);
  const runs: string[] = [];
  let run = "";
  numbers.forEach((value, at) => {
    if (value === null) {
      if (run) {
        runs.push(run);
      }
      run = "";
    } else {
      run += `${run ? "L" : "M"}${x(at).toFixed(1)} ${y(value).toFixed(1)}`;
    }
  });
  if (run) {
    runs.push(run);
  }
  const last = numbers.length - 1 - [...numbers].reverse().findIndex((value) => value !== null);
  const latest = numbers[last];
  return (
    <svg
      className="report-tile-trend"
      viewBox={`0 0 ${TREND_WIDTH} ${TREND_HEIGHT}`}
      role="img"
      aria-label={`Trend over ${points.length} values, from ${known[0]} to ${known[known.length - 1]}`}
      data-testid="report-tile-trend"
    >
      {runs.map((path) => (
        <path key={path} d={path} className="report-line" stroke="var(--series-1)" />
      ))}
      {latest === null || latest === undefined ? null : <circle cx={x(last)} cy={y(latest)} r={2.5} fill="var(--series-1)" />}
    </svg>
  );
}

/** The steps of colour a heat map has: the worst, a middle one, the good one and the best, as the number of bands allows. */
const HEAT_STEPS: Record<number, readonly number[]> = { 1: [0, 2], 2: [0, 2, 3], 3: [0, 1, 2, 3] };

/** The step of a value: the number of bands it has reached. A value equal to a band has reached it. */
function stepOf(value: number, bands: readonly number[]): number {
  return bands.filter((band) => value >= band).length;
}

function bandWords(bands: readonly number[]): string[] {
  return bands.map((band, at) =>
    at === 0 ? `Below ${band}` : `${bands[at - 1]} up to ${band}`,
  ).concat([`${bands[bands.length - 1]} or more`]);
}

/**
 * The heat map (owner, 2026-12-26): a row for each value of the split, a column for each place on the axis, and a colour
 * for the number. With bands the colour is the step the number has reached; without them it is one scale from the lowest
 * to the highest number. A cell with no value is hatched and says so, so a gap is never read as a low number. Every cell
 * holds its number, so the colour is never the only sign.
 */
function HeatMap({ model }: { model: ChartModel }) {
  const steps = HEAT_STEPS[model.bands.length];
  const values = model.series.flatMap((one) => one.marks.map((mark) => mark.value).filter((value): value is number => value !== null));
  const low = values.length === 0 ? 0 : Math.min(...values);
  const high = values.length === 0 ? 0 : Math.max(...values);
  const bandOf = (value: number | null): { band: string; level?: number } => {
    if (value === null) {
      return { band: "none" };
    }
    if (steps) {
      return { band: String(steps[stepOf(value, model.bands)] ?? 0) };
    }
    return { band: "scale", level: high === low ? 50 : 10 + ((value - low) / (high - low)) * 80 };
  };
  const words = steps ? bandWords(model.bands) : [];
  return (
    <div className="report-heat" data-testid="report-heat">
      <table>
        <caption className="visually-hidden">{model.title ?? "Heat map"}</caption>
        <thead>
          <tr>
            <th scope="col">
              <span className="visually-hidden">{model.yTitle ?? "Row"}</span>
            </th>
            {model.categories.map((category) => (
              <th key={category.key} scope="col">
                {category.label}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {model.series.map((row) => (
            <tr key={row.key}>
              <th scope="row">{row.label}</th>
              {row.marks.map((mark, at) => {
                const { band, level } = bandOf(mark.value);
                const place = model.categories[at]?.label ?? "";
                return (
                  <td
                    key={model.categories[at]?.key ?? at}
                    data-band={band}
                    data-testid="report-heat-cell"
                    title={`${row.label}, ${place}: ${mark.text === null ? "no value" : markLabel(mark.text, decimalsOf(model))}${mark.note ? `, ${mark.note}` : ""}`}
                    style={level === undefined ? undefined : ({ "--heat-level": level } as CSSProperties)}
                  >
                    {mark.value === null ? (
                      <>
                        <span aria-hidden="true">–</span>
                        <span className="visually-hidden">No value</span>
                      </>
                    ) : (
                      markLabel(mark.text, decimalsOf(model))
                    )}
                    {mark.note ? (
                      <span className="report-heat-note" data-testid="report-heat-note">
                        {mark.note}
                      </span>
                    ) : null}
                  </td>
                );
              })}
            </tr>
          ))}
        </tbody>
      </table>
      <ul className="report-heat-legend" aria-label="Colours" data-testid="report-heat-legend">
        {steps
          ? steps.map((step, at) => (
              <li key={at}>
                <span className="report-heat-key" data-band={step} />
                {words[at]}
              </li>
            ))
          : null}
        <li>
          <span className="report-heat-key" data-band="none" />
          No value
        </li>
      </ul>
    </div>
  );
}

/** The name of a line at its last point, in the colour of the line, so that nobody has to look back at the legend. */
function EndLabel({ series, centre, scale }: { series: ChartSeries; centre: (category: number) => number; scale: ReturnType<typeof axisScale> }) {
  let last = -1;
  series.marks.forEach((mark, at) => {
    if (mark.value !== null) {
      last = at;
    }
  });
  const value = last < 0 ? null : series.marks[last]?.value ?? null;
  if (value === null) {
    return null;
  }
  return (
    <text
      x={centre(last)}
      y={yOf(value, scale, PLOT_HEIGHT) - 9}
      textAnchor="end"
      className="chart-axis report-end-label"
      style={{ fill: tokenOf(series) } as CSSProperties}
    >
      {series.label}
    </text>
  );
}

function tokenOf(series: ChartSeries): string {
  return `var(--series-${series.token})`;
}

function Plot({ model }: { model: ChartModel }) {
  const [active, setActive] = useState<number | null>(null);
  const count = model.categories.length;
  const scale = useMemo(() => axisScale(scaleValues(model)), [model]);
  const stacked = model.kind === "STACKED_BAR";
  const bars = model.series.map((one, at) => ({ one, at })).filter(({ one }) => one.shown && one.role === "bar");
  const lines = model.series.filter((one) => one.shown && one.role !== "bar");
  const shown = model.series.filter((one) => one.shown);
  // Solid colours only (owner, 2026-12-26). Colour is not the only sign: a bar carries its value, a line its name at the
  // end, and every number is in the tooltip and the table.
  const paint = (series: ChartSeries) => `var(--series-${series.token})`;
  const band = count === 0 ? PLOT_WIDTH : PLOT_WIDTH / count;
  const slots = stacked ? 1 : Math.max(1, bars.length);
  const barWidth = Math.max(2, (band * 0.7) / slots);
  const centre = (category: number) => band * category + band / 2;
  const stacks = useMemo(() => (stacked ? stackOf(model) : []), [model, stacked]);
  const labelled = count * Math.max(1, bars.length) <= MOST_MARK_LABELS;
  // Every month is on the axis: the words get smaller when the months are close, and only below the smallest size are
  // some left out (every second, third...).
  const longest = model.categories.reduce((most, category) => Math.max(most, category.label.length), 0);
  const need = longest * LABEL_LETTER + LABEL_ROOM;
  const fit = Math.min(1, band / need);
  const labelScale = Math.max(fit, LABEL_FLOOR);
  const step = fit >= LABEL_FLOOR ? 1 : Math.ceil((need * LABEL_FLOOR) / band);
  const labelSize = labelScale < 1 ? `calc(var(--font-size-xs) * ${labelScale.toFixed(2)})` : undefined;
  const zero = yOf(0, scale, PLOT_HEIGHT);

  const shownText = (text: string | null): string => (text === null ? "no value" : markLabel(text, decimalsOf(model)));

  const sentence = (category: number): string => {
    const label = model.categories[category]?.label ?? "";
    const parts = shown.map((one) => `${one.label}: ${shownText(one.marks[category]?.text ?? null)}`);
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

  /** The runs of points of a line, a gap in the numbers ending one run and starting the next. */
  function runs(series: ChartSeries): { x: number; y: number }[][] {
    const out: { x: number; y: number }[][] = [];
    let current: { x: number; y: number }[] = [];
    series.marks.forEach((mark, category) => {
      if (mark.value === null) {
        if (current.length > 0) {
          out.push(current);
        }
        current = [];
        return;
      }
      current.push({ x: centre(category), y: yOf(mark.value, scale, PLOT_HEIGHT) });
    });
    if (current.length > 0) {
      out.push(current);
    }
    return out;
  }

  /** A curve that leaves and arrives level, so it never goes beyond the two numbers it joins. */
  function curve(points: { x: number; y: number }[]): string {
    return points
      .map((point, at) => {
        const before = points[at - 1];
        if (!before) {
          return `M${point.x} ${point.y}`;
        }
        const half = (point.x - before.x) / 2;
        return `C${before.x + half} ${before.y} ${point.x - half} ${point.y} ${point.x} ${point.y}`;
      })
      .join(" ");
  }

  function path(series: ChartSeries): string {
    return runs(series).map(curve).join(" ");
  }

  /** The soft area under a line when it is the only one: the same curve, closed down to the axis. */
  function area(series: ChartSeries): string {
    return runs(series)
      .filter((run) => run.length > 1)
      .map((run) => `${curve(run)} L${run[run.length - 1]!.x} ${PLOT_HEIGHT} L${run[0]!.x} ${PLOT_HEIGHT} Z`)
      .join(" ");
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
                      fill={paint(series)}
                      rx={BAR_RADIUS}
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
                        fill={paint(one)}
                        rx={BAR_RADIUS}
                        className="report-bar"
                      />
                      {labelled ? (
                        <text
                          x={x + barWidth / 2}
                          y={mark.value >= 0 ? y - 4 : y + 12}
                          textAnchor="middle"
                          className="chart-axis report-mark-label"
                        >
                          {markLabel(mark.text, decimalsOf(model))}
                        </text>
                      ) : null}
                    </g>
                  );
                }),
              )}
          {active !== null ? (
            <rect x={band * active} y={0} width={band} height={PLOT_HEIGHT} className="report-hover" />
          ) : null}
          {lines.map((one) => (
            <g key={one.key}>
              {lines.length === 1 && one.role !== "target" && bars.length === 0 ? (
                <path d={area(one)} className="report-area" style={{ fill: tokenOf(one) } as CSSProperties} />
              ) : null}
              <path
                d={path(one)}
                fill="none"
                className="chart-line report-line"
                style={{ stroke: tokenOf(one) } as CSSProperties}
                strokeDasharray={one.role === "target" ? TARGET_DASH : undefined}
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
              {lines.length > 1 && one.role !== "target" ? <EndLabel series={one} centre={centre} scale={scale} /> : null}
            </g>
          ))}
        </g>
        {model.categories.map((category, at) =>
          at % step === 0 ? (
            <text
              key={category.key}
              x={LEFT + centre(at)}
              y={HEIGHT - 20}
              textAnchor="middle"
              className="chart-axis"
              style={labelSize ? { fontSize: labelSize } : undefined}
            >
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
          className={`chart-tip chart-tip-float report-tip ${active < count / 2 ? "report-tip-right" : "report-tip-left"}`}
          style={
            {
              // Beside the hovered group, on the side with more room, and from the top of the plot down: never above it,
              // where a card or a dashboard cell would cut it off.
              left: `${((LEFT + (active < count / 2 ? band * (active + 1) : band * active)) / WIDTH) * 100}%`,
              top: `${(TOP / HEIGHT) * 100}%`,
            } as CSSProperties
          }
          aria-hidden="true"
          data-testid="report-tip"
        >
          <strong>{model.categories[active]?.label}</strong>
          {shown.map((one) => (
            <span key={one.key} className="report-tip-row">
              {one.label}: <strong className="report-tip-value">{shownText(one.marks[active]?.text ?? null)}</strong>
            </span>
          ))}
        </div>
      ) : null}
      {shown.length > 1 ? (
        <ul className="chart-legend chart-legend-inline" aria-label="Series">
          {shown.map((one) => (
            <li key={one.key}>
              <span className="chart-legend-row">
                <Swatch index={one.token - 1} solid />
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
