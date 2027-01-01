import { nextKey } from "./pageTabs";
import {
  allComponents,
  emptyComponent,
  emptyRecordPage,
  type AnyComponentType,
  type ComponentDraft,
  type RecordPageDraft,
  type RuleDraft,
  type TabDraft,
} from "./recordPageDraft";
import { insertAt, move, removeAt, updateAt } from "./reorder";

/**
 * A record page as the builder sees it (ADR-0325): the places of the screen, the parts in each and what a drop or a
 * button does to them. The draft stays the stored shape (one list of components, tabs inside TABS components), so what
 * a page holds is never rewritten just by looking at it; a place is only a way of reading that list, the same way the
 * server reads it: the parts of the side panel, the others before the first tabs and after them, and one strip of tabs
 * however many TABS components there are.
 */

export type Place =
  | { area: "header" }
  | { area: "above" }
  | { area: "tab"; tab: number }
  | { area: "below" }
  | { area: "side" };

export function placeKey(place: Place): string {
  return place.area === "tab" ? `tab:${place.tab}` : place.area;
}

export function placeOfKey(key: string): Place | undefined {
  if (key === "header" || key === "above" || key === "below" || key === "side") {
    return { area: key };
  }
  const tab = /^tab:(\d+)$/.exec(key);
  return tab ? { area: "tab", tab: Number(tab[1]) } : undefined;
}

/** A tab of the one strip: which component holds it, and where in that component. */
export interface StripTab {
  owner: number;
  at: number;
  tab: TabDraft;
}

export function stripOf(draft: RecordPageDraft): StripTab[] {
  return draft.components.flatMap((component, owner) =>
    component.type === "TABS" ? component.tabs.map((tab, at) => ({ owner, at, tab })) : [],
  );
}

/** Where the first tabs stand in the list: parts after it are below them. -1: the page has no tab. */
function splitOf(draft: RecordPageDraft): number {
  return draft.components.findIndex((component) => component.type === "TABS" && component.tabs.length > 0);
}

/** The positions in the list of the parts of a place outside the tabs. */
function looseIndexes(draft: RecordPageDraft, area: "above" | "below" | "side"): number[] {
  const split = splitOf(draft);
  return draft.components.flatMap((component, index) => {
    if (component.type === "TABS" || component.type === "HEADER") {
      return [];
    }
    if (component.region === "SIDEBAR") {
      return area === "side" ? [index] : [];
    }
    const below = split >= 0 && index > split;
    return area === (below ? "below" : "above") ? [index] : [];
  });
}

export function headerOf(draft: RecordPageDraft): ComponentDraft | undefined {
  return draft.components.find((component) => component.type === "HEADER");
}

export function partsAt(draft: RecordPageDraft, place: Place): ComponentDraft[] {
  if (place.area === "header") {
    const header = headerOf(draft);
    return header ? [header] : [];
  }
  if (place.area === "tab") {
    return stripOf(draft)[place.tab]?.tab.components ?? [];
  }
  return looseIndexes(draft, place.area).map((index) => draft.components[index] as ComponentDraft);
}

/** Every place the page has now. "Below the tabs" exists only while there are tabs. */
export function placesOf(draft: RecordPageDraft): Place[] {
  const strip = stripOf(draft);
  return [
    { area: "above" },
    ...strip.map((_, tab): Place => ({ area: "tab", tab })),
    ...(strip.length > 0 ? [{ area: "below" } as Place] : []),
    { area: "side" },
  ];
}

export function placeName(draft: RecordPageDraft, place: Place): string {
  switch (place.area) {
    case "header":
      return "Header";
    case "above":
      return stripOf(draft).length > 0 ? "Above the tabs" : "Main part";
    case "tab":
      return `Inside ${stripOf(draft)[place.tab]?.tab.label || `tab ${place.tab + 1}`}`;
    case "below":
      return "Below the tabs";
    case "side":
      return "Side panel";
  }
}

