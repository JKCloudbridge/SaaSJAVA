"use client";

import { useRef } from "react";

export interface PaneTab {
  key: string;
  label: string;
}

/** The id of the tab button of a tab, so the panel that shows it can name it. */
export function paneTabId(prefix: string, key: string): string {
  return `${prefix}-tab-${key}`;
}

/** The id of the panel of a tab. */
export function panePanelId(prefix: string, key: string): string {
  return `${prefix}-panel-${key}`;
}

/**
 * A short row of tabs over a pane (B2): the Fields and Filters of the left pane. Left and Right move between them, Home and
 * End go to the first and last, and the tab that has the focus opens at once (there are two, and a panel costs nothing to
 * draw). The panel is drawn by the caller with `role="tabpanel"`, `id={panePanelId(prefix, key)}` and
 * `aria-labelledby={paneTabId(prefix, key)}`.
 */
export function PaneTabs({
  tabs,
  current,
  onChange,
  label,
  prefix,
}: {
  tabs: readonly PaneTab[];
  current: string;
  onChange: (key: string) => void;
  label: string;
  prefix: string;
}) {
  const buttons = useRef(new Map<string, HTMLButtonElement>());

  function go(key: string | undefined) {
    if (key === undefined) {
      return;
    }
    onChange(key);
    buttons.current.get(key)?.focus();
  }

  return (
    <div className="report-tabs" role="tablist" aria-label={label}>
      {tabs.map((tab, at) => (
        <button
          key={tab.key}
          ref={(node) => {
            if (node) {
              buttons.current.set(tab.key, node);
            } else {
              buttons.current.delete(tab.key);
            }
          }}
          type="button"
          role="tab"
          id={paneTabId(prefix, tab.key)}
          aria-selected={tab.key === current}
          aria-controls={panePanelId(prefix, tab.key)}
          tabIndex={tab.key === current ? 0 : -1}
          onClick={() => onChange(tab.key)}
          onKeyDown={(event) => {
            if (event.key === "ArrowRight") {
              event.preventDefault();
              go(tabs[(at + 1) % tabs.length]?.key);
            } else if (event.key === "ArrowLeft") {
              event.preventDefault();
              go(tabs[(at - 1 + tabs.length) % tabs.length]?.key);
            } else if (event.key === "Home") {
              event.preventDefault();
              go(tabs[0]?.key);
            } else if (event.key === "End") {
              event.preventDefault();
              go(tabs[tabs.length - 1]?.key);
            }
          }}
        >
          {tab.label}
        </button>
      ))}
    </div>
  );
}
