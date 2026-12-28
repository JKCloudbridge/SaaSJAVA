import { fireEvent, render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { NewReportDialog } from "./NewReportDialog";

const api = vi.hoisted(() => ({ datasetRegistry: vi.fn(), templatesOf: vi.fn() }));
vi.mock("@/lib/reports/reportApi", async (original) => ({ ...(await original<typeof import("@/lib/reports/reportApi")>()), ...api }));

beforeEach(() => {
  Object.values(api).forEach((mock) => mock.mockReset());
  api.datasetRegistry.mockResolvedValue({
    ok: true,
    data: {
      data: [
        { kind: "TEMPLATE" },
        { kind: "OBJECT", id: "InspectionFill", label: "Fill-ins" },
        { kind: "APPROVAL" },
        { kind: "SYSTEM", id: "QUALITY", label: "Quality tables" },
      ],
    },
  });
  api.templatesOf.mockResolvedValue({ ok: true, data: { data: { rows: [{ id: "t-1", name: "Plant activity", number: "PA-1" }] } } });
});

async function opened() {
  const onNext = vi.fn();
  const onClose = vi.fn();
  render(<NewReportDialog application="core" onNext={onNext} onClose={onClose} />);
  await screen.findByRole("option", { name: "Fill-ins" });
  return { onNext, onClose };
}

describe("the New report popup", () => {
  it("offers the choices the builder always had, from the server's registry", async () => {
    await opened();

    const built = screen.getByLabelText("Built on");
    expect(Array.from(built.querySelectorAll("option")).map((option) => option.textContent)).toEqual([
      "The values the labels of a template keep",
      "The records of an object",
      "The approval requests of an object",
      "A table the platform works out",
    ]);
  });

  it("keeps Next off, with the reason in words, until the choice is complete", async () => {
    const { onNext } = await opened();

    expect(screen.getByRole("button", { name: "Next" })).toBeDisabled();
    expect(screen.getByTestId("new-report-reason")).toHaveTextContent("Choose an object to continue.");
    fireEvent.click(screen.getByRole("button", { name: "Next" }));
    expect(onNext).not.toHaveBeenCalled();

    fireEvent.change(screen.getByLabelText("Object"), { target: { value: "InspectionFill" } });
    expect(screen.getByRole("button", { name: "Next" })).toBeEnabled();
    expect(screen.queryByTestId("new-report-reason")).toBeNull();
  });

  it.each([
    ["OBJECT", "Object", "InspectionFill", { kind: "OBJECT", object: "InspectionFill" }, "Choose an object to continue."],
    ["APPROVAL", "Object", "InspectionFill", { kind: "APPROVAL", object: "InspectionFill" }, "Choose an object to continue."],
    ["TEMPLATE", "Template", "t-1", { kind: "TEMPLATE", templateId: "t-1" }, "Choose a template to continue."],
    ["SYSTEM", "Tables of", "QUALITY", { kind: "SYSTEM", object: "QUALITY" }, "Choose the platform tables to continue."],
  ])("hands the %s choice to Next and nothing else", async (basis, label, value, expected, reason) => {
    const { onNext } = await opened();

    fireEvent.change(screen.getByLabelText("Built on"), { target: { value: basis } });
    expect(screen.getByTestId("new-report-reason")).toHaveTextContent(reason);
    fireEvent.change(screen.getByLabelText(label), { target: { value } });
    fireEvent.click(screen.getByRole("button", { name: "Next" }));

    expect(onNext).toHaveBeenCalledWith(expected);
  });

  it("forgets a choice when the person changes what the report is built on", async () => {
    await opened();
    fireEvent.change(screen.getByLabelText("Object"), { target: { value: "InspectionFill" } });
    expect(screen.getByRole("button", { name: "Next" })).toBeEnabled();

    fireEvent.change(screen.getByLabelText("Built on"), { target: { value: "TEMPLATE" } });
    expect(screen.getByRole("button", { name: "Next" })).toBeDisabled();
  });

  it("cancels with the button and with Escape, and creates nothing", async () => {
    const { onClose, onNext } = await opened();

    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    expect(onClose).toHaveBeenCalledTimes(1);
    fireEvent.keyDown(document, { key: "Escape" });
    expect(onClose.mock.calls.length).toBeGreaterThanOrEqual(2);
    expect(onNext).not.toHaveBeenCalled();
  });

  it("holds the focus in the popup", async () => {
    await opened();

    expect(screen.getByRole("dialog")).toContainElement(document.activeElement as HTMLElement);
  });

  it("shows the server's words when the registry cannot be read", async () => {
    api.datasetRegistry.mockResolvedValue({ ok: false, failure: { code: "FORBIDDEN", message: "No datasets for you." } });
    render(<NewReportDialog application="core" onNext={vi.fn()} onClose={vi.fn()} />);

    expect(await screen.findByText("No datasets for you.")).toBeInTheDocument();
  });
});
