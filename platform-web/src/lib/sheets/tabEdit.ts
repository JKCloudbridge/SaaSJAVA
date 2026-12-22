import { fromApi, toApi } from "./adapter";
import { newId } from "./ids";
import type { GridDoc, SheetLimits } from "./types";

/**
 * The author's edits of the tabs of a template, as pure functions over a document (ED1, ADR-0305): add, rename, move,
 * mark as information, remove, and freeze panes. Each returns the new document or the reason in plain words, like the edits
 * of `gridModel`; the server judges the whole document again on every save and is the only judge of the format. What is
 * written here is the convenience of saying "no" at once, never a rule of its own: a title that is refused here is
 * refused by the server in the same way.
 *
 * Every function works on the document as it would be written (`toApi`), so the order of the tabs, the parts the editor
 * does not know and the sheet the editor holds first are all kept. A document of one tab that has a tab added and removed
 * again is, byte for byte, the document it was.
 */

type Wire = Record<string, unknown>;

/** What an edit of the tabs gives: the new document, and the tab to open afterwards, or the reason it is refused. */
export type TabOutcome = { ok: true; doc: GridDoc; open: string; note?: string } | { ok: false; error: string };

const fail = (error: string): TabOutcome => ({ ok: false, error });

/** The most characters of a tab's title, as the format says (the schema `SheetDocument`). */
export const TITLE_MOST = 31;

/** What a spreadsheet program forbids in the name of a tab, so that a title can always be written to a file. */
const TITLE_FORBIDDEN = /[:\\/?*[\]]/;

/** The shape a new tab is made with: a fixed form that names its rows, or a sheet where the filler adds the rows. */
export type TabShape = "FIXED" | "ROWS";

/** How many columns (and, for a fixed form, rows) a new tab starts with: the same as the first tab of a new template. */
const STARTING_SIZE = 10;

const keyOf = (one: Wire): string => (typeof one.key === "string" ? one.key : "");

/** The name a person reads and a formula uses: the title, else the key. */
function nameOf(one: Wire): string {
  return typeof one.title === "string" && one.title.trim() !== "" ? one.title : keyOf(one);
}

function wireOf(doc: GridDoc): Wire[] {
  return toApi(doc).sheets;
}

/**
 * The document for these tabs, in this order, with the editor on the tab named. The order is remembered in `sheet.order`
 * and put back when the document is written, so the tab the editor holds first never moves another.
 */
function docOf(wire: readonly Wire[], focus: string, from: GridDoc): GridDoc {
  const target = wire.find((one) => keyOf(one) === focus) ?? wire[0];
  if (!target) {
    throw new Error("A document has at least one sheet");
  }
  // The labels belong to the whole document, not to a sheet: they are carried over as they were (L1, ADR-0306).
  const focused = fromApi({
    formatVersion: 2,
    sheets: [target, ...wire.filter((one) => one !== target)],
    labels: from.sheet.labels,
    labelSets: from.sheet.labelSets,
  });
  return wire.length > 1 ? { ...focused, sheet: { ...focused.sheet, order: wire.map(keyOf) } } : focused;
}

/**
 * The reason a title is refused, or null. The same rules as the server's (not empty, at most 31 characters, none of
 * `: \ / ? * [ ]`, no apostrophe at either end, and not the name of another tab whatever the capital letters).
 */
export function titleProblem(title: string, taken: readonly string[]): string | null {
  const text = title.trim();
  if (text === "") {
    return "Give the sheet a name.";
  }
  if (text.length > TITLE_MOST) {
    return `A sheet name has at most ${TITLE_MOST} characters.`;
  }
  if (TITLE_FORBIDDEN.test(text) || text.startsWith("'") || text.endsWith("'") || /[<>]/.test(text)) {
    return "A sheet name cannot contain : \\ / ? * [ ] < > and cannot start or end with an apostrophe.";
  }
  if (taken.some((name) => name.toLowerCase() === text.toLowerCase())) {
    return "Another sheet already has this name. A name is the same whatever its capital letters.";
  }
  return null;
}

/** The names of the tabs other than this one, for the check that two tabs never share a name. */
function otherNames(wire: readonly Wire[], key: string): string[] {
  return wire.filter((one) => keyOf(one) !== key).map(nameOf);
}

/** A name for a new tab that no tab has: "Sheet 2", "Sheet 3", and so on. */
export function suggestTitle(doc: GridDoc): string {
  const taken = wireOf(doc).map(nameOf);
  for (let n = taken.length + 1; ; n++) {
    const candidate = `Sheet ${n}`;
    if (titleProblem(candidate, taken) === null) {
      return candidate;
    }
  }
}

