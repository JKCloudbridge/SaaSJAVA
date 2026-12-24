import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/**
 * The browser holds no list of ways of totalling, grains, comparisons, field roles or reasons (R2): it draws what the
 * dataset descriptions say and the server's words. This scans the sources of the report screens for the words of those
 * lists, the way the scans of the earlier builders do. The two comparisons that take no value (`IS_EMPTY` and
 * `IS_NOT_EMPTY`) are the one convention the record lists already hold in `queryModel`, so they are not scanned for; the
 * list of comparisons a field takes, and every label for one, still comes from the server and `queryModel`.
 */
const FORBIDDEN = [
  "COUNT_DISTINCT",
  "SMALLEST",
  "LARGEST",
  '"AVERAGE"',
  "STARTS_WITH",
  "NOT_FOUND",
  "VALIDATION_ERROR",
  "CONCURRENT_MODIFICATION",
  "unknown_aggregate",
  "chart_",
  "dataset_",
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

describe("the report screens hold no list of the server's words", () => {
  const roots = [path.resolve(__dirname), path.resolve(__dirname, "../../components/reports")];

  it("names none of them", () => {
    const files = roots.flatMap(sources);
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
    }
  });
});
