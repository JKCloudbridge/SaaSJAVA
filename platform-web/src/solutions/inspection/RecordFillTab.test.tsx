import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { fakeApi, json } from "@/test/fakeApi";
import { RecordFillTab } from "./RecordFillTab";

const TAB = "GET /api/v1/objects/Audit/records/r1/fill-tabs/plan";
const START = "POST /api/v1/objects/Audit/records/r1/fill-tabs/plan/start";

const view = (state: string, message?: string) => ({
  data: {
    key: "plan",
    label: "Audit plan",
    state,
    message,
    templateObject: "InspectionTemplate",
    fillObject: "InspectionFill",
    requestObject: "InspectionChangeRequest",
    handOverTo: [],
    starts: [],
  },
});

afterEach(() => {
  vi.unstubAllGlobals();
});

function tab(onChanged = vi.fn()) {
  render(
    <RecordFillTab objectApiName="Audit" recordId="r1" tab="plan" label="Audit plan" onChanged={onChanged} registerLeave={vi.fn()} />,
  );
  return onChanged;
}

describe("the fill-in tab of a record", () => {
  it("says in the server's words why nothing is started, and offers no start", async () => {
    fakeApi({ [TAB]: () => json(view("NOT_STARTED", "This form is not started yet.")) });
    tab();

    expect(await screen.findByText("This form is not started yet.")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Start/ })).toBeNull();
  });

  it("shows the note, the warning and the list above the form as the server gives them", async () => {
    const summary = {
      data: {
        ...view("STARTED").data,
        note: "Open until the audit is closed.",
        savedAt: "2027-01-02T08:00:00Z",
        warning: "3 NCRs are recorded, but the summary counts 2.",
        hint: "This form has no label.",
        below: { object: "NonConformity", link: "auditId", label: "NCRs", columns: ["ncrNumber"] },
      },
    };
    fakeApi({
      [TAB]: () => json(summary),
      "GET /api/v1/objects/NonConformity/form": () => json({ data: { fields: [{ apiName: "ncrNumber", label: "NCR No.", type: "TEXT" }] } }),
      "POST /api/v1/objects/NonConformity/records/query": () => json({ data: [], pagination: { hasMore: false } }),
    });
    tab();

    expect(await screen.findByText(/Open until the audit is closed\. Last saved on/)).toBeInTheDocument();
    expect(screen.getByTestId("record-fill-warning")).toHaveTextContent("3 NCRs are recorded, but the summary counts 2.");
    expect(screen.getByText("This form has no label.")).toBeInTheDocument();
    expect(await screen.findByRole("heading", { name: "NCRs" })).toBeInTheDocument();
    expect(await screen.findByText("No related records.")).toBeInTheDocument();
  });

  it("starts the fill-in and tells the record that it changed", async () => {
    const calls = fakeApi({ [TAB]: () => json(view("CAN_START")), [START]: () => json(view("STARTED")) });
    const onChanged = tab();

    fireEvent.click(await screen.findByRole("button", { name: "Start the audit plan" }));

    await waitFor(() => expect(onChanged).toHaveBeenCalled());
    expect(calls.map((call) => call.key)).toContain(START);
  });
});
