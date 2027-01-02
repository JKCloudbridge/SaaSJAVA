import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { fakeApi, json } from "@/test/fakeApi";
import { RecordModuleButtons } from "./RecordModuleButtons";

const PRESS = "POST /api/v1/objects/Audit/records/a1/buttons/cancel";
const CANCEL = { key: "cancel", label: "Cancel audit", confirm: "This cannot be undone.", reasonLabel: "Reason for cancelling" };

afterEach(() => {
  vi.unstubAllGlobals();
});

function open() {
  const done = vi.fn();
  render(<RecordModuleButtons objectApiName="Audit" recordId="a1" buttons={[CANCEL]} onDone={done} />);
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

  it("shows the server's words when it cannot be done and keeps the question open", async () => {
    fakeApi({ [PRESS]: () => json({ error: { code: "CONFLICT", message: "The audit has changed." } }, 409) });
    const done = open();

    fireEvent.change(screen.getByLabelText("Reason for cancelling"), { target: { value: "Moved" } });
    fireEvent.click(screen.getByRole("button", { name: "Yes, cancel audit" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("The audit has changed.");
    expect(done).not.toHaveBeenCalled();
  });
});
