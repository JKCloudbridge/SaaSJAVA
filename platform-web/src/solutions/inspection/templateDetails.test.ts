import { describe, expect, it } from "vitest";
import type { ArrangedSection } from "@/lib/records/columns";
import type { ObjectForm, RecordView } from "@/lib/records/types";
import type { TemplateLifecycleView } from "./api";
import { detailDisplay, layoutGaps, revisionNumberOf, templateSections } from "./templateDetails";

const NONE = { state: "NONE", activeVersion: 0, approvedVersion: 0, inReviewVersion: 0, draftVersion: 0, retiredVersion: 0, highestVersion: 0 };
const view = (revision: string | undefined, lifecycle: Partial<typeof NONE> = {}, lastRevisedAt?: string) =>
  ({ revision, lastRevisedAt, lifecycle: { ...NONE, ...lifecycle } }) satisfies Pick<TemplateLifecycleView, "revision" | "lifecycle" | "lastRevisedAt">;

const NAMES = ["name", "level", "documentType", "category", "partA", "partB", "serial", "number", "revision", "retired", "lastRevisedAt", "createdAt", "owner"];
const form = (without: readonly string[] = []): ObjectForm =>
  ({
    objectApiName: "InspectionTemplate",
    layout: { source: "GENERATED", sections: [{ label: "Details", columns: 2, fields: ["number"] }] },
    fields: NAMES.filter((name) => !without.includes(name)).map((apiName) => ({
      apiName,
      label: apiName,
      type: "TEXT",
      kind: apiName === "createdAt" ? "SYSTEM" : "STANDARD",
    })),
  }) as unknown as ObjectForm;
const record = (fields: Record<string, unknown> = {}) => ({ id: "r1", fields }) as unknown as RecordView;

describe("the Revision number of a template (FA11A)", () => {
  it("uses the one the platform saved", () => {
    expect(revisionNumberOf(view("01", { activeVersion: 9 }))).toBe("01");
  });

  it("reads it from the sheet's Revision in use when none was saved, by the rule the Sheet tab uses", () => {
    expect(revisionNumberOf(view(undefined, { activeVersion: 1 }))).toBe("00");
    expect(revisionNumberOf(view(undefined, { activeVersion: 4 }))).toBe("03");
  });

  it("is nothing before a first Revision is in use", () => {
    expect(revisionNumberOf(view(undefined, { draftVersion: 1 }))).toBeUndefined();
    expect(revisionNumberOf(undefined)).toBeUndefined();
  });
});

describe("the words the Details tab works out (FA11A)", () => {
  it("gives the Revision number and the date and time of the Revision in use in the reader's time zone", () => {
    const display = detailDisplay(view("02", {}, "2026-10-26T08:00:00Z"), record({ lastRevisedAt: "2026-10-26T08:00:00Z" }));

    expect(display.revision).toBe("02");
    expect(display.lastRevisedAt).toBe(new Date("2026-10-26T08:00:00Z").toLocaleString());
  });

  it("gives nothing for what does not exist yet", () => {
    expect(detailDisplay(view(undefined), record())).toEqual({});
  });
});

describe("the sections of the Details tab (FA11B)", () => {
  const sectionsOf = (result: ObjectForm) => result.layout.sections as ArrangedSection[];

  it("reads in the rows of the layout, with the date of the Revision in System information", () => {
    const [details, system] = sectionsOf(templateSections(form(), view("00", { activeVersion: 1 }), false));

    expect(details?.rows).toEqual([
      ["name"],
      ["level", "documentType"],
      ["category", "number"],
      ["revision", "retired"],
    ]);
    expect(details?.fields).toEqual([
      "name", "level", "documentType", "category", "number", "revision", "retired", "serial", "owner",
    ]);
    expect(system?.fields).toEqual(["lastRevisedAt", "createdAt"]);
  });

  it("never draws Part A or Part B in reading, whatever the identification: the number already holds them", () => {
    const reading = sectionsOf(templateSections(form(), view("00", { activeVersion: 1 }), false))[0]?.fields;
    const editing = sectionsOf(templateSections(form(), view("00", { activeVersion: 1 }), true))[0]?.fields;

    expect(reading).not.toContain("partA");
    expect(reading).not.toContain("partB");
    expect(editing).toEqual(expect.arrayContaining(["partA", "partB"]));
  });

  it("names the serial in the section so that its problems are drawn by the number field, not at the top", () => {
    const [details] = sectionsOf(templateSections(form(), view("00", { activeVersion: 1 }), true));

    expect(details?.fields).toContain("serial");
  });

  it("leaves out the Revision number before a first Revision is in use, but keeps the field when editing", () => {
    expect(sectionsOf(templateSections(form(), view(undefined, { draftVersion: 1 }), false))[0]?.fields).not.toContain("revision");
    expect(sectionsOf(templateSections(form(), view(undefined, { draftVersion: 1 }), true))[0]?.fields).toContain("revision");
  });

  it("draws only fields the member's form has: a field the member cannot read does not exist", () => {
    const [details, system] = sectionsOf(templateSections(form(["revision", "retired", "lastRevisedAt", "serial"]), view("01"), false));

    expect(details?.fields).toEqual(["name", "level", "documentType", "category", "number", "owner"]);
    expect(system?.fields).toEqual(["createdAt"]);
  });
});

