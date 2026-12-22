import { referenceToken } from "./parse";
import { DEFAULT_BOUNDS, FormulaRefused } from "./types";

/**
 * Translates between the text a spreadsheet program writes (`SUM(D4:D9)`) and the stored form in which every reference
 * names its column and row by permanent identifier (SH2, ADR-0252). It is a scanner, not a parser: it skips text
 * constants, rewrites each plain reference, and refuses a reference outside the sheet, another file, a name, the
 * characters `@ { [ ! '` and a text that is not closed. A reference to another sheet of the same template, typed the way a
 * spreadsheet program writes it (`Data!B4`, `'Supplier data'!B4:C9`), is rewritten to that sheet's identifiers and its
 * key (SH7, ADR-0264). Inserting, moving or removing a row or column rewrites no stored formula; only the text drawn
 * back changes. The server has the same translators.
 */

/**
 * What the translators need to know about the sheet.
 *
 * `columnIds`: position 0 is column A. `rowIds`: the rows that have an identifier, in order (the header rows, then the
 * named rows of a sheet that names its rows). `growing`: the filler adds all the rows, so the body rows follow the
 * header rows and have no identifier. `bodyRows`: how many body rows are drawn now.
 */
export interface Layout {
  columnIds: readonly string[];
  rowIds: readonly string[];
  growing: boolean;
  bodyRows: number;
}

/**
 * Another sheet of the same template as the translators see it: the key a stored formula names, the name an author types
 * for it (its title, or its key when it has none), and its columns and rows.
 */
export interface Other {
  key: string;
  name: string;
  layout: Layout;
}

const MOST_ROW = 9_999_999;

const isLetter = (c: string): boolean => (c >= "a" && c <= "z") || (c >= "A" && c <= "Z");
const isDigit = (c: string): boolean => c >= "0" && c <= "9";
const wordChar = (c: string): boolean => isLetter(c) || isDigit(c) || c === "_" || c === ".";

function wordStart(s: string, i: number): boolean {
  const c = s.charAt(i);
  if (!(isLetter(c) || c === "$" || c === "_")) return false;
  if (i === 0) return true;
  const before = s.charAt(i - 1);
  return !(wordChar(before) || before === "$");
}

function endOfText(s: string, start: number): number {
  for (let k = start + 1; k < s.length; k++) {
    if (s.charAt(k) === '"') {
      if (s.charAt(k + 1) === '"') {
        k++;
        continue;
      }
      return k + 1;
    }
  }
  throw new FormulaRefused("unclosed_text");
}

/** The letters of a column from its 0-based position. */
export function letters(index: number): string {
  let s = "";
  for (let n = index + 1; n > 0; n = Math.floor((n - 1) / 26)) s = String.fromCharCode(65 + ((n - 1) % 26)) + s;
  return s;
}

function columnIndex(text: string): number {
  let value = 0;
  for (const c of text.toUpperCase()) value = value * 26 + c.charCodeAt(0) - 64;
  return value - 1;
}

interface Found {
  end: number;
  column: number;
  row: number;
  absoluteColumn: boolean;
  absoluteRow: boolean;
}

/** A plain reference (`A1`, `$A$1`) that starts at the position, or null. */
function referenceAt(s: string, i: number): Found | null {
  if (!wordStart(s, i)) return null;
  let k = i;
  let absoluteColumn = false;
  if (s.charAt(k) === "$") {
    absoluteColumn = true;
    k++;
  }
  const lettersStart = k;
  while (k < s.length && isLetter(s.charAt(k)) && k - lettersStart < 3) k++;
  if (k === lettersStart) return null;
  const lettersEnd = k;
  let absoluteRow = false;
  if (s.charAt(k) === "$") {
    absoluteRow = true;
    k++;
  }
  const digitsStart = k;
  while (k < s.length && isDigit(s.charAt(k)) && k - digitsStart < 7) k++;
  if (k === digitsStart) return null;
  const next = s.charAt(k);
  if (next !== "" && (isLetter(next) || isDigit(next) || next === "_" || next === "(" || next === ".")) return null;
  return {
    end: k,
    column: columnIndex(s.slice(lettersStart, lettersEnd)),
    row: Number(s.slice(digitsStart, k)),
    absoluteColumn,
    absoluteRow,
  };
}

