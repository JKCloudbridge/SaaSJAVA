import { afterEach, describe, expect, it } from "vitest";
import { rememberApplications } from "@/lib/applications/objectRoles";
import type { MyApplication } from "@/lib/applications/entries";
import { targetNames } from "./linkTargets";

afterEach(() => rememberApplications([]));

describe("the words for the kinds a link may point to", () => {
  it("uses the object's label, and adds the application only when two labels are alike", () => {
    rememberApplications([
      { apiName: "a", label: "First application", objectRoles: { template: "A__c" } },
      { apiName: "b", label: "Second application", objectRoles: { template: "B__c" } },
    ] as unknown as MyApplication[]);

    expect(
      targetNames([
        { object: "Account", label: "Account" },
        { object: "A__c", label: "Template" },
        { object: "B__c", label: "Template" },
        { object: "C__c", label: "Template" },
      ]).map((entry) => entry.name),
    ).toEqual(["Account", "Template (First application)", "Template (Second application)", "Template (C__c)"]);
  });
});
