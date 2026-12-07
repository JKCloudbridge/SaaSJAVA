import { readdirSync, readFileSync, statSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { consentContinuePath, CONSENT_PATH, lastUsedWords, marksNewScopes, requestOf } from "./model";

const src = path.resolve(__dirname, "..", "..");

function sources(directory: string): string[] {
  return readdirSync(directory).flatMap((entry) => {
    const full = path.join(directory, entry);
    if (statSync(full).isDirectory()) {
      return entry === "generated" ? [] : sources(full);
    }
    return /\.(ts|tsx)$/.test(entry) && !/\.test\.tsx?$/.test(entry) ? [full] : [];
  });
}

describe("the model of the consent screens", () => {
  it("comes back to the consent page with the identifier, encoded", () => {
    expect(consentContinuePath("abc-DEF_123")).toBe(`${CONSENT_PATH}?request=abc-DEF_123`);
    expect(consentContinuePath("a b&c")).toBe(`${CONSENT_PATH}?request=a%20b%26c`);
  });

  it("takes an identifier from the address only when it is a plausible one", () => {
    expect(requestOf("abc")).toBe("abc");
    expect(requestOf(["abc", "def"])).toBe("abc");
    expect(requestOf("")).toBeUndefined();
    expect(requestOf(undefined)).toBeUndefined();
    expect(requestOf(null)).toBeUndefined();
    expect(requestOf("x".repeat(129))).toBeUndefined();
  });

  it("marks scopes as new only when some were agreed to before and some are new", () => {
    const base = { title: "T", description: "D" };
    expect(marksNewScopes([{ key: "a", added: true, ...base }, { key: "b", added: true, ...base }])).toBe(false);
    expect(marksNewScopes([{ key: "a", added: false, ...base }, { key: "b", added: true, ...base }])).toBe(true);
    expect(marksNewScopes([{ key: "a", added: false, ...base }])).toBe(false);
    expect(marksNewScopes([])).toBe(false);
  });

  it("says when an authorisation was last used", () => {
    expect(lastUsedWords({})).toBe("Never used");
    expect(lastUsedWords({ lastUsedAt: "2026-11-21T10:00:00Z" })).not.toBe("Never used");
  });
});

/**
 * The consent screens decide nothing and hold no list of what is asked (Sprint 31A, ADR-0299): the scopes, the words that
 * describe them and the sentence that says the application acts as the person all come from the server, so a scope the
 * server adds is on the screen the day it ships. A test names scopes only with made-up ones.
 */
describe("the consent screens hold nothing of the authorization server's own", () => {
  const files = ["components/oauth/ConsentPage.tsx", "components/account/AuthorisedApplications.tsx", "lib/oauth/model.ts"];
  const own = files.map((file) => ({ file, text: readFileSync(path.join(src, file), "utf8") }));

  it("read the screens that exist (the scan is not looking at nothing)", () => {
    expect(own.every((one) => one.text.length > 500)).toBe(true);
    expect(sources(src).length).toBeGreaterThan(50);
  });

  it("name no scope, no protocol error and no address of the authorization server", () => {
    for (const { file, text } of own) {
      expect(text, file).not.toMatch(/["'`](objects|records)\.(read|write)["'`]/);
      expect(text, file).not.toMatch(/invalid_client|invalid_scope|invalid_grant|invalid_request|client_credentials/);
      expect(text, file).not.toContain("/api/v1/oauth2");
    }
  });

  it("keep the request identifier out of every shared place: no storage, no log, no console", () => {
    const page = own.find((one) => one.file.endsWith("ConsentPage.tsx"))?.text ?? "";
    expect(page).not.toMatch(/localStorage|sessionStorage|indexedDB|console\./);
    expect(page).not.toMatch(/lib\/log/);
  });

  it("send the identifier only in a body: no address is built with it except the return to this page", () => {
    const page = own.find((one) => one.file.endsWith("ConsentPage.tsx"))?.text ?? "";
    expect(page).not.toMatch(/\/api\/v1\/oauth-requests\/[^"'`]*\$\{/);
  });
});
