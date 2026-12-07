// The kept browser script of the consent flow of user applications (Sprint 31A, ADR-0300, ADR-0303). It drives the web
// application in a real Chromium-based browser against a RUNNING backend with applications for people switched on
// (PLATFORM_USER_APPS_ENABLED=true) and proves what no test of the server can: WHICH COOKIES ARRIVE when a navigation
// starts on another site, and that no cookie was weakened to make the flow work.
//
// The two real hosts are two different SITES: the platform at http://tenant-a.localhost:3000 and a small "application" this
// script starts at http://127.0.0.1:4000 (the loopback address is the one http address a native application may register,
// and 127.0.0.1 and localhost are different sites for a browser). It checks, in this order:
//   1. the first request of the flow (from the application's page to the authorization address) carries NO cookie of the
//      platform, because the browser does not send SameSite=Strict cookies on a navigation that starts on another site;
//   2. the authorization address answers a redirect to the consent page with a one-time request identifier, and the consent
//      page, which is on the platform's own site, makes its calls with the person's cookies (the session reaches the API);
//   3. what the page shows comes from the server (the application's name and the host it will send the person back to);
//   4. Allow sends the browser back to the registered address with a code and the application's own state;
//   5. the application exchanges the code with its PKCE verifier and calls the public API as the person;
//   6. every cookie of the platform is exactly as it was before the flow: HttpOnly, SameSite=Strict, the same paths;
//   7. the consent page is served with frame-ancestors 'none' and no cache, and it cannot be put in a frame;
//   8. the person's list shows the application, revoking it stops the token at once.
// It is not part of CI (it needs the services, the backend, a build and a browser). See README.md.
//
// It prints one line per check ("ok" or "FAIL"), and exits with 1 if any check failed. It registers one application in
// `tenant-a` each run (it removes it at the end) and creates nothing else.
import { createHash, randomBytes } from "node:crypto";
import { existsSync } from "node:fs";
import { createServer } from "node:http";
import { chromium } from "playwright-core";

const BASE = (process.env.BASE_URL ?? "http://tenant-a.localhost:3000").replace(/\/$/, "");
const EMAIL = process.env.ADMIN_EMAIL ?? "admin-a@example.test";
const PASSWORD = process.env.LOCAL_SEED_PASSWORD;
const APP_PORT = Number(process.env.APP_PORT ?? 4000);
const REDIRECT = `http://127.0.0.1:${APP_PORT}/callback`;
const REGISTERED = "http://127.0.0.1/callback";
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

// ---- the application: a page with a link, and the address the person is sent back to ----
const verifier = randomBytes(32).toString("base64url");
const challenge = createHash("sha256").update(verifier).digest("base64url");
const state = `state-${randomBytes(6).toString("hex")}`;
let returned;
const application = createServer((request, response) => {
  const url = new URL(request.url ?? "/", `http://127.0.0.1:${APP_PORT}`);
  if (url.pathname === "/callback") {
    returned = url;
    response.writeHead(200, { "Content-Type": "text/html" }).end("<p>Back at the application.</p>");
    return;
  }
  response.writeHead(200, { "Content-Type": "text/html" }).end(`<a id="go" href="@@AUTHORIZE@@">Connect</a>`);
});
await new Promise((resolve) => application.listen(APP_PORT, "127.0.0.1", resolve));