/** The part with this key and the place it stands in. */
export function locate(
  draft: RecordPageDraft,
  key: string,
): { part: ComponentDraft; place: Place; index: number } | undefined {
  for (const place of [{ area: "header" } as Place, ...placesOf(draft)]) {
    const parts = partsAt(draft, place);
    const index = parts.findIndex((part) => part.key === key);
    const part = parts[index];
    if (part) {
      return { part, place, index };
    }
  }
  return undefined;
}

/** The header holds the header and nothing else does; tabs are made by the tab controls, never placed as a part. */
export function accepts(place: Place, type: AnyComponentType): boolean {
  if (type === "TABS") {
    return false;
  }
  return place.area === "header" ? type === "HEADER" : type !== "HEADER";
}

function changeOwner(
  draft: RecordPageDraft,
  owner: number,
  change: (tabs: TabDraft[]) => TabDraft[],
): RecordPageDraft {
  return {
    ...draft,
    components: draft.components.map((one, index) => (index === owner ? { ...one, tabs: change(one.tabs) } : one)),
  };
}

/** Puts a part into a place, before the part at `at` or at the end. A place that does not take it leaves the page. */
export function insertPart(draft: RecordPageDraft, place: Place, part: ComponentDraft, at?: number): RecordPageDraft {
  if (!accepts(place, part.type)) {
    return draft;
  }
  if (place.area === "header") {
    return headerOf(draft)
      ? draft
      : { ...draft, components: [{ ...part, region: "MAIN" }, ...draft.components] };
  }
  if (place.area === "tab") {
    const found = stripOf(draft)[place.tab];
    return found
      ? changeOwner(draft, found.owner, (tabs) =>
          updateAt(tabs, found.at, (tab) => ({
            ...tab,
            components: insertAt(tab.components, { ...part, region: "MAIN" }, at),
          })),
        )
      : draft;
  }
  const placed: ComponentDraft = { ...part, region: place.area === "side" ? "SIDEBAR" : "MAIN" };
  const indexes = looseIndexes(draft, place.area);
  const before = at === undefined ? undefined : indexes[at];
  const split = splitOf(draft);
  const end = place.area === "above" && split >= 0 ? split : draft.components.length;
  return { ...draft, components: insertAt(draft.components, placed, before ?? end) };
}

export function removePart(draft: RecordPageDraft, key: string): RecordPageDraft {
  return {
    ...draft,
    components: draft.components
      .filter((component) => component.type === "TABS" || component.key !== key)
      .map((component) =>
        component.type === "TABS"
          ? {
              ...component,
              tabs: component.tabs.map((tab) => ({
                ...tab,
                components: tab.components.filter((inner) => inner.key !== key),
              })),
            }
          : component,
      ),
  };
}

/** Moves a part to a place, before the part that is at `at` there now, or to its end. */
export function movePart(draft: RecordPageDraft, key: string, place: Place, at?: number): RecordPageDraft {
  const found = locate(draft, key);
  if (!found || !accepts(place, found.part.type)) {
    return draft;
  }
  // Later in the same list: it is one shorter once the part is taken out.
  const later = at !== undefined && placeKey(found.place) === placeKey(place) && found.index < at;
  return insertPart(removePart(draft, key), place, found.part, later ? at - 1 : at);
}

export function nudgePart(draft: RecordPageDraft, key: string, delta: -1 | 1): RecordPageDraft {
  const found = locate(draft, key);
  if (!found) {
    return draft;
  }
  const to = found.index + delta;
  if (to < 0 || to >= partsAt(draft, found.place).length) {
    return draft;
  }
  return movePart(draft, key, found.place, delta > 0 ? to + 1 : to);
}

export function changePart(draft: RecordPageDraft, key: string, next: ComponentDraft): RecordPageDraft {
  const swap = (component: ComponentDraft) => (component.key === key ? next : component);
  return {
    ...draft,
    components: draft.components.map((component) =>
      component.type === "TABS"
        ? { ...component, tabs: component.tabs.map((tab) => ({ ...tab, components: tab.components.map(swap) })) }
        : swap(component),
    ),
  };
}

