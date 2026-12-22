import type { FillTab } from "./fillApi";

/**
 * What the tab strip under the grid needs (SH7, ADR-0264): the words of the small tags a tab carries, which tab is open,
 * how the keys move between tabs and how the open tab is written in the address. The counts and the facts behind a tag are
 * the server's; this module only turns them into words and decides nothing.
 */

/** A small mark on a tab: the short text, the sentence for a screen reader and a hover, and how it is drawn. */
export interface StripTag {
  text: string;
  words: string;
  tone: "plain" | "warn" | "info";
}

/** One tab as the strip draws it. */
export interface StripTab {
  key: string;
  /** The title of the tab, else its key. */
  name: string;
  tags: StripTag[];
}

/** What the server says about a tab of a template version, as far as the strip uses it. */
export interface VersionTabFacts {
  key: string;
  title?: string | null;
  fillable: boolean;
  reviewer: boolean;
}

/** The name a tab is shown by: its title, else its key. */
export function tabLabel(tab: { key: string; title?: string | null }): string {
  return tab.title && tab.title.trim() !== "" ? tab.title : tab.key;
}

const INFO: StripTag = { text: "info", words: "Information only: nothing is filled in on this sheet.", tone: "info" };
const REVIEWER: StripTag = { text: "reviewer", words: "The reviewer fills in cells on this sheet.", tone: "plain" };

/** The tags of a tab of a template: an information tab, and a tab where the reviewer types. */
export function versionTags(tab: VersionTabFacts): StripTag[] {
  const out: StripTag[] = [];
  if (!tab.fillable) {
    out.push(INFO);
  } else if (tab.reviewer) {
    out.push(REVIEWER);
  }
  return out;
}

/**
 * The tags of a tab of a fill-in, from what the server says: the number of required cells still empty, an information tab,
 * a tab where the reviewer types, and a tab that holds something the last save refused.
 */
export function fillTags(tab: FillTab, refused = false): StripTag[] {
  const out: StripTag[] = [];
  if (!tab.fillable) {
    out.push(INFO);
    return out;
  }
  if (tab.requiredEmpty > 0) {
    out.push({
      text: `${tab.requiredEmpty} to fill in`,
      words:
        tab.requiredEmpty === 1
          ? "1 required cell on this sheet is still empty."
          : `${tab.requiredEmpty} required cells on this sheet are still empty.`,
      tone: "warn",
    });
  }
  if (tab.reviewer) {
    out.push(REVIEWER);
  }
  if (refused) {
    out.push({ text: "refused", words: "The server refused something on this sheet when it was last saved.", tone: "warn" });
  }
  return out;
}

/** The key of the tab to open: the one the address asks for when the template has it, else the first. */
export function chooseTab(keys: readonly string[], wanted: string | undefined): string {
  return wanted !== undefined && keys.includes(wanted) ? wanted : (keys[0] ?? "");
}

/** Which tab a key press moves to from `from`: the next or previous (it does not wrap), the first or the last; null for any other key. */
export function nextKey(keys: readonly string[], from: string, press: string): string | null {
  const at = keys.indexOf(from);
  if (at < 0) {
    return null;
  }
  switch (press) {
    case "ArrowRight":
    case "ArrowDown":
      return keys[Math.min(at + 1, keys.length - 1)] ?? null;
    case "ArrowLeft":
    case "ArrowUp":
      return keys[Math.max(at - 1, 0)] ?? null;
    case "Home":
      return keys[0] ?? null;
    case "End":
      return keys[keys.length - 1] ?? null;
    default:
      return null;
  }
}

/**
 * The address of the page with the open tab written in it (`?sheet=<key>`), every other part of the address kept, so a link
 * opens the tab and the back button returns to the one before.
 */
export function addressWithSheet(pathname: string, search: string, key: string): string {
  const query = new URLSearchParams(search);
  query.set("sheet", key);
  return `${pathname}?${query.toString()}`;
}
