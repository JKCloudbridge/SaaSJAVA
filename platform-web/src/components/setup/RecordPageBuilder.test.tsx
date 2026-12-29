import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { StrictMode } from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { dragAndDrop } from "@/test/dragDrop";
import { fakeApi, json } from "@/test/fakeApi";
import { RecordPageBuilder } from "./RecordPageBuilder";

const state = vi.hoisted(() => ({ page: "Overview__c", replace: vi.fn() }));
vi.mock("next/navigation", () => ({
  useParams: () => ({ objectApiName: "Deal__c", pageApiName: state.page }),
  useRouter: () => ({ replace: state.replace, push: vi.fn() }),
}));

beforeEach(() => {
  document.cookie = "XSRF-TOKEN=test-token; path=/";
  window.sessionStorage.clear();
  state.page = "Overview__c";
  state.replace.mockReset();
});

afterEach(() => {
  vi.unstubAllGlobals();
  window.sessionStorage.clear();
  document.cookie = "XSRF-TOKEN=; path=/; max-age=0";
});

const BASE = "/api/v1/metadata/objects/Deal__c";

function field(apiName: string, extra: Record<string, unknown> = {}) {
  return {
    apiName, label: apiName, description: "", kind: "CUSTOM", type: "TEXT", required: false, unique: false,
    settings: {}, retired: false, editable: true, version: 0, ...extra,
  };
}

const DEAL = {
  apiName: "Deal__c", label: "Deal", pluralLabel: "Deals", description: "", kind: "CUSTOM", editable: true,
  extensible: true, version: 0,
  fields: [field("id", { kind: "SYSTEM", editable: false }), field("code__c", { required: true }), field("stage__c")],
};
const CONTACT = {
  ...DEAL,
  apiName: "Contact__c",
  label: "Contact",
  pluralLabel: "Contacts",
  fields: [
    field("id", { kind: "SYSTEM", editable: false }),
    field("surname__c"),
    field("deal__c", { type: "LOOKUP" }),
    field("phone__c"),
    field("email__c"),
    field("city__c"),
  ],
};
const LAYOUT = {
  apiName: "Details__c", objectApiName: "Deal__c", label: "Details", description: "", version: 0,
  definition: { sections: [{ label: "Main", fields: [{ field: "code__c" }] }] },
};
const MAP_TAB = {
  apiName: "Map__c", label: "Map", description: "", version: 1, definition: { kind: "CUSTOM", customPage: "FieldMap__c" },
};
const OBJECT_TAB = {
  apiName: "Deals__c", label: "Deal list", description: "", version: 1, definition: { kind: "OBJECT", object: "Deal__c" },
};
const PAGES = [
  { apiName: "FieldMap__c", label: "Field map", description: "", version: 1, definition: { frontend: { assetId: "a", sha256: "h", size: 3 } } },
  { apiName: "Gauge__c", label: "Gauge", description: "", version: 1, definition: { frontend: { assetId: "b", sha256: "g", size: 4 } } },
];
const RELATIONSHIP = {
  type: "ONE_TO_MANY", fieldType: "LOOKUP", childObject: "Contact__c", field: "deal__c", fieldLabel: "Deal",
  parentObject: "Deal__c", otherObject: "Contact__c", onDelete: "REFUSE", reparentable: false, required: false,
  listLabel: "Contacts",
};
const RULE = { all: [{ ability: "members.view" }, { any: [{ ability: "members.invite" }] }] };
const PAGE = {
  apiName: "Overview__c", objectApiName: "Deal__c", label: "Overview", description: "", version: 5,
  definition: {
    layout: "Details__c",
    components: [
      { key: "head", type: "HEADER", titleField: "code__c" },
      {
        key: "tabs", type: "TABS", tabs: [
          { label: "Content", components: [{ key: "details-1", type: "DETAILS" }] },
          {
            label: "Related",
            components: [
              {
                key: "contacts", type: "RELATED_LIST", object: "Contact__c", field: "deal__c", columns: ["surname__c"], limit: 5,
                visibleWhen: RULE,
              },
            ],
          },
        ],
      },
    ],
    actions: [{ action: "EDIT" }],
  },
};

