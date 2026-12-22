// The kept browser script of the tab strip (Functional track SH7, ADR-0264). It drives the PRODUCTION BUILD of the web
// application in a real Chromium-based browser against a RUNNING backend, the way a person would, and checks what a jsdom
// test cannot: that the tabs of a template of several tabs are drawn under the grid, that the open tab is in the address
// (`?sheet=<key>`) so that a link opens it and the back button returns to the one before, that the keys of a tab list work
// in a real browser, that the strip is a list at the top on a phone, and that the print view offers the current tab and all.
// It is not part of CI (it needs the services, the backend, a build and a browser). See README.md.
//
// It prints one line per check ("ok" or "FAIL") and exits with 1 if any check failed. Nothing here is a name of a person or a
// product: the organization is the local one (tenant-a) and the person its seeded administrator.
import { existsSync } from "node:fs";
import { chromium } from "playwright-core";

const BASE = (process.env.BASE_URL ?? "http://tenant-a.localhost:3000").replace(/\/$/, "");
const EMAIL = process.env.ADMIN_EMAIL ?? "admin-a@example.test";
const PASSWORD = process.env.LOCAL_SEED_PASSWORD;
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

let failed = 0;
const check = (name, ok, detail = "") => {
  if (!ok) failed++;
  console.log(`${ok ? "ok  " : "FAIL"} ${name}${detail ? `  (${detail})` : ""}`);
};

async function ensureForgeryCookie(page) {
  const hasToken = await page.evaluate(() => document.cookie.includes("XSRF-TOKEN="));
  if (!hasToken) {
    await page.evaluate(() => fetch("/api/v1/auth/csrf"));
  }
}

async function api(page, method, path, body) {
  if (method !== "GET") {
    await ensureForgeryCookie(page);
  }
  return page.evaluate(
    async ([method, path, body]) => {
      const csrf = document.cookie.split("; ").find((c) => c.startsWith("XSRF-TOKEN="))?.slice("XSRF-TOKEN=".length) ?? "";
      const response = await fetch(path, {
        method,
        headers: { "Content-Type": "application/json", "X-XSRF-TOKEN": decodeURIComponent(csrf) },
        body: body === undefined ? undefined : typeof body === "string" ? body : JSON.stringify(body),
      });
      const text = await response.text();
      return { status: response.status, body: text ? JSON.parse(text) : null };
    },
    [method, path, body],
  );
}

/** One tab of the template: a column, and a row with its fixed text. */
const tab = (key, title, label, extra = {}) => ({
  key,
  title,
  dimension: 2,
  rowsMode: "FIXED",
  columns: [{ id: "c1", label, type: "text" }],
  headerRows: [{ id: "h1" }],
  rows: [{ id: "r1" }],
  cells: { "r1:c1": { value: `${title} text`, kind: "fixed" } },
  merges: [],
  ...extra,
});

/** Three tabs: the checks, the supplier data, and a tab that is information only. */
const THREE_TABS = {
  formatVersion: 2,
  sheets: [tab("main", "Checks", "Finding"), tab("t2", "Supplier data", "Quantity"), tab("t3", "Notes", "Remark", { fillable: false })],
};

