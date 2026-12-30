import { describe, expect, it } from "vitest";
import {
  accepts,
  addStripTab,
  attachmentsComponent,
  forBuilder,
  headerComponent,
  insertPart,
  locate,
  movePart,
  moveStripTab,
  newRecordPage,
  nudgePart,
  partsAt,
  placeKey,
  placeOfKey,
  placesOf,
  removePart,
  removeStripTab,
  renameStripTab,
  stripOf,
  type Place,
} from "./pageModel";
import {
  componentDraftOf,
  emptyComponent,
  emptyRecordPage,
  recordPageDefinitionOf,
  type ComponentDraft,
  type RecordPageDraft,
} from "./recordPageDraft";

function part(type: ComponentDraft["type"], key: string, extra: Partial<ComponentDraft> = {}): ComponentDraft {
  return { ...emptyComponent(type, 0), key, ...extra };
}

/** A header, one part above, two tabs, one part below and one in the side panel. */
function page(): RecordPageDraft {
  return {
    ...emptyRecordPage(),
    components: [
      part("HEADER", "head"),
      part("DETAILS", "above"),
      part("TABS", "tabs", {
        tabs: [
          { label: "One", components: [part("DETAILS", "a"), part("HISTORY", "b"), part("ACTIVITY", "c")] },
          { label: "Two", components: [part("ATTACHMENTS", "files")] },
        ],
      }),
      part("DETAILS", "below"),
      part("DETAILS", "side", { region: "SIDEBAR" }),
    ],
  };
}

const keys = (draft: RecordPageDraft, place: Place) => partsAt(draft, place).map((one) => one.key);
const EVERY_PLACE: Place[] = [
  { area: "above" },
  { area: "tab", tab: 0 },
  { area: "tab", tab: 1 },
  { area: "below" },
  { area: "side" },
];

