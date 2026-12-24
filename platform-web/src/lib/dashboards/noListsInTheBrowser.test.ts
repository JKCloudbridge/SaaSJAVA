import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/**
 * The browser holds no list of tile kinds, filter dimensions or reasons (R3): which filters a dashboard may offer, their
 * values and every refusal come from the server. The few words of the closed shape of a saved dashboard that a screen has
 * to write live in `shape.ts` and nowhere else; this scans every other source of the dashboard screens for them, the way
 * the scans of the earlier builders do.
 */
const FORBIDDEN = [
  '"REPORT"',
  '"TEXT"',
  '"HEADING"',
  '"NOTE"',
  '"CHOICE"',
  '"MONTH_RANGE"',
  '"UNAVAILABLE"',
  '"PLANT"',
  '"PERIOD"',
  "NOT_FOUND",
  "VALIDATION_ERROR",
  "CONCURRENT_MODIFICATION",
  "dash_",
  "narrow_",
];

function sources(directory: string): string[] {
  return readdirSync(directory, { withFileTypes: true }).flatMap((entry) => {
    const full = path.join(directory, entry.name);
    if (entry.isDirectory()) {
      return sources(full);
    }
    return /\.(ts|tsx)$/.test(entry.name) && !/\.test\./.test(entry.name) ? [full] : [];
  });
}

describe("the dashboard screens hold no list of the server's words", () => {
  const roots = [path.resolve(__dirname), path.resolve(__dirname, "../../components/dashboards")];

  it("names none of them outside shape.ts", () => {
    const files = roots.flatMap(sources).filter((file) => path.basename(file) !== "shape.ts");
    expect(files.length).toBeGreaterThan(8);
    for (const file of files) {
      const text = readFileSync(file, "utf8");
      for (const word of FORBIDDEN) {
        expect(text, `${path.basename(file)} must not hold ${word}`).not.toContain(word);
      }
    }
  });

  it("writes no colour and no pixel size of its own", () => {
    for (const file of roots.flatMap(sources)) {
      const text = readFileSync(file, "utf8");
      expect(text, path.basename(file)).not.toMatch(/#[0-9a-fA-F]{3,8}\b/);
      expect(text, path.basename(file)).not.toMatch(/\brgba?\(/);
      expect(text, path.basename(file)).not.toMatch(/\b[0-9]+px\b/);
    }
  });

  it("filters no number: nothing of a table's rows is read outside the chart", () => {
    for (const file of roots.flatMap(sources)) {
      const text = readFileSync(file, "utf8");
      expect(text, path.basename(file)).not.toMatch(/\.rows\.(filter|map|reduce)/);
    }
  });
});
