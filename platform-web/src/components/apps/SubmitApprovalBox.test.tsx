import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { NO_ACTIONS } from "@/test/approvals";
import { fakeApi, json, refusal } from "@/test/fakeApi";
import { DEAL_FORM, deal } from "@/test/records";
import { SubmitApprovalBox } from "./SubmitApprovalBox";

const RECORD = "0190c1f4-8a2b-7c3d-9e4f-0123456789ab";
const APPROVAL = `/api/v1/objects/Deal__c/records/${RECORD}/approval`;

beforeEach(() => {
  document.cookie = "XSRF-TOKEN=test-token; path=/";
});

afterEach(() => {
  vi.unstubAllGlobals();
  document.cookie = "XSRF-TOKEN=; path=/; max-age=0";
});

function panel(more: object = {}, actions: object = { canSubmit: true }) {
  return {
    available: true,
    locked: false,
    processes: [{ apiName: "Big__c", label: "Big deals" }],
    actions: { ...NO_ACTIONS, ...actions },
    ...more,
  };
}

function open(answers: Record<string, () => Response> = {}) {
  const onResult = vi.fn();
  const onChanged = vi.fn();
  const calls = fakeApi({
    [`GET ${APPROVAL}`]: () => json({ data: panel() }),
    "GET /api/v1/objects/Deal__c/form": () => json({ data: DEAL_FORM }),
    [`GET /api/v1/objects/Deal__c/records/${RECORD}`]: () => json({ data: deal(RECORD, { name__c: "Acme renewal" }) }),
    ...answers,
  });
  render(<SubmitApprovalBox object="Deal__c" record={RECORD} onResult={onResult} onChanged={onChanged} />);
  return { onResult, onChanged, calls };
}

describe("the box a custom page can ask for", () => {
  it("shows the record's title and the process that the host read itself, and asks first", async () => {
    open();

    expect(await screen.findByTestId("submit-approval-record")).toHaveTextContent("Acme renewal");
    expect(screen.getByTestId("submit-approval-process")).toHaveTextContent("Big deals");
    expect(screen.getByRole("dialog")).toBeInTheDocument();
    expect(screen.getByText("Submit this record for approval?")).toBeInTheDocument();
  });

  it("never starts with the focus on Submit, while it loads or after", async () => {
    open();
    expect(document.activeElement).not.toBe(screen.queryByRole("button", { name: /submit and lock/i }));

    await screen.findByTestId("submit-approval-record");

    expect(document.activeElement).not.toBe(screen.getByRole("button", { name: /submit and lock/i }));
  });

  it("sends the ordinary submit with the process and the note when the person confirms, and says submitted", async () => {
    const { onResult, onChanged, calls } = open({ [`POST ${APPROVAL}`]: () => json({ data: {} }, 201) });
    await screen.findByTestId("submit-approval-record");
    fireEvent.change(screen.getByLabelText(/note to the people asked/i), { target: { value: "Please check" } });

    fireEvent.click(screen.getByRole("button", { name: /submit and lock/i }));

    await waitFor(() => expect(onResult).toHaveBeenCalledWith({ outcome: "submitted" }));
    const sent = calls.find((call) => call.key === `POST ${APPROVAL}`);
    expect(JSON.parse(sent?.body ?? "{}")).toEqual({ process: "Big__c", comment: "Please check" });
    expect(onChanged).toHaveBeenCalled();
  });

  it("sends nothing and says cancelled when the person cancels", async () => {
    const { onResult, calls } = open();
    await screen.findByTestId("submit-approval-record");

    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));

    expect(onResult).toHaveBeenCalledWith({ outcome: "cancelled" });
    expect(calls.some((call) => call.key.startsWith("POST"))).toBe(false);
  });

  it("closes as cancelled on Escape, and answers only once", async () => {
    const { onResult } = open();
    await screen.findByTestId("submit-approval-record");

    fireEvent.keyDown(document, { key: "Escape" });
    fireEvent.keyDown(document, { key: "Escape" });

    expect(onResult).toHaveBeenCalledTimes(1);
    expect(onResult).toHaveBeenCalledWith({ outcome: "cancelled" });
  });

  it("says refused in the API's words when the submit is refused", async () => {
    const { onResult } = open({
      [`POST ${APPROVAL}`]: () => refusal("CONFLICT", "This record does not meet the entry criteria.", 409),
    });
    await screen.findByTestId("submit-approval-record");

    fireEvent.click(screen.getByRole("button", { name: /submit and lock/i }));

    await waitFor(() =>
      expect(onResult).toHaveBeenCalledWith({
        outcome: "refused",
        message: "This record does not meet the entry criteria.",
      }),
    );
  });

  it("offers no Submit when the record cannot be submitted, and says why in the API's words", async () => {
    const { onResult } = open({
      [`GET ${APPROVAL}`]: () => json({ data: panel({ notSubmittableReason: "NO_PROCESS" }, { canSubmit: false }) }),
    });

    expect(await screen.findByTestId("submit-approval-refusal")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /submit and lock/i })).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "OK" }));
    expect(onResult).toHaveBeenCalledWith(expect.objectContaining({ outcome: "refused" }));
  });

  it("says refused when the record cannot be read, and shows nothing of it", async () => {
    const { onResult } = open({
      [`GET /api/v1/objects/Deal__c/records/${RECORD}`]: () => refusal("NOT_FOUND", "This record does not exist.", 404),
    });

    expect(await screen.findByTestId("submit-approval-refusal")).toHaveTextContent("This record does not exist.");
    fireEvent.click(screen.getByRole("button", { name: "OK" }));
    expect(onResult).toHaveBeenCalledWith({ outcome: "refused", message: "This record does not exist." });
  });
});