const tabsOf = (page) => page.getByRole("tablist", { name: "Sheets of the template" }).getByRole("tab");
const selected = async (page) => {
  const all = await tabsOf(page).all();
  for (const one of all) if ((await one.getAttribute("aria-selected")) === "true") return (await one.innerText()).split("\n")[0].trim();
  return null;
};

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

  // ---- a template of three tabs ----
  const created = await api(page, "POST", "/api/v1/objects/InspectionTemplate/records", { fields: { name: `Browser tabs ${Date.now()}` } });
  check("a template is made", created.status === 201, `status ${created.status}`);
  const id = created.body?.data?.id;
  const started = await api(page, "POST", `/api/v1/sheets/InspectionTemplate/${id}/versions`, { dimension: 2 });
  check("the first version is started", started.status === 201, `status ${started.status}`);
  const saved = await api(page, "PUT", `/api/v1/sheets/InspectionTemplate/${id}/versions/1/grid?version=0`, JSON.stringify(THREE_TABS));
  check("a sheet of three tabs is saved", saved.status === 200, `status ${saved.status} ${JSON.stringify(saved.body?.error ?? "")}`.slice(0, 200));

  const open = async (extra = "") => {
    await page.goto(`${BASE}/apps/inspection/templates?open=${id}&tab=sheet${extra}`);
    await page.getByRole("button", { name: "Open version 1" }).click();
    await page.getByRole("grid").waitFor({ timeout: 20000 });
  };

  // 1. the strip is drawn under the grid, with the server's marks
  await open();
  check("the tabs are drawn as a tab list with one tab for each sheet", (await tabsOf(page).count()) === 3);
  check("the first tab is open when the address names none", (await selected(page)) === "Checks");
  check("the information tab carries its mark", (await page.getByTestId("sheet-tab-tag-t3").count()) === 1);
  const gridBox = await page.getByRole("grid").boundingBox();
  const stripBox = await page.getByTestId("sheet-tabstrip").boundingBox();
  check("the strip is under the grid", gridBox !== null && stripBox !== null && stripBox.y >= gridBox.y + gridBox.height - 2);

  // 2. choosing a tab writes it in the address and shows that tab
  await tabsOf(page).nth(1).click();
  await page.waitForFunction(() => location.search.includes("sheet=t2"));
  check("choosing a tab writes it in the address", page.url().includes("sheet=t2"), page.url());
  check("and the tab is open", (await selected(page)) === "Supplier data");
  check("and the grid shows that tab's column", (await page.getByRole("columnheader", { name: /Quantity/ }).count()) >= 1);

  // 3. Back returns to the tab before
  await page.goBack();
  await page.waitForFunction(() => !location.search.includes("sheet=t2"));
  check("Back returns to the tab before", (await selected(page)) === "Checks" && !page.url().includes("sheet=t2"), page.url());

  // 4. a link opens the tab it names, and a key the template does not have opens the first
  await open("&sheet=t3");
  check("a link with the tab in it opens that tab", (await selected(page)) === "Notes");
  await open("&sheet=nope");
  check("a link naming a tab the template does not have opens the first", (await selected(page)) === "Checks");

  // 5. the keys of a tab list, in a real browser
  await tabsOf(page).first().focus();
  await page.keyboard.press("ArrowRight");
  const focused = await page.evaluate(() => document.activeElement?.textContent ?? "");
  check("the right arrow moves the focus to the next tab and opens nothing", focused.includes("Supplier data") && (await selected(page)) === "Checks");
  await page.keyboard.press("End");
  check("End goes to the last tab", ((await page.evaluate(() => document.activeElement?.textContent ?? "")).includes("Notes")));
  await page.keyboard.press("Home");
  check("Home goes to the first tab", ((await page.evaluate(() => document.activeElement?.textContent ?? "")).includes("Checks")));
  await page.keyboard.press("ArrowRight");
  await page.keyboard.press("Enter");
  await page.waitForFunction(() => location.search.includes("sheet=t2"));
  check("Enter opens the tab that has the focus", (await selected(page)) === "Supplier data");

  // 6. the print view offers the current tab and all of them
  await page.getByTestId("sheet-view").click();
  const choice = page.getByRole("combobox", { name: "Sheets to print" });
  await choice.waitFor();
  check("the print view starts on the tab that is open", (await choice.inputValue()) === "t2");
  await choice.selectOption("all");
  check("and prints every tab, one after another", (await page.getByTestId("sheet-print-view").getByRole("table").count()) === 3);
  await page.keyboard.press("Escape");

  // 7. a phone: the tabs are a list at the top
  await page.setViewportSize({ width: 390, height: 800 });
  await open("&sheet=t2");
  const nav = page.getByRole("navigation", { name: "Sheets of the template" });
  check("on a phone the tabs are a list", (await nav.count()) === 1 && (await page.getByRole("tablist", { name: "Sheets of the template" }).count()) === 0);
  check("and the open tab is marked as the current one", (await nav.locator('[aria-current="true"]').innerText()).includes("Supplier data"));
  check("and the page does not scroll sideways", await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1));
} finally {
  await browser.close();
}

if (failed > 0) {
  console.log(`${failed} check${failed === 1 ? "" : "s"} failed`);
  process.exit(1);
}
console.log("all checks passed");
