import { fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { fakeApi, json } from "@/test/fakeApi";
import { RecordFillTab } from "./RecordFillTab";

const TAB = "GET /api/v1/objects/Audit/records/r1/fill-tabs/check";

const columns = { number: "Sr. No.", title: "Process", form: "Check sheet", person: "Auditor", date: "Date" };
const lines = [
  { rowId: "p1", number: "1", title: "Purchasing", formName: "Check sheet A", person: "user-a", progress: "IN_PROGRESS", mine: false, early: false },
  { rowId: "p2", number: "2", title: "Stores", progress: "NOT_STARTED", mine: false, early: false },
];
const base = {
  key: "check",
  label: "Check sheet",
  templateObject: "InspectionTemplate",
  fillObject: "InspectionFill",
  requestObject: "InspectionChangeRequest",
  handOverTo: [],
  starts: [],
  lines: [],
};

/** The list when no line is asked for, else the line itself. */
function answer(landOn?: string) {
  return (request: Request) => {
    const row = new URL(request.url).searchParams.get("row");
    return json({
      data: row
        ? { ...base, state: "NOT_STARTED", message: `about ${row}`, line: lines.find((line) => line.rowId === row) }
        : { ...base, state: "LIST", lines, columns, landOn },
    });
  };
}

function tab() {
  render(<RecordFillTab objectApiName="Audit" recordId="r1" tab="check" label="Check sheet" onChanged={vi.fn()} registerLeave={vi.fn()} />);
}

afterEach(() => {
  vi.unstubAllGlobals();
  window.history.replaceState(null, "", "/");
});

describe("a tab with a form for each line", () => {
  it("lists every line, also those not started, with its state", async () => {
    fakeApi({ [TAB]: answer() });
    tab();

    expect(await screen.findByRole("button", { name: "Purchasing" })).toBeInTheDocument();
    expect(screen.getByRole("columnheader", { name: "Auditor" })).toBeInTheDocument();
    expect(screen.getByText("In progress")).toBeInTheDocument();
    expect(screen.getByText("Not started")).toBeInTheDocument();
    expect(screen.getByText("Not chosen")).toBeInTheDocument();
  });

  it("opens a chosen line, keeps it in the address and goes back to the list", async () => {
    window.history.replaceState(null, "", "/?tab=check");
    fakeApi({ [TAB]: answer() });
    tab();

    fireEvent.click(await screen.findByRole("button", { name: "Stores" }));
    expect(await screen.findByText("about p2")).toBeInTheDocument();
    expect(window.location.search).toContain("row=p2");

    fireEvent.click(screen.getByRole("button", { name: "Back to the list" }));
    expect(await screen.findByRole("button", { name: "Purchasing" })).toBeInTheDocument();
    expect(window.location.search).not.toContain("row=");
  });

  it("takes a person to the line the server names, once", async () => {
    fakeApi({ [TAB]: answer("p1") });
    tab();

    expect(await screen.findByText("about p1")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Back to the list" }));

    expect(await screen.findByRole("button", { name: "Purchasing" })).toBeInTheDocument();
    expect(screen.queryByText("about p1")).toBeNull();
  });

  it("opens the line a link names", async () => {
    window.history.replaceState(null, "", "/?tab=check&row=p2");
    fakeApi({ [TAB]: answer("p1") });
    tab();

    expect(await screen.findByText("about p2")).toBeInTheDocument();
  });
});