describe("the Details tab drawn from the administrator's layout", () => {
  const sectionsOf = (result: ObjectForm) => result.layout.sections as ArrangedSection[];
  const own = (sections: { label: string; columns: number; fields: string[] }[], without: readonly string[] = []): ObjectForm => {
    const base = form(without);
    return { ...base, layout: { source: "LAYOUT", layout: "Mine__c", sections } } as unknown as ObjectForm;
  };

  it("keeps the platform's own arrangement while the server sent no layout of the administrator's", () => {
    const [details] = sectionsOf(templateSections(form(), view("00", { activeVersion: 1 }), false));

    expect(details?.rows).toBeDefined();
  });

  it("uses the sections, columns and order of the layout, with no fixed rows", () => {
    const mine = own([
      { label: "Document", columns: 1, fields: ["name"] },
      { label: "Where it stands", columns: 2, fields: ["retired", "number", "category"] },
    ]);

    const sections = sectionsOf(templateSections(mine, view("00", { activeVersion: 1 }), false));

    expect(sections.map((section) => [section.label, section.columns, section.fields])).toEqual([
      ["Document", 1, ["name"]],
      ["Where it stands", 2, ["retired", "number", "category"]],
    ]);
    expect(sections.every((section) => section.rows === undefined && section.left === undefined)).toBe(true);
  });

  it("never draws Part A or Part B in reading, and leaves out a section that is empty because of it", () => {
    const mine = own([
      { label: "Identity", columns: 2, fields: ["category", "partA", "partB"] },
      { label: "Parts", columns: 2, fields: ["partA", "partB"] },
    ]);

    const sections = sectionsOf(templateSections(mine, view("00", { activeVersion: 1 }), false));

    expect(sections.map((section) => section.fields)).toEqual([["category"]]);
  });

  it("leaves out the Revision number before a first Revision is in use, and keeps it when editing", () => {
    const mine = own([{ label: "Details", columns: 2, fields: ["name", "revision"] }]);

    expect(sectionsOf(templateSections(mine, view(undefined, { draftVersion: 1 }), false))[0]?.fields).toEqual(["name"]);
    expect(sectionsOf(templateSections(mine, view(undefined, { draftVersion: 1 }), true))[0]?.fields).toEqual(["name", "revision", "serial"]);
  });

  it("names the serial in the first section when editing, so its problems stay beside the number, and never in reading", () => {
    const mine = own([{ label: "Details", columns: 2, fields: ["name", "number"] }]);

    expect(sectionsOf(templateSections(mine, view("00", { activeVersion: 1 }), true))[0]?.fields).toContain("serial");
    expect(sectionsOf(templateSections(mine, view("00", { activeVersion: 1 }), false))[0]?.fields).not.toContain("serial");
  });

  it("does not draw a field the member may not read, because the server left it out of the form", () => {
    const mine = own([{ label: "Details", columns: 2, fields: ["name", "category"] }], ["category"]);

    const [details] = sectionsOf(templateSections(mine, view("00"), false));

    expect(details?.fields).toEqual(["name", "category"]);
    expect(mine.fields.some((field) => field.apiName === "category")).toBe(false);
  });

  it("says in words what the layout leaves out that the identity needs, and nothing for the platform's own arrangement", () => {
    const editableForm = (layout: ObjectForm["layout"]) =>
      ({
        ...form(),
        layout,
        fields: form().fields.map((field) => ({ ...field, editable: field.apiName !== "number" })),
      }) as unknown as ObjectForm;
    const gap = editableForm({ source: "LAYOUT", sections: [{ label: "D", columns: 2, fields: ["name"] }] } as ObjectForm["layout"]);

    expect(layoutGaps(gap, ["serial", "partA", "partB"])).toMatch(/leaves out category, number/);
    expect(layoutGaps(gap, ["serial"])).toMatch(/category, number, partA, partB/);
    expect(layoutGaps(editableForm(form().layout), [])).toBeUndefined();
    const complete = editableForm({ source: "LAYOUT", sections: [{ label: "D", columns: 2, fields: ["category", "number"] }] } as ObjectForm["layout"]);
    expect(layoutGaps(complete, ["serial", "partA", "partB"])).toBeUndefined();
  });
});
