import { configure, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { fakeApi, json } from "@/test/fakeApi";
import type { TemplateContextView, TemplateReportingView } from "./api";
import { TemplateReporting } from "./TemplateReporting";

configure({ asyncUtilTimeout: 5000 });

const ID = "0198f5c0-0000-7000-8000-000000000077";

function context(extra: Partial<TemplateContextView> = {}): TemplateContextView {
  return {
    dimension: "PLANT",
    grain: "MONTH",
    fromApplication: true,
    locked: false,
    canChange: true,
    financialYearStartMonth: 4,
    ...extra,
  };
}

function reporting(extra: Partial<TemplateReportingView> = {}): TemplateReportingView {
  return {
    activeVersion: 2,
    canChange: true,
    rule: { chosen: false, enabled: true, applicationLimit: 85 },
    labels: [
      { labelId: "lbl00000001", name: "score", display: "Score", kind: "CELL", sheetKey: "main" },
      { labelId: "lbl00000002", name: "cost", display: "Cost", kind: "SERIES", sheetKey: "main", unit: "INR" },
    ],
    ...extra,
  };
}

function draw(held: { context?: TemplateContextView; reporting?: TemplateReportingView } = {}) {
  const onContext = vi.fn();
  const onReporting = vi.fn();
  render(
    <TemplateReporting
      templateId={ID}
      context={held.context ?? context()}
      reporting={held.reporting ?? reporting()}
      onContext={onContext}
      onReporting={onReporting}
    />,
  );
  return { onContext, onReporting };
}

describe("what a template says about its fill-ins and its labels outside the Revision", () => {
  it("sets the context and hands the server's answer on", async () => {
    const changed = context({ grain: "YEAR", fromApplication: false });
    const calls = fakeApi({ [`PUT /api/v1/templates/${ID}/context`]: () => json({ data: changed }) });
    const { onContext } = draw();

    fireEvent.change(screen.getByLabelText("Its period is"), { target: { value: "YEAR" } });
    fireEvent.click(screen.getByRole("button", { name: "Save context" }));

    await waitFor(() => expect(onContext).toHaveBeenCalledWith(changed));
    expect(JSON.parse(calls.find((call) => call.key.startsWith("PUT"))?.body ?? "{}")).toEqual({ dimension: "PLANT", grain: "YEAR" });
  });

  it("shows a fixed context as it is, with the server's reason and nothing to save", () => {
    draw({ context: context({ locked: true, canChange: false, reason: "This template has fill-ins, so its context can no longer change." }) });

    expect(screen.getByLabelText("Its period is")).toBeDisabled();
    expect(screen.getByText(/can no longer change/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Save context" })).toBeNull();
  });

  it("saves the details of a label, leaving out what was not chosen, and shows the server's words for a refusal", async () => {
    fakeApi({
      [`PUT /api/v1/templates/${ID}/labels/lbl00000002/details`]: () =>
        json({ error: { code: "VALIDATION_ERROR", message: "Choose another label of this template." } }, 400),
    });
    draw();

    const form = screen.getByRole("form", { name: "Details of Cost" });
    fireEvent.change(form.querySelector("input") as HTMLElement, { target: { value: "lakh" } });
    fireEvent.click(screen.getByRole("button", { name: "Save details of Cost" }));

    expect(await screen.findByText("Choose another label of this template.")).toBeInTheDocument();
  });

  it("offers the rule to a person who may change it and tells a template that never chose that it keeps the marker", () => {
    draw();

    expect(screen.getByText(/keeps the score the sheet marks and the application's limit/)).toBeInTheDocument();
    expect(screen.getByText(/The application's limit is 85/)).toBeInTheDocument();
    const choices = screen.getByLabelText("The score is");
    expect(Array.from(choices.querySelectorAll("option"), (o) => o.textContent)).toEqual(["The score the sheet marks", "Score"]);
  });

  it("sends the rule with its own limit", async () => {
    const calls = fakeApi({ [`PUT /api/v1/templates/${ID}/action-plan-rule`]: () => json({ data: reporting() }) });
    const { onReporting } = draw();

    fireEvent.change(screen.getByLabelText("The score is"), { target: { value: "lbl00000001" } });
    fireEvent.change(screen.getByLabelText("Limit (0 to 100)"), { target: { value: "90" } });
    fireEvent.click(screen.getByRole("button", { name: "Save rule" }));

    await waitFor(() => expect(onReporting).toHaveBeenCalled());
    expect(JSON.parse(calls.find((call) => call.key.startsWith("PUT"))?.body ?? "{}")).toEqual({
      enabled: true,
      labelId: "lbl00000001",
      limit: "90",
    });
  });

  it("changes nothing for a person who may not change the template", () => {
    draw({ reporting: reporting({ canChange: false }), context: context({ canChange: false }) });

    expect(screen.queryByRole("button", { name: "Save rule" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Save details of Cost" })).toBeNull();
    expect(screen.getByLabelText("A fill-in is for")).toBeDisabled();
  });
});
