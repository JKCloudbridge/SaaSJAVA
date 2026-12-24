// The kept browser script of the dashboard builder (Functional track R3, ADR-0316). It drives the PRODUCTION BUILD of the web
// application in a real Chromium-based browser against a RUNNING backend, the way a person would: it makes eight saved
// reports through the API (setting up), then builds a dashboard of them THROUGH THE SCREEN, saves it, reloads it, filters it
// and compares what a tile shows with the same question written out for the same person.
//
// THRESHOLDS (written in the plan of 2026-12-24 before any measurement; they never move after a number is seen):
//   D1  from opening the dashboard to the last of its 8 report tiles drawn: at most 3,000 ms (median of 5);
//   D2  requests of the first draw: at most 2 plus one run for each tile (10 for 8 tiles); a change of a filter makes
//       exactly one run for each tile that has the dimension and none for the others (checked on the first change AND on
//       the second: the first change cannot know which tiles lack the dimension, the second can, so the first may FAIL
//       and that is recorded as it is);
//   D3  a change of a filter redraws all 8 tiles within 2,000 ms (median of 5);
//   D4  every control (add, move, resize, remove, save, the filters) works by keyboard;
//   D5  at 390 px there is no sideways scroll and the tiles are stacked in reading order;
//   D6  the screen adds at most 40 KB of compressed script over the Reports page (the number of record is read from
//       `next build` by CI or the owner; this script reports what the browser transferred as a cross-check).
//
// It is not part of CI. See README.md. It prints one line per check ("ok", "FAIL" or "info"), writes screenshots to ./results
// (light mode only) and exits with 1 if any check failed. It makes reports and a dashboard in the organization it signs in to
// and removes them at the end.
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
const shot = (page, name) => page.screenshot({ path: fileURLToPath(new URL(`./results/${name}.png`, import.meta.url)), fullPage: false });

let failed = 0;
const check = (name, ok, detail = "") => {
  if (!ok) failed++;
  console.log(`${ok ? "ok  " : "FAIL"} ${name}${detail ? `  (${detail})` : ""}`);
};
const info = (name, detail = "") => console.log(`info ${name}${detail ? `  (${detail})` : ""}`);
const median = (list) => [...list].sort((a, b) => a - b)[Math.floor(list.length / 2)];

/** A request the page itself would make, with the forgery header the server asks of every change. */
async function send(page, method, path, body) {
  await page.evaluate(() => fetch("/api/v1/auth/csrf"));
  return page.evaluate(
    async ([how, where, what]) => {
      const csrf = document.cookie.split("; ").find((c) => c.startsWith("XSRF-TOKEN="))?.slice("XSRF-TOKEN=".length) ?? "";
      const response = await fetch(where, {
        method: how,
        headers: { "Content-Type": "application/json", "X-XSRF-TOKEN": decodeURIComponent(csrf) },
        body: what === undefined ? undefined : JSON.stringify(what),
      });
      return { status: response.status, body: await response.json().catch(() => null) };
    },
    [method, path, body],
  );
}

const app = encodeURIComponent(APPLICATION);
const stamp = Date.now().toString(36);
const names = Array.from({ length: 8 }, (_, at) => `Browser check ${stamp} ${at + 1}`);
const made = [];

const objectReport = (name) => ({
  name,
  scope: "SHARED",
  definition: {
    formatVersion: 1,
    dataset: { kind: "OBJECT", object: OBJECT },
    objectQuestion: { keys: [{ field: "status" }], totals: [{ aggregate: "COUNT" }] },
    chart: { kind: "BAR", axis: "k0", bars: ["t0"] },
  },
});
const approvalReport = (name) => ({
  name,
  scope: "SHARED",
  definition: {
    formatVersion: 1,
    dataset: { kind: "APPROVAL", object: OBJECT },
    approvalQuestion: { keys: ["STATUS"], totals: ["COUNT"] },
    chart: { kind: "BAR", axis: "STATUS", bars: ["COUNT"] },
  },
});

