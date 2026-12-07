import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import * as navigation from "@/lib/navigation";
import type { AuthorizationRequest } from "@/lib/oauth/model";
import { SessionProvider } from "@/lib/session/SessionProvider";
import { fakeApi, json, refusal, type Handler } from "@/test/fakeApi";
import { ConsentPage } from "./ConsentPage";

const REQUEST = "one-time-request-identifier-made-by-the-server";

const VIEW: AuthorizationRequest = {
  applicationName: "Reporting tool",
  applicationDescription: "Shows the weekly figures",
  redirectHost: "app.example.test",
  scopes: [
    { key: "scope-one", title: "Read records", description: "See the records you may see.", added: true },
    { key: "scope-two", title: "Change records", description: "Change the records you may change.", added: true },
  ],
  alreadyAllowed: false,
  actingNote: "The acting sentence, in the server's words.",
  redirectNote: "The sending-back sentence, in the server's words.",
};

let navigate: ReturnType<typeof vi.spyOn>;

beforeEach(() => {
  document.cookie = "XSRF-TOKEN=test-token; path=/";
  navigate = vi.spyOn(navigation, "navigate").mockImplementation(() => {});
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
  document.cookie = "XSRF-TOKEN=; path=/; max-age=0";
});

function api(extra: Record<string, Handler> = {}) {
  return fakeApi({
    "GET /api/v1/auth/me": () =>
      json({ data: { id: "u1", email: "user-a@example.test", displayName: "User A", platformRoles: [], abilities: [] } }),
    "POST /api/v1/oauth-requests/read": () => json({ data: VIEW }),
    ...extra,
  });
}

function show() {
  return render(
    <SessionProvider>
      <ConsentPage request={REQUEST} />
    </SessionProvider>,
  );
}

