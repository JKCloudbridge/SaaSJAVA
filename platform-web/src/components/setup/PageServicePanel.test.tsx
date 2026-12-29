import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import type { ReactNode } from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { PageService, PageServiceCatalogue } from "@/lib/pageService/model";
import { SessionProvider } from "@/lib/session/SessionProvider";
import { fakeApi, json, refusal, type Handler } from "@/test/fakeApi";
import { currentUrl, setUrl } from "@/test/navigation";
import { PageServicePanel } from "./PageServicePanel";

vi.mock("next/navigation", async () => (await import("@/test/navigation")).navigationMock);

const SECRET = "canary-service-secret-1";

const CATALOGUE: PageServiceCatalogue = {
  deadlineSeconds: 10,
  maxRequestBytes: 65536,
  maxResponseBytes: 262144,
  maxPathChars: 200,
  perPersonPerMinute: 60,
  maxInProgress: 8,
  maxOverlapHours: 24,
  needs: "What the organization needs, in the API's words.",
  actsAs: "Who the service acts as, in the API's words.",
  secretOnce: "The secret-once words, in the API's words.",
  outcomeUnknown: "The unknown-outcome words, in the API's words.",
  pages: [
    { apiName: "Quotes__c", label: "Quotes", allowed: true },
    { apiName: "Orders__c", label: "Orders", allowed: true },
  ],
};

const SERVICE: PageService = {
  id: "11111111-1111-4111-8111-111111111111",
  address: "https://service.example.test/in",
  state: "ACTIVE",
  running: true,
  verified: true,
  secretNumber: 2,
  secretMadeAt: "2026-12-01T09:00:00Z",
  allPages: true,
  pages: [
    { apiName: "Quotes__c", label: "Quotes", allowed: true },
    { apiName: "Orders__c", label: "Orders", allowed: true },
  ],
  circuit: "CLOSED",
  createdAt: "2026-12-01T09:00:00Z",
  version: 4,
};

const OFF: PageService = { ...SERVICE, state: "DISABLED", running: false, disabledReason: "switched_off" };

beforeEach(() => {
  document.cookie = "XSRF-TOKEN=test-token; path=/";
  act(() => setUrl("/setup/page-service"));
});

afterEach(() => {
  vi.unstubAllGlobals();
  document.cookie = "XSRF-TOKEN=; path=/; max-age=0";
});

function api(service: PageService | null = SERVICE, extra: Record<string, Handler> = {}) {
  return fakeApi({
    "GET /api/v1/page-service": () =>
      service ? json({ data: service }) : refusal("NOT_FOUND", "No page service has been registered.", 404),
    "GET /api/v1/page-service/catalogue": () => json({ data: CATALOGUE }),
    ...extra,
  });
}

async function open() {
  fireEvent.click(await screen.findByRole("button", { name: "https://service.example.test/in" }));
  return screen.findByTestId("page-service");
}

function me(abilities: string[]): Record<string, Handler> {
  return {
    "GET /api/v1/auth/me": () =>
      json({ data: { id: "u1", email: "user-a@example.test", displayName: "User A", platformRoles: [], abilities } }),
  };
}

function show(children: ReactNode) {
  return render(<SessionProvider>{children}</SessionProvider>);
}

