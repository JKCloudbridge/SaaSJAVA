import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { useState } from "react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { emptyState, type BuilderState } from "@/lib/reports/builderState";
import { AddedTemplate } from "./AddedTemplate";

const api = vi.hoisted(() => ({ templateDataset: vi.fn() }));
vi.mock("@/lib/reports/reportApi", async (original) => ({
  ...(await original<typeof import("@/lib/reports/reportApi")>()),
  ...api,
}));

const description = {
  labels: [
    { id: "lbl-plan", name: "plan_score", display: "Plan score" },
    { id: "lbl-other", name: "other", display: "Other" },
  ],
  aggregates: ["SUM", "AVERAGE"],
};

function Harness() {
  const [state, setState] = useState<BuilderState>({
    ...emptyState({ kind: "TEMPLATE", templateId: "t-1" }),
  });
  return (
    <>
      <output data-testid="join">{JSON.stringify(state.join)}</output>
      <AddedTemplate
        application="core"
        state={state}
        templates={[
          { id: "t-1", name: "Score form", number: "F/1" },
          { id: "t-2", name: "Plan form", number: "F/2" },
        ]}
        onChange={setState}
      />
    </>
  );
}

beforeEach(() => {
  api.templateDataset.mockReset();
  api.templateDataset.mockResolvedValue({
    ok: true,
    data: { data: description },
  });
});

describe("Add template", () => {
  it("offers every template but the one the report is on", () => {
    render(<Harness />);
    expect(
      screen.queryByRole("option", { name: "F/1 Score form" }),
    ).not.toBeInTheDocument();
    expect(
      screen.getByRole("option", { name: "F/2 Plan form" }),
    ).toBeInTheDocument();
  });

  it("reads the added template, lets a total be chosen and asks for the word of the plan", async () => {
    render(<Harness />);

    fireEvent.change(screen.getByLabelText("Template to add"), {
      target: { value: "t-2" },
    });
    await waitFor(() =>
      expect(api.templateDataset).toHaveBeenCalledWith("core", "t-2"),
    );
    fireEvent.click(
      await screen.findByRole("checkbox", { name: "Plan score" }),
    );
    fireEvent.click(
      screen.getByRole("checkbox", { name: /word of the action plan/i }),
    );

    expect(
      JSON.parse(screen.getByTestId("join").textContent ?? "null"),
    ).toEqual({
      templateId: "t-2",
      measures: [{ ref: "lbl-plan", part: "VALUE" }],
      words: true,
    });
  });

  it("takes the added template away when None is chosen", async () => {
    render(<Harness />);
    fireEvent.change(screen.getByLabelText("Template to add"), {
      target: { value: "t-2" },
    });
    fireEvent.change(screen.getByLabelText("Template to add"), {
      target: { value: "" },
    });
    expect(screen.getByTestId("join").textContent).toBe("null");
  });
});
