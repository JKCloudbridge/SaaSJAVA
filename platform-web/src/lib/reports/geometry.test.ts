import { describe, expect, it } from "vitest";
import { buildChart } from "./chartModel";
import { axisScale, scaleValues, stackOf, yOf } from "./geometry";

describe("the scale", () => {
  it("holds zero and every value with round ticks", () => {
    const scale = axisScale([12, 87]);
    expect(scale.min).toBe(0);
    expect(scale.max).toBeGreaterThanOrEqual(87);
    expect(scale.ticks[0]).toBe(0);
    expect(scale.ticks.at(-1)).toBe(scale.max);
  });

  it("reaches below zero when a value does", () => {
    const scale = axisScale([-30, 50]);
    expect(scale.min).toBeLessThanOrEqual(-30);
    expect(scale.ticks).toContain(0);
  });

  it("gives a usable scale when there is no value at all", () => {
    expect(axisScale([])).toEqual({ min: 0, max: 1, ticks: [0, 1] });
    expect(axisScale([0, 0])).toEqual({ min: 0, max: 1, ticks: [0, 1] });
  });

  it("puts the top of the scale at the top and the bottom at the height", () => {
    const scale = axisScale([0, 100]);
    expect(yOf(scale.max, scale, 200)).toBe(0);
    expect(yOf(scale.min, scale, 200)).toBe(200);
  });
});

describe("stacking", () => {
  const table = {
    columns: [
      { name: "MONTH", role: "DIMENSION", type: "MONTH" },
      { name: "STATUS", role: "DIMENSION", type: "TEXT" },
      { name: "t0", role: "TOTAL", type: "NUMBER" },
    ],
    rows: [
      ["2026-01", "a", "3"],
      ["2026-01", "b", "-2"],
      ["2026-01", "c", null],
      ["2026-02", "a", "4"],
    ],
  };

  it("piles positive values up and negative ones down from zero and skips a gap", () => {
    const model = buildChart({ kind: "STACKED_BAR", axis: "MONTH", split: "STATUS", bars: ["t0"] }, table);
    const stacks = stackOf(model);

    expect(stacks[0]).toEqual([
      { series: 0, from: 0, to: 3 },
      { series: 1, from: 0, to: -2 },
    ]);
    expect(stacks[1]).toEqual([{ series: 0, from: 0, to: 4 }]);
    expect(Math.max(...scaleValues(model))).toBe(4);
    expect(Math.min(...scaleValues(model))).toBe(-2);
  });
});
