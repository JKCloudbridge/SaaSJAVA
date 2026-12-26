import { monthLabel } from "@/components/ui/charts/series";
import { changeText, placing } from "./decimals";
import { isDrawn } from "./kinds";
import type { ReportChartDescription, ReportTable } from "./types";

/**
 * From a chart description and the table a report gave to what is drawn (R2, ADR-0314): categories, series, marks, the
 * notes that say what the drawing leaves out, and the table of the very same numbers. Pure: no React, no router, no API.
 *
 * <p>The rules that keep a drawn number equal to the number the server sent:
 * <ul>
 *   <li>A mark keeps the digits the server sent ({@link Mark#text}); {@link Mark#value} is a JavaScript number made only
 *       to place it, and is null for no value, so a total with no value is a gap and never zero.</li>
 *   <li>The order of the categories is the order of the rows. A month axis is drawn continuously between its first and
 *       last month: a month between with no row is an empty slot, nothing is invented before or after.</li>
 *   <li>The series colours are the tokens 1 to 6 and never wrap: a seventh series is not drawn, the notes say so and the
 *       table holds it.</li>
 *   <li>The table is made from the same marks, so it holds exactly the numbers the chart draws, and more only for what
 *       the chart leaves out.</li>
 * </ul>
 */

/** One value at one place: the digits as sent (null for no value) and the number to place it with (null for a gap). */
export interface Mark {
  text: string | null;
  value: number | null;
  /** The words a heat map writes under the number (such as "Plan owed"); null or empty for none. */
  note?: string | null;
}

/** A figure a number tile carries beside its value: the digits as sent and the words that name it. */
export interface TileFigure {
  label: string;
  text: string | null;
}

/** One place on the axis. `empty` is a month that has no row at all, drawn as an empty slot. */
export interface Category {
  key: string;
  label: string;
  empty: boolean;
}

export type SeriesRole = "bar" | "line" | "target";

export interface ChartSeries {
  key: string;
  label: string;
  role: SeriesRole;
  /** The series token, 1 to the number of colours; 0 for a series that is not drawn. */
  token: number;
  marks: Mark[];
  /** False for a series beyond the colours: it is in the table and not in the drawing. */
  shown: boolean;
}

export interface ChartTableModel {
  caption: string;
  columns: string[];
  rows: string[][];
}

export interface ChartModel {
  kind: string;
  title?: string;
  subtitle?: string;
  xTitle?: string;
  yTitle?: string;
  decimals: number | null;
  categories: Category[];
  series: ChartSeries[];
  /** The numbers at which a heat map changes colour, rising; none means one colour scale. */
  bands: number[];
  /** The value of a number tile, with the figures it may carry beside it (R4). */
  tile?: {
    label: string;
    text: string | null;
    /** The figure it is compared with (the earlier month), and how far the value is from it. */
    compare?: TileFigure;
    change?: string | null;
    /** The figure it is "of" (such as the plants there are). */
    whole?: TileFigure;
    /** A second figure (such as how many of them have no Action plan). */
    extra?: TileFigure;
    /**
     * The earlier values of a tile whose report groups by one thing (the months): the value drawn is the latest one and
     * this is the small line behind it. A gap is `null`, never zero.
     */
    trend?: { text: string | null }[];
  };
  /** Plain words about what the drawing leaves out. */
  notes: string[];
  table: ChartTableModel;
  /** A sentence to show instead of the drawing, when there is nothing to draw. */
  empty?: string;
}

/** The six tokens of `tokens.css`: the number of series colours there are. */
export const SERIES_COLOURS = 6;

const NO_VALUE = "No value";
const MOST_MONTHS = 600;

/** A readable name for a column the caller gave no title for. */
export function defaultTitle(name: string): string {
  const total = /^[mt](\d+)$/.exec(name);
  if (total) {
    return `Total ${Number(total[1]) + 1}`;
  }
  const calculated = /^c(\d+)$/.exec(name);
  if (calculated) {
    return `Calculated ${Number(calculated[1]) + 1}`;
  }
  const key = /^k(\d+)$/.exec(name);
  if (key) {
    return `Group ${Number(key[1]) + 1}`;
  }
  const words = name.toLowerCase().replaceAll("_", " ");
  return words.charAt(0).toUpperCase() + words.slice(1);
}

