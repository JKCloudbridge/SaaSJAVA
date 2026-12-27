import { beforeEach, describe, expect, it } from "vitest";
import { awaitsExternals, forgetExternals, numbersIn, prefetchExternals, registerExternal } from "./externals";
import { parse } from "./parse";
import { canonical } from "./print";
import { toExcel, toIds, type Layout } from "./translate";
import { FormulaRefused } from "./types";
import { specFromCases } from "./caseFile";

const OWNER = "00000000-0000-4000-8000-000000000001";
const own: Layout = { columnIds: ["c1", "c2"], rowIds: ["r1", "r2"], growing: false, bodyRows: 0 };
const spec = specFromCases();

function costs(name = "Costs"): { key: string; name: string; layout: Layout } {
  return { key: "main", name, layout: { columnIds: ["a", "b"], rowIds: ["h1", "r1", "r2"], growing: false, bodyRows: 0 } };
}

function register(tabName = "Costs"): void {
  registerExternal({
    owner: OWNER,
    number: "CP/QA/3",
    tabs: [costs(tabName)],
    labels: [{ name: "copq_pct", sheet: "main", row: "r2", column: "b" }],
  });
}

async function refuse(number: string): Promise<void> {
  await prefetchExternals(`[${number}]X!A1`, async () => ({ refused: "No." }));
}

function reason(excel: string): string {
  try {
    toIds(excel, 1, own);
    return "accepted";
  } catch (e) {
    if (e instanceof FormulaRefused) return e.reason;
    throw e;
  }
}

describe("a reference to a cell of another template, as the author types it", () => {
  beforeEach(() => {
    forgetExternals();
    register();
  });

  it("is written by identifiers: the template, the tab, the row and the column", () => {
    expect(toIds("[CP/QA/3]Costs!B3", 1, own)).toBe(`@{b,r2,,main,${OWNER}}`);
  });

  it("takes a quoted tab name with a space", () => {
    forgetExternals();
    register("Cost sheet");

    expect(toIds("'[CP/QA/3]Cost sheet'!B2", 1, own)).toBe(`@{b,r1,,main,${OWNER}}`);
  });

  it("takes the choices after the number and writes them in the one canonical spelling", () => {
    expect(toIds("[CP/QA/3|month=4|approved]Costs!A2", 1, own)).toBe(`@{a,r1,,main,${OWNER},am4}`);
    expect(toIds("[CP/QA/3|column]Costs!A2", 1, own)).toBe(`@{a,r1,,main,${OWNER},c}`);
    expect(toIds("[CP/QA/3|year]Costs!A2", 1, own)).toBe(`@{a,r1,,main,${OWNER},y}`);
  });

  it("keeps the absolute markers", () => {
    expect(toIds("[CP/QA/3]Costs!$A$2", 1, own)).toBe(`@{a,r1,cr,main,${OWNER}}`);
  });

  it("takes a cell label instead of a cell and stores the cell it names", () => {
    expect(toIds("[CP/QA/3]copq_pct", 1, own)).toBe(`@{b,r2,,main,${OWNER}}`);
  });

  it("can be part of a bigger formula", () => {
    expect(toIds("IF([CP/QA/3]Costs!A2>1,[CP/QA/3]Costs!B2*2,0)+A1", 1, own)).toBe(
      `IF(@{a,r1,,main,${OWNER}}>1,@{b,r1,,main,${OWNER}}*2,0)+@{c1}`,
    );
  });

  it("is drawn back the way it was typed", () => {
    for (const typed of ["[CP/QA/3]Costs!B3", "[CP/QA/3|approved|month=4]Costs!A2", "[CP/QA/3|year]Costs!$A$2"]) {
      const stored = toIds(typed, 1, own);

      expect(toExcel(stored, 1, own)).toBe(typed);
      expect(canonical(stored, spec)).toBe(stored);
      expect(() => parse(stored, spec)).not.toThrow();
    }
  });

  it("draws a quoted name when the tab's name needs it", () => {
    forgetExternals();
    register("Cost sheet");

    expect(toExcel(toIds("'[CP/QA/3]Cost sheet'!B2", 1, own), 1, own)).toBe("'[CP/QA/3]Cost sheet'!B2");
  });

  it("refuses what cannot be written, with a reason that has words", async () => {
    expect(reason("[NO/SUCH]Costs!B2")).toBe("character_not_allowed");
    expect(reason("[CP/QA/3]Nothere!B2")).toBe("unknown_sheet");
    expect(reason("[CP/QA/3]Costs!B9")).toBe("row_outside_sheet");
    expect(reason("[CP/QA/3]Costs!E2")).toBe("column_outside_sheet");
    expect(reason("[CP/QA/3]Costs!A1:B2")).toBe("external_range");
    expect(reason("[CP/QA/3|nonsense]Costs!A2")).toBe("reference_option");
    expect(reason("[CP/QA/3|month=13]Costs!A2")).toBe("reference_option");
    expect(reason("[CP/QA/3]nolabel")).toBe("bad_reference_token");
    expect(reason("[CP/QA/3")).toBe("character_not_allowed");
    expect(reason("[]Costs!A1")).toBe("external_unavailable");
    await refuse("GONE");
    expect(reason("[GONE]Costs!A1")).toBe("external_unavailable");
  });

  it("cannot be drawn when the template is not known", () => {
    forgetExternals();

    expect(() => toExcel(`@{a,r1,,main,${OWNER}}`, 1, own)).toThrow(FormulaRefused);
  });
});

describe("the numbers a typed formula names", () => {
  beforeEach(forgetExternals);

  it("lists each once and skips texts in quotes", () => {
    expect(numbersIn('[A/1]X!A1+[A/1|year]X!B1+"[not this]"+[B-2]Y!A1')).toEqual(["A/1", "B-2"]);
  });

  it("asks the server about the unknown ones only, and remembers a refusal", async () => {
    const asked: string[] = [];
    const lookup = async (number: string) => {
      asked.push(number);
      return number === "GONE" ? { refused: "No template with this number is available to you." } : {
        owner: OWNER, number, tabs: [costs()], labels: [],
      };
    };

    expect(awaitsExternals("[CP/QA/3]Costs!A2+[GONE]X!A1")).toBe(true);
    await prefetchExternals("[CP/QA/3]Costs!A2+[GONE]X!A1", lookup);
    await prefetchExternals("[CP/QA/3]Costs!A2+[GONE]X!A1", lookup);

    expect(asked.sort()).toEqual(["CP/QA/3", "GONE"]);
    expect(awaitsExternals("[CP/QA/3]Costs!A2+[GONE]X!A1")).toBe(false);
  });
});
