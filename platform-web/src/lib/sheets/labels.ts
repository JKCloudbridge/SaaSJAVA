import type { GridDoc, OpResult } from "./types";

/**
 * Labels in the editor (L1, ADR-0306). A label names a cell, a series (a row or a column over the months of a period, or
 * over named points) or a list column; the set of labels is the template's measure set. The labels are parts of the
 * whole document that sit beside its sheets: the editor holds them in the extras of the sheet it works on (`labels` and
 * `labelSets`, verbatim as the server sent them) and these functions read and change them as one step of the history.
 *
 * <p>Every function is pure and answers a new document or the reason in words. None of them judges a label: the server's
 * validator does that on save, with a stable code and the place, and the browser shows its words. What is here only
 * proposes (a name from a text, an identifier, a list of rows) or keeps the extras tidy (a label that is taken out leaves
 * every set it was in).
 */

export type LabelKind = "cell" | "series" | "list";

export type LabelAxis = { type: "period"; months: number[] } | { type: "dimension"; names: string };

/** One label as the server stores it. Parts that do not go with the kind are absent. */
export interface Label {
  id: string;
  name: string;
  display: string;
  kind: LabelKind;
  sheet: string;
  row?: string;
  column?: string;
  points?: string[];
  axis?: LabelAxis;
  target?: { row?: string; column?: string };
  continues?: string;
  /** Use in header (R4): the header field this label's value is copied to at every approval. Only a cell label. */
  header?: HeaderField;
}

/** The header fields a label may fill. The server holds the rule; this is the one the screen draws. */
export type HeaderField = "score";

/** A group of labels, for example every KPI row of a sheet. */
export interface LabelSet {
  id: string;
  name: string;
  display: string;
  members: string[];
}

/** The labels of the template, in the order the document holds them. */
export function labelsOf(doc: GridDoc): Label[] {
  return (doc.sheet.labels ?? []) as Label[];
}

/** The sets of labels of the template. */
export function setsOf(doc: GridDoc): LabelSet[] {
  return (doc.sheet.labelSets ?? []) as LabelSet[];
}

/** The same document with these labels and sets; an empty list is absent, as the server writes it. */
export function withLabels(doc: GridDoc, labels: Label[], sets: LabelSet[]): GridDoc {
  const sheet = { ...doc.sheet };
  if (labels.length > 0) sheet.labels = labels;
  else delete sheet.labels;
  if (sets.length > 0) sheet.labelSets = sets;
  else delete sheet.labelSets;
  return { ...doc, sheet };
}

const ID_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789";

/** A new permanent identifier: a prefix and twelve random letters and digits (`lbl4c2fbd2cdf2b`), never reused. */
export function newId(prefix: "lbl" | "set", random: () => number = Math.random): string {
  let text = "";
  for (let i = 0; i < 12; i++) text += ID_CHARS[Math.floor(random() * ID_CHARS.length)];
  return prefix + text;
}

/** A name proposed from a text: lower case, letters and digits joined by underscores, starting with a letter. */
export function slug(text: string): string {
  const words = text
    .normalize("NFKD")
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, "_")
    .replace(/^_+|_+$/g, "");
  const named = /^[a-z]/.test(words) ? words : words === "" ? "label" : `l_${words}`;
  return named.slice(0, 40).replace(/_+$/, "") || "label";
}

/** The name, or the name with a number after it, that no label of the list has. */
export function uniqueName(base: string, taken: readonly string[]): string {
  const used = new Set(taken);
  if (!used.has(base)) return base;
  for (let n = 2; ; n++) {
    const suffix = `_${n}`;
    const candidate = base.slice(0, 40 - suffix.length) + suffix;
    if (!used.has(candidate)) return candidate;
  }
}

/** The labels of the sheet the editor works on that cover this cell, whatever their kind. */
export function labelsAtCell(doc: GridDoc, rowId: string, columnId: string): Label[] {
  return labelsOf(doc).filter((label) => label.sheet === doc.sheet.key && covers(label, rowId, columnId));
}