function answers(extra: Record<string, () => Response> = {}) {
  return {
    [`GET ${BASE}`]: () => json({ data: DEAL }),
    [`GET ${BASE}/layouts`]: () => json({ data: [LAYOUT] }),
    [`GET ${BASE}/relationships`]: () => json({ data: { parents: [], children: [RELATIONSHIP], manyToMany: [] } }),
    [`GET ${BASE}/record-pages/Overview__c`]: () => json({ data: PAGE }),
    [`GET ${BASE}/record-page-assignments`]: () => json({ data: [] }),
    [`PUT ${BASE}/record-pages/Overview__c`]: () => json({ data: { ...PAGE, version: 6 } }),
    [`POST ${BASE}/record-page-assignments`]: () => json({ data: DEFAULT_OF_OVERVIEW }, 201),
    "GET /api/v1/metadata/objects": () => json({ data: [{ apiName: "Deal__c", label: "Deal" }, { apiName: "Contact__c", label: "Contact" }] }),
    "GET /api/v1/metadata/objects/Contact__c": () => json({ data: CONTACT }),
    "GET /api/v1/abilities": () => json({ data: [{ key: "members.view", name: "View members", description: "" }] }),
    "GET /api/v1/metadata/tabs": () => json({ data: [MAP_TAB, OBJECT_TAB] }),
    "GET /api/v1/metadata/custom-pages": () => json({ data: PAGES }),
    ...extra,
  };
}

const DEFAULT_OF_OVERVIEW = { key: "default", recordPage: "Overview__c", version: 0 };

function palette() {
  return within(screen.getByTestId("palette"));
}

function chip(name: string) {
  return palette().getByRole("button", { name });
}

function zone(name: string) {
  return screen.getByRole("region", { name });
}

function partsIn(name: string) {
  return within(zone(name)).queryAllByTestId("page-part");
}

function settings() {
  return within(screen.getByTestId("page-settings"));
}

async function loaded() {
  await waitFor(() => expect(screen.queryAllByTestId("page-tab").length).toBeGreaterThan(0));
}

function save(name = "Save the record page") {
  fireEvent.click(screen.getByRole("button", { name }));
}

/** What the last call of this kind sent. */
function sent(calls: { key: string; body: string }[], key: string) {
  return JSON.parse(calls.filter((call) => call.key === key).at(-1)?.body ?? "{}");
}

const PUT_PAGE = `PUT ${BASE}/record-pages/Overview__c`;
const POST_DEFAULT = `POST ${BASE}/record-page-assignments`;

