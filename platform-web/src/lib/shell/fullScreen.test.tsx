import { render } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { useFullScreen } from "./fullScreen";

function Screen({ on }: { on: boolean }) {
  useFullScreen(on);
  return null;
}

describe("the full screen mark", () => {
  it("is on the page while a screen asks for it and gone when it stops asking", () => {
    const view = render(<Screen on />);
    expect(document.documentElement.dataset.fullscreen).toBe("true");

    view.rerender(<Screen on={false} />);
    expect(document.documentElement.dataset.fullscreen).toBeUndefined();
  });

  it("is taken away when the screen goes", () => {
    const view = render(<Screen on />);
    view.unmount();

    expect(document.documentElement.dataset.fullscreen).toBeUndefined();
  });

  it("is never put on a page that did not ask", () => {
    render(<Screen on={false} />);

    expect(document.documentElement.dataset.fullscreen).toBeUndefined();
  });
});