/** The label of one value of a dimension: months read as months, no value as "No value". */
export function valueLabel(value: string | null, type: string | undefined): string {
  if (value === null) {
    return NO_VALUE;
  }
  return type === "MONTH" ? monthLabel(value) : value;
}

function nextMonth(month: string, step: 1 | -1): string {
  const [year = "0", number = "1"] = month.split("-");
  const index = Number(year) * 12 + (Number(number) - 1) + step;
  return `${Math.floor(index / 12)}-${String((index % 12) + 1).padStart(2, "0")}`;
}

function isMonth(value: string): boolean {
  return /^\d{4}-(0[1-9]|1[0-2])$/.test(value);
}

/**
 * The months of the axis: as many as the rows hold, and between the first and the last one every month, when the rows
 * come in order (up or down). Rows in no order, or a span too long to be a chart, are left as they came.
 */
export function fillMonths(seen: readonly string[]): string[] {
  if (seen.length < 2 || !seen.every(isMonth)) {
    return [...seen];
  }
  const first = seen[0] as string;
  const last = seen[seen.length - 1] as string;
  const step: 1 | -1 = first < last ? 1 : -1;
  const ordered = seen.every((month, index) => index === 0 || (step === 1 ? seen[index - 1]! < month : seen[index - 1]! > month));
  if (!ordered) {
    return [...seen];
  }
  const months: string[] = [];
  for (let month = first; months.length <= MOST_MONTHS; month = nextMonth(month, step)) {
    months.push(month);
    if (month === last) {
      return months;
    }
  }
  return [...seen];
}

/** The numbers of a heat map's bands: the digits the description keeps, placed; one that cannot be placed is left out. */
function bandsOf(chart: ReportChartDescription | undefined): number[] {
  return (chart?.bands ?? []).map((band) => placing(band)).filter((value): value is number => value !== null);
}

function emptyTable(caption: string): ChartTableModel {
  return { caption, columns: [], rows: [] };
}

/** The whole result as a table, for the kind "table" and for a result a chart cannot lay out by its axis alone. */
/** The last row that has a value in the column: the latest one of a series that runs over the months. */
function lastWithValue(
  rows: ReportTable["rows"],
  column: string | undefined,
  cellAt: (row: readonly (string | null)[], column: string | undefined) => string | null,
): readonly (string | null)[] | undefined {
  for (let at = rows.length - 1; at >= 0; at--) {
    const row = rows[at];
    if (row && cellAt(row, column) !== null) {
      return row;
    }
  }
  return rows[rows.length - 1];
}

function plainTable(caption: string, table: ReportTable, titles: Record<string, string>): ChartTableModel {
  return {
    caption,
    columns: table.columns.map((column) => titles[column.name ?? ""] ?? defaultTitle(column.name ?? "")),
    rows: table.rows.map((row) => row.map((cell) => cell ?? "")),
  };
}

function nothing(chart: ReportChartDescription | undefined): string {
  return chart?.kind === "NUMBER_TILE"
    ? "There is no value to show for the conditions chosen."
    : "Nothing to draw: the report found no values for the conditions chosen.";
}

/**
 * Lays out a chart.
 *
 * @param chart the description a report keeps; without one the report is a table
 * @param table the rows a run gave
 * @param titles the words for the columns (a title the person typed, or the name of a label); a column with none is named
 *        readably
 * @param seriesColours how many series colours there are
 */
