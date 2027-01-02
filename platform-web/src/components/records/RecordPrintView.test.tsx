import { render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { ObjectForm, RecordView } from "@/lib/records/types";
import { fakeApi, json } from "@/test/fakeApi";
import { RecordPrintView } from "./RecordPrintView";

const BASE = "/api/v1/objects/NonConformity";
const FORM = {
  fields: [{ apiName: "statement", label: "Statement", type: "LONG_TEXT" }],
  layout: { sections: [{ label: "Finding", columns: 1, fields: ["statement"] }] },
} as unknown as ObjectForm;
const RECORD = { id: "n1", ownerId: "", version: 1, fields: { statement: "unlabelled shelf" } } as unknown as RecordView;

afterEach(() => {
  vi.unstubAllGlobals();
});

function print() {
  render(<RecordPrintView title="NCR-0001" objectApiName="NonConformity" form={FORM} record={RECORD} blocks={[]} onClose={() => {}} />);
}

describe("the printed form of a record", () => {
  it("ends with who submitted and approved it, and its files", async () => {
    const person = (name: string) => ({ userId: name, name });
    fakeApi({
      [`GET ${BASE}/records/n1/approval`]: () =>
        json({
          data: {
            current: {
              summary: { submittedBy: person("user-a"), startedAt: "2027-01-02T08:00:00Z" },
              steps: [{ label: "Verify", assignments: [{ id: "t1", status: "APPROVED", assignee: person("admin-a"), decidedAt: "2027-01-03T08:00:00Z" }] }],
            },
          },
        }),
      [`GET ${BASE}/records/n1/files`]: () => json({ data: [{ id: "f1", name: "plan.zip" }] }),
    });
    print();

    expect(await screen.findByText(/user-a, /)).toBeInTheDocument();
    expect(screen.getByText("Approved by (Verify)")).toBeInTheDocument();
    expect(screen.getByText(/admin-a, /)).toBeInTheDocument();
    expect(await screen.findByText("plan.zip")).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Finding" })).toBeInTheDocument();
  });

  it("says nothing about an approval or files where there are none", async () => {
    const calls = fakeApi({
      [`GET ${BASE}/records/n1/approval`]: () => json({ data: {} }),
      [`GET ${BASE}/records/n1/files`]: () => json({ data: [] }),
    });
    print();

    await vi.waitFor(() => expect(calls).toHaveLength(2));
    expect(screen.queryByRole("heading", { name: "Files" })).toBeNull();
    expect(screen.queryByRole("heading", { name: "Submitted and approved" })).toBeNull();
  });
});
