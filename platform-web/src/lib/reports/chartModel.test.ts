import { describe, expect, it } from "vitest";
import { buildChart, defaultTitle, drawnCount, fillMonths, valueLabel } from "./chartModel";
import type { ReportTable } from "./types";

const columns = (...names: [string, string, string?][]) =>
  names.map(([name, type, role]) => ({ name, type, role: role ?? (type === "NUMBER" ? "TOTAL" : "DIMENSION") }));

describe("categories and the months between", () => {
  it("fills the months between the first and the last when the rows come in order, and nothing outside them", () => {
    expect(fillMonths(["2026-01", "2026-04"])).toEqual(["2026-01", "2026-02", "2026-03", "2026-04"]);
    expect(fillMonths(["2026-11", "2027-02"])).toEqual(["2026-11", "2026-12", "2027-01", "2027-02"]);
    expect(fillMonths(["2026-04", "2026-02"])).toEqual(["2026-04", "2026-03", "2026-02"]);
  });

  it("leaves rows that are not in order, or not months, as they came", () => {
    expect(fillMonths(["2026-03", "2026-01", "2026-05"])).toEqual(["2026-03", "2026-01", "2026-05"]);
    expect(fillMonths(["plant-01", "plant-02"])).toEqual(["plant-01", "plant-02"]);
    expect(fillMonths(["2026-01"])).toEqual(["2026-01"]);
  });

  it("reads a month as a month and no value as 'No value'", () => {
    expect(valueLabel("2026-10", "MONTH")).toBe("Oct 26");
    expect(valueLabel(null, "TEXT")).toBe("No value");
    expect(valueLabel("plant-01", "TEXT")).toBe("plant-01");
  });

  it("names a column readably when nobody gave it a title", () => {
    expect(defaultTitle("m0")).toBe("Total 1");
    expect(defaultTitle("k1")).toBe("Group 2");
    expect(defaultTitle("c0")).toBe("Calculated 1");
    expect(defaultTitle("FINANCIAL_YEAR")).toBe("Financial year");
  });
});

describe("a bar of one total by month", () => {
  const table: ReportTable = {
    columns: columns(["MONTH", "MONTH"], ["m0", "NUMBER"]),
    rows: [
      ["2026-01", "90.1234567891"],
      ["2026-03", null],
      ["2026-04", "0"],
    ],
  };
  const model = buildChart({ kind: "BAR", axis: "MONTH", bars: ["m0"] }, table, { m0: "Score" });

  it("draws every month between the first and the last, the missing one as an empty slot", () => {
    expect(model.categories.map((category) => [category.label, category.empty])).toEqual([
      ["Jan 26", false],
      ["Feb 26", true],
      ["Mar 26", false],
      ["Apr 26", false],
    ]);
  });

  it("keeps the digits as sent and makes a gap of no value, never a zero", () => {
    const [series] = model.series;
    expect(series?.label).toBe("Score");
    expect(series?.marks.map((mark) => mark.text)).toEqual(["90.1234567891", null, null, "0"]);
    expect(series?.marks.map((mark) => mark.value)).toEqual([90.1234567891, null, null, 0]);
  });

  it("makes the table of the very same numbers, with a blank for a gap", () => {
    expect(model.table.columns).toEqual(["Month", "Score"]);
    expect(model.table.rows).toEqual([
      ["Jan 26", "90.1234567891"],
      ["Feb 26", ""],
      ["Mar 26", ""],
      ["Apr 26", "0"],
    ]);
    expect(drawnCount(model)).toBe(2);
  });
});

describe("series made by a second dimension, and the seventh series", () => {
  const plants = ["plant-01", "plant-02", "plant-03", "plant-04", "plant-05", "plant-06", "plant-07"];
  const table: ReportTable = {
    columns: columns(["MONTH", "MONTH"], ["PLANT", "TEXT"], ["m0", "NUMBER"]),
    rows: plants.flatMap((plant, at) => [
      ["2026-01", plant, String(at + 1)],
      ["2026-02", plant, at === 2 ? null : String((at + 1) * 10)],
    ]),
  };
  const model = buildChart({ kind: "LINE", axis: "MONTH", split: "PLANT", lines: ["m0"] }, table);

  it("gives each value of the second dimension a series with the next token, and never wraps", () => {
    expect(model.series.map((one) => one.token)).toEqual([1, 2, 3, 4, 5, 6, 0]);
    expect(model.series.map((one) => one.shown)).toEqual([true, true, true, true, true, true, false]);
  });

  it("says in words that a series is not drawn, and the table still holds it", () => {
    expect(model.notes).toEqual(["7 series exist; the chart shows 6; the table shows all."]);
    expect(model.table.columns).toHaveLength(8);
    expect(model.table.columns.at(-1)).toBe("plant-07");
    expect(model.table.rows[0]?.at(-1)).toBe("7");
  });

  it("breaks a series at a total with no value", () => {
    expect(model.series[2]?.marks.map((mark) => mark.value)).toEqual([3, null]);
  });
});

