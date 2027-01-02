import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { FormField, RecordView } from "@/lib/records/types";
import { fakeApi, json } from "@/test/fakeApi";
import { RecordModuleButtons } from "./RecordModuleButtons";

const PRESS = "POST /api/v1/objects/Audit/records/a1/buttons/cancel";
const CANCEL = { key: "cancel", label: "Cancel audit", confirm: "This cannot be undone.", reasonLabel: "Reason for cancelling" };
const RECORD = { id: "a1", ownerId: "u1", version: 1, fields: {} } as unknown as RecordView;

afterEach(() => {
  vi.unstubAllGlobals();
});

function open() {
  const done = vi.fn();
  render(<RecordModuleButtons objectApiName="Audit" record={RECORD} fields={[]} buttons={[CANCEL]} onDone={done} />);
  fireEvent.click(screen.getByRole("button", { name: "Cancel audit" }));
  return done;
}

describe("a button a module puts on a record", () => {
  it("asks first, needs the reason and sends it", async () => {
    const calls = fakeApi({ [PRESS]: () => json({ data: { notes: [] } }) });
    const done = open();

    const yes = screen.getByRole("button", { name: "Yes, cancel audit" });
    expect(yes).toBeDisabled();
    expect(calls).toHaveLength(0);

    fireEvent.change(screen.getByLabelText("Reason for cancelling"), { target: { value: "Moved" } });
    fireEvent.click(yes);

    await waitFor(() => expect(done).toHaveBeenCalledWith([]));
    expect(calls.find((call) => call.key === PRESS)?.body).toContain('"reason":"Moved"');
  });

  it("asks for the new value of the field it names", async () => {
    const press = "POST /api/v1/objects/NonConformity/records/a1/buttons/move-date";
    const calls = fakeApi({ [press]: () => json({ data: { notes: [] } }) });
    const move = { key: "move-date", label: "Move target date", confirm: "The auditee is told.", reasonLabel: "Reason", askField: "targetDate" };
    const field = { apiName: "targetDate", label: "Target date", type: "DATE" } as unknown as FormField;
    render(<RecordModuleButtons objectApiName="NonConformity" record={RECORD} fields={[field]} buttons={[move]} onDone={() => {}} />);
    fireEvent.click(screen.getByRole("button", { name: "Move target date" }));

    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Supplier late" } });
    expect(screen.getByRole("button", { name: "Yes, move target date" })).toBeDisabled();
    fireEvent.change(screen.getByLabelText("New target date"), { target: { value: "2027-03-01" } });
    fireEvent.click(screen.getByRole("button", { name: "Yes, move target date" }));

    await waitFor(() => expect(calls.find((call) => call.key === press)?.body).toContain('"value":"2027-03-01"'));
  });

  it("shows the server's words when it cannot be done and keeps the question open", async () => {
    fakeApi({ [PRESS]: () => json({ error: { code: "CONFLICT", message: "The audit has changed." } }, 409) });
    const done = open();

    fireEvent.change(screen.getByLabelText("Reason for cancelling"), { target: { value: "Moved" } });
    fireEvent.click(screen.getByRole("button", { name: "Yes, cancel audit" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("The audit has changed.");
    expect(done).not.toHaveBeenCalled();
  });

  it("leads to the empty cell of a form the refusal names", async () => {
    const place = "cells.rows.r1.cells.t";
    fakeApi({
      [PRESS]: () =>
        json({ error: { code: "CONFLICT", message: "Not yet.", fields: { [`form.summary.${place}`]: ["Missing."] } } }, 409),
    });
    open();

    fireEvent.change(screen.getByLabelText("Reason for cancelling"), { target: { value: "Moved" } });
    fireEvent.click(screen.getByRole("button", { name: "Yes, cancel audit" }));

    expect(await screen.findByRole("link", { name: "Show the empty cell" })).toHaveAttribute(
      "href",
      `?tab=summary&cell=${place}`,
    );
  });
});