function covers(label: Label, rowId: string, columnId: string): boolean {
  switch (label.kind) {
    case "cell":
      return label.row === rowId && label.column === columnId;
    case "list":
      return label.column === columnId;
    case "series":
      if (label.row !== undefined) {
        return (label.row === rowId && (label.points ?? []).includes(columnId)) || label.target?.row === rowId;
      }
      return label.column === columnId && (label.points ?? []).includes(rowId);
  }
}

/**
 * The cells of the sheet that carry a marker, with the labels they have, each as "text, name x" (SE-3: the text people read and
 * the permanent short name, which is what a hover and a screen reader say): a cell label's cell, the
 * first point of a series and the first header cell of a list column. The first point is enough to say "this line is
 * labelled"; a marker on every point of a row would hide the numbers.
 */
export function markedCells(doc: GridDoc): Map<string, string[]> {
  const marks = new Map<string, string[]>();
  const add = (key: string, display: string, name: string) =>
    marks.set(key, [...(marks.get(key) ?? []), `${display} (name ${name})`]);
  const firstHeader = doc.headerRows[0]?.id ?? doc.rows[0]?.id;
  for (const label of labelsOf(doc)) {
    if (label.sheet !== doc.sheet.key) continue;
    if (label.kind === "cell" && label.row && label.column) add(`${label.row}:${label.column}`, label.display, label.name);
    else if (label.kind === "series" && label.row && label.points?.[0]) add(`${label.row}:${label.points[0]}`, label.display, label.name);
    else if (label.kind === "series" && label.column && label.points?.[0]) add(`${label.points[0]}:${label.column}`, label.display, label.name);
    else if (label.kind === "list" && label.column && firstHeader) add(`${firstHeader}:${label.column}`, label.display, label.name);
  }
  return marks;
}

/** A heading the sheet gave itself (`column_14`, `row_3`): never a good name for a label (SE-2). */
const GENERATED_HEADING = /^(column|row)[ _-]?\d+$/i;

/**
 * The text proposed for a new label of a cell (SE-2): the cell's own text; else the first text to the left in the same row
 * (the words of the row, in an uploaded form); else the nearest text above in the same column; else the row's or the
 * column's own heading, unless the sheet generated it. Never a heading such as `column_14`. A proposal only: the person
 * changes it, the server judges the name.
 */
export function proposeText(doc: GridDoc, rowId: string, columnId: string): string {
  const text = (row: string, column: string) => textAt(doc, row, column).trim();
  const own = text(rowId, columnId);
  if (own !== "") return own;
  const across = doc.columns.findIndex((column) => column.id === columnId);
  for (let i = across - 1; i >= 0; i--) {
    const found = text(rowId, doc.columns[i]?.id ?? "");
    if (found !== "") return found;
  }
  const lines = [...doc.headerRows, ...doc.rows];
  const down = lines.findIndex((row) => row.id === rowId);
  for (let i = down - 1; i >= 0; i--) {
    const found = text(lines[i]?.id ?? "", columnId);
    if (found !== "") return found;
  }
  const headings = [lines[down]?.label, doc.columns[across]?.label].map((one) => (one ?? "").trim());
  return headings.find((one) => one !== "" && !GENERATED_HEADING.test(one)) ?? "";
}

/** What a label points at, in words a person reads: the row and the column by their names. */
export function placeWords(doc: GridDoc, label: Label): string {
  const columnName = (id: string | undefined) => doc.columns.find((column) => column.id === id)?.label || "a column";
  const rowName = (id: string | undefined) =>
    [...doc.headerRows, ...doc.rows].find((row) => row.id === id)?.label || "a row";
  if (label.sheet !== doc.sheet.key) return `On another sheet (${label.sheet})`;
  switch (label.kind) {
    case "cell":
      return `${rowName(label.row)} · ${columnName(label.column)}`;
    case "list":
      return `Column ${columnName(label.column)}`;
    case "series":
      return label.row !== undefined
        ? `Row ${rowName(label.row)}, ${label.points?.length ?? 0} columns`
        : `Column ${columnName(label.column)}, ${label.points?.length ?? 0} rows`;
  }
}