describe("actual against target", () => {
  const table: ReportTable = {
    columns: columns(["MONTH", "MONTH"], ["m0", "NUMBER"], ["m1", "NUMBER"]),
    rows: [
      ["2026-04", "5", "6"],
      ["2026-05", "7", null],
    ],
  };

  it("draws the first total as bars and the second as the target line, in two colours", () => {
    const model = buildChart({ kind: "ACTUAL_VS_TARGET", axis: "MONTH", bars: ["m0"], target: "m1" }, table, { m0: "Actual", m1: "Target" });

    expect(model.series.map((one) => [one.label, one.role, one.token])).toEqual([
      ["Actual", "bar", 1],
      ["Target", "target", 2],
    ]);
    expect(model.series[1]?.marks.map((mark) => mark.value)).toEqual([6, null]);
  });

  it("gives a split's target line the colour of its bars", () => {
    const split: ReportTable = {
      columns: columns(["MONTH", "MONTH"], ["PLANT", "TEXT"], ["m0", "NUMBER"], ["m1", "NUMBER"]),
      rows: [
        ["2026-04", "a", "1", "2"],
        ["2026-04", "b", "3", "4"],
      ],
    };
    const model = buildChart({ kind: "ACTUAL_VS_TARGET", axis: "MONTH", split: "PLANT", bars: ["m0"], target: "m1" }, split);

    expect(model.series.map((one) => [one.label, one.role, one.token])).toEqual([
      ["a", "bar", 1],
      ["a target", "target", 1],
      ["b", "bar", 2],
      ["b target", "target", 2],
    ]);
  });
});

describe("a colour the person chose", () => {
  it("is used for that total and the automatic ones take the next free token", () => {
    const table: ReportTable = {
      columns: columns(["PLANT", "TEXT"], ["m0", "NUMBER"], ["m1", "NUMBER"]),
      rows: [["a", "1", "2"]],
    };
    const model = buildChart({ kind: "BAR", axis: "PLANT", bars: ["m0", "m1"], colours: { m0: 1 } }, table);

    expect(model.series.map((one) => one.token)).toEqual([1, 2]);
  });
});