export function buildChart(
  chart: ReportChartDescription | undefined,
  table: ReportTable,
  titles: Record<string, string> = {},
  seriesColours: number = SERIES_COLOURS,
): ChartModel {
  const kind = chart?.kind ?? "TABLE";
  const caption = chart?.title ?? "The numbers of the report";
  const base = {
    kind,
    title: chart?.title,
    subtitle: chart?.subtitle,
    xTitle: chart?.xTitle,
    yTitle: chart?.yTitle,
    decimals: chart?.decimals ?? null,
    categories: [] as Category[],
    series: [] as ChartSeries[],
    bands: bandsOf(chart),
    notes: [] as string[],
  };
  const name = (column: string) => titles[column] ?? defaultTitle(column);
  const index = new Map<string, number>();
  table.columns.forEach((column, at) => index.set(column.name ?? "", at));
  const typeOf = (column: string) => table.columns[index.get(column) ?? -1]?.type;
  const cellAt = (row: readonly (string | null)[], column: string | undefined): string | null =>
    column === undefined ? null : (row[index.get(column) ?? -1] ?? null);

  if (table.rows.length === 0) {
    return { ...base, table: emptyTable(caption), empty: nothing(chart) };
  }
  if (kind === "TABLE" || !chart) {
    return { ...base, table: plainTable(caption, table, titles) };
  }
  if (!isDrawn(kind)) {
    return {
      ...base,
      kind: "TABLE",
      notes: ["This kind of chart cannot be drawn by this page yet; the table of the same numbers is shown."],
      table: plainTable(caption, table, titles),
    };
  }
  if (kind === "NUMBER_TILE") {
    // A tile of a report that groups by one thing shows the latest value and a small line of the ones before it.
    const trended = Boolean(chart.axis) && table.rows.length > 1;
    const first = (trended ? lastWithValue(table.rows, chart.value, cellAt) : table.rows[0]) ?? [];
    const text = cellAt(first, chart.value);
    // Nothing is written under the number itself: the tile's own title names it, and the name of the column ("Waiting",
    // "Plants") only repeated it. The figures beside it (earlier, of, extra) keep their words.
    const label = "";
    const figure = (column: string | undefined): TileFigure | undefined =>
      column === undefined || column === null ? undefined : { label: name(column), text: cellAt(first, column) };
    const compare = figure(chart.compare ?? undefined);
    const whole = figure(chart.whole ?? undefined);
    const extra = figure(chart.extra ?? undefined);
    const shown = [{ label, text }, compare, whole, extra].filter((one): one is TileFigure => one !== undefined);
    return {
      ...base,
      tile: {
        label,
        text,
        compare,
        change: compare ? changeText(text, compare.text) : undefined,
        whole,
        extra,
        trend: trended ? table.rows.map((row) => ({ text: cellAt(row, chart.value) })) : undefined,
      },
      table: trended
        ? plainTable(caption, table, titles)
        : { caption, columns: shown.map((one) => one.label || name(chart.value ?? "")), rows: [shown.map((one) => one.text ?? "")] },
      notes: table.rows.length > 1 && !trended ? ["The report has more than one row; the tile shows the first."] : [],
    };
  }

  const axis = chart.axis;
  const split = chart.split;
  // Only a heat map writes the value of a third column in its cells.
  const heatMark = kind === "HEAT_MAP" ? (chart.mark ?? undefined) : undefined;
  // The categories, in the order of the rows.
  const seen: (string | null)[] = [];
  const seenKeys = new Set<string>();
  const rowsOf = new Map<string, (readonly (string | null)[])[]>();
  const keyOf = (value: string | null) => (value === null ? "\u0000" : `v${value}`);
  for (const row of table.rows) {
    const value = cellAt(row, axis);
    const key = keyOf(value);
    if (!seenKeys.has(key)) {
      seenKeys.add(key);
      seen.push(value);
    }
    rowsOf.set(key, [...(rowsOf.get(key) ?? []), row]);
  }
  const axisType = axis ? typeOf(axis) : undefined;
  let values: (string | null)[] = seen;
  if (axisType === "MONTH") {
    const months = fillMonths(seen.filter((value): value is string => value !== null));
    values = seen.includes(null) ? [...months, null] : months;
  }
  const categories: Category[] = values.map((value) => ({
    key: keyOf(value),
    label: valueLabel(value, axisType),
    empty: !rowsOf.has(keyOf(value)),
  }));

  const markOf = (row: readonly (string | null)[] | undefined, column: string | undefined): Mark => {
    const text = row ? cellAt(row, column) : null;
    const note = heatMark && row ? cellAt(row, heatMark) : null;
    return note ? { text, value: placing(text), note } : { text, value: placing(text) };
  };

  // The series: made by the values of the split, or by the totals themselves.
  const series: ChartSeries[] = [];
  const colourOf = chart.colours ?? {};
  const heat = kind === "HEAT_MAP";
  const drawnTotals: { column: string; role: SeriesRole }[] = [
    ...(heat && chart.value ? [{ column: chart.value, role: "bar" as const }] : []),
    ...(chart.bars ?? []).map((column) => ({ column, role: "bar" as const })),
    ...(chart.lines ?? []).map((column) => ({ column, role: "line" as const })),
    ...(chart.target ? [{ column: chart.target, role: "target" as const }] : []),
  ];
  let ambiguous = false;
  let seriesTotal = drawnTotals.length;
  if (split) {
    const splitValues: (string | null)[] = [];
    const splitSeen = new Set<string>();
    for (const row of table.rows) {
      const value = cellAt(row, split);
      if (!splitSeen.has(keyOf(value))) {
        splitSeen.add(keyOf(value));
        splitValues.push(value);
      }
    }
    const splitType = typeOf(split);
    seriesTotal = splitValues.length;
    splitValues.forEach((splitValue, at) => {
      const label = valueLabel(splitValue, splitType);
      // A heat map has a row for every value of the split, whatever the number of series colours.
      const shown = heat || at < seriesColours;
      for (const total of drawnTotals) {
        const marks = categories.map((category) => {
          const row = (rowsOf.get(category.key) ?? []).find((one) => cellAt(one, split) === splitValue);
          return markOf(row, total.column);
        });
        series.push({
          key: `${total.column}:${keyOf(splitValue)}`,
          label: total.role === "target" ? `${label} target` : label,
          role: total.role,
          token: shown ? (at % seriesColours) + 1 : 0,
          marks,
          shown,
        });
      }
    });
  } else {
    const taken = new Set(Object.values(colourOf));
    let next = 0;
    drawnTotals.forEach((total, at) => {
      const shown = at < seriesColours;
      let token = colourOf[total.column] ?? 0;
      if (token === 0) {
        do {
          next += 1;
        } while (taken.has(next) && next <= seriesColours);
        token = next;
      }
      const marks = categories.map((category) => {
        const rows = rowsOf.get(category.key) ?? [];
        if (rows.length > 1) {
          ambiguous = true;
        }
        return markOf(rows[0], total.column);
      });
      series.push({ key: total.column, label: name(total.column), role: total.role, token: shown ? token : 0, marks, shown });
    });
  }

  const notes: string[] = [];
  const hidden = series.filter((one) => !one.shown);
  if (hidden.length > 0) {
    notes.push(`${seriesTotal} series exist; the chart shows ${seriesColours}; the table shows all.`);
  }
  if (ambiguous) {
    notes.push("The report groups by more than the chart shows; the table has every row.");
  }

  const axisTitle = axis ? name(axis) : "";
  const chartTable: ChartTableModel = ambiguous
    ? plainTable(caption, table, titles)
    : {
        caption,
        columns: [axisTitle, ...series.map((one) => one.label)],
        rows: categories.map((category, at) => [
          category.label,
          ...series.map((one) => {
            const mark = one.marks[at];
            const text = mark?.text ?? "";
            return mark?.note ? (text === "" ? mark.note : `${text} (${mark.note})`) : text;
          }),
        ]),
      };
  return { ...base, categories, series, notes, table: chartTable };
}

/** How many numbers the chart draws: the marks with a value in the series that are shown. */
export function drawnCount(model: ChartModel): number {
  return model.series.filter((one) => one.shown).reduce((sum, one) => sum + one.marks.filter((mark) => mark.value !== null).length, 0);
}
