import { describe, expect, it } from "vitest";
import nextConfig from "../next.config";

type Header = { key: string; value: string };

async function headersOf(source: string): Promise<Header[]> {
  const rules = (await nextConfig.headers?.()) ?? [];
  return rules.filter((rule) => rule.source === source).flatMap((rule) => rule.headers as Header[]);
}

/**
 * The page where a person answers an application that asks to act for them is served so that no site can put it in a
 * frame and click for the person (Sprint 31A, ADR-0300): the modern header and the older one, nothing cached, and an
 * address that holds a one-time identifier that is not sent on as a referrer.
 */
describe("the headers of the consent page", () => {
  it("forbid every site to frame it, by both headers", async () => {
    const headers = await headersOf("/oauth/:path*");

    expect(headers).toContainEqual({ key: "Content-Security-Policy", value: "frame-ancestors 'none'" });
    expect(headers).toContainEqual({ key: "X-Frame-Options", value: "DENY" });
  });

  it("are never cached and never sent on as a referrer", async () => {
    const headers = await headersOf("/oauth/:path*");

    expect(headers).toContainEqual({ key: "Cache-Control", value: "no-store" });
    expect(headers).toContainEqual({ key: "Referrer-Policy", value: "no-referrer" });
  });

  it("leave the headers every page already has in place", async () => {
    const everywhere = await headersOf("/:path*");

    expect(everywhere).toContainEqual({ key: "X-Frame-Options", value: "DENY" });
    expect(everywhere).toContainEqual({ key: "X-Content-Type-Options", value: "nosniff" });
  });
});