/**
 * The key of the next new tab: `t` and a number above every number any tab of this template ever had (the document's own
 * and the keys the server says a version stored), so a key never comes back for another tab. The server refuses a key an
 * earlier revision left out; this keeps an honest author from ever meeting that refusal.
 */
export function nextTabKey(doc: GridDoc, used: readonly string[]): string {
  let highest = 1;
  for (const key of [...wireOf(doc).map(keyOf), ...used]) {
    const match = /^t(\d+)$/.exec(key);
    if (match?.[1]) {
      highest = Math.max(highest, Number(match[1]));
    }
  }
  return `t${highest + 1}`;
}

/** What a new tab starts with: blank, in the shape asked for, never a copy of anything. */
function blankTab(key: string, title: string, shape: TabShape, limits: SheetLimits): Wire {
  const taken = new Set<string>();
  const make = (prefix: string): string => {
    const id = newId(prefix, taken);
    taken.add(id);
    return id;
  };
  const columns = Array.from({ length: Math.max(1, Math.min(STARTING_SIZE, limits.maxColumns)) }, (_, i) => ({
    id: make("c"),
    label: `Column ${i + 1}`,
    type: "text",
  }));
  const rows =
    shape === "FIXED"
      ? Array.from({ length: Math.max(1, Math.min(STARTING_SIZE, limits.maxRows)) }, () => ({ id: make("r") }))
      : [];
  return {
    key,
    title,
    dimension: shape === "FIXED" ? 2 : 1,
    rowsMode: shape === "FIXED" ? "FIXED" : "REPEATABLE",
    columns,
    headerRows: [],
    rows,
    cells: {},
    merges: [],
  };
}

/**
 * A new blank tab at the end. The document keeps working on the tab it worked on; `open` is the new tab for the screen to
 * go to. `used` is every key the server says any version of this template ever stored.
 */
export function addTab(
  doc: GridDoc,
  request: { title: string; shape: TabShape; used: readonly string[] },
  limits: SheetLimits,
): TabOutcome {
  const wire = wireOf(doc);
  const most = limits.maxSheets ?? 8;
  if (wire.length >= most) {
    return fail(`A template can have at most ${most} sheets.`);
  }
  const title = request.title.trim();
  const problem = titleProblem(title, wire.map(nameOf));
  if (problem) {
    return fail(problem);
  }
  const key = nextTabKey(doc, request.used);
  return { ok: true, doc: docOf([...wire, blankTab(key, title, request.shape, limits)], doc.sheet.key, doc), open: key };
}

/** Changes the title of a tab. The key never changes, so no formula, report column or place of a request is touched. */
export function renameTab(doc: GridDoc, key: string, title: string): TabOutcome {
  const wire = wireOf(doc);
  const target = wire.find((one) => keyOf(one) === key);
  if (!target) {
    return fail("This sheet does not exist.");
  }
  const text = title.trim();
  if (text === (typeof target.title === "string" ? target.title : "")) {
    return { ok: true, doc, open: doc.sheet.key };
  }
  const problem = titleProblem(text, otherNames(wire, key));
  if (problem) {
    return fail(problem);
  }
  return { ok: true, doc: docOf(wire.map((one) => (one === target ? { ...one, title: text } : one)), doc.sheet.key, doc), open: doc.sheet.key };
}

/** Moves a tab one place earlier (-1) or later (1) in the order the template stores. The order is part of the hash. */
export function moveTab(doc: GridDoc, key: string, delta: -1 | 1): TabOutcome {
  const wire = wireOf(doc);
  const at = wire.findIndex((one) => keyOf(one) === key);
  if (at < 0) {
    return fail("This sheet does not exist.");
  }
  const to = at + delta;
  if (to < 0 || to >= wire.length) {
    return fail(delta < 0 ? "This sheet is already the first." : "This sheet is already the last.");
  }
  const moved = [...wire];
  const [one] = moved.splice(at, 1);
  if (one) {
    moved.splice(to, 0, one);
  }
  return { ok: true, doc: docOf(moved, doc.sheet.key, doc), open: doc.sheet.key };
}

/**
 * Marks a tab as information only (nothing in it is filled in), or as filled in again. Whether the tab may be information
 * is the server's to say at save: it refuses stated input cells and a score cell.
 */