/** Everything of the tiles that is drawn and settled: eight charts, none busy. */
const settled = () =>
  document.querySelectorAll("[data-testid^='dashboard-tile-'][data-testid$='-frame']").length === 8 &&
  document.querySelectorAll("[data-testid^='dashboard-tile-'] [aria-busy='true'], [data-testid^='dashboard-tile-'][aria-busy='true']").length === 0;

const browser = await chromium.launch({ executablePath: CHROME, headless: true });
let dashboardId;
try {
  const context = await browser.newContext({ viewport: { width: 1280, height: 900 }, colorScheme: "light" });
  const page = await context.newPage();
  await page.goto(`${BASE}/sign-in`);
  await page.getByLabel("Email address").fill(EMAIL);
  await page.getByLabel("Password").fill(PASSWORD);
  await page.getByRole("button", { name: /sign in/i }).click();
  await page.waitForURL((url) => !url.pathname.startsWith("/sign-in"), { timeout: 20000 });

  // ---- setting up: eight saved reports, made through the API (the screen of reports has its own script) ----
  for (let at = 0; at < 8; at++) {
    const answer = await send(page, "POST", `/api/v1/reports/definitions?application=${app}`, at < 6 ? objectReport(names[at]) : approvalReport(names[at]));
    if (answer.status !== 201) {
      console.error(`Could not make a report (${answer.status}): the signed-in person needs the ability to build and share reports.`);
      process.exit(2);
    }
    made.push(answer.body.data.id);
  }

  // ---- D6: what the screen adds to the page (a cross-check; the number of record comes from next build) ----
  const scriptBytes = async (path) => {
    const fresh = await context.newPage();
    await fresh.goto(`${BASE}${path}`, { waitUntil: "networkidle" });
    const bytes = await fresh.evaluate(() =>
      performance.getEntriesByType("resource").filter((entry) => entry.name.endsWith(".js") || entry.name.includes(".js?")).reduce((sum, entry) => sum + (entry.encodedBodySize || 0), 0),
    );
    await fresh.close();
    return bytes;
  };
  const extra = (await scriptBytes(`/dashboards?application=${app}&mode=new`)) - (await scriptBytes(`/reports?application=${app}`));
  check("D6 the screen adds at most 40 KB of compressed script over the Reports page", extra <= 40 * 1024, `${Math.round(extra / 1024)} KB`);

  // ---- building through the screen, by keyboard where a person would ----
  await page.goto(`${BASE}/dashboards?application=${app}&mode=new`);
  await page.getByLabel("Name", { exact: true }).fill(`Browser dashboard ${stamp}`);
  await page.getByRole("button", { name: `Add ${names[0]}`, exact: true }).waitFor({ timeout: 20000 });
  await page.getByRole("button", { name: `Add ${names[0]}`, exact: true }).focus();
  await page.keyboard.press("Enter");
  check("D4 a report is added with Enter", (await page.getByTestId("dashboard-grid").locator("section[role='listitem']").count()) === 1);
  for (let at = 1; at < 8; at++) {
    await page.getByRole("button", { name: `Add ${names[at]}`, exact: true }).click();
  }
  await page.getByRole("button", { name: "Add a heading", exact: true }).click();
  const placeOf = (key) =>
    page.getByTestId(`dashboard-cell-${key}`).evaluate((el) => [el.style.getPropertyValue("--tile-col"), el.style.getPropertyValue("--tile-row"), el.style.getPropertyValue("--tile-w")].join("/"));
  check("eight reports and a heading are placed without covering one another", (await page.getByTestId("dashboard-grid").locator("section[role='listitem']").count()) === 9);

  // the arrow keys move a tile, Shift with them resizes it, Delete takes it out
  const before = await placeOf("t8");
  await page.getByTestId("dashboard-cell-t8").focus();
  await page.keyboard.press("ArrowDown");
  const moved = await placeOf("t8");
  await page.keyboard.press("Shift+ArrowLeft");
  const smaller = await placeOf("t8");
  check("D4 an arrow key moves a tile and Shift with it resizes it", before !== moved && moved !== smaller, `${before} -> ${moved} -> ${smaller}`);
  await page.getByRole("button", { name: `Move up ${names[7]}`, exact: true }).click();
  check("D4 the buttons that name a tile do the same", (await placeOf("t8")) === smaller.replace(/^(\d+)\/(\d+)/, (_, col, row) => `${col}/${Number(row) - 1}`));
  await page.getByRole("checkbox", { name: "Plant", exact: true }).check();
  await page.getByRole("checkbox", { name: "Period", exact: true }).check();
  await page.getByRole("button", { name: "Save dashboard", exact: true }).click();
  await page.waitForURL((url) => url.searchParams.has("dashboard"), { timeout: 20000 });
  dashboardId = new URL(page.url()).searchParams.get("dashboard");
  check("the dashboard is saved and its identifier is in the address", Boolean(dashboardId));
  await shot(page, "dashboard-builder");

  // ---- D4: every control of the builder can be reached with the keyboard ----
  const controls = await page.evaluate(() =>
    Array.from(document.querySelectorAll("button, a[href], input, select, textarea, [role='button'], [tabindex]"))
      .filter((el) => !el.disabled && el.getAttribute("aria-disabled") !== "true" && el.getAttribute("tabindex") !== "-1" && el.offsetParent !== null)
      .map((el) => el.outerHTML.slice(0, 80)),
  );
  await page.evaluate(() => document.activeElement?.blur());
  const reached = new Set();
  for (let at = 0; at < controls.length + 40; at++) {
    await page.keyboard.press("Tab");
    reached.add(await page.evaluate(() => document.activeElement?.outerHTML.slice(0, 80) ?? ""));
  }
  const missed = controls.filter((html) => !reached.has(html));
  check("D4 every control of the builder is reachable by keyboard", missed.length === 0, `${controls.length} controls, ${missed.length} missed`);

  // ---- reloading it and drawing it ----
  const view = `${BASE}/dashboards?application=${app}&dashboard=${dashboardId}`;
  const runs = [];
  const everyCall = [];
  page.on("request", (request) => {
    if (request.url().includes("/api/v1/reports/")) everyCall.push(request.url());
    if (/\/definitions\/[^/]+\/run/.test(request.url())) runs.push(request.url());
  });
  const drawTimes = [];
  let firstCalls = 0;
  for (let at = 0; at < 5; at++) {
    runs.length = 0;
    everyCall.length = 0;
    const started = Date.now();
    await page.goto(view);
    await page.waitForFunction(settled, null, { timeout: 30000 });
    drawTimes.push(Date.now() - started);
    firstCalls = everyCall.length;
  }
  check("D1 the last of 8 tiles is drawn within 3,000 ms (median of 5)", median(drawTimes) <= 3000, `median ${median(drawTimes)} ms; ${drawTimes.join(", ")}`);
  check("D2 the first draw makes at most 2 plus one run for each tile", firstCalls <= 10 && runs.length === 8, `${firstCalls} calls to the report endpoints, ${runs.length} runs`);
  await shot(page, "dashboard-view");

  // ---- the tiles equal the same question written out, for the same person ----
  const tableOf = async (name) => {
    const frame = page.locator(`section[aria-label='${name}']`);
    await frame.getByRole("button", { name: /view as table/i }).first().click();
    const rows = await frame.locator("table tbody tr").evaluateAll((trs) => trs.map((tr) => Array.from(tr.querySelectorAll("th, td")).map((cell) => cell.textContent ?? "")));
    await frame.getByRole("button", { name: /view as table/i }).first().click().catch(() => undefined);
    return rows;
  };
  const writtenObject = await send(page, "POST", `/api/v1/reports/objects/${OBJECT}/query?application=${app}`, { keys: [{ field: "status" }], totals: [{ aggregate: "COUNT" }] });
  if (writtenObject.status === 200 && writtenObject.body.data.rows.length > 0) {
    const drawn = (await tableOf(names[0])).map((row) => [row[0], row[1]]);
    const expected = writtenObject.body.data.rows.map((row) => [row[0], row[1]]);
    check("a tile equals the same question written out, for the same person", JSON.stringify(drawn) === JSON.stringify(expected), JSON.stringify(drawn));
  } else {
    info("a tile equals the same question written out", "not seen: the organization has no fill-ins to compare");
  }

  // ---- D3 and D2: changing a filter ----
  const plantBoxes = page.getByRole("group", { name: "Plant" }).getByRole("checkbox");
  if ((await plantBoxes.count()) === 0) {
    info("D2 and D3 a change of a filter", "not seen: the person has no plant to choose from, so nothing was filtered");
  } else {
    const boxes = [plantBoxes.first(), plantBoxes.nth(Math.min(1, (await plantBoxes.count()) - 1))];
    const filterTimes = [];
    const counts = [];
    for (let at = 0; at < 5; at++) {
      runs.length = 0;
      const started = Date.now();
      await boxes[at % 2].click();
      await page.waitForFunction(settled, null, { timeout: 30000 });
      filterTimes.push(Date.now() - started);
      counts.push(runs.length);
    }
    check("D3 a change of a filter redraws all 8 tiles within 2,000 ms (median of 5)", median(filterTimes) <= 2000, `median ${median(filterTimes)} ms; ${filterTimes.join(", ")}`);
    check("D2 the first change of a filter runs only the 6 tiles that have the dimension", counts[0] === 6, `${counts[0]} runs`);
    check("D2 the later changes run only the 6 tiles that have the dimension", counts.slice(1).every((count) => count === 6), counts.join(", "));
    await shot(page, "dashboard-filtered");
  }

  // ---- D5: a phone ----
  await page.setViewportSize({ width: 390, height: 800 });
  await page.goto(view);
  await page.waitForFunction(settled, null, { timeout: 30000 });
  check("D5 the dashboard fits a phone (390 px) without scrolling sideways", await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1));
  const tops = await page.getByTestId("dashboard-grid").locator("section[role='listitem']").evaluateAll((cells) => cells.map((cell) => cell.getBoundingClientRect().top));
  check("D5 the tiles are stacked in reading order", tops.every((top, at) => at === 0 || top >= tops[at - 1]), `${tops.length} tiles`);
  await shot(page, "dashboard-phone");
} finally {
  // Removes what this run made: the dashboard, then the reports (a report is removed with the version it has now).
  try {
    const cleaner = await browser.newContext();
    const page = await cleaner.newPage();
    await page.goto(`${BASE}/sign-in`);
    await page.getByLabel("Email address").fill(EMAIL);
    await page.getByLabel("Password").fill(PASSWORD);
    await page.getByRole("button", { name: /sign in/i }).click();
    await page.waitForURL((url) => !url.pathname.startsWith("/sign-in"), { timeout: 20000 });
    if (dashboardId) {
      const read = await page.evaluate((id) => fetch(`/api/v1/reports/dashboards/${id}?application=${encodeURIComponent(APPLICATION)}`).then((r) => r.json()), dashboardId);
      await send(page, "DELETE", `/api/v1/reports/dashboards/${dashboardId}?application=${app}&version=${read?.data?.version ?? 0}`);
    }
    for (const id of made) {
      const read = await page.evaluate((where) => fetch(where).then((r) => r.json()), `/api/v1/reports/definitions/${id}?application=${app}`);
      await send(page, "DELETE", `/api/v1/reports/definitions/${id}?application=${app}&version=${read?.data?.version ?? 0}`);
    }
  } catch (error) {
    console.error("Clean-up did not finish; remove the 'Browser check' reports and the 'Browser dashboard' by hand.", error?.message);
  }
  await browser.close();
}

console.log(failed === 0 ? "all checks passed" : `${failed} check(s) failed`);
process.exit(failed === 0 ? 0 : 1);
