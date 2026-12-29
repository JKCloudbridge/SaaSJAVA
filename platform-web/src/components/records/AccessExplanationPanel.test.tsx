import { fireEvent, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { fakeApi, json, refusal, type Call, type Handler } from "@/test/fakeApi";
import { field } from "@/test/records";
import { AccessExplanationPanel } from "./AccessExplanationPanel";

const PERSON = "22222222-2222-2222-2222-222222222222";
const OPTIONS = "POST /api/v1/objects/Deal__c/lookups/ownerId/options";
const EXPLAIN = "POST /api/v1/objects/Deal__c/records/r1/access-explanation";
const OWNER_FIELD = field("ownerId", "LOOKUP", {
  label: "Owner",
  targetObject: "User",
  targetLabel: "User",
  kind: "SYSTEM",
});
const NOTHING = { read: false, change: false, delete: false, removeForGood: false, manage: false };
const READ_CHANGE = { read: true, change: true, delete: false, removeForGood: false, manage: false };

beforeEach(() => {
  document.cookie = "XSRF-TOKEN=test-token; path=/";
});

afterEach(() => {
  vi.unstubAllGlobals();
  document.cookie = "XSRF-TOKEN=; path=/; max-age=0";
});

const reason = (kind: string, status: string, gives = NOTHING, name?: string, grantedBy: unknown[] = []) => ({
  kind,
  status,
  gives,
  grantedBy,
  ...(name ? { name } : {}),
});

const explanation = (extra: Record<string, unknown> = {}) => ({
  userId: PERSON,
  mayReadObject: true,
  mayChangeObject: true,
  mayDeleteObject: false,
  defaultAccess: "PRIVATE",
  grantViaHierarchy: true,
  hierarchyAccess: "READ",
  result: READ_CHANGE,
  reasons: [
    reason("VIEW_ALL", "NOT_HELD"),
    reason("MODIFY_ALL", "NOT_HELD"),
    reason("DEFAULT", "NOT_MET"),
    reason("POLICY", "APPLIES", READ_CHANGE, "Assigned tasks"),
    reason("SHARE", "NOT_MET"),
  ],
  truncated: false,
  ...extra,
});

async function open(handler: Handler): Promise<Call[]> {
  const calls = fakeApi({
    [OPTIONS]: () => json({ data: [{ id: PERSON, label: "User A" }] }),
    [EXPLAIN]: handler,
  });
  render(
    <AccessExplanationPanel objectApiName="Deal__c" recordId="r1" ownerField={OWNER_FIELD} onClose={() => {}} />,
  );
  fireEvent.focus(screen.getByLabelText("Person"));
  fireEvent.click(await screen.findByRole("button", { name: "User A" }));
  fireEvent.click(screen.getByRole("button", { name: "Explain" }));
  return calls;
}

describe("why can this person see this record", () => {
  it("asks for the chosen person and lists every reason in words", async () => {
    const calls = await open(() => json({ data: explanation() }));

    expect(await screen.findByTestId("explanation-summary")).toHaveTextContent("This person may: read, change.");
    expect(screen.getByText("Record level policy: Assigned tasks")).toBeInTheDocument();
    expect(screen.getByText("Default access of the object (Private)")).toBeInTheDocument();
    expect(screen.getByText("Shared by hand")).toBeInTheDocument();
    expect(screen.getByText(/It would take the permission "View all"/)).toBeInTheDocument();
    expect(JSON.parse(calls.find((call) => call.key === EXPLAIN)!.body)).toEqual({ userId: PERSON });
  });

  it("says what gives a permission that reaches every record", async () => {
    const all = { read: true, change: false, delete: false, removeForGood: false, manage: false };
    await open(() =>
      json({
        data: explanation({
          result: all,
          reasons: [reason("VIEW_ALL", "APPLIES", all, undefined, [{ kind: "ACCESS_POLICY", name: "Auditors" }])],
        }),
      }),
    );

    expect(await screen.findByText("From the access policy Auditors.")).toBeInTheDocument();
  });

  it("says that everything was looked at when the person cannot see the record", async () => {
    await open(() => json({ data: explanation({ result: NOTHING }) }));

    expect(await screen.findByTestId("explanation-summary")).toHaveTextContent(
      "This person cannot see this record. Everything below was checked.",
    );
  });

  it("says when the object itself may not be read", async () => {
    await open(() => json({ data: explanation({ mayReadObject: false, result: NOTHING, reasons: [] }) }));

    expect(await screen.findByTestId("explanation-summary")).toHaveTextContent("may not read records of this object");
    expect(screen.queryByRole("table")).not.toBeInTheDocument();
  });

  it("shows the server's words for a refusal", async () => {
    await open(() => refusal("FORBIDDEN", "You do not have permission to do this.", 403));

    expect(await screen.findByRole("alert")).toHaveTextContent("You do not have permission to do this.");
  });
});
