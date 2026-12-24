import type { ChartModel } from "./chartModel";

/**
 * Where marks go (R2, ADR-0314): a scale that reaches below zero when a value does, and the stacking of bars. Pure
 * functions over the numbers {@link ChartModel} made for placing; the digits a person reads never pass through here.
 */

export interface Scale {
  min: number;
  max: number;
  ticks: number[];
}

function niceStep(range: number, wanted: number): number {
  const raw = range / Math.max(1, wanted);
  const power = 10 ** Math.floor(Math.log10(raw));
  const fraction = raw / power;
  const nice = fraction <= 1 ? 1 : fraction <= 2 ? 2 : fraction <= 5 ? 5 : 10;
  return nice * power;
}

function clean(value: number): number {
  return Number(value.toPrecision(12));
}

/** A scale that holds zero and every value, with about `wanted` round ticks. No value at all gives 0 to 1. */
export function axisScale(values: readonly number[], wanted = 4): Scale {
  const low = Math.min(0, ...values);
  const high = Math.max(0, ...values);
  if (high === low) {
    return { min: 0, max: 1, ticks: [0, 1] };
  }
  const step = niceStep(high - low, wanted);
  const min = clean(Math.floor(low / step) * step);
  const max = clean(Math.ceil(high / step) * step);
  const ticks: number[] = [];
  for (let tick = min; tick <= max + step / 2; tick = clean(tick + step)) {
    ticks.push(clean(tick));
  }
  return { min, max, ticks };
}

/** The position of a value between 0 (the top) and `height` (the bottom). */
export function yOf(value: number, scale: Scale, height: number): number {
  return height - ((value - scale.min) / (scale.max - scale.min)) * height;
}

/** One piece of a stacked bar: from and to are values on the scale. */
export interface Segment {
  series: number;
  from: number;
  to: number;
}

/**
 * The segments of each category of a stacked bar: positive values pile up from zero, negative ones down from zero, in
 * the order of the series. A gap adds nothing and has no segment.
 */
export function stackOf(model: ChartModel): Segment[][] {
  const bars = model.series.map((one, at) => ({ one, at })).filter(({ one }) => one.shown && one.role === "bar");
  return model.categories.map((_, category) => {
    let up = 0;
    let down = 0;
    const segments: Segment[] = [];
    for (const { one, at } of bars) {
      const value = one.marks[category]?.value ?? null;
      if (value === null || value === 0) {
        continue;
      }
      if (value > 0) {
        segments.push({ series: at, from: up, to: up + value });
        up += value;
      } else {
        segments.push({ series: at, from: down, to: down + value });
        down += value;
      }
    }
    return segments;
  });
}

/** Every number the scale has to hold, for the kind of chart: stacks reach their totals, other kinds their marks. */
export function scaleValues(model: ChartModel): number[] {
  if (model.kind === "STACKED_BAR") {
    return stackOf(model).flatMap((segments) => segments.flatMap((segment) => [segment.from, segment.to]));
  }
  return model.series
    .filter((one) => one.shown)
    .flatMap((one) => one.marks.map((mark) => mark.value).filter((value): value is number => value !== null));
}
