import { fromApi, toApi } from "./adapter";
import type { GridDoc } from "./types";

/**
 * One tab of a template as a document of its own, to read (SH7): the print view draws it, and nothing here is saved.
 * The name a person reads is the tab's title, else its key.
 */
export interface TabDoc {
  /** The permanent key of the tab. */
  key: string;
  /** What the tab is called on the screen. */
  name: string;
  /** False for an information tab: nothing in it is filled in. */
  fillable: boolean;
  doc: GridDoc;
}

/**
 * The tabs after the first, each read from what the editor keeps of it (`doc.sheet.otherSheets`). A memo that depends only
 * on that list is not redone for every edit of the first tab.
 */
export function otherTabDocs(otherSheets: readonly unknown[] | undefined): TabDoc[] {
  return (otherSheets ?? []).map((raw): TabDoc => {
    const read = fromApi({ formatVersion: 2, sheets: [raw] });
    return { key: read.sheet.key, name: read.sheet.title ?? read.sheet.key, fillable: read.sheet.fillable !== false, doc: read };
  });
}

/**
 * The tabs of the document a screen holds, in the order the document stores them. The first held is the document the editor
 * works on, whichever tab it is; each of the others is read from what the editor keeps of it, so the print view can draw all
 * of them. The documents of the other tabs are for reading and are never written back from here.
 */
export function tabDocs(doc: GridDoc): TabDoc[] {
  const first: TabDoc = {
    key: doc.sheet.key,
    name: doc.sheet.title ?? doc.sheet.key,
    fillable: doc.sheet.fillable !== false,
    doc,
  };
  const all = [first, ...otherTabDocs(doc.sheet.otherSheets)];
  const order = doc.sheet.order;
  if (!order) {
    return all;
  }
  const at = (tab: TabDoc) => {
    const found = order.indexOf(tab.key);
    return found < 0 ? order.length : found;
  };
  return all.map((tab, index) => ({ tab, index })).sort((a, b) => at(a.tab) - at(b.tab) || a.index - b.index).map((x) => x.tab);
}

/**
 * The same document with another tab as the one the editor works on (SH7). Every tab is put back in the document's own order
 * when it is written (`sheet.order`), so choosing a tab changes nothing in what would be saved. An unknown key leaves the
 * document as it is.
 */
export function focusTab(doc: GridDoc, key: string): GridDoc {
  if (doc.sheet.key === key) {
    return doc;
  }
  const wire = toApi(doc).sheets;
  const target = wire.find((one) => one.key === key);
  if (!target) {
    return doc;
  }
  const focused = fromApi({
    formatVersion: 2,
    sheets: [target, ...wire.filter((one) => one !== target)],
    labels: doc.sheet.labels,
    labelSets: doc.sheet.labelSets,
  });
  // fromApi saw the sheets in the order they were given here, which put the target first: the document's order is the one
  // the sheets had before.
  return { ...focused, sheet: { ...focused.sheet, order: wire.map((one) => String(one.key)) } };
}

/** The facts about a tab that a strip needs and a whole document does not: its key, name and whether it takes a fill-in. */
export interface TabName {
  key: string;
  name: string;
  fillable: boolean;
}

/**
 * The key, name and kind of every tab of the document the editor holds, in the order the document stores them, read from the
 * parts the editor keeps without opening any of them (SH7). Cheap enough to ask on every draw.
 */
export function tabNames(doc: GridDoc): TabName[] {
  const named = (raw: unknown): TabName | null => {
    const one = (typeof raw === "object" && raw !== null ? raw : {}) as Record<string, unknown>;
    if (typeof one.key !== "string") return null;
    const title = typeof one.title === "string" && one.title.trim() !== "" ? one.title : one.key;
    return { key: one.key, name: title, fillable: one.fillable !== false };
  };
  const all: TabName[] = [
    { key: doc.sheet.key, name: doc.sheet.title ?? doc.sheet.key, fillable: doc.sheet.fillable !== false },
  ];
  for (const raw of doc.sheet.otherSheets ?? []) {
    const found = named(raw);
    if (found) all.push(found);
  }
  const order = doc.sheet.order;
  if (!order) return all;
  const at = (tab: TabName) => {
    const found = order.indexOf(tab.key);
    return found < 0 ? order.length : found;
  };
  return all.map((tab, index) => ({ tab, index })).sort((a, b) => at(a.tab) - at(b.tab) || a.index - b.index).map((x) => x.tab);
}
