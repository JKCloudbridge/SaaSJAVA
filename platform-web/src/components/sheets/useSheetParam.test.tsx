import { act, renderHook } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { currentUrl, fakeRouter, setUrl } from "@/test/navigation";
import { useSheetParam } from "./useSheetParam";

vi.mock("next/navigation", async () => (await import("@/test/navigation")).navigationMock);

beforeEach(() => {
  fakeRouter.push.mockClear();
  setUrl("/apps/inspection/templates");
});

// SH7: the open tab of a sheet is in the address, so a link opens it and Back returns to the one before.
describe("the tab in the address", () => {
  it("reads the tab the address names", () => {
    setUrl("/apps/inspection/templates?open=abc&tab=sheet&sheet=t2");

    const { result } = renderHook(() => useSheetParam());

    expect(result.current.sheet).toBe("t2");
  });

  it("has none when the address names none", () => {
    setUrl("/apps/inspection/templates?open=abc&tab=sheet");

    const { result } = renderHook(() => useSheetParam());

    expect(result.current.sheet).toBeUndefined();
  });

  it("writes the chosen tab as a new step of the history and keeps the rest of the address", () => {
    setUrl("/apps/inspection/templates?open=abc&tab=sheet");
    const { result } = renderHook(() => useSheetParam());

    act(() => result.current.setSheet("t3"));

    expect(fakeRouter.push).toHaveBeenCalledWith("/apps/inspection/templates?open=abc&tab=sheet&sheet=t3");
    expect(currentUrl()).toBe("/apps/inspection/templates?open=abc&tab=sheet&sheet=t3");
  });

  it("changes the tab that was there", () => {
    setUrl("/apps/inspection/templates?open=abc&tab=sheet&sheet=t2");
    const { result } = renderHook(() => useSheetParam());

    act(() => result.current.setSheet("main"));

    expect(currentUrl()).toBe("/apps/inspection/templates?open=abc&tab=sheet&sheet=main");
  });

  it("writes the tab into an address that had no query", () => {
    const { result } = renderHook(() => useSheetParam());

    act(() => result.current.setSheet("t2"));

    expect(currentUrl()).toBe("/apps/inspection/templates?sheet=t2");
  });
});
