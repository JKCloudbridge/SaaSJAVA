import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { fakeApi, json } from "@/test/fakeApi";
import { field } from "@/test/records";
import type { ObjectForm } from "@/lib/records/types";
import { NewChoices } from "./NewChoices";

const FORM = "GET /api/v1/objects/Audit/form";

const type = (apiName: string, label: string) => ({ apiName, label, description: "", defaultType: false, selectable: true });

/** The description of the object as New reads it: its record types and the values of the picklist it asks for. */
function form(types: ReturnType<typeof type>[], values: string[]): ObjectForm {
  return {
    objectApiName: "Audit",
    label: "Audit",
    pluralLabel: "Audits",
    actions: { create: true, update: true, delete: true },
    recordTypes: types,
    recordType: types[0]?.apiName,
    searchEnabled: false,
    newBoxField: "kind",
    fields: [field("kind", "PICKLIST", { label: "Kind", values: values.map((value) => ({ value, label: value, active: true })) })],
    layout: { source: "GENERATED", sections: [] },
  };
}

function box(description: ObjectForm) {
  fakeApi({ [FORM]: () => json({ data: description }) });
  const onStart = vi.fn();
  const onCancel = vi.fn();
  render(<NewChoices objectApiName="Audit" form={description} onStart={onStart} onCancel={onCancel} />);
  return { onStart, onCancel };
}

describe("NewChoices", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("asks the type, then the value, and goes back", async () => {
    const { onStart } = box(form([type("FirstParty__c", "First party"), type("SecondParty__c", "Second party")], ["Internal", "Process"]));

    expect(screen.getByRole("button", { name: "Back" })).toBeDisabled();
    fireEvent.click(screen.getByRole("radio", { name: "Second party" }));
    fireEvent.click(screen.getByRole("button", { name: "Next" }));
    fireEvent.click(await screen.findByRole("radio", { name: "Process" }));
    fireEvent.click(screen.getByRole("button", { name: "Back" }));
    expect(screen.getByRole("radio", { name: "Second party" })).toBeChecked();
    fireEvent.click(screen.getByRole("button", { name: "Next" }));
    fireEvent.click(await screen.findByRole("radio", { name: "Process" }));
    fireEvent.click(screen.getByRole("button", { name: "Next" }));

    expect(onStart).toHaveBeenCalledWith({ recordType: "SecondParty__c", values: { kind: "Process" } });
  });

  it("skips a step with one choice", async () => {
    const { onStart } = box(form([type("FirstParty__c", "First party")], ["Internal", "Process"]));

    expect(await screen.findByRole("radio", { name: "Internal" })).toBeChecked();
    expect(screen.queryByRole("radio", { name: "First party" })).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Next" }));

    expect(onStart).toHaveBeenCalledWith({ recordType: "FirstParty__c", values: { kind: "Internal" } });
  });

  it("asks nothing when there is nothing to choose", async () => {
    const { onStart } = box(form([type("FirstParty__c", "First party")], ["Other"]));

    await waitFor(() => expect(onStart).toHaveBeenCalledWith({ recordType: "FirstParty__c", values: { kind: "Other" } }));
    expect(screen.queryByRole("dialog")).toBeNull();
  });

  it("closes on Escape and on Cancel", async () => {
    const { onCancel } = box(form([type("FirstParty__c", "First party")], ["Internal", "Process"]));

    // The box is drawn again once the values arrive: press only what stays.
    await screen.findByRole("radio", { name: "Internal" });
    fireEvent.keyDown(document, { key: "Escape" });
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));

    expect(onCancel).toHaveBeenCalledTimes(2);
  });
});