const browser = await chromium.launch({ executablePath: CHROME, headless: true });
let clientRow;
try {
  const context = await browser.newContext({ viewport: { width: 1280, height: 800 } });
  const page = await context.newPage();

  // ---- the person signs in on the platform's site ----
  await page.goto(`${BASE}/sign-in`);
  await page.getByLabel("Email address").fill(EMAIL);
  await page.getByLabel("Password").fill(PASSWORD);
  await page.getByRole("button", { name: /sign in/i }).click();
  await page.waitForURL((url) => !url.pathname.startsWith("/sign-in"), { timeout: 20000 });
  const before = (await context.cookies(BASE)).map((c) => ({ ...c, value: undefined })).sort((a, b) =>
    a.name.localeCompare(b.name));

  // ---- register a public application (the person is an administrator) ----
  const registered = await page.evaluate(async (address) => {
    const token = document.cookie.split("; ").find((c) => c.startsWith("XSRF-TOKEN="))?.split("=")[1] ?? "";
    const answer = await fetch("/api/v1/connected-apps", {
      method: "POST",
      headers: { "Content-Type": "application/json", "X-XSRF-TOKEN": decodeURIComponent(token) },
      body: JSON.stringify({
        name: "Browser check",
        description: "Made by the kept browser script",
        scopes: ["records.read", "objects.read"],
        kind: "USER_APP",
        redirectUris: [address],
        confidential: false,
        allowsRefresh: false,
      }),
    });
    return { status: answer.status, body: await answer.json() };
  }, REGISTERED);
  check("an application for people is registered", registered.status === 201, String(registered.status));
  clientRow = registered.body?.data?.detail?.app;
  const clientId = clientRow?.clientId;

  // ---- 1. the first request comes from another site and carries no cookie of the platform ----
  const authorize =
    `${BASE}/api/v1/oauth2/authorize?response_type=code&client_id=${clientId}` +
    `&redirect_uri=${encodeURIComponent(REDIRECT)}&scope=${encodeURIComponent("records.read objects.read")}` +
    `&state=${state}&code_challenge=${challenge}&code_challenge_method=S256`;
  application.removeAllListeners("request");
  application.on("request", (request, response) => {
    const url = new URL(request.url ?? "/", `http://127.0.0.1:${APP_PORT}`);
    if (url.pathname === "/callback") {
      returned = url;
      response.writeHead(200, { "Content-Type": "text/html" }).end("<p>Back at the application.</p>");
      return;
    }
    response.writeHead(200, { "Content-Type": "text/html" }).end(`<a id="go" href="${authorize}">Connect</a>`);
  });
  const seen = [];
  page.on("request", async (request) => {
    if (request.url().includes("/api/v1/oauth2/authorize") || request.url().includes("/oauth/authorize")) {
      seen.push({ url: request.url(), headers: await request.allHeaders() });
    }
  });
  const apiCalls = [];
  page.on("request", async (request) => {
    if (request.url().includes("/api/v1/oauth-requests/")) {
      apiCalls.push({ url: request.url(), headers: await request.allHeaders() });
    }
  });

  await page.goto(`http://127.0.0.1:${APP_PORT}/`);
  await page.locator("#go").click();
  await page.waitForURL((url) => url.pathname === "/oauth/authorize", { timeout: 20000 });
  const first = seen.find((one) => one.url.includes("/api/v1/oauth2/authorize"));
  check(
    "the first request, from another site, carries no cookie of the platform",
    first !== undefined && !(first.headers.cookie ?? "").match(/platform_|XSRF/),
    first?.headers.cookie ? "a cookie was sent" : "no cookie",
  );
  check(
    "it was a redirect to the consent page with a one-time identifier",
    new URL(page.url()).searchParams.get("request")?.length >= 40,
  );

  // ---- 2 and 3. the consent page makes its calls with the person's cookies and shows the server's words ----
  await page.getByTestId("consent-name").waitFor({ timeout: 20000 });
  check("the consent page shows the application's name from the server", (await page.getByTestId("consent-name").innerText()) === "Browser check");
  check("it names the host the person will be sent back to", (await page.getByTestId("consent-host").innerText()).includes("127.0.0.1"));
  const read = apiCalls.find((one) => one.url.endsWith("/oauth-requests/read"));
  check("its call to the API carries the person's session cookie", /platform_at=/.test(read?.headers.cookie ?? ""));

  // ---- 7. nobody can frame the consent page ----
  const headers = (await page.request.get(page.url())).headers();
  check("it is served with frame-ancestors 'none'", (headers["content-security-policy"] ?? "").includes("frame-ancestors 'none'"));
  check("it is served with no cache", (headers["cache-control"] ?? "").includes("no-store"));
  check("and with X-Frame-Options DENY", (headers["x-frame-options"] ?? "").toUpperCase() === "DENY");

  // ---- 4. Allow sends the browser back to the registered address ----
  await page.getByRole("button", { name: "Allow" }).click();
  await page.waitForURL((url) => url.pathname === "/callback", { timeout: 20000 });
  check("Allow sends the browser back to the registered address", returned !== undefined && page.url().startsWith(REDIRECT));
  check("with a code and the application's own state", Boolean(returned?.searchParams.get("code")) && returned?.searchParams.get("state") === state);

  // ---- 5. the application exchanges the code and calls the public API as the person ----
  const token = await fetch(`${BASE}/api/v1/oauth2/token`, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "authorization_code",
      code: returned?.searchParams.get("code") ?? "",
      redirect_uri: REDIRECT,
      client_id: clientId,
      code_verifier: verifier,
    }),
  });
  const tokenBody = await token.json();
  check("the code is exchanged with the verifier", token.status === 200 && typeof tokenBody.access_token === "string", String(token.status));
  const objects = await fetch(`${BASE}/api/public/v1/objects`, { headers: { Authorization: `Bearer ${tokenBody.access_token}` } });
  check("the application calls the public API as the person", objects.status === 200, String(objects.status));
  const internal = await fetch(`${BASE}/api/v1/auth/me`, { headers: { Authorization: `Bearer ${tokenBody.access_token}` } });
  check("and cannot reach the internal API", internal.status === 403, String(internal.status));

  // ---- 6. no cookie was weakened ----
  const after = (await context.cookies(BASE)).map((c) => ({ ...c, value: undefined })).sort((a, b) =>
    a.name.localeCompare(b.name));
  const weakened = after.filter((cookie) => {
    const was = before.find((one) => one.name === cookie.name);
    return was && (was.sameSite !== cookie.sameSite || was.httpOnly !== cookie.httpOnly || was.path !== cookie.path || was.secure !== cookie.secure);
  });
  check("every cookie of the platform is exactly as it was before the flow", weakened.length === 0, weakened.map((c) => c.name).join(","));
  check("the session cookies are HttpOnly and SameSite=Strict", after.filter((c) => c.name.startsWith("platform_")).every((c) => c.httpOnly && c.sameSite === "Strict"));

  // ---- 8. the person's list shows it and revoking stops the token ----
  await page.goto(`${BASE}/authorised-applications`);
  await page.getByTestId("authorised-list").waitFor({ timeout: 20000 });
  check("the person's list shows the application", (await page.getByTestId("authorised-row").first().innerText()).includes("Browser check"));
  await page.getByRole("button", { name: "Revoke" }).first().click();
  await page.getByTestId("authorised-revoke").getByRole("button", { name: "Revoke" }).click();
  await page.getByTestId("authorised-notice").waitFor({ timeout: 20000 });
  const after2 = await fetch(`${BASE}/api/public/v1/objects`, { headers: { Authorization: `Bearer ${tokenBody.access_token}` } });
  check("revoking stops the token at once", after2.status === 401, String(after2.status));

  // clean up: remove the application
  await page.evaluate(async (id) => {
    const token = document.cookie.split("; ").find((c) => c.startsWith("XSRF-TOKEN="))?.split("=")[1] ?? "";
    await fetch(`/api/v1/connected-apps/${id}`, { method: "DELETE", headers: { "X-XSRF-TOKEN": decodeURIComponent(token) } });
  }, clientRow?.id);
} finally {
  await browser.close();
  application.close();
}
if (failed > 0) {
  console.log(`${failed} check(s) failed`);
  process.exit(1);
}
console.log("all checks passed");