function growingRange(a: Found, b: Found, layout: Layout): boolean {
  const first = layout.rowIds.length + 1;
  const last = layout.rowIds.length + layout.bodyRows;
  return (
    layout.growing &&
    layout.bodyRows >= 1 &&
    a.column === b.column &&
    a.column < layout.columnIds.length &&
    !a.absoluteRow &&
    !b.absoluteRow &&
    !a.absoluteColumn &&
    !b.absoluteColumn &&
    a.row === first &&
    b.row === last
  );
}

function token(found: Found, row: number, layout: Layout): string {
  if (found.column >= layout.columnIds.length) throw new FormulaRefused("column_outside_sheet");
  if (found.row < 1) throw new FormulaRefused("row_outside_sheet");
  const same = found.row === row && !found.absoluteRow;
  let rowId: string | null = null;
  if (!same) {
    const id = layout.rowIds[found.row - 1];
    if (id === undefined || id === "") throw new FormulaRefused("row_outside_sheet");
    rowId = id;
  }
  let out = `@{${layout.columnIds[found.column]}`;
  if (rowId !== null) out += `,${rowId}`;
  if (found.absoluteColumn || found.absoluteRow) {
    out += rowId === null ? ",," : ",";
    if (found.absoluteColumn) out += "c";
    if (found.absoluteRow) out += "r";
  }
  return `${out}}`;
}

/** The name of a sheet and the exclamation mark after it, quoted or plain, that start at the position; or null. */
function prefixAt(s: string, i: number): { name: string; end: number } | null {
  const c = s.charAt(i);
  if (c === "'") {
    let name = "";
    let k = i + 1;
    while (k < s.length) {
      if (s.charAt(k) === "'") {
        if (s.charAt(k + 1) === "'") {
          name += "'";
          k += 2;
          continue;
        }
        break;
      }
      name += s.charAt(k++);
    }
    return s.charAt(k) === "'" && s.charAt(k + 1) === "!" && name.length > 0 ? { name, end: k + 2 } : null;
  }
  if ((isLetter(c) || c === "_") && wordStart(s, i)) {
    let k = i;
    while (k < s.length && wordChar(s.charAt(k))) k++;
    if (s.charAt(k) === "!") return { name: s.slice(i, k), end: k + 1 };
  }
  return null;
}

/** One reference to another sheet: its row is always named, so a position that has no identifier is refused. */
function otherToken(found: Found, there: Layout, key: string): string {
  if (found.column >= there.columnIds.length) throw new FormulaRefused("column_outside_sheet");
  const id = there.rowIds[found.row - 1];
  if (found.row < 1 || id === undefined || id === "") throw new FormulaRefused("row_outside_sheet");
  return `@{${there.columnIds[found.column]},${id},${found.absoluteColumn ? "c" : ""}${found.absoluteRow ? "r" : ""},${key}}`;
}

/** Writes the reference or range that follows the name of another sheet; returns the position after it. */
function otherReference(excel: string, prefix: { name: string; end: number }, others: readonly Other[]): [string, number] {
  const target = others.find((one) => one.name.toLowerCase() === prefix.name.toLowerCase());
  if (target === undefined) throw new FormulaRefused("unknown_sheet");
  const found = referenceAt(excel, prefix.end);
  if (found === null) throw new FormulaRefused("bad_reference_token");
  if (excel.charAt(found.end) === ":") {
    const second = referenceAt(excel, found.end + 1);
    if (second !== null) {
      if (growingRange(found, second, target.layout)) {
        return [`@{${target.layout.columnIds[found.column]},*,,${target.key}}`, second.end];
      }
      return [`${otherToken(found, target.layout, target.key)}:${otherToken(second, target.layout, target.key)}`, second.end];
    }
  }
  return [otherToken(found, target.layout, target.key), found.end];
}

/**
 * Spreadsheet text to the stored form. `row` is the 1-based position of the cell that holds the formula; `others` are
 * the other sheets of the template a reference may name.
 *
 * @throws FormulaRefused when a reference cannot be named by identifiers, or a character is not allowed
 */
