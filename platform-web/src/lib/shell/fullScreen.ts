import { useEffect } from "react";

/**
 * Takes the frame of the platform away while a screen asks for the whole window (the report builder, B2): the header, the
 * strip and the side rail are not drawn, and the content has the whole width. The screen itself says how to come back; this
 * only marks the page, and the style does the rest. The mark is taken away when the screen goes or stops asking, so every
 * other page keeps its frame. It decides nothing about what a person may see. A screen whose changes can go into a change
 * set keeps the bar that says where they go.
 */
export function useFullScreen(on: boolean, keepChangeBar = false): void {
  useEffect(() => {
    if (!on) {
      return;
    }
    const root = document.documentElement;
    root.dataset.fullscreen = "true";
    if (keepChangeBar) {
      root.dataset.changebar = "keep";
    }
    return () => {
      delete root.dataset.fullscreen;
      delete root.dataset.changebar;
    };
  }, [on, keepChangeBar]);
}
