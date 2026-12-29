import { readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

const src = path.resolve(__dirname, "..", "..");

/** The sources of the page service screen and its model. */
const FILES = [
  "components/setup/PageServicePanel.tsx",
  "components/setup/PageServiceForm.tsx",
  "lib/pageService/model.ts",
];

/**
 * The browser holds no list of why a call fails, no limit and no header of the signed message (CP1, ADR-0323): the
 * sentences, the bounds and the custom pages all come from the API, so a thing the server adds is on the screen the day
 * it ships. A test names them only with made-up ones.
 */
describe("the page service screen", () => {
  const own = FILES.map((file) => ({ file, text: readFileSync(path.join(src, file), "utf8") }));

  it("reads the screen that exists (the scan is not looking at nothing)", () => {
    expect(own.every((one) => one.text.length > 300)).toBe(true);
  });

  it("names no reason of a failed call and no outcome", () => {
    for (const { file, text } of own) {
      expect(text, file).not.toMatch(
        /not_switched_on|page_not_allowed|request_too_large|timed_out|service_failed|service_busy|answer_not_json|redirect_refused|response_too_large|kill_switch|secret_unavailable/,
      );
      expect(text, file).not.toMatch(/["'`](unknown|not_done)["'`]/);
    }
  });

  it("holds no limit and no header of the signed message and no state but the two the buttons need", () => {
    for (const { file, text } of own) {
      expect(text, file).not.toMatch(/Platform-(Signature|Timestamp|Call-Id)/);
      expect(text, file).not.toMatch(/\b(65536|262144|10_000|2048)\b/);
      expect(text, file).not.toMatch(/["'`](ACTIVE|CLOSED|OPEN|HALF_OPEN|ALL|LISTED)["'`]/);
    }
  });
});