describe("RecordPageBuilder", () => {
  it("shows the page as it will look, under React strict mode, and opens a tab on a click", async () => {
    fakeApi(answers());

    render(
      <StrictMode>
        <RecordPageBuilder />
      </StrictMode>,
    );
    await loaded();

    expect(screen.getAllByTestId("page-tab").map((tab) => tab.textContent)).toEqual(["Content", "Related"]);
    expect(partsIn("Header")).toHaveLength(1);
    expect(within(zone("Inside Content")).getByRole("button", { name: "Details" })).toBeInTheDocument();
    // A page from before attachments were a part shows the files at the bottom: the builder shows the same.
    expect(within(zone("Below the tabs")).getByRole("button", { name: "Attachments" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("tab", { name: "Related" }));
    expect(within(zone("Inside Related")).getByRole("button", { name: "Related: Contact__c" })).toBeInTheDocument();
    expect(screen.queryByTestId("unsaved")).toBeNull();
    expect(screen.queryByTestId("page-no-attachments")).toBeNull();
  });

  it("takes the whole window and keeps the bar that says where changes go", async () => {
    fakeApi(answers());

    const view = render(<RecordPageBuilder />);
    await loaded();

    expect(document.documentElement.dataset.fullscreen).toBe("true");
    expect(document.documentElement.dataset.changebar).toBe("keep");
    view.unmount();
    expect(document.documentElement.dataset.fullscreen).toBeUndefined();
    expect(document.documentElement.dataset.changebar).toBeUndefined();
  });

  it("saves a page unchanged: the same parts, the rule kept as it is, the files now a part", async () => {
    const calls = fakeApi(answers());
    render(<RecordPageBuilder />);
    await loaded();

    save();

    expect(await screen.findByTestId("record-page-builder-notice")).toHaveTextContent("The record page was saved.");
    const body = sent(calls, PUT_PAGE);
    expect(body.version).toBe(5);
    expect(body.definition.pageFormat).toBe(2);
    expect(body.definition.layout).toBe("Details__c");
    expect(body.definition.components.map((one: { type: string }) => one.type)).toEqual(["HEADER", "TABS", "ATTACHMENTS"]);
    expect(body.definition.components[0]).toEqual({ key: "head", type: "HEADER", titleField: "code__c" });
    expect(body.definition.components[1].tabs[1].components[0].visibleWhen).toEqual(RULE);
    expect(body.definition.actions).toEqual([{ action: "EDIT" }]);
  });

  it("moves a part by dragging it to the side panel, above the tabs and onto another tab", async () => {
    const calls = fakeApi(answers());
    render(<RecordPageBuilder />);
    await loaded();
    const handle = (name: string) => within(zone(name)).getByTitle("Drag to move the part");

    dragAndDrop(handle("Below the tabs"), zone("Side panel"));
    expect(partsIn("Side panel")).toHaveLength(1);
    dragAndDrop(handle("Side panel"), zone("Above the tabs"));
    expect(partsIn("Above the tabs")).toHaveLength(1);
    dragAndDrop(handle("Above the tabs"), screen.getByRole("tab", { name: "Related" }));
    expect(partsIn("Inside Related")).toHaveLength(2);
    save();
    await screen.findByTestId("record-page-builder-notice");

    const tabs = sent(calls, PUT_PAGE).definition.components[1].tabs;
    expect(tabs[1].components.map((one: { type: string }) => one.type)).toEqual(["RELATED_LIST", "ATTACHMENTS"]);
  });

  it("drops a chip into every place and keeps the header for the header", async () => {
    const calls = fakeApi(answers());
    render(<RecordPageBuilder />);
    await loaded();

    dragAndDrop(chip("Details"), zone("Header"));
    expect(partsIn("Header")).toHaveLength(1);
    for (const place of ["Above the tabs", "Below the tabs", "Side panel", "Inside Content"]) {
      const before = partsIn(place).length;
      dragAndDrop(chip("Details"), zone(place));
      await waitFor(() => expect(partsIn(place)).toHaveLength(before + 1));
    }
    save();
    await screen.findByTestId("record-page-builder-notice");

    const components = sent(calls, PUT_PAGE).definition.components;
    expect(components.map((one: { type: string }) => one.type)).toEqual([
      "HEADER", "DETAILS", "TABS", "ATTACHMENTS", "DETAILS", "DETAILS",
    ]);
    expect(components.at(-1).region).toBe("SIDEBAR");
  });

  it("works from the keyboard: a chip goes to the chosen place and the Place choice moves it on", async () => {
    fakeApi(answers());
    render(<RecordPageBuilder />);
    await loaded();

    fireEvent.click(within(zone("Side panel")).getByRole("button", { name: "Side panel" }));
    fireEvent.keyDown(chip("Details"), { key: "Enter" });
    await waitFor(() => expect(partsIn("Side panel")).toHaveLength(1));
    fireEvent.click(within(zone("Side panel")).getByRole("button", { name: "Details" }));
    fireEvent.change(settings().getByLabelText("Place"), { target: { value: "above" } });

    expect(partsIn("Side panel")).toHaveLength(0);
    expect(partsIn("Above the tabs")).toHaveLength(1);
  });

  it("shows the settings of what is selected", async () => {
    fakeApi(answers());
    render(<RecordPageBuilder />);
    await loaded();

    expect(settings().getByLabelText("Label")).toHaveValue("Overview");
    expect(settings().getByLabelText("Layout shown by the details")).toHaveValue("Details__c");

    fireEvent.click(screen.getByRole("tab", { name: "Related" }));
    expect(settings().getByLabelText("Label of tab 2")).toHaveValue("Related");
    fireEvent.click(within(zone("Inside Related")).getByRole("button", { name: "Related: Contact__c" }));
    expect(settings().getByLabelText("Heading")).toHaveValue("");
    expect(settings().getByLabelText("Records of")).toHaveValue("Contact__c");
    expect(settings().getByText(/Shown when/)).toBeInTheDocument();

    fireEvent.click(within(zone("Header")).getByRole("button", { name: "Header" }));
    expect(settings().getByLabelText("Title field")).toHaveValue("code__c");
    expect(settings().queryByLabelText("Shown when")).toBeNull();

    fireEvent.click(settings().getByRole("button", { name: "Back to the page's settings" }));
    expect(settings().getByLabelText("Label")).toHaveValue("Overview");
  });

  it("renames, orders, adds and takes out tabs", async () => {
    const calls = fakeApi(answers());
    render(<RecordPageBuilder />);
    await loaded();

    fireEvent.click(screen.getByRole("button", { name: "Tab settings" }));
    fireEvent.change(settings().getByLabelText("Label of tab 1"), { target: { value: "Main" } });
    fireEvent.click(settings().getByRole("button", { name: "Move tab Main later" }));
    fireEvent.click(settings().getByRole("button", { name: "Take out tab Related" }));
    fireEvent.click(settings().getByRole("button", { name: "Add a tab" }));
    expect(screen.getAllByTestId("page-tab").map((tab) => tab.textContent)).toEqual(["Main", "Tab 2"]);
    fireEvent.click(chip("Details"));
    await waitFor(() => expect(partsIn("Inside Tab 2")).toHaveLength(1));
    save();
    await screen.findByTestId("record-page-builder-notice");

    const tabs = sent(calls, PUT_PAGE).definition.components[1].tabs;
    expect(tabs.map((tab: { label: string }) => tab.label)).toEqual(["Main", "Tab 2"]);
  });

  it("places the files once, warns when the part is taken out and saves a page without it", async () => {
    const calls = fakeApi(answers());
    render(<RecordPageBuilder />);
    await loaded();

    expect(chip("Attachments")).toHaveAttribute("aria-disabled", "true");
    fireEvent.click(screen.getByRole("button", { name: "Take out Attachments" }));
    expect(screen.getByTestId("page-no-attachments")).toHaveTextContent("show no files");
    expect(chip("Attachments")).not.toHaveAttribute("aria-disabled");
    save();
    await screen.findByTestId("record-page-builder-notice");

    const body = sent(calls, PUT_PAGE);
    expect(body.definition.pageFormat).toBe(2);
    expect(JSON.stringify(body.definition)).not.toContain("ATTACHMENTS");
  });

  it("adds a related list with the first columns of the other object", async () => {
    const calls = fakeApi(answers());
    render(<RecordPageBuilder />);
    await loaded();

    fireEvent.click(chip("Contacts"));
    await waitFor(() => expect(partsIn("Inside Content")).toHaveLength(2));
    save();
    await screen.findByTestId("record-page-builder-notice");

    expect(sent(calls, PUT_PAGE).definition.components[1].tabs[0].components[1]).toEqual({
      key: "related-1", type: "RELATED_LIST", object: "Contact__c", field: "deal__c", label: "Contacts",
      columns: ["surname__c", "phone__c", "email__c"],
    });
  });

  it("offers custom page tabs only, and makes the tab of a custom page that has none in the same save", async () => {
    const calls = fakeApi(
      answers({ "POST /api/v1/metadata/tabs": () => json({ data: { ...MAP_TAB, apiName: "Gauge__c" } }, 201) }),
    );
    render(<RecordPageBuilder />);
    await loaded();

    expect(palette().queryByRole("button", { name: "Deal list" })).toBeNull();
    expect(chip("Field map")).toHaveAttribute("title", "Field map: shown through the tab Map");
    fireEvent.change(palette().getByRole("searchbox"), { target: { value: "gau" } });
    expect(palette().queryByRole("button", { name: "Field map" })).toBeNull();
    dragAndDrop(chip("Gauge"), screen.getByRole("button", { name: "+ Add a tab" }));
    expect(await screen.findByText("Made when saved")).toBeInTheDocument();
    save();
    await screen.findByTestId("record-page-builder-notice");

    const order = calls.map((call) => call.key).filter((key) => key.startsWith("POST") || key.startsWith("PUT"));
    expect(order).toEqual(["POST /api/v1/metadata/tabs", PUT_PAGE, POST_DEFAULT]);
    expect(sent(calls, "POST /api/v1/metadata/tabs").definition).toEqual({ kind: "CUSTOM", customPage: "Gauge__c" });
    expect(sent(calls, PUT_PAGE).definition.components[1].tabs[2]).toEqual({
      label: "Gauge", components: [{ key: "tab-1", type: "TAB", tab: "Gauge__c" }],
    });
  });

  it("does not make a tab for a custom page that was taken out again", async () => {
    const calls = fakeApi(answers());
    render(<RecordPageBuilder />);
    await loaded();

    dragAndDrop(chip("Gauge"), zone("Side panel"));
    await waitFor(() => expect(partsIn("Side panel")).toHaveLength(1));
    fireEvent.click(screen.getByRole("button", { name: "Take out Gauge" }));
    save();
    await screen.findByTestId("record-page-builder-notice");

    expect(calls.some((call) => call.key === "POST /api/v1/metadata/tabs")).toBe(false);
  });

  it("lets the page choose its buttons, down to none", async () => {
    const calls = fakeApi(answers());
    render(<RecordPageBuilder />);
    await loaded();

    fireEvent.click(settings().getByLabelText("Edit"));
    save();
    await screen.findByTestId("record-page-builder-notice");

    expect(sent(calls, PUT_PAGE).definition.actions).toEqual([]);
  });

  it("makes a new page without a layout and shows it to everyone with the same save", async () => {
    state.page = "new";
    const calls = fakeApi(answers({ [`POST ${BASE}/record-pages`]: () => json({ data: { ...PAGE, apiName: "Fresh__c" } }, 201) }));
    render(<RecordPageBuilder />);
    await loaded();

    expect(screen.getByLabelText("Show this page to everyone")).toBeChecked();
    fireEvent.change(settings().getByLabelText("Name"), { target: { value: "Fresh" } });
    fireEvent.change(settings().getByLabelText("Label"), { target: { value: "Fresh" } });
    save("Add the record page");

    expect(await screen.findByTestId("record-page-builder-notice")).toHaveTextContent("The record page was added.");
    const body = sent(calls, `POST ${BASE}/record-pages`);
    expect(body.definition.layout).toBeUndefined();
    expect(body.definition.components[0].tabs.map((tab: { label: string }) => tab.label)).toEqual([
      "Details", "Attachments",
    ]);
    expect(sent(calls, POST_DEFAULT)).toEqual({ recordPage: "Fresh__c" });
    expect(state.replace).toHaveBeenCalledWith("/setup/objects/Deal__c/record-pages/Fresh__c");
  });

  it("does not offer it when the object has a default page, and leaves it unticked for a page aimed elsewhere", async () => {
    fakeApi(answers({ [`GET ${BASE}/record-page-assignments`]: () => json({ data: [{ ...DEFAULT_OF_OVERVIEW, recordPage: "Other__c" }] }) }));
    const view = render(<RecordPageBuilder />);
    await loaded();

    expect(screen.queryByLabelText("Show this page to everyone")).toBeNull();
    expect(screen.getByTestId("page-audience")).toHaveTextContent("Everyone sees the page Other__c");
    view.unmount();

    fakeApi(answers({ [`GET ${BASE}/record-page-assignments`]: () => json({ data: [{ key: "profile~p", profileId: "p", recordPage: "Overview__c", version: 0 }] }) }));
    render(<RecordPageBuilder />);
    await loaded();
    expect(screen.getByLabelText("Show this page to everyone")).not.toBeChecked();
  });

  it("keeps the saved page and says so when it cannot be shown to everyone, and saves it again as a change", async () => {
    state.page = "new";
    const calls = fakeApi(
      answers({
        [`POST ${BASE}/record-pages`]: () => json({ data: { ...PAGE, apiName: "Fresh__c" } }, 201),
        [`PUT ${BASE}/record-pages/Fresh__c`]: () => json({ data: { ...PAGE, apiName: "Fresh__c", version: 6 } }),
        [POST_DEFAULT]: () => json({ error: { code: "CONFLICT", message: "There is already a default." } }, 409),
      }),
    );
    render(<RecordPageBuilder />);
    await loaded();
    fireEvent.change(settings().getByLabelText("Name"), { target: { value: "Fresh" } });
    fireEvent.change(settings().getByLabelText("Label"), { target: { value: "Fresh" } });
    save("Add the record page");

    expect(await screen.findByTestId("record-page-builder-problem")).toHaveTextContent("not shown to everyone yet");
    expect(state.replace).not.toHaveBeenCalled();
    fireEvent.click(screen.getByLabelText("Show this page to everyone"));
    save();
    await waitFor(() => expect(calls.some((call) => call.key === `PUT ${BASE}/record-pages/Fresh__c`)).toBe(true));
    expect(calls.filter((call) => call.key === `POST ${BASE}/record-pages`)).toHaveLength(1);
  });

  it("puts the tab, the page and who sees it into the chosen change set", async () => {
    window.sessionStorage.setItem("platform.workingChangeSet", "set-1");
    const calls = fakeApi(
      answers({
        "GET /api/v1/metadata/change-sets/set-1": () => json({ data: { id: "set-1", changes: [] } }),
        "POST /api/v1/metadata/change-sets/set-1/changes": () => json({ data: {} }, 201),
      }),
    );
    render(<RecordPageBuilder />);
    await loaded();

    dragAndDrop(chip("Gauge"), screen.getByRole("button", { name: "+ Add a tab" }));
    await screen.findByText("Made when saved");
    save();

    expect(await screen.findByTestId("record-page-builder-notice")).toHaveTextContent("goes live when the set is published");
    const changes = calls.filter((call) => call.key.endsWith("/changes")).map((call) => JSON.parse(call.body));
    expect(changes.map((one: { kind: string }) => one.kind)).toEqual([
      "CREATE_TAB", "UPDATE_RECORD_PAGE", "CREATE_RECORD_PAGE_ASSIGNMENT",
    ]);
    expect(changes[2].createRecordPageAssignment).toEqual({ recordPage: "Overview__c" });
    expect(calls.some((call) => call.key === PUT_PAGE || call.key === POST_DEFAULT)).toBe(false);
  });

  it("does not add a second choice of who sees the page to a change set that has one", async () => {
    window.sessionStorage.setItem("platform.workingChangeSet", "set-1");
    fakeApi(
      answers({
        "GET /api/v1/metadata/change-sets/set-1": () =>
          json({ data: { id: "set-1", changes: [{ id: "c", position: 1, objectApiName: "Deal__c", kind: "CREATE_RECORD_PAGE_ASSIGNMENT" }] } }),
      }),
    );
    render(<RecordPageBuilder />);
    await loaded();

    await waitFor(() => expect(screen.getByLabelText("Show this page to everyone")).not.toBeChecked());
  });

  it("shows the words of the API and does not save the page when the tab it needs is refused", async () => {
    const calls = fakeApi(
      answers({
        "POST /api/v1/metadata/tabs": () =>
          json({ error: { code: "CONFLICT", message: "The organization has the most tabs it may have." } }, 409),
      }),
    );
    render(<RecordPageBuilder />);
    await loaded();

    dragAndDrop(chip("Gauge"), zone("Side panel"));
    await screen.findByText("Made when saved");
    save();

    expect(await screen.findByTestId("record-page-builder-problem")).toHaveTextContent("the most tabs");
    expect(calls.some((call) => call.key === PUT_PAGE)).toBe(false);
    expect(screen.getByTestId("unsaved")).toBeInTheDocument();
  });
});