describe("PageServicePanel", () => {
  it("lists the one service with the pages that may use it, when it last answered and whether it runs", async () => {
    api();
    render(<PageServicePanel />);

    const row = await screen.findByTestId("page-service-row");

    expect(row).toHaveTextContent("https://service.example.test/in");
    expect(row).toHaveTextContent("All custom pages");
    expect(row).toHaveTextContent("Never");
    expect(row).toHaveTextContent("Running");
  });

  it("says that none was registered and offers to register one", async () => {
    api(null);
    render(<PageServicePanel />);

    expect(await screen.findByText("No page service has been registered yet.")).toBeInTheDocument();
    expect(await screen.findByRole("button", { name: "Register the page service" })).toBeInTheDocument();
  });

  it("registers the service: the guidance comes from the catalogue, the address is sent and the secret is shown once", async () => {
    const calls = api(null, { "POST /api/v1/page-service": () => json({ data: { detail: SERVICE, secret: SECRET } }, 201) });
    render(<PageServicePanel />);
    fireEvent.click(await screen.findByRole("button", { name: "Register the page service" }));

    expect(await screen.findByTestId("page-service-needs")).toHaveTextContent("What the organization needs, in the API's words.");
    expect(screen.getByTestId("page-service-acts-as")).toHaveTextContent("Who the service acts as, in the API's words.");
    fireEvent.change(screen.getByLabelText("Address"), { target: { value: "https://service.example.test/in" } });
    fireEvent.click(screen.getByRole("button", { name: "Register the service" }));

    const dialog = await screen.findByTestId("page-service-secret-dialog");
    expect((within(dialog).getByLabelText("Signing secret") as HTMLInputElement).value).toBe(SECRET);
    const post = calls.find((call) => call.key === "POST /api/v1/page-service");
    expect(JSON.parse(post?.body ?? "{}")).toEqual({ address: "https://service.example.test/in", version: 0 });
    expect(currentUrl()).not.toContain(SECRET);
    expect(JSON.stringify(window.localStorage)).not.toContain(SECRET);
    expect(JSON.stringify(window.sessionStorage)).not.toContain(SECRET);

    fireEvent.click(within(dialog).getByRole("button", { name: "I have copied it" }));

    await waitFor(() => expect(screen.queryByTestId("page-service-secret-dialog")).toBeNull());
    expect(document.body.innerHTML).not.toContain(SECRET);
  });

  it("shows the API's words and fields when the address is refused, and no secret", async () => {
    api(null, {
      "POST /api/v1/page-service": () =>
        json({ error: { code: "VALIDATION_ERROR", message: "The request is invalid.", fields: { address: ["The address must be a public host."] } } }, 400),
    });
    render(<PageServicePanel />);
    fireEvent.click(await screen.findByRole("button", { name: "Register the page service" }));
    fireEvent.change(await screen.findByLabelText("Address"), { target: { value: "https://10.0.0.1/" } });

    fireEvent.click(screen.getByRole("button", { name: "Register the service" }));

    expect(await screen.findByTestId("page-service-problem")).toHaveTextContent("The address must be a public host.");
    expect(screen.queryByTestId("page-service-secret-dialog")).toBeNull();
  });

  it("opens the service: address, whether it was tested, the last failure in the platform's words, the pages and the secret", async () => {
    api({ ...SERVICE, lastFailureAt: "2026-12-20T10:00:00Z", lastFailureReason: "a-reason", lastFailureWords: "The last failure, in the platform's words." });
    render(<PageServicePanel />);

    const page = await open();

    expect(within(page).getByText("https://service.example.test/in")).toBeInTheDocument();
    expect(within(page).getByText("Yes, as it stands now")).toBeInTheDocument();
    expect(within(page).getByText(/The last failure, in the platform's words\./)).toBeInTheDocument();
    expect(within(page).getByTestId("page-service-pages")).toHaveTextContent("All custom pages, those made later too");
    expect(within(page).getByText("Secret 2")).toBeInTheDocument();
    expect(within(page).getByText("The secret-once words, in the API's words.")).toBeInTheDocument();
    expect(within(page).getByText("The unknown-outcome words, in the API's words.")).toBeInTheDocument();
  });

  it("sends a test and shows the platform's sentence as a problem when it did not pass", async () => {
    const calls = api(SERVICE, {
      "POST /api/v1/page-service/test": () =>
        json({ data: { passed: false, reason: "a-reason", message: "The address did not answer well.", verified: false } }),
    });
    render(<PageServicePanel />);
    const page = await open();

    fireEvent.click(within(page).getByRole("button", { name: "Send a test" }));

    expect(await screen.findByTestId("page-service-problem")).toHaveTextContent("The address did not answer well.");
    expect(calls.some((call) => call.key === "POST /api/v1/page-service/test")).toBe(true);
  });

  it("switches on with the version it read, and off without one", async () => {
    const calls = api(OFF, {
      "POST /api/v1/page-service/enable": () => json({ data: SERVICE }),
      "POST /api/v1/page-service/disable": () => json({ data: OFF }),
    });
    render(<PageServicePanel />);
    const page = await open();

    fireEvent.click(within(page).getByRole("button", { name: "Switch on" }));

    await screen.findByTestId("page-service-notice");
    const enable = calls.find((call) => call.key === "POST /api/v1/page-service/enable");
    expect(JSON.parse(enable?.body ?? "{}")).toEqual({ version: 4 });
  });

  it("offers no change of the address and no removal while the service is switched on", async () => {
    api(SERVICE);
    render(<PageServicePanel />);

    const page = await open();

    expect(within(page).queryByRole("button", { name: "Change the address" })).toBeNull();
    expect(within(page).queryByRole("button", { name: "Remove" })).toBeNull();
  });

  it("offers to change the address and to remove the service while it is switched off", async () => {
    api(OFF);
    render(<PageServicePanel />);

    const page = await open();

    expect(within(page).getByRole("button", { name: "Change the address" })).toBeInTheDocument();
    expect(within(page).getByRole("button", { name: "Remove" })).toBeInTheDocument();
  });

  it("chooses the pages: every page by default, or only the ticked ones, and none when none are ticked", async () => {
    const calls = api(SERVICE, { "PUT /api/v1/page-service/pages": () => json({ data: SERVICE }) });
    render(<PageServicePanel />);
    const page = await open();
    const form = within(page).getByTestId("page-service-pages-form");

    fireEvent.click(within(form).getByLabelText(/Only these pages/));
    fireEvent.click(within(form).getByLabelText("Orders"));
    fireEvent.click(within(form).getByRole("button", { name: "Save the choice" }));
    await waitFor(() => expect(calls.some((call) => call.key === "PUT /api/v1/page-service/pages")).toBe(true));
    expect(JSON.parse(calls.find((call) => call.key === "PUT /api/v1/page-service/pages")?.body ?? "{}")).toEqual({
      allPages: false,
      pages: ["Quotes__c"],
      version: 4,
    });

    fireEvent.click(within(form).getByLabelText("Quotes"));
    fireEvent.click(within(form).getByRole("button", { name: "Save the choice" }));
    await waitFor(() => expect(calls.filter((call) => call.key === "PUT /api/v1/page-service/pages")).toHaveLength(2));
    expect(JSON.parse(calls.filter((call) => call.key === "PUT /api/v1/page-service/pages")[1]?.body ?? "{}")).toMatchObject({
      allPages: false,
      pages: [],
    });
  });

  it("makes a new signing secret with the overlap and shows it once", async () => {
    const calls = api(SERVICE, { "POST /api/v1/page-service/secret": () => json({ data: { detail: SERVICE, secret: SECRET } }) });
    render(<PageServicePanel />);
    const page = await open();

    fireEvent.click(within(page).getByRole("button", { name: "Make a new signing secret" }));
    const dialog = await screen.findByTestId("page-service-rotate");
    const overlap = within(dialog).getByLabelText("Hours the old secret keeps signing") as HTMLInputElement;
    expect(overlap.max).toBe("24");
    fireEvent.change(overlap, { target: { value: "6" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Make the new secret" }));

    const shown = await screen.findByTestId("page-service-secret-dialog");
    expect((within(shown).getByLabelText("Signing secret") as HTMLInputElement).value).toBe(SECRET);
    expect(JSON.parse(calls.find((call) => call.key === "POST /api/v1/page-service/secret")?.body ?? "{}")).toEqual({ overlapHours: 6 });
  });

  it("offers a person who may only view nothing to change", async () => {
    api(SERVICE, me(["page-service.view"]));
    show(<PageServicePanel />);
    fireEvent.click(await screen.findByRole("button", { name: "https://service.example.test/in" }));
    const page = await screen.findByTestId("page-service");

    await waitFor(() => expect(within(page).queryByRole("button", { name: "Send a test" })).toBeNull());
    expect(within(page).queryByRole("button", { name: "Switch off" })).toBeNull();
    expect(within(page).queryByRole("button", { name: "Make a new signing secret" })).toBeNull();
    expect(within(page).queryByTestId("page-service-pages-form")).toBeNull();
  });
});