/** The labels with this one added; the server judges the name, the place and the rest on save. */
export function addLabel(doc: GridDoc, label: Label): OpResult {
  // A header field has one label in a template: a new label that uses it takes the tick from the label that had it,
  // in the same step, so adding and ticking are one change of the history (SE-7).
  const others = label.header
    ? labelsOf(doc).map((one) => {
        if (one.header !== label.header) return one;
        const next = { ...one };
        delete next.header;
        return next;
      })
    : labelsOf(doc);
  return { ok: true, doc: withLabels(doc, [...others, label], setsOf(doc)), note: "Label added." };
}

/** Adds several labels as one step (the helper's proposal once the person confirmed it). */
export function addLabels(doc: GridDoc, added: Label[]): OpResult {
  if (added.length === 0) return { ok: false, error: "There is nothing to add." };
  return {
    ok: true,
    doc: withLabels(doc, [...labelsOf(doc), ...added], setsOf(doc)),
    note: `${added.length} label${added.length === 1 ? "" : "s"} added.`,
  };
}

/** Renames a label: its name for reports and its display text. The identifier never changes, so nothing breaks. */
export function renameLabel(doc: GridDoc, id: string, change: { name?: string; display?: string }): OpResult {
  if (!labelsOf(doc).some((label) => label.id === id)) return { ok: false, error: "That label does not exist." };
  const labels = labelsOf(doc).map((label) =>
    label.id === id ? { ...label, name: change.name ?? label.name, display: change.display ?? label.display } : label,
  );
  return { ok: true, doc: withLabels(doc, labels, setsOf(doc)) };
}

/** Takes a label out, and out of every set that held it. */
export function removeLabel(doc: GridDoc, id: string): OpResult {
  if (!labelsOf(doc).some((label) => label.id === id)) return { ok: false, error: "That label does not exist." };
  const sets = setsOf(doc).map((set) => ({ ...set, members: set.members.filter((member) => member !== id) }));
  return {
    ok: true,
    doc: withLabels(doc, labelsOf(doc).filter((label) => label.id !== id), sets),
    note: "Label deleted.",
  };
}

/** Says that a label continues a label of an earlier Revision (so its values stay one series), or takes that back. */
export function setContinues(doc: GridDoc, id: string, continues: string | null): OpResult {
  if (!labelsOf(doc).some((label) => label.id === id)) return { ok: false, error: "That label does not exist." };
  const labels = labelsOf(doc).map((label) => {
    if (label.id !== id) return label;
    const next = { ...label };
    delete next.continues;
    if (continues) next.continues = continues;
    return next;
  });
  return { ok: true, doc: withLabels(doc, labels, setsOf(doc)) };
}

/**
 * Uses a cell label in the header (R4), or takes that back. A header field has one label in a template, so ticking
 * another label moves the tick to it. Only a label of one cell can be used; the server judges the cell itself (it must hold
 * a number) when the draft is saved.
 */
export function setHeader(doc: GridDoc, id: string, header: HeaderField | null): OpResult {
  const label = labelsOf(doc).find((one) => one.id === id);
  if (!label) return { ok: false, error: "That label does not exist." };
  if (header && label.kind !== "cell") {
    return { ok: false, error: "Only a label of one cell can be used in the header." };
  }
  const labels = labelsOf(doc).map((one) => {
    if (one.id === id) {
      const next = { ...one };
      delete next.header;
      if (header) next.header = header;
      return next;
    }
    if (header && one.header === header) {
      const next = { ...one };
      delete next.header;
      return next;
    }
    return one;
  });
  return { ok: true, doc: withLabels(doc, labels, setsOf(doc)) };
}

/** Makes a set of labels. */
export function addSet(doc: GridDoc, set: LabelSet): OpResult {
  return { ok: true, doc: withLabels(doc, labelsOf(doc), [...setsOf(doc), set]), note: "Set added." };
}

/** Changes the name, the display text and the members of a set. */
export function changeSet(doc: GridDoc, id: string, change: Partial<Omit<LabelSet, "id">>): OpResult {
  if (!setsOf(doc).some((set) => set.id === id)) return { ok: false, error: "That set does not exist." };
  return {
    ok: true,
    doc: withLabels(
      doc,
      labelsOf(doc),
      setsOf(doc).map((set) => (set.id === id ? { ...set, ...change } : set)),
    ),
  };
}

