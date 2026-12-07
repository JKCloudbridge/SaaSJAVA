import type { NextConfig } from "next";

/**
 * The browser only ever talks to its own origin. Requests under /api go to the platform API (the API decides
 * tenant, identity and permissions; nothing here does), and, when a trace collector is configured, /telemetry carries
 * the browser's spans to it. Same origin means no CORS rules to maintain and cookies that stay first-party.
 * In a deployment the ingress does the same routing and these rewrites are simply not reached.
 */
const apiOrigin = process.env.PLATFORM_API_ORIGIN ?? "http://localhost:8080";
const traceCollectorOrigin = process.env.PLATFORM_TRACE_COLLECTOR_ORIGIN;

const nextConfig: NextConfig = {
  reactStrictMode: true,
  poweredByHeader: false,
  // A self-contained server for the container image (platform-web/Dockerfile); the development server is unchanged.
  output: "standalone",
  // Assistant instruction files are not generated into the repository (project rule: they are never committed).
  agentRules: false,
  experimental: {
    agentUpgrade: "security",
  },
  async rewrites() {
    return [
      { source: "/api/:path*", destination: `${apiOrigin}/api/:path*` },
      ...(traceCollectorOrigin
        ? [{ source: "/telemetry/:path*", destination: `${traceCollectorOrigin}/:path*` }]
        : []),
    ];
  },
  async headers() {
    return [
      {
        source: "/:path*",
        headers: [
          { key: "X-Content-Type-Options", value: "nosniff" },
          { key: "X-Frame-Options", value: "DENY" },
          { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
        ],
      },
      {
        // The page where a person answers an application that asks to act for them (Sprint 31A, ADR-0300): no site may
        // frame it (the modern header and the older one above), nothing of it is cached, and the address, which holds
        // the one-time identifier of the request, is not sent on as a referrer.
        source: "/oauth/:path*",
        headers: [
          { key: "Content-Security-Policy", value: "frame-ancestors 'none'" },
          { key: "X-Frame-Options", value: "DENY" },
          { key: "Cache-Control", value: "no-store" },
          { key: "Referrer-Policy", value: "no-referrer" },
        ],
      },
    ];
  },
};

export default nextConfig;
