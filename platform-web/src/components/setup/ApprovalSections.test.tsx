import { fireEvent, render, screen, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { fakeApi, json } from "@/test/fakeApi";
import { ShellProviders } from "@/test/shellApi";
import { ApprovalSections } from "./ApprovalSections";

vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

const listed = (label: string, overlaps: { label: string; certain: boolean }[] = []) => ({
  objectApiName: "Fill",
  objectLabel: "Fill-in",
  apiName: `${label}__c`,
  label,
  active: true,
  overlaps,
});

const SECTIONS = [
  { key: "documents", label: "Documents", starts: [], processes: [listed("Monthly")] },
  {
    key: "core",
    label: "Core",
    starts: [{ objectApiName: "Fill", label: "Fill-in", criteria: "application = 'core'" }],
    processes: [listed("Review", [{ label: "Review again", certain: true }]), listed("Review again", [{ label: "Review", certain: false }])],
  },
];

function open() {
  fakeApi({ "GET /api/v1/metadata/approvals/overview": () => json({ data: { sections: SECTIONS } }) });
  render(
    <ShellProviders>
      <ApprovalSections />
    </ShellProviders>,
  );
}

beforeEach(() => window.localStorage.clear());
afterEach(() => vi.unstubAllGlobals());

describe("the approval processes by application", () => {
  it("shows a section for each application with its count, and the warnings of a pair", async () => {
    open();

    const sections = await screen.findAllByTestId("approval-section");

    expect(sections).toHaveLength(2);
    expect(within(sections[1]!).getByRole("button", { name: "Core (2)" })).toHaveAttribute("aria-expanded", "true");
    expect(within(sections[1]!).getByText(/This process and "Review again" can both fit the same record/)).toBeInTheDocument();
    expect(within(sections[1]!).getByText(/Cannot tell whether this process and "Review"/)).toBeInTheDocument();
    expect(within(sections[0]!).queryByTestId("approval-overlap")).toBeNull();
  });

  it("keeps a section closed in this browser, and filters by name", async () => {
    open();
    fireEvent.click(await screen.findByRole("button", { name: "Documents (1)" }));

    expect(screen.queryByRole("link", { name: "Monthly" })).toBeNull();
    expect(window.localStorage.getItem("approval-sections-closed")).toBe('["documents"]');

    fireEvent.change(screen.getByRole("searchbox", { name: "Search by name" }), { target: { value: "again" } });
    expect(screen.getAllByTestId("approval-section")).toHaveLength(1);
    expect(screen.queryByRole("link", { name: "Review" })).toBeNull();
  });
});