describe("ConsentPage", () => {
  it("shows what the server says: the application, what it asks in plain words, the sentence that it acts as the person and the host", async () => {
    api();
    show();

    expect(await screen.findByTestId("consent-name")).toHaveTextContent("Reporting tool");
    expect(screen.getByTestId("consent-description")).toHaveTextContent("Shows the weekly figures");
    expect(screen.getByTestId("consent-scopes")).toHaveTextContent("Read records");
    expect(screen.getByTestId("consent-scopes")).toHaveTextContent("Change the records you may change.");
    expect(screen.getByTestId("consent-acting")).toHaveTextContent("The acting sentence, in the server's words.");
    expect(screen.getByTestId("consent-host")).toHaveTextContent("app.example.test");
    expect(screen.getByRole("button", { name: "Allow" })).toBeEnabled();
    expect(screen.getByRole("button", { name: "Deny" })).toBeEnabled();
  });

  it("sends only the one-time identifier to the server, in a body and not in an address", async () => {
    const calls = api();
    show();
    await screen.findByTestId("consent-name");

    const read = calls.find((call) => call.key === "POST /api/v1/oauth-requests/read");
    expect(JSON.parse(read?.body ?? "{}")).toEqual({ request: REQUEST });
    expect(calls.every((call) => !call.key.includes(REQUEST))).toBe(true);
  });

  it("allows with the person's click and follows the address the server returns, and nothing else", async () => {
    const calls = api({
      "POST /api/v1/oauth-requests/decide": () =>
        json({ data: { redirectTo: "https://app.example.test/callback?code=abc&state=xyz", allowed: true } }),
    });
    show();
    fireEvent.click(await screen.findByRole("button", { name: "Allow" }));

    await waitFor(() => expect(navigate).toHaveBeenCalledWith("https://app.example.test/callback?code=abc&state=xyz"));
    const decide = calls.find((call) => call.key === "POST /api/v1/oauth-requests/decide");
    expect(JSON.parse(decide?.body ?? "{}")).toEqual({ request: REQUEST, allow: true });
  });

  it("denies with the person's click and follows the address the server returns", async () => {
    const calls = api({
      "POST /api/v1/oauth-requests/decide": () =>
        json({ data: { redirectTo: "https://app.example.test/callback?error=access_denied&state=xyz", allowed: false } }),
    });
    show();
    fireEvent.click(await screen.findByRole("button", { name: "Deny" }));

    await waitFor(() =>
      expect(navigate).toHaveBeenCalledWith("https://app.example.test/callback?error=access_denied&state=xyz"),
    );
    const decide = calls.find((call) => call.key === "POST /api/v1/oauth-requests/decide");
    expect(JSON.parse(decide?.body ?? "{}")).toEqual({ request: REQUEST, allow: false });
  });

  it("shows a refusal in the API's own words and keeps the question open when the answer could not be taken", async () => {
    api({
      "POST /api/v1/oauth-requests/decide": () =>
        refusal("CONFLICT", "This request can no longer be completed. Start again from the application.", 409),
    });
    show();
    fireEvent.click(await screen.findByRole("button", { name: "Allow" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("This request can no longer be completed");
    expect(navigate).not.toHaveBeenCalled();
    expect(screen.getByRole("button", { name: "Allow" })).toBeEnabled();
  });

  it("says in the API's words that a request that is unknown, ended or answered can no longer be answered", async () => {
    api({ "POST /api/v1/oauth-requests/read": () => refusal("NOT_FOUND", "This request can no longer be answered.", 404) });
    show();

    expect(await screen.findByTestId("consent-closed")).toHaveTextContent("This request can no longer be answered.");
    expect(screen.queryByRole("button", { name: "Allow" })).toBeNull();
  });

  it("needs a request: without one it asks nothing of the server and says so", async () => {
    const calls = api();
    render(
      <SessionProvider>
        <ConsentPage request={undefined} />
      </SessionProvider>,
    );

    expect(await screen.findByTestId("consent-closed")).toHaveTextContent("needs a request from an application");
    expect(calls.some((call) => call.key === "POST /api/v1/oauth-requests/read")).toBe(false);
  });

  it("sends a person who is not signed in to sign in and brings them back to this request", async () => {
    api({
      "GET /api/v1/auth/me": () => refusal("UNAUTHENTICATED", "Authentication is required.", 401),
      "POST /api/v1/auth/refresh": () => refusal("UNAUTHENTICATED", "Authentication is required.", 401),
    });
    show();

    await waitFor(() => expect(navigate).toHaveBeenCalled());
    const target = String(navigate.mock.calls[0]?.[0]);
    expect(target.startsWith("/sign-in?continue=")).toBe(true);
    expect(decodeURIComponent(target.slice("/sign-in?continue=".length))).toBe(`/oauth/authorize?request=${REQUEST}`);
  });

  it("does not ask again when the person has already agreed to everything: it continues and says so", async () => {
    const calls = api({
      "POST /api/v1/oauth-requests/read": () => json({ data: { ...VIEW, alreadyAllowed: true } }),
      "POST /api/v1/oauth-requests/decide": () =>
        json({ data: { redirectTo: "https://app.example.test/callback?code=abc", allowed: true } }),
    });
    show();

    expect(await screen.findByTestId("consent-continuing")).toHaveTextContent("app.example.test");
    await waitFor(() => expect(navigate).toHaveBeenCalledWith("https://app.example.test/callback?code=abc"));
    expect(calls.filter((call) => call.key === "POST /api/v1/oauth-requests/decide")).toHaveLength(1);
  });

  it("marks only the scopes that are new when some were agreed to before", async () => {
    api({
      "POST /api/v1/oauth-requests/read": () =>
        json({
          data: {
            ...VIEW,
            scopes: [
              { ...VIEW.scopes[0], added: false },
              { ...VIEW.scopes[1], added: true },
            ],
          },
        }),
    });
    show();

    const list = await screen.findByTestId("consent-scopes");
    expect(list.querySelectorAll("li")).toHaveLength(2);
    expect(list.textContent?.match(/New/g)).toHaveLength(1);
  });

  it("does not mark every scope as new at the first question", async () => {
    api();
    show();

    expect((await screen.findByTestId("consent-scopes")).textContent).not.toContain("New");
  });

  it("answers once: a second click while the first is on its way sends nothing more", async () => {
    let release: (value: Response) => void = () => {};
    const calls = api({
      "POST /api/v1/oauth-requests/decide": () =>
        new Promise<Response>((resolve) => {
          release = resolve;
        }),
    });
    show();
    const allow = await screen.findByRole("button", { name: "Allow" });
    fireEvent.click(allow);
    fireEvent.click(allow);
    await act(async () => {
      release(json({ data: { redirectTo: "https://app.example.test/callback?code=abc", allowed: true } }));
    });

    expect(calls.filter((call) => call.key === "POST /api/v1/oauth-requests/decide")).toHaveLength(1);
  });
});
