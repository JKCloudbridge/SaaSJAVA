import { readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { DRAWN_KINDS } from "./kinds";

/**
 * The registry of chart kinds has two sides: the server's list of keys and what each needs, and the browser's drawing of
 * each (R2, ADR-0314). This fails until both list the same kinds, the way `fieldValue.test.ts` fails until a field type is
 * registered. The server's list is read from its source, so adding a kind to one side only is a failing test.
 */
describe("the registry of chart kinds", () => {
  it("lists in the browser exactly the kinds the server lists", () => {
    const source = readFileSync(
      path.resolve(
        __dirname,
        "../../../../platform-app/src/main/java/app/platform/inspection/internal/ReportChartKinds.java",
      ),
      "utf8",
    );
    const server = [...source.matchAll(/new Kind\("([A-Z_]+)"/g)].map((match) => match[1]);

    expect(server.length).toBeGreaterThan(0);
    expect([...DRAWN_KINDS]).toEqual(server);
  });

  it("places every kind of the server under a section the server lists, and lists the owner's sections in order", () => {
    const source = readFileSync(
      path.resolve(
        __dirname,
        "../../../../platform-app/src/main/java/app/platform/inspection/internal/ReportChartKinds.java",
      ),
      "utf8",
    );
    const families = [...source.matchAll(/new Family\("([A-Z_]+)"/g)].map((match) => match[1]);
    const placed = [...source.matchAll(/new Kind\("([A-Z_]+)"[\s\S]*?"([A-Z_]+)"\)/g)].map((match) => match[2]);

    expect(families).toEqual(["BAR", "MAPS", "LINE", "COMBO", "PIE", "OTHER"]);
    expect(placed).toHaveLength(DRAWN_KINDS.length);
    for (const family of placed) {
      expect(families).toContain(family);
    }
  });
});
