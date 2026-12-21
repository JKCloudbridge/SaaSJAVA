import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { AuthorisedApplication } from "@/lib/oauth/model";
import { SessionProvider } from "@/lib/session/SessionProvider";
import { fakeApi, json, refusal, type Handler } from "@/test/fakeApi";
import { AuthorisedApplications } from "./AuthorisedApplications";

const ONE: AuthorisedApplication = {
  id: "11111111-1111-4111-8111-111111111111",
  name: "Reporting tool",
  description: "Shows the weekly figures",
  redirectHosts: ["app.example.test"],
  scopes: [{ key: "scope-one", title: "Read records", description: "See the records you may see.", added: false }],
  allowedAt: "2026-11-20T09:00:00Z",
};

beforeEach(() => {
  document.cookie = "XSRF-TOKEN=test-token; path=/";
});

afterEach(() => {
  vi.unstubAllGlobals();
  document.cookie = "XSRF-TOKEN=; path=/; max-age=0";
});

function api(extra: Record<string, Handler> = {}, items: AuthorisedApplication[] = [ONE]) {
  return fakeApi({
    "GET /api/v1/auth/me": () =>
      json({ data: { id: "u1", email: "user-a@example.test", displayName: "User A", platformRoles: [], abilities: [] } }),
    "GET /api/v1/authorised-applications": () => json({ data: items }),
    ...extra,
  });
}

function show() {
  return render(
    <SessionProvider>
      <AuthorisedApplications />
    </SessionProvider>,
  );
}

describe("AuthorisedApplications", () => {
  it("lists what the person authorised: the application, what it may do in the server's words, where it sends them, when, and last use", async () => {
    api({}, [ONE, { ...ONE, id: "22222222-2222-4222-8222-222222222222", name: "Other", lastUsedAt: "2026-11-21T10:00:00Z" }]);
    show();

    const rows = await screen.findAllByTestId("authorised-row");

    expect(rows).toHaveLength(2);
    expect(rows[0]).toHaveTextContent("Reporting tool");
    expect(rows[0]).toHaveTextContent("Shows the weekly figures");
    expect(rows[0]).toHaveTextContent("Read records");
    expect(rows[0]).toHaveTextContent("app.example.test");
    expect(rows[0]).toHaveTextContent("Never used");
  });

  it("says plainly that nothing is authorised", async () => {
    api({}, []);
    show();

    expect(await screen.findByTestId("authorised-empty")).toHaveTextContent("You have not authorised any application");
  });

  it("asks before taking an authorisation back, then revokes it and lists again", async () => {
    let listed = [ONE];
    const calls = api({
      "GET /api/v1/authorised-applications": () => json({ data: listed }),
      [`POST /api/v1/authorised-applications/${ONE.id}/revoke`]: () => {
        listed = [];
        return json({ data: true });
      },
    });
    show();
    fireEvent.click(await screen.findByRole("button", { name: "Revoke" }));

    const dialog = await screen.findByTestId("authorised-revoke");
    expect(dialog).toHaveTextContent("everything it holds for you stops working now");
    expect(calls.some((call) => call.key.endsWith("/revoke"))).toBe(false);
    fireEvent.click(within(dialog).getByRole("button", { name: "Revoke" }));

    expect(await screen.findByTestId("authorised-notice")).toHaveTextContent("Reporting tool can no longer act for you.");
    await waitFor(() => expect(screen.getByTestId("authorised-empty")).toBeInTheDocument());
  });

  it("shows a refusal in the API's own words and keeps the list", async () => {
    api({
      [`POST /api/v1/authorised-applications/${ONE.id}/revoke`]: () =>
        refusal("NOT_FOUND", "This authorisation does not exist.", 404),
    });
    show();
    fireEvent.click(await screen.findByRole("button", { name: "Revoke" }));
    fireEvent.click(within(await screen.findByTestId("authorised-revoke")).getByRole("button", { name: "Revoke" }));

    expect(await screen.findByTestId("authorised-failure")).toHaveTextContent("This authorisation does not exist.");
    expect(screen.getAllByTestId("authorised-row")).toHaveLength(1);
  });

  it("shows the API's words when the list cannot be read (for example when applications of this kind are off)", async () => {
    api({ "GET /api/v1/authorised-applications": () => refusal("NOT_FOUND", "This is not available at this address.", 404) });
    show();

    expect(await screen.findByTestId("authorised-failure")).toHaveTextContent("This is not available at this address.");
    expect(screen.queryByTestId("authorised-list")).toBeNull();
  });

  it("asks a person who is not signed in to sign in, and reads nothing", async () => {
    const calls = api({
      "GET /api/v1/auth/me": () => refusal("UNAUTHENTICATED", "Authentication is required.", 401),
      "POST /api/v1/auth/refresh": () => refusal("UNAUTHENTICATED", "Authentication is required.", 401),
    });
    show();

    expect(await screen.findByText("Sign in to see the applications you have authorised.")).toBeInTheDocument();
    expect(calls.some((call) => call.key === "GET /api/v1/authorised-applications")).toBe(false);
  });
});
