import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { FillReferencesPanel } from "./FillReferences";

const get = vi.fn();
const refresh = vi.fn();
vi.mock("@/lib/sheets/fillApi", () => ({
  getFillReferences: (...args: unknown[]) => get(...args),
  refreshFillReferences: (...args: unknown[]) => refresh(...args),
}));

const owner = { object: "Fill", id: "f1" };
const kept = {
  sheetKey: "main",
  cell: "r2:n",
  ordinal: 0,
  state: "KEPT",
  words: "A value was read from another template.",
  kind: "NUMBER",
  value: "12.5",
  sourceStatus: "DRAFT",
  changed: false,
};

function answer(references: object[], canRefresh = true) {
  return Promise.resolve({ ok: true, data: { references, canRefresh } });
}

describe("the values a fill-in read from other templates", () => {
  beforeEach(() => {
    get.mockReset();
    refresh.mockReset();
  });

  it("draws nothing for a fill-in that reads nothing", async () => {
    get.mockReturnValue(answer([]));
    const { container } = render(<FillReferencesPanel owner={owner} stamp={1} onRefreshed={() => {}} />);

    await waitFor(() => expect(get).toHaveBeenCalled());
    expect(container).toBeEmptyDOMElement();
  });

  it("shows the kept value, its words and where it came from", async () => {
    get.mockReturnValue(answer([kept]));
    render(<FillReferencesPanel owner={owner} stamp={1} onRefreshed={() => {}} />);

    expect(await screen.findByText("12.5")).toBeInTheDocument();
    expect(screen.getByText("A value was read from another template.")).toBeInTheDocument();
    expect(screen.getByText("DRAFT")).toBeInTheDocument();
    expect(screen.queryByTestId("references-changed")).toBeNull();
  });

  it("says another template has changed and refreshes on the filler's click", async () => {
    get.mockReturnValue(answer([{ ...kept, changed: true }]));
    refresh.mockReturnValue(answer([{ ...kept, value: "20" }]));
    const onRefreshed = vi.fn();
    render(<FillReferencesPanel owner={owner} stamp={1} onRefreshed={onRefreshed} />);

    expect(await screen.findByTestId("references-changed")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Refresh" }));

    expect(await screen.findByText("20")).toBeInTheDocument();
    expect(onRefreshed).toHaveBeenCalledTimes(1);
    expect(screen.queryByTestId("references-changed")).toBeNull();
  });

  it("offers no Refresh to someone who cannot", async () => {
    get.mockReturnValue(answer([kept], false));
    render(<FillReferencesPanel owner={owner} stamp={1} onRefreshed={() => {}} />);

    await screen.findByText("12.5");
    expect(screen.queryByRole("button", { name: "Refresh" })).toBeNull();
  });

  it("shows the server's own words when a refresh is refused", async () => {
    get.mockReturnValue(answer([kept]));
    refresh.mockReturnValue(Promise.resolve({ ok: false, failure: { code: "FORBIDDEN", message: "Only the person who started a fill-in can refresh it." } }));
    render(<FillReferencesPanel owner={owner} stamp={1} onRefreshed={() => {}} />);

    fireEvent.click(await screen.findByRole("button", { name: "Refresh" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("Only the person who started");
  });
});
