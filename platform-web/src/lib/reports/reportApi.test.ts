import { describe, expect, it, vi } from "vitest";
import type { Outcome } from "@/lib/records/call";
import { collectPages, incompleteNote, type RunPage } from "./reportApi";

const column = [{ name: "m0", role: "TOTAL", type: "NUMBER" }];

function page(rows: number, start: number, more: boolean, atLeast = false): Outcome<RunPage> {
  return {
    ok: true,
    data: {
      result: {
        columns: column,
        rows: Array.from({ length: rows }, (_, at) => [String(start + at)]),
        more,
        next: more ? `after-${start + rows}` : undefined,
        atLeast,
      },
      missing: ["m1"],
    },
  };
}

describe("a chart asks for rows, not pages", () => {
  it("follows the pages until there are no more and says nothing is left out", async () => {
    const ask = vi.fn(async (cursor?: string) => (cursor === undefined ? page(200, 0, true) : cursor === "after-200" ? page(200, 200, true) : page(50, 400, false)));

    const outcome = await collectPages(ask, 1000);

    expect(outcome.ok && outcome.data.table.rows).toHaveLength(450);
    expect(outcome.ok && outcome.data.incomplete).toBe(false);
    expect(outcome.ok && outcome.data.missing).toEqual(["m1"]);
    expect(ask.mock.calls.map((call) => call[0])).toEqual([undefined, "after-200", "after-400"]);
  });

  it("stops at the bound, never draws past it, and says it did not draw everything", async () => {
    const ask = vi.fn(async (cursor?: string) => page(200, cursor ? Number(cursor.slice(6)) : 0, true));

    const outcome = await collectPages(ask, 500);

    expect(outcome.ok && outcome.data.table.rows).toHaveLength(500);
    expect(outcome.ok && outcome.data.incomplete).toBe(true);
    expect(outcome.ok && incompleteNote(outcome.data, 500)).toBe("Drawn: the first 500 groups, and more exist. Add a condition to narrow it.");
  });

  it("is complete when the last page ends exactly at the bound", async () => {
    const outcome = await collectPages(async () => page(5, 0, false), 5);
    expect(outcome.ok && outcome.data.incomplete).toBe(false);
    expect(outcome.ok && incompleteNote(outcome.data)).toBeNull();
  });

  it("says so when the engine's own bound was reached, even with no page left", async () => {
    const outcome = await collectPages(async () => page(10, 0, false, true));

    expect(outcome.ok && outcome.data.incomplete).toBe(true);
    expect(outcome.ok && outcome.data.atLeast).toBe(true);
    expect(outcome.ok && incompleteNote(outcome.data)).toMatch(/more than a report can give at once/);
  });

  it("gives the server's failure and nothing drawn when a page is refused", async () => {
    const failure = { code: "VALIDATION_ERROR", message: "No." } as const;
    const outcome = await collectPages(async (cursor) => (cursor ? { ok: false, failure } : page(200, 0, true)), 1000);

    expect(outcome.ok).toBe(false);
  });
});
