import type { Other } from "./translate";

/**
 * What the author's editor knows of the other templates a formula may read (X1, ADR-0322). The author types
 * `[number]Tab!B5`; to write that by permanent identifiers the editor needs the tabs, rows and columns of the template
 * that has that number, which only the server can tell (it checks that the caller may read the template and that it has
 * a Revision in use). This is a small cache of those answers, filled before a formula is checked. It decides nothing:
 * the server judges every reference again when the draft is saved, and its words are the ones shown for a refusal.
 */
export interface ExternalTemplate {
  /** The permanent identifier the formula stores. */
  owner: string;
  /** The number as the author types it. */
  number: string;
  tabs: Other[];
  /** Cell labels an author may type instead of a cell: the name and the cell it names now. */
  labels: { name: string; sheet: string; row: string; column: string }[];
}

/** Asks the server about a number: the template, or the server's own words when it cannot be read. */
export type ExternalLookup = (number: string) => Promise<ExternalTemplate | { refused: string }>;

const byNumber = new Map<string, ExternalTemplate>();
const byOwner = new Map<string, ExternalTemplate>();
const refusals = new Map<string, string>();

/** Remembers a template. */
export function registerExternal(template: ExternalTemplate): void {
  byNumber.set(template.number, template);
  byOwner.set(template.owner, template);
  refusals.delete(template.number);
}

export function externalByNumber(number: string): ExternalTemplate | undefined {
  return byNumber.get(number);
}

export function externalByOwner(owner: string): ExternalTemplate | undefined {
  return byOwner.get(owner);
}

/** The server's words for a number it refused, while that answer is remembered. */
export function externalRefusal(number: string): string | undefined {
  return refusals.get(number);
}

/** Forgets everything (a test, or another organization). */
export function forgetExternals(): void {
  byNumber.clear();
  byOwner.clear();
  refusals.clear();
}

/** The numbers a typed formula names in square brackets, outside texts in double quotes, each once. */
export function numbersIn(typed: string): string[] {
  const found = new Set<string>();
  let quoted = false;
  for (let i = 0; i < typed.length; i++) {
    const c = typed.charAt(i);
    if (c === '"') quoted = !quoted;
    if (quoted || c !== "[") continue;
    const close = typed.indexOf("]", i);
    if (close < 0) break;
    const number = typed.slice(i + 1, close).split("|")[0]?.trim() ?? "";
    if (number !== "") found.add(number);
    i = close;
  }
  return [...found];
}

/** Asks the server about every number of a typed formula that is not known yet; returns how many answers are still awaited. */
export async function prefetchExternals(typed: string, lookup: ExternalLookup): Promise<void> {
  const unknown = numbersIn(typed).filter((number) => !byNumber.has(number) && !refusals.has(number));
  await Promise.all(
    unknown.map(async (number) => {
      const answer = await lookup(number);
      if ("refused" in answer) refusals.set(number, answer.refused);
      else registerExternal(answer);
    }),
  );
}

/** Whether a typed formula names a number the editor has not heard of yet. */
export function awaitsExternals(typed: string): boolean {
  return numbersIn(typed).some((number) => !byNumber.has(number) && !refusals.has(number));
}
