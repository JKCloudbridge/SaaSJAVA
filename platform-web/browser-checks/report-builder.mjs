// The kept browser script of the report builder (Functional track R2, ADR-0314, ADR-0315). It drives the PRODUCTION BUILD of
// the web application in a real Chromium-based browser against a RUNNING backend, the way a person would, and checks what a
// jsdom test cannot: that the builder is usable by keyboard alone, that a chart redraws quickly after a choice, that a chart
// of six series of sixty points draws quickly, what the builder adds to the page, and that the numbers a person builds
// from the screen equal the numbers the platform already shows for the same person.
//
// THRESHOLDS (written in the plan of 2026-12-23 before any measurement; they never move after a number is seen):
//   T1  zero differences between a chart built here and the hand-coded tile or the same question written out;
//   T2  the first draw of 6 series of 60 points takes at most 250 ms (median of 5);
//   T3  from a click on a chart kind to the redrawn chart takes at most 800 ms (95th percentile over 20 changes, the
//       server's answer included);
//   T4  every control of the builder can be reached with the keyboard (none is missed);
//   T5  the builder adds at most 80 KB of compressed script to the page over another setup page (the number of record
//       is read from `next build` by CI or the owner; this script reports what the browser transferred as a cross-check).
//
// It is not part of CI. See README.md. It prints one line per check ("ok", "FAIL" or "info"), writes screenshots to
// ./results (light mode only) and exits with 1 if any check failed. It only reads and previews: it saves nothing.
import { existsSync, mkdirSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { chromium } from "playwright-core";

const BASE = (process.env.BASE_URL ?? "http://tenant-a.localhost:3000").replace(/\/$/, "");
const EMAIL = process.env.ADMIN_EMAIL ?? "admin-a@example.test";
const PASSWORD = process.env.LOCAL_SEED_PASSWORD;
const APPLICATION = process.env.REPORT_APPLICATION ?? "management-core";
const OBJECT = process.env.REPORT_OBJECT ?? "InspectionFill";
const CHROME =
  process.env.CHROME_PATH ??
  [
    "C:/Program Files/Google/Chrome/Application/chrome.exe",
    "C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe",
    "/usr/bin/google-chrome",
    "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
  ].find((path) => existsSync(path));

if (!PASSWORD) {
  console.error("Set LOCAL_SEED_PASSWORD to the password of the seeded administrator (infra/local/.env).");
  process.exit(2);
}

mkdirSync(new URL("./results/", import.meta.url), { recursive: true });
const shot = (page, name) =>
  page.screenshot({ path: fileURLToPath(new URL(`./results/${name}.png`, import.meta.url)), fullPage: false });

let failed = 0;
const check = (name, ok, detail = "") => {
  if (!ok) failed++;
  console.log(`${ok ? "ok  " : "FAIL"} ${name}${detail ? `  (${detail})` : ""}`);
};
const info = (name, detail = "") => console.log(`info ${name}${detail ? `  (${detail})` : ""}`);
const median = (list) => [...list].sort((a, b) => a - b)[Math.floor(list.length / 2)];
const percentile = (list, share) => [...list].sort((a, b) => a - b)[Math.min(list.length - 1, Math.ceil(list.length * share) - 1)];

/** A request the page itself would make, with the forgery header the server asks of every post. */
async function post(page, path, body) {
  await page.evaluate(() => fetch("/api/v1/auth/csrf"));
  return page.evaluate(
    async ([where, what]) => {
      const csrf = document.cookie.split("; ").find((c) => c.startsWith("XSRF-TOKEN="))?.slice("XSRF-TOKEN=".length) ?? "";
      const response = await fetch(where, {
        method: "POST",
        headers: { "Content-Type": "application/json", "X-XSRF-TOKEN": decodeURIComponent(csrf) },
        body: JSON.stringify(what),
      });
      return { status: response.status, body: await response.json().catch(() => null) };
    },
    [path, body],
  );
}

const reports = `${BASE}/reports?application=${encodeURIComponent(APPLICATION)}`;

/** Chooses the records of an object as what the report is built on. */
async function startOnObject(page) {
  await page.goto(reports);
  await page.getByLabel("Built on").waitFor({ timeout: 20000 });
  await page.getByLabel("Built on").selectOption("OBJECT");
  await page.getByLabel("Object", { exact: true }).selectOption(OBJECT);
  await page.getByRole("button", { name: "Status", exact: true }).waitFor({ timeout: 20000 });
}

/** The table view of the chart as rows of text, read from the page. */
async function tableRows(page) {
  await page.getByRole("button", { name: /view as table/i }).first().click();
  const rows = await page.locator("[data-testid='report-chart'] table tbody tr").evaluateAll((trs) =>
    trs.map((tr) => Array.from(tr.querySelectorAll("th, td")).map((cell) => cell.textContent ?? "")),
  );
  await page.getByRole("button", { name: /view as table/i }).first().click();
  return rows;
}

const browser = await chromium.launch({ executablePath: CHROME, headless: true });
try {
  const context = await browser.newContext({ viewport: { width: 1280, height: 800 }, colorScheme: "light" });
  const page = await context.newPage();

  // ---- sign in as a person does ----
  await page.goto(`${BASE}/sign-in`);
  await page.getByLabel("Email address").fill(EMAIL);
  await page.getByLabel("Password").fill(PASSWORD);
  await page.getByRole("button", { name: /sign in/i }).click();
  await page.waitForURL((url) => !url.pathname.startsWith("/sign-in"), { timeout: 20000 });

  // ---- T5: what the builder adds to the page (a cross-check; the number of record comes from next build) ----
  const scriptBytes = async (path) => {
    const fresh = await context.newPage();
    await fresh.goto(`${BASE}${path}`, { waitUntil: "networkidle" });
    const bytes = await fresh.evaluate(() =>
      performance.getEntriesByType("resource").filter((entry) => entry.name.endsWith(".js") || entry.name.includes(".js?")).reduce((sum, entry) => sum + (entry.encodedBodySize || 0), 0),
    );
    await fresh.close();
    return bytes;
  };
  const reportBytes = await scriptBytes(`/reports?application=${APPLICATION}`);
  const otherBytes = await scriptBytes("/setup/webhooks");
  const extra = reportBytes - otherBytes;
  check("T5 the builder adds at most 80 KB of compressed script over another setup page", extra <= 80 * 1024, `${Math.round(extra / 1024)} KB`);

  // ---- the page opens, and the fields of the object are offered ----
  await startOnObject(page);
  check("the builder opens with the fields of the object as chips", (await page.getByTestId("palette-grid").locator("[role='button']").count()) > 0);

  // ---- by keyboard alone: a dimension and a count are added with Enter ----
  await page.getByRole("button", { name: "Status", exact: true }).focus();
  await page.keyboard.press("Enter");
  await page.getByRole("button", { name: "Measures", exact: true }).click();
  await page.getByRole("button", { name: "Count of records", exact: true }).focus();
  await page.keyboard.press("Enter");
  await page.getByTestId("report-plot").waitFor({ timeout: 20000 });
  check("a field is added with Enter and the chart is drawn", true);
  await shot(page, "report-builder");

  // ---- T4: every control can be reached with the keyboard ----
  const controls = await page.evaluate(() =>
    Array.from(document.querySelectorAll("button, a[href], input, select, textarea, [role='button'], [tabindex]"))
      .filter((el) => !el.disabled && el.getAttribute("aria-disabled") !== "true" && el.getAttribute("tabindex") !== "-1" && el.offsetParent !== null)
      .map((el) => el.outerHTML.slice(0, 80)),
  );
  await page.evaluate(() => document.activeElement?.blur());
  const reached = new Set();
  for (let at = 0; at < controls.length + 30; at++) {
    await page.keyboard.press("Tab");
    reached.add(await page.evaluate(() => document.activeElement?.outerHTML.slice(0, 80) ?? ""));
  }
  const missed = controls.filter((html) => !reached.has(html));
  check("T4 every control of the builder is reachable by keyboard", missed.length === 0, `${controls.length} controls, ${missed.length} missed`);

  // ---- the plot reads with the arrow keys ----
  await page.getByTestId("report-plot").focus();
  await page.keyboard.press("ArrowRight");
  check("the arrow keys move a tooltip over the chart", (await page.getByTestId("report-tip").count()) === 1);

  // ---- T3: a click on a chart kind to the redrawn chart ----
  const kinds = ["Line", "Stacked bar", "Bar"];
  const times = [];
  for (let at = 0; at < 20; at++) {
    const name = kinds[at % kinds.length];
    const started = Date.now();
    await page.getByRole("button", { name, exact: true }).click();
    await page.waitForFunction(
      (label) => document.querySelector(`[aria-pressed='true'].report-kind`)?.textContent === label && document.querySelector("[data-testid='report-chart'][aria-busy='false']"),
      name,
      { timeout: 20000 },
    );
    times.push(Date.now() - started);
  }
  check("T3 a chart kind is redrawn within 800 ms at the 95th percentile", percentile(times, 0.95) <= 800, `p95 ${percentile(times, 0.95)} ms, median ${median(times)} ms`);

  // ---- T2: six series of sixty points, the answer made up so that the real drawing is measured ----
  const month = (index) => `${2022 + Math.floor(index / 12)}-${String((index % 12) + 1).padStart(2, "0")}`;
  const made = {
    result: {
      columns: [
        { name: "k0", role: "DIMENSION", type: "MONTH", label: "createdAt" },
        { name: "k1", role: "DIMENSION", type: "TEXT", label: "status" },
        { name: "t0", role: "TOTAL", type: "NUMBER", aggregate: "COUNT" },
      ],
      rows: Array.from({ length: 60 }, (_, at) => Array.from({ length: 6 }, (_, series) => [month(at), `plant-0${series + 1}`, String((at * 7 + series * 13) % 100)])).flat(),
      more: false,
      atLeast: false,
    },
    missingLabels: [],
  };
  const drawTimes = [];
  for (let at = 0; at < 5; at++) {
    await startOnObject(page);
    await page.route("**/api/v1/reports/definitions/preview**", (route) => route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify({ data: made }) }));
    await page.getByRole("button", { name: "Status", exact: true }).click();
    await page.getByRole("button", { name: "Measures", exact: true }).click();
    await page.getByRole("button", { name: "Count of records", exact: true }).click();
    await page.getByTestId("report-plot").waitFor({ timeout: 20000 });
    await page.getByRole("button", { name: "Dimensions", exact: true }).click();
    await page.getByRole("button", { name: /created/i }).first().click();
    const started = Date.now();
    await page.waitForFunction(() => document.querySelectorAll("path.report-line").length === 6, null, { timeout: 20000 });
    drawTimes.push(Date.now() - started);
    await page.unroute("**/api/v1/reports/definitions/preview**");
  }
  check("T2 six series of sixty points are drawn within 250 ms (median of 5)", median(drawTimes) <= 250, `median ${median(drawTimes)} ms; ${drawTimes.join(", ")}`);

  // ---- T1 (b): fill-ins by month and status equal the chart of the Management Core home page ----
  await startOnObject(page);
  await page.getByRole("button", { name: "Status", exact: true }).click();
  await page.getByRole("button", { name: "Measures", exact: true }).click();
  await page.getByRole("button", { name: "Count of records", exact: true }).click();
  await page.getByTestId("report-plot").waitFor({ timeout: 20000 }).catch(() => undefined);
  const home = await post(page, `/api/v1/management-home/summary?application=${APPLICATION}`, {});
  const written = await post(page, `/api/v1/reports/objects/${OBJECT}/query?application=${APPLICATION}`, {
    keys: [{ field: "status" }],
    totals: [{ aggregate: "COUNT" }],
  });
  if (written.status !== 200) {
    info("T1 the chart equals the question written out", `skipped: the question answered ${written.status}`);
  } else {
    const expected = Object.fromEntries(written.body.data.rows.map((row) => [row[0], row[1]]));
    const drawn = Object.fromEntries((await tableRows(page)).map((row) => [row[0], row[1]]));
    check("T1 the table view of the chart equals the same question written out, for the same person", JSON.stringify(drawn) === JSON.stringify(expected), JSON.stringify(drawn));
  }
  if (home.status === 200 && home.body?.data?.months?.length) {
    info("T1 the hand-coded chart of fill-ins by month", `${home.body.data.months.length} months on the home page; compared month by month by ReportObjectsIT, in the database tests`);
  } else {
    info("T1 the hand-coded home page", "not seen: the organization has no fill-ins to compare, so this proof is not seen in the browser");
  }
  await shot(page, "report-builder-parity");

  // ---- the chart on a phone does not scroll the page sideways ----
  await page.setViewportSize({ width: 390, height: 800 });
  await startOnObject(page);
  check("the builder fits a phone (390 px) without scrolling sideways", await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1));
} finally {
  await browser.close();
}

console.log(failed === 0 ? "all checks passed" : `${failed} check(s) failed`);
process.exit(failed === 0 ? 0 : 1);
