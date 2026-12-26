// The kept browser script of the three shipped dashboards, the Home placement and the system tables in the report builder
// (Functional track R4, ADR-0318). It drives the PRODUCTION BUILD of the web application in a real Chromium-based browser against
// a RUNNING backend, as the seeded administrator, the way a person would:
//   S1  each shipped dashboard (Plant comparison, Plant board in management-core; Quality overview in inspection) opens, draws
//       at least one tile, ends with no tile busy within 10 s, shows no Edit and no Remove and does offer "Make a copy";
//   S2  at 390 px none of them scrolls sideways;
//   S3  "Use as the Home page" makes the application's Home draw that dashboard, and "Back to the usual Home page" brings the
//       old page back (the choice is always put back at the end);
//   S4  the report builder offers "A table the platform works out", lists the tables in words, draws the chosen table's chart,
//       saves it, and the saved report opens again.
// It writes light-mode pictures to ./results, prints one line per check ("ok", "FAIL" or "info") and exits 1 if any failed.
// Not part of CI. It makes one report and removes it, and puts the Home choice back as it found it. See README.md.
import { existsSync, mkdirSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { chromium } from "playwright-core";

const BASE = (process.env.BASE_URL ?? "http://tenant-a.localhost:3000").replace(/\/$/, "");
const EMAIL = process.env.ADMIN_EMAIL ?? "admin-a@example.test";
const PASSWORD = process.env.LOCAL_SEED_PASSWORD;
const CORE = process.env.CORE_APPLICATION ?? "management-core";
const QUALITY = process.env.QUALITY_APPLICATION ?? "inspection";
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
  page.screenshot({ path: fileURLToPath(new URL(`./results/${name}.png`, import.meta.url)), fullPage: true });

let failed = 0;
const check = (name, ok, detail = "") => {
  if (!ok) failed++;
  console.log(`${ok ? "ok  " : "FAIL"} ${name}${detail ? `  (${detail})` : ""}`);
};
const info = (name, detail = "") => console.log(`info ${name}${detail ? `  (${detail})` : ""}`);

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
const get = (page, path) => page.evaluate((where) => fetch(where).then((r) => r.json()), path);

const stamp = Date.now().toString(36);
const browser = await chromium.launch({ executablePath: CHROME, headless: true });
let page;
let homeBefore; // { application, dashboardId, version } to put back
let madeReport;
try {
  const context = await browser.newContext({ viewport: { width: 1280, height: 900 }, colorScheme: "light" });
  page = await context.newPage();
  await page.goto(`${BASE}/sign-in`);
  await page.getByLabel("Email address").fill(EMAIL);
  await page.getByLabel("Password").fill(PASSWORD);
  await page.getByRole("button", { name: /sign in/i }).click();
  await page.waitForURL((url) => !url.pathname.startsWith("/sign-in"), { timeout: 20000 });

  const shippedOf = async (application) => {
    const list = await get(page, `/api/v1/reports/dashboards?application=${encodeURIComponent(application)}`);
    return (list.data ?? []).filter((one) => one.shipped);
  };
  const core = await shippedOf(CORE);
  const quality = await shippedOf(QUALITY);
  const wanted = [
    ...core.map((one) => ({ application: CORE, ...one })),
    ...quality.map((one) => ({ application: QUALITY, ...one })),
  ];
  check("S0 the shipped dashboards are offered (two in management-core, one in inspection)", core.length >= 2 && quality.length >= 1, `${core.length} + ${quality.length}`);

  // ---- S1 and S2: each one opens and draws ----
  for (const one of wanted) {
    const address = `${BASE}/dashboards?application=${encodeURIComponent(one.application)}&dashboard=${one.id}`;
    const started = Date.now();
    await page.goto(address);
    await page.getByTestId("dashboard").waitFor({ timeout: 20000 });
    let settled = false;
    try {
      await page.waitForFunction(() => document.querySelectorAll("[aria-busy='true']").length === 0, null, { timeout: 10000 });
      settled = true;
    } catch {
      settled = false;
    }
    const tiles = await page.locator("[data-testid^='dashboard-tile-']").count();
    check(`S1 ${one.name}: draws tiles and none stays busy`, tiles > 0 && settled, `${tiles} tile elements, ${Date.now() - started} ms`);
    check(`S1 ${one.name}: no Edit and no Remove, but Make a copy`,
      (await page.getByRole("button", { name: /^(Edit|Remove)$/ }).count()) === 0 && (await page.getByRole("button", { name: "Make a copy" }).count()) === 1);
    await shot(page, `shipped-${one.application}-${one.name.replace(/\W+/g, "-").toLowerCase()}`);
    await page.setViewportSize({ width: 390, height: 800 });
    await page.goto(address);
    await page.getByTestId("dashboard").waitFor({ timeout: 20000 });
    const wide = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth + 1);
    check(`S2 ${one.name}: no sideways scroll at 390 px`, !wide);
    await page.setViewportSize({ width: 1280, height: 900 });
  }

  // ---- S3: the Home page as a dashboard ----
  const candidate = core.find((one) => /comparison/i.test(one.name)) ?? core[0];
  if (candidate) {
    const home = await get(page, `/api/v1/reports/dashboards/home?application=${encodeURIComponent(CORE)}`);
    homeBefore = { application: CORE, dashboardId: home.data?.chosen ? home.data.dashboardId : undefined, version: home.data?.version };
    await page.goto(`${BASE}/dashboards?application=${encodeURIComponent(CORE)}&dashboard=${candidate.id}`);
    await page.getByTestId("dashboard").waitFor({ timeout: 20000 });
    const offered = await page.getByRole("button", { name: "Use as the Home page" }).count();
    check("S3 the administrator is offered \"Use as the Home page\"", offered === 1 || homeBefore.dashboardId === candidate.id);
    if (offered === 1) {
      await page.getByRole("button", { name: "Use as the Home page" }).click();
      await page.getByRole("button", { name: "Back to the usual Home page" }).waitFor({ timeout: 10000 });
    }
    await page.goto(`${BASE}/apps/${encodeURIComponent(CORE)}/s-home`);
    const drawn = await page.getByTestId("home-dashboard").waitFor({ timeout: 20000 }).then(() => true, () => false);
    check("S3 the application's Home draws the chosen dashboard", drawn);
    await shot(page, "shipped-home-as-dashboard");
    await page.goto(`${BASE}/dashboards?application=${encodeURIComponent(CORE)}&dashboard=${candidate.id}`);
    await page.getByTestId("dashboard").waitFor({ timeout: 20000 });
    await page.getByRole("button", { name: "Back to the usual Home page" }).click();
    await page.getByRole("button", { name: "Use as the Home page" }).waitFor({ timeout: 20000 });
    await page.goto(`${BASE}/apps/${encodeURIComponent(CORE)}/s-home`);
    await page.waitForLoadState("networkidle");
    const after = await get(page, `/api/v1/reports/dashboards/home?application=${encodeURIComponent(CORE)}`);
    check("S3 going back leaves no choice and the usual Home (the shipped default dashboard) is drawn",
      after.data?.chosen === false && (await page.getByTestId("home-dashboard").count()) === 1);
    await shot(page, "shipped-home-usual");
  }

  // ---- S4: a system table in the report builder ----
  await page.goto(`${BASE}/reports?application=${encodeURIComponent(CORE)}`);
  await page.getByLabel("Built on").waitFor({ timeout: 20000 });
  const hasChoice = await page.getByRole("option", { name: "A table the platform works out" }).waitFor({ state: "attached", timeout: 20000 }).then(() => true, () => false);
  check("S4 the builder offers \"A table the platform works out\"", hasChoice);
  if (hasChoice) {
    await page.getByLabel("Built on").selectOption("SYSTEM");
    await page.getByLabel("Tables of").selectOption("MANAGEMENT");
    await page.getByTestId("system-tables").waitFor({ timeout: 10000 });
    const tables = await page.getByTestId("system-tables").getByRole("button").allTextContents();
    check("S4 the tables are listed in words", tables.includes("Plants sent") && tables.every((word) => !/_/.test(word)), `${tables.length} tables`);
    await page.getByTestId("system-tables").getByRole("button", { name: "Scores by plant" }).click();
    const plotted = await page.getByTestId("report-plot").waitFor({ timeout: 20000 }).then(() => true, () => false);
    check("S4 choosing a table draws its chart", plotted);
    await page.getByLabel("Name", { exact: true }).fill(`Browser table ${stamp}`);
    await shot(page, "shipped-builder-system-table");
    await page.getByRole("button", { name: /Save report/ }).click();
    await page.getByText("Saved.").waitFor({ timeout: 10000 });
    const list = await get(page, `/api/v1/reports/definitions?application=${encodeURIComponent(CORE)}`);
    madeReport = (list.data ?? []).find((one) => one.name === `Browser table ${stamp}`);
    check("S4 the saved report is a system-table report", madeReport?.definition?.dataset?.kind === "SYSTEM" && madeReport?.status === "OK");
  }
} catch (error) {
  failed++;
  console.log(`FAIL the run stopped: ${String(error?.message).split("\n")[0]}`);
  if (page) {
    console.log(`     at ${page.url()}`);
    console.log("     buttons:", JSON.stringify((await page.getByRole("button").allTextContents()).filter(Boolean).slice(0, 14)));
    console.log("     alerts:", JSON.stringify((await page.getByRole("alert").allTextContents()).filter(Boolean)));
    await shot(page, "shipped-failure").catch(() => undefined);
  }
} finally {
  // Puts back what this run changed.
  try {
    if (page) {
      if (homeBefore) {
        const now = await get(page, `/api/v1/reports/dashboards/home?application=${encodeURIComponent(homeBefore.application)}`);
        if (now.data?.chosen && now.data.dashboardId !== homeBefore.dashboardId) {
          await send(page, "PUT", `/api/v1/reports/dashboards/home?application=${encodeURIComponent(homeBefore.application)}`,
            homeBefore.dashboardId ? { dashboardId: homeBefore.dashboardId, version: now.data.version } : { version: now.data.version });
        }
      }
      if (madeReport) {
        await send(page, "DELETE", `/api/v1/reports/definitions/${madeReport.id}?application=${encodeURIComponent(CORE)}&version=${madeReport.version ?? 0}`);
      }
    }
  } catch (error) {
    console.error("Clean-up did not finish; look at the Home choice of management-core and remove 'Browser table' reports by hand.", error?.message);
  }
  await browser.close();
}

console.log(failed === 0 ? "all checks passed" : `${failed} check(s) failed`);
process.exit(failed === 0 ? 0 : 1);