export function toIds(excel: string, row: number, layout: Layout, others: readonly Other[] = []): string {
  if (excel.length > DEFAULT_BOUNDS.maxChars) throw new FormulaRefused("too_long");
  let out = "";
  let i = 0;
  while (i < excel.length) {
    const c = excel.charAt(i);
    if (c === '"') {
      const end = endOfText(excel, i);
      out += excel.slice(i, end);
      i = end;
      continue;
    }
    const prefix = others.length === 0 ? null : prefixAt(excel, i);
    if (prefix !== null) {
      const [text, end] = otherReference(excel, prefix, others);
      out += text;
      i = end;
      continue;
    }
    if ("@{[!'".includes(c)) throw new FormulaRefused("character_not_allowed");
    const found = referenceAt(excel, i);
    if (found !== null) {
      if (excel.charAt(found.end) === ":") {
        const second = referenceAt(excel, found.end + 1);
        if (second !== null && growingRange(found, second, layout)) {
          out += `@{${layout.columnIds[found.column]},*}`;
          i = second.end;
          continue;
        }
      }
      out += token(found, row, layout);
      i = found.end;
      continue;
    }
    if (wordStart(excel, i)) {
      let end = i;
      while (end < excel.length && wordChar(excel.charAt(end))) end++;
      if (end === i) {
        out += c;
        i++;
      } else {
        out += excel.slice(i, end);
        i = end;
      }
      continue;
    }
    out += c;
    i++;
  }
  return out;
}

/**
 * The stored form drawn as spreadsheet text at a row, with the whole body of a column drawn as the rows that exist now.
 * A reference to another sheet is drawn with that sheet's name in single quotes and an exclamation mark.
 *
 * @throws FormulaRefused when a token names a sheet, column or row that does not exist
 */
export function toExcel(stored: string, row: number, layout: Layout, others: readonly Other[] = []): string {
  let out = "";
  let i = 0;
  while (i < stored.length) {
    const c = stored.charAt(i);
    if (c === '"') {
      const end = endOfText(stored, i);
      out += stored.slice(i, end);
      i = end;
      continue;
    }
    if (c !== "@") {
      out += c;
      i++;
      continue;
    }
    const close = stored.indexOf("}", i);
    if (!stored.startsWith("@{", i) || close < 0) throw new FormulaRefused("bad_reference_token");
    const ref = referenceToken(stored.slice(i + 2, close));
    let use = layout;
    let sheetName: string | null = null;
    if (ref.sheet !== undefined) {
      const found = others.find((one) => one.key === ref.sheet);
      if (found === undefined) throw new FormulaRefused("unknown_sheet");
      use = found.layout;
      sheetName = found.name;
    }
    const columns = new Map(use.columnIds.map((id, k) => [id, k]));
    const rows = new Map(use.rowIds.map((id, k) => [id, k]));
    const first = use.rowIds.length + 1;
    const last = use.rowIds.length + use.bodyRows;
    const column = columns.get(ref.column);
    if (column === undefined) throw new FormulaRefused("unknown_column");
    const name = letters(column);
    const after = stored.charAt(close + 1);
    const before = out.charAt(out.length - 1);
    if (sheetName !== null && before !== ":") out += `'${sheetName.replaceAll("'", "''")}'!`;
    if (ref.growing) {
      if (!use.growing) throw new FormulaRefused("growing_not_allowed");
      if (use.bodyRows < 1) throw new FormulaRefused("no_body_rows");
      if (after === ":") out += `${name}${first}`;
      else if (before === ":") out += `${name}${last}`;
      else out += `${name}${first}:${name}${last}`;
    } else {
      let position = row;
      if (ref.row !== null) {
        const index = rows.get(ref.row);
        if (index === undefined) throw new FormulaRefused("unknown_row");
        position = index + 1;
      }
      if (position < 1 || position > MOST_ROW) throw new FormulaRefused("row_outside_sheet");
      out += `${ref.absoluteColumn ? "$" : ""}${name}${ref.absoluteRow ? "$" : ""}${position}`;
    }
    i = close + 1;
  }
  return out;
}