describe("a number tile, a table and what cannot be drawn", () => {
  const table: ReportTable = { columns: columns(["COUNT", "NUMBER"]), rows: [["12"]] };

  it("shows the first value of the first row", () => {
    const model = buildChart({ kind: "NUMBER_TILE", value: "COUNT" }, table, { COUNT: "Waiting" });
    // The name of the column is not written under the number: the tile's own title names it.
    expect(model.tile).toMatchObject({ label: "", text: "12" });
    expect(model.table.rows).toEqual([["12"]]);
  });

  it("carries the figure it is compared with, how far it is from it, the whole it is of and a second figure", () => {
    const wide: ReportTable = {
      columns: columns(["SENT", "NUMBER"], ["PREVIOUS", "NUMBER"], ["PLANTS", "NUMBER"], ["WITHOUT_PLAN", "NUMBER"]),
      rows: [["3", "2", "5", null]],
    };
    const model = buildChart(
      { kind: "NUMBER_TILE", value: "SENT", compare: "PREVIOUS", whole: "PLANTS", extra: "WITHOUT_PLAN" },
      wide,
      { SENT: "Plants that sent", PREVIOUS: "Earlier month", PLANTS: "Plants", WITHOUT_PLAN: "Without a plan" },
    );
    expect(model.tile?.text).toBe("3");
    expect(model.tile?.compare).toEqual({ label: "Earlier month", text: "2" });
    expect(model.tile?.change).toBe("+1");
    expect(model.tile?.whole).toEqual({ label: "Plants", text: "5" });
    expect(model.tile?.extra).toEqual({ label: "Without a plan", text: null });
    expect(model.table.columns).toEqual(["Plants that sent", "Earlier month", "Plants", "Without a plan"]);
    expect(model.table.rows).toEqual([["3", "2", "5", ""]]);
  });

  it("gives no change when the earlier figure has no value", () => {
    const wide: ReportTable = { columns: columns(["AVERAGE", "NUMBER"], ["PREVIOUS", "NUMBER"]), rows: [["90", null]] };
    const model = buildChart({ kind: "NUMBER_TILE", value: "AVERAGE", compare: "PREVIOUS" }, wide);
    expect(model.tile?.change).toBeNull();
    expect(model.tile?.compare?.text).toBeNull();
  });

  it("says there is nothing to show instead of drawing zero when there are no rows", () => {
    const model = buildChart({ kind: "NUMBER_TILE", value: "COUNT" }, { columns: table.columns, rows: [] });
    expect(model.empty).toMatch(/no value/i);
    expect(model.tile).toBeUndefined();
  });

  it("is the whole result for the kind table and for a report with no chart", () => {
    const wide: ReportTable = { columns: columns(["PLANT", "TEXT"], ["m0", "NUMBER"]), rows: [["a", null], ["b", "3"]] };
    expect(buildChart({ kind: "TABLE" }, wide).table.rows).toEqual([["a", ""], ["b", "3"]]);
    expect(buildChart(undefined, wide).table.columns).toEqual(["Plant", "Total 1"]);
  });

  it("falls back to the table, and says so, for a kind this page cannot draw", () => {
    const model = buildChart({ kind: "PIE", axis: "PLANT" }, { columns: columns(["PLANT", "TEXT"]), rows: [["a"]] });
    expect(model.kind).toBe("TABLE");
    expect(model.notes[0]).toMatch(/cannot be drawn/);
  });
});

describe("the table holds exactly the numbers the chart draws (a property over random reports)", () => {
  function random(seed: number): () => number {
    let state = seed;
    return () => {
      state = (state + 0x6d2b79f5) | 0;
      let t = Math.imul(state ^ (state >>> 15), 1 | state);
      t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
      return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
    };
  }

  it.each(Array.from({ length: 60 }, (_, seed) => seed))("for random report %i", (seed) => {
    const next = random(seed + 1);
    const monthly = next() < 0.5;
    const split = next() < 0.5;
    const categories = monthly ? ["2026-01", "2026-02", "2026-04", "2026-05"] : ["x", "y", "z"];
    const groups = split ? Array.from({ length: 1 + Math.floor(next() * 8) }, (_, at) => `g${at}`) : [""];
    const rows: (string | null)[][] = [];
    for (const category of categories) {
      for (const group of groups) {
        if (next() < 0.8) {
          const value = next() < 0.2 ? null : (next() * 1000).toFixed(Math.floor(next() * 6));
          rows.push(split ? [category, group, value] : [category, value]);
        }
      }
    }
    if (rows.length === 0) {
      return;
    }
    const table: ReportTable = {
      columns: split
        ? columns(["A", monthly ? "MONTH" : "TEXT"], ["S", "TEXT"], ["m0", "NUMBER"])
        : columns(["A", monthly ? "MONTH" : "TEXT"], ["m0", "NUMBER"]),
      rows,
    };
    const model = buildChart(
      split ? { kind: "BAR", axis: "A", split: "S", bars: ["m0"] } : { kind: "LINE", axis: "A", lines: ["m0"] },
      table,
    );

    // The table is made of the marks: a cell is a mark's digits, or blank for a gap, and nothing else.
    model.series.forEach((one, column) => {
      model.categories.forEach((_, row) => {
        const mark = one.marks[row];
        expect(model.table.rows[row]?.[column + 1]).toBe(mark?.text ?? "");
        // No value is never a number on the scale, and a value is always a number on it.
        expect(mark?.value === null).toBe(mark?.text === null || Number.isNaN(Number(mark?.text)));
      });
    });
    // Every number of the report is in the chart's table, once.
    const reported = rows.map((row) => row.at(-1)).filter((value): value is string => value !== null);
    const tabled = model.table.rows.flatMap((row) => row.slice(1)).filter((cell) => cell !== "");
    expect(tabled.sort()).toEqual(reported.sort());
  });
});
