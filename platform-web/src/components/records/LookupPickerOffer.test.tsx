import { fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { fakeApi, json } from "@/test/fakeApi";
import { field } from "@/test/records";
import { LookupPicker } from "./LookupPicker";

const OPTIONS = "POST /api/v1/objects/Audit/lookups/planTemplateId/options";
const FORM = field("planTemplateId", "LOOKUP", {
  label: "Audit plan form",
  targetObject: "InspectionTemplate",
  offer: { by: "plant", optional: false, chooseWords: "Choose the plant first.", noneWords: "No form here." },
});

afterEach(() => {
  vi.unstubAllGlobals();
});

function pick(offerBy?: string) {
  render(<LookupPicker objectApiName="Audit" field={FORM} id="f" value="" offerBy={offerBy} onChange={vi.fn()} />);
}

describe("a link that offers only some records", () => {
  it("asks nothing while the value it depends on is empty, and says so", () => {
    const calls = fakeApi({});
    pick();

    expect(screen.getByText("Choose the plant first.")).toBeInTheDocument();
    expect(calls).toHaveLength(0);
  });

  it("sends that value with the question and says why the list is empty", async () => {
    const calls = fakeApi({ [OPTIONS]: () => json({ data: [] }) });
    pick("PLANT1");

    fireEvent.focus(screen.getByRole("textbox"));

    expect(await screen.findByText("No form here.")).toBeInTheDocument();
    expect(calls.find((call) => call.key === OPTIONS)?.body).toContain('"by":"PLANT1"');
  });
});