describe("record page places", () => {
  it("reads the stored list the way the server does", () => {
    const draft = page();

    expect(keys(draft, { area: "header" })).toEqual(["head"]);
    expect(keys(draft, { area: "above" })).toEqual(["above"]);
    expect(keys(draft, { area: "tab", tab: 0 })).toEqual(["a", "b", "c"]);
    expect(keys(draft, { area: "below" })).toEqual(["below"]);
    expect(keys(draft, { area: "side" })).toEqual(["side"]);
    expect(placesOf(draft).map(placeKey)).toEqual(["above", "tab:0", "tab:1", "below", "side"]);
    expect(EVERY_PLACE.map((one) => placeOfKey(placeKey(one)))).toEqual(EVERY_PLACE);
    expect(placeOfKey("elsewhere")).toBeUndefined();
  });

  it("has nothing below the tabs on a page without tabs", () => {
    const draft = { ...emptyRecordPage(), components: [part("DETAILS", "only")] };

    expect(placesOf(draft).map(placeKey)).toEqual(["above", "side"]);
    expect(keys(draft, { area: "above" })).toEqual(["only"]);
  });

  it.each(EVERY_PLACE)("takes a new part into the place %o, first and last", (place) => {
    const before = keys(page(), place);

    expect(keys(insertPart(page(), place, part("DETAILS", "new")), place)).toEqual([...before, "new"]);
    expect(keys(insertPart(page(), place, part("DETAILS", "new"), 0), place)).toEqual(["new", ...before]);
  });

  it.each(EVERY_PLACE)("moves a part from the side panel or the top to the place %o", (place) => {
    const from = place.area === "side" ? "above" : "side";
    const moved = movePart(page(), from, place);

    expect(keys(moved, place)).toContain(from);
    expect(locate(moved, from)?.place).toEqual(place);
    expect(locate(moved, from)?.part.region).toBe(place.area === "side" ? "SIDEBAR" : "MAIN");
  });

  it("keeps the header in its place and everything else out of it", () => {
    expect(accepts({ area: "header" }, "HEADER")).toBe(true);
    expect(accepts({ area: "header" }, "DETAILS")).toBe(false);
    expect(accepts({ area: "side" }, "HEADER")).toBe(false);
    expect(accepts({ area: "above" }, "TABS")).toBe(false);
    expect(movePart(page(), "a", { area: "header" })).toEqual(page());

    const second = insertPart(page(), { area: "header" }, headerComponent(page().components));
    expect(keys(second, { area: "header" })).toEqual(["head"]);
  });

  it("orders the parts of a place and takes one out wherever it is", () => {
    const tab: Place = { area: "tab", tab: 0 };

    expect(keys(movePart(page(), "a", tab, 3), tab)).toEqual(["b", "c", "a"]);
    expect(keys(movePart(page(), "c", tab, 0), tab)).toEqual(["c", "a", "b"]);
    expect(keys(nudgePart(page(), "a", 1), tab)).toEqual(["b", "a", "c"]);
    expect(keys(nudgePart(page(), "c", -1), tab)).toEqual(["a", "c", "b"]);
    expect(nudgePart(page(), "a", -1)).toEqual(page());
    expect(keys(removePart(page(), "b"), tab)).toEqual(["a", "c"]);
    expect(keys(removePart(page(), "below"), { area: "below" })).toEqual([]);
  });

  it("adds, renames, orders and takes out tabs, across two sets of tabs as one strip", () => {
    const two: RecordPageDraft = {
      ...page(),
      components: [...page().components, part("TABS", "more", { tabs: [{ label: "Three", components: [] }] })],
    };
    const labels = (draft: RecordPageDraft) => stripOf(draft).map((one) => one.tab.label);

    expect(labels(two)).toEqual(["One", "Two", "Three"]);
    expect(labels(addStripTab(two))).toEqual(["One", "Two", "Three", "Tab 4"]);
    expect(labels(renameStripTab(two, 2, "Last"))).toEqual(["One", "Two", "Last"]);
    expect(labels(moveStripTab(two, 0, 1))).toEqual(["Two", "One", "Three"]);
    expect(labels(moveStripTab(two, 2, 0))).toEqual(["Three", "One", "Two"]);
    expect(labels(moveStripTab(two, 0, 2))).toEqual(["Two", "Three", "One"]);
    expect(labels(removeStripTab(two, 1))).toEqual(["One", "Three"]);
  });

  it("makes the set of tabs when there is none and does not save an empty one", () => {
    const flat = { ...emptyRecordPage(), components: [part("DETAILS", "only")] };
    const made = addStripTab(flat);

    expect(stripOf(made)).toHaveLength(1);
    expect(recordPageDefinitionOf(removeStripTab(made, 0)).components).toEqual([{ key: "only", type: "DETAILS" }]);
  });

  it("puts the files of an older page where the screen shows them, and only once", () => {
    const old = { ...emptyRecordPage(), components: [part("DETAILS", "only")] };
    const opened = forBuilder(old);

    expect(opened.pageFormat).toBe(2);
    expect(opened.components.map((one) => one.type)).toEqual(["DETAILS", "ATTACHMENTS"]);
    expect(forBuilder(opened).components).toHaveLength(2);
    // A page that says it places its files and has none shows none.
    expect(forBuilder({ ...old, pageFormat: 2 }).components).toHaveLength(1);
    expect(forBuilder({ ...page(), pageFormat: undefined }).components).toHaveLength(page().components.length);
    expect(attachmentsComponent(opened.components).key).toBe("attachments-2");
  });

  it("starts a new page with the details and the files on tabs of their own", () => {
    const definition = recordPageDefinitionOf(newRecordPage());

    expect(definition.pageFormat).toBe(2);
    expect(definition.layout).toBeUndefined();
    expect(definition.actions).toBeUndefined();
    expect(definition.components).toEqual([
      {
        key: "tabs-1",
        type: "TABS",
        tabs: [
          { label: "Details", components: [{ key: "details-1", type: "DETAILS" }] },
          { label: "Attachments", components: [{ key: "attachments-1", type: "ATTACHMENTS" }] },
        ],
      },
    ]);
  });

  it("keeps a chosen list of no buttons apart from the standard ones", () => {
    const none = { ...emptyRecordPage(), ownActions: true };

    expect(recordPageDefinitionOf(none).actions).toEqual([]);
    expect(recordPageDefinitionOf(emptyRecordPage()).actions).toBeUndefined();
    expect(componentDraftOf({ key: "f", type: "ATTACHMENTS", label: "Papers" }, 0).label).toBe("Papers");
  });
});