/** Takes a set out; its labels stay. */
export function removeSet(doc: GridDoc, id: string): OpResult {
  return {
    ok: true,
    doc: withLabels(doc, labelsOf(doc), setsOf(doc).filter((set) => set.id !== id)),
    note: "Set deleted.",
  };
}

// ---- the helper that labels many rows at once: it only proposes ----

const MONTH_WORDS = ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"];

/** The calendar month (1 to 12) a header text names (`Apr`, `April-26`, `04`), or null when it names none. */
export function parseMonth(text: string | null | undefined): number | null {
  const value = (text ?? "").trim().toLowerCase();
  if (value === "") return null;
  const word = MONTH_WORDS.indexOf(value.slice(0, 3));
  if (word >= 0 && /^[a-z]+([^a-z].*)?$/.test(value)) return word + 1;
  const number = /^(\d{1,2})$/.exec(value);
  if (number) {
    const month = Number(number[1]);
    return month >= 1 && month <= 12 ? month : null;
  }
  return null;
}

/** What the person told the helper. */
export interface RowsRequest {
  /** The column that holds the name of each row. */
  nameColumn: string;
  /** The columns that hold the months, in order. */
  pointColumns: string[];
  /** The row whose cells under those columns name the months, or null to number them 1, 2, 3… in order. */
  monthRow: string | null;
  /** The first month of the financial year (1 to 12): a month of the header becomes month 1 to 12 of the period. */
  startMonth: number;
  /** How many rows below a labelled row its target row is (0 for none, 1 for the next row). */
  targetOffset: number;
}

/** One label the helper proposes, with the reason it was left out when it was. */
export interface Proposal {
  label: Label | null;
  display: string;
  skipped?: string;
}

/** The text of a cell that holds fixed text, or an empty text. */
export function textAt(doc: GridDoc, rowId: string, columnId: string): string {
  const value = doc.cells[`${rowId}:${columnId}`]?.value;
  return typeof value === "string" ? value : "";
}

/**
 * Proposes one series label for each row that has a name in the name column: its points are the chosen columns, its
 * months come from the month header (month 1 to 12 of the period, so one template serves every year) and its target is
 * the row a fixed number of rows below, which is then not labelled itself. Nothing is saved: the person sees the list,
 * and the server judges every label when the draft is saved.
 */
export function proposeRows(doc: GridDoc, request: RowsRequest, random: () => number = Math.random): Proposal[] {
  const taken = labelsOf(doc).map((label) => label.name);
  const covered = new Set<string>();
  const proposals: Proposal[] = [];
  const months = monthsOf(doc, request);
  doc.rows.forEach((row, index) => {
    if (covered.has(row.id)) return;
    const display = textAt(doc, row.id, request.nameColumn).trim();
    if (display === "") return;
    const target = request.targetOffset > 0 ? doc.rows[index + request.targetOffset] : undefined;
    if (request.targetOffset > 0 && !target) {
      proposals.push({ label: null, display, skipped: "There is no target row below it." });
      return;
    }
    if (target) covered.add(target.id);
    const name = uniqueName(slug(display), taken);
    taken.push(name);
    proposals.push({
      display,
      label: {
        id: newId("lbl", random),
        name,
        display,
        kind: "series",
        sheet: doc.sheet.key,
        row: row.id,
        points: [...request.pointColumns],
        axis: { type: "period", months },
        ...(target ? { target: { row: target.id } } : {}),
      },
    });
  });
  return proposals;
}

/** The month of the period (1 to 12) of each point column, from the month header when it can be read. */
export function monthsOf(doc: GridDoc, request: RowsRequest): number[] {
  const numbered = request.pointColumns.map((_, i) => (i % 12) + 1);
  if (request.monthRow === null) return numbered;
  const calendar = request.pointColumns.map((column) => parseMonth(textAt(doc, request.monthRow as string, column)));
  if (calendar.some((month) => month === null)) return numbered;
  const months = (calendar as number[]).map((month) => ((month - request.startMonth + 12) % 12) + 1);
  return new Set(months).size === months.length ? months : numbered;
}