/** A new tab at the end of the strip; the TABS component is made when the page has none. */
export function addStripTab(draft: RecordPageDraft, label?: string): RecordPageDraft {
  const owners = draft.components.flatMap((component, index) => (component.type === "TABS" ? [index] : []));
  const owner = owners[owners.length - 1];
  const tab: TabDraft = { label: label || `Tab ${stripOf(draft).length + 1}`, components: [] };
  if (owner === undefined) {
    const tabs = { ...emptyComponent("TABS", 0), key: nextKey(draft.components, "tabs"), tabs: [tab] };
    return { ...draft, components: [...draft.components, tabs] };
  }
  return changeOwner(draft, owner, (tabs) => [...tabs, tab]);
}

export function renameStripTab(draft: RecordPageDraft, index: number, label: string): RecordPageDraft {
  const found = stripOf(draft)[index];
  return found
    ? changeOwner(draft, found.owner, (tabs) => updateAt(tabs, found.at, (tab) => ({ ...tab, label })))
    : draft;
}

export function removeStripTab(draft: RecordPageDraft, index: number): RecordPageDraft {
  const found = stripOf(draft)[index];
  return found ? changeOwner(draft, found.owner, (tabs) => removeAt(tabs, found.at)) : draft;
}

/** Gives a tab the position `to` of the strip. */
export function moveStripTab(draft: RecordPageDraft, from: number, to: number): RecordPageDraft {
  const strip = stripOf(draft);
  const source = strip[from];
  const target = strip[to];
  if (!source || !target || from === to) {
    return draft;
  }
  if (source.owner === target.owner) {
    return changeOwner(draft, source.owner, (tabs) => move(tabs, source.at, target.at));
  }
  const without = changeOwner(draft, source.owner, (tabs) => removeAt(tabs, source.at));
  return changeOwner(without, target.owner, (tabs) =>
    insertAt(tabs, source.tab, from < to ? target.at + 1 : target.at),
  );
}

export function setTabsRule(draft: RecordPageDraft, owner: number, rule: RuleDraft): RecordPageDraft {
  return {
    ...draft,
    components: draft.components.map((one, index) => (index === owner ? { ...one, rule } : one)),
  };
}

export function hasPart(draft: RecordPageDraft, type: AnyComponentType): boolean {
  return allComponents(draft.components).some((component) => component.type === type);
}

export function headerComponent(page: readonly ComponentDraft[]): ComponentDraft {
  return { ...emptyComponent("HEADER", 0), key: nextKey(page, "header") };
}

/** The part of one fill-in tab the object declares (ADR-0333). */
export function fillComponent(page: readonly ComponentDraft[], tab: string): ComponentDraft {
  return { ...emptyComponent("FILL", 0), key: nextKey(page, "fill"), fillTab: tab };
}

export function attachmentsComponent(page: readonly ComponentDraft[]): ComponentDraft {
  return { ...emptyComponent("ATTACHMENTS", 0), key: nextKey(page, "attachments") };
}

/**
 * A stored page as the builder starts from it. A page from before attachments were a part shows the files at the bottom;
 * the builder puts the part there, so it is seen, can be moved or taken out, and is not lost by saving. Every page the
 * builder saves says that it places its files itself.
 */
export function forBuilder(draft: RecordPageDraft): RecordPageDraft {
  const placed = draft.pageFormat === 2 || hasPart(draft, "ATTACHMENTS");
  return {
    ...draft,
    pageFormat: 2,
    components: placed ? draft.components : [...draft.components, attachmentsComponent(draft.components)],
  };
}

/** A new page starts like the platform's own: the details on one tab and the files on another. */
export function newRecordPage(): RecordPageDraft {
  const details = { ...emptyComponent("DETAILS", 0), key: "details-1" };
  const files = { ...emptyComponent("ATTACHMENTS", 0), key: "attachments-1" };
  return {
    ...emptyRecordPage(),
    pageFormat: 2,
    components: [
      {
        ...emptyComponent("TABS", 0),
        key: "tabs-1",
        tabs: [
          { label: "Details", components: [details] },
          { label: "Attachments", components: [files] },
        ],
      },
    ],
  };
}
