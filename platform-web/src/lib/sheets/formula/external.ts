import type { Node, Ref } from "./types";
import { FormulaRefused } from "./types";

/**
 * The choices written with a reference to a cell of another template (X1, ADR-0322), the browser's copy of the
 * server's `ExternalOptions`: an optional `a` (approved only) and then at most one of `c` (this cell's month), `m1` to
 * `m12` (the N-th month of the year) and `y` (the total of the year). The spelling is what is stored. The browser holds
 * no rule about which choice is right for two templates: the server judges that when a draft is saved.
 */
export interface ExternalChoices {
  approvedOnly: boolean;
  period: "default" | "column" | "month" | "year";
  month: number;
}

/** Reads a stored spelling; refuses what is not the canonical one. */
export function parseOptions(text: string | undefined | null): ExternalChoices {
  if (text === undefined || text === null || text === "") return { approvedOnly: false, period: "default", month: 0 };
  const approvedOnly = text.startsWith("a");
  const rest = approvedOnly ? text.slice(1) : text;
  if (rest === "") return { approvedOnly, period: "default", month: 0 };
  if (rest === "c") return { approvedOnly, period: "column", month: 0 };
  if (rest === "y") return { approvedOnly, period: "year", month: 0 };
  const match = /^m([1-9]|1[0-2])$/.exec(rest);
  if (match !== null) return { approvedOnly, period: "month", month: Number(match[1]) };
  throw new FormulaRefused("reference_option");
}

/** The one canonical spelling of the choices; empty for none. */
export function optionsSpelling(choices: ExternalChoices): string {
  const period =
    choices.period === "column" ? "c" : choices.period === "month" ? `m${choices.month}` : choices.period === "year" ? "y" : "";
  return (choices.approvedOnly ? "a" : "") + period;
}

/** The shape of the permanent identifier of an owner: a lower case UUID. */
export function ownerShape(s: string): boolean {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/.test(s);
}

/** The references of a tree that read a cell of another template, in the order they were written (the ordinal). */
export function externalRefs(tree: Node): Ref[] {
  const out: Ref[] = [];
  const walk = (node: Node): void => {
    switch (node.t) {
      case "ref":
        if (node.owner !== undefined) out.push(node);
        return;
      case "neg":
      case "pct":
        walk(node.operand);
        return;
      case "group":
        walk(node.inner);
        return;
      case "bin":
        walk(node.left);
        walk(node.right);
        return;
      case "call":
        node.args.forEach(walk);
        return;
      default:
        return;
    }
  };
  walk(tree);
  return out;
}