export function setTabInformation(doc: GridDoc, key: string, information: boolean): TabOutcome {
  const wire = wireOf(doc);
  const target = wire.find((one) => keyOf(one) === key);
  if (!target) {
    return fail("This sheet does not exist.");
  }
  const changed: Wire = { ...target };
  // A tab that is filled in states nothing: the stored form leaves the default out.
  delete changed.fillable;
  if (information) {
    changed.fillable = false;
  }
  return { ok: true, doc: docOf(wire.map((one) => (one === target ? changed : one)), doc.sheet.key, doc), open: doc.sheet.key };
}

/** Every `@{...}` reference of a stored formula names its tab in the fourth part. */
function readsSheet(formula: unknown, key: string): boolean {
  if (typeof formula !== "string") {
    return false;
  }
  for (const token of formula.matchAll(/@\{([^}]*)\}/g)) {
    if ((token[1] ?? "").split(",")[3]?.trim() === key) {
      return true;
    }
  }
  return false;
}

function formulasOf(sheet: Wire): unknown[] {
  const cells = typeof sheet.cells === "object" && sheet.cells !== null ? Object.values(sheet.cells as Wire) : [];
  const columns = Array.isArray(sheet.columns) ? (sheet.columns as unknown[]) : [];
  return [
    ...cells.map((cell) => (typeof cell === "object" && cell !== null ? (cell as Wire).formula : undefined)),
    ...columns.map((column) => (typeof column === "object" && column !== null ? (column as Wire).formula : undefined)),
  ];
}

/** What removing a tab takes with it, in plain words, for the question asked before it is done. */
export function removalSummary(doc: GridDoc, key: string): string {
  const target = wireOf(doc).find((one) => keyOf(one) === key);
  if (!target) {
    return "";
  }
  const count = (value: unknown): number => (Array.isArray(value) ? value.length : 0);
  const cells = typeof target.cells === "object" && target.cells !== null ? Object.keys(target.cells as Wire).length : 0;
  const part = (n: number, one: string): string => `${n} ${one}${n === 1 ? "" : "s"}`;
  return `${part(count(target.columns), "column")}, ${part(count(target.rows), "named row")} and ${part(cells, "cell")} with content.`;
}

/**
 * Takes a tab out of the draft. Refused, with the reason, for the last tab, for a tab that holds the score, for a tab with
 * for a tab that labels point into, and for a tab that a formula of another tab reads (the server refuses the last of these at save
 * too, as `formula_unknown_sheet`). The tab stays in the revisions that already have it. When the open tab is the one removed, the one
 * after it (else the one before) is open afterwards.
 */
export function removeTab(doc: GridDoc, key: string): TabOutcome {
  const wire = wireOf(doc);
  const at = wire.findIndex((one) => keyOf(one) === key);
  const target = wire[at];
  if (!target) {
    return fail("This sheet does not exist.");
  }
  if (wire.length <= 1) {
    return fail("A template needs at least one sheet.");
  }
  if (typeof target.score === "string") {
    return fail("This sheet holds the score of the template. Take the mark off its cell first.");
  }
  if ((doc.sheet.labels ?? []).some((label) => (label as Wire).sheet === key)) {
    return fail("Labels point into this sheet. Delete those labels first.");
  }
  if (wire.some((one) => one !== target && formulasOf(one).some((formula) => readsSheet(formula, key)))) {
    return fail("A formula on another sheet reads this sheet. Change or remove that formula first.");
  }
  const left = wire.filter((one) => one !== target);
  const next = left[Math.min(at, left.length - 1)];
  const open = doc.sheet.key === key ? keyOf(next ?? target) : doc.sheet.key;
  return { ok: true, doc: docOf(left, open, doc), open };
}

/**
 * The frozen panes of the tab the editor works on: how many rows (header rows first) and columns stay in view while the rest
 * scrolls. Nothing frozen leaves the stored sheet without the part. A count past the sheet is the server's to refuse.
 */
export function setFreeze(doc: GridDoc, rows: number, columns: number): TabOutcome {
  const whole = (value: number): number => (Number.isFinite(value) && value > 0 ? Math.floor(value) : 0);
  const stated = { rows: whole(rows), columns: whole(columns) };
  const sheet = { ...doc.sheet };
  delete sheet.freeze;
  if (stated.rows > 0 || stated.columns > 0) {
    sheet.freeze = stated;
  }
  return { ok: true, doc: { ...doc, sheet }, open: doc.sheet.key };
}

/** The most rows and columns that can be frozen in the open tab: the rows above the filler's and the columns it has. */
export function freezeRoom(doc: GridDoc): { rows: number; columns: number } {
  return {
    rows: doc.headerRows.length + (doc.dimension === 2 ? doc.rows.length : 0),
    columns: doc.columns.length,
  };
}
