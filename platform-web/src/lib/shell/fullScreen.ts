import { useEffect } from "react";

/**
 * Takes the frame of the platform away while a screen asks for the whole window (the report builder, B2): the header, the
 * strip and the side rail are not drawn, and the content has the whole width. The screen itself says how to come back; this
 * only marks the page, and the style does the rest. The mark is taken away when the screen goes or stops asking, so every
 * other page keeps its frame. It decides nothing about what a person may see.
 */
export function useFullScreen(on: boolean): void {
  useEffect(() => {
    if (!on) {
      return;
    }
    const root = document.documentElement;
    root.dataset.fullscreen = "true";
    return () => {
      delete root.dataset.fullscreen;
    };
  }, [on]);
}
