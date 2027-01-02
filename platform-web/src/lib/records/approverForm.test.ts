import { describe, expect, it } from "vitest";
import { DEAL_FORM } from "@/test/records";
import { approverForm } from "./approverForm";

const OPEN = [{ field: "notes__c", requiredToApprove: true }];

describe("the form of a locked record for its approver", () => {
  it("lets only the open fields be typed and says which is needed to approve", () => {
    const form = approverForm(DEAL_FORM, OPEN);

    expect(form.fields.filter((one) => one.editable).map((one) => one.apiName)).toEqual(["notes__c"]);
    expect(form.fields.find((one) => one.apiName === "notes__c")?.label).toBe("Notes (needed to approve)");
    expect(form.recordTypes).toEqual([]);
  });

  it("puts an open field the layout does not place in a block of its own", () => {
    const layout = { ...DEAL_FORM.layout, sections: [{ label: "Details", columns: 1, fields: ["name__c"] }] };

    const form = approverForm({ ...DEAL_FORM, layout }, OPEN);

    expect(form.layout.sections.map((section) => section.fields)).toEqual([["name__c"], ["notes__c"]]);
  });
});
