"use client";

import { useRef } from "react";
import { nextKey, type StripTab } from "@/lib/sheets/tabStrip";

/** The id of the tab button of a tab, so the panel that shows it can name it. */
export function stripTabId(prefix: string, key: string): string {
  return `${prefix}-tab-${key}`;
}

/**
 * The tabs of a template under the grid, as in a spreadsheet program (SH7, ADR-0264): one for each tab, the open one
 * marked, each with the small tags the server's counts give (required cells still empty, information only, the reviewer's
 * tab). It is a tab list: Left and Right move between the tabs, Home and End go to the first and the last, and Enter or
 * Space opens the one that has the focus. The panel it controls is drawn by the caller and takes
 * `role="tabpanel"`, `id={panelId}` and `aria-labelledby={stripTabId(prefix, current)}`.
 *
 * On a phone it is a list at the top instead (`narrow`): the tabs are buttons in a list and the open one is marked
 * `aria-current`. A template of one tab has no strip. It decides nothing: it draws what it is given and tells the caller
 * which tab was chosen.
 */
export function SheetTabStrip({
  tabs,
  current,
  onChange,
  label,
  prefix,
  panelId,
  narrow = false,
}: {
  tabs: readonly StripTab[];
  current: string;
  onChange(key: string): void;
  /** What the list is called for a screen reader. */
  label: string;
  /** Makes the ids of the tab buttons unique on the page. */
  prefix: string;
  /** The id of the panel the tabs control. */
  panelId: string;
  narrow?: boolean;
}) {
  const buttons = useRef(new Map<string, HTMLButtonElement>());
  if (tabs.length < 2) {
    return null;
  }
  const keys = tabs.map((tab) => tab.key);

  const content = (tab: StripTab) => (
    <>
      <span className="sheet-tabstrip-name">{tab.name}</span>
      {tab.tags.map((tag) => (
        <span
          key={tag.text}
          className={["sheet-tabstrip-tag", `sheet-tabstrip-tag-${tag.tone}`].join(" ")}
          title={tag.words}
          data-testid={`sheet-tab-tag-${tab.key}`}
        >
          {tag.text}
          <span className="visually-hidden">: {tag.words}</span>
        </span>
      ))}
    </>
  );

  if (narrow) {
    return (
      <nav aria-label={label} className="sheet-tabstrip sheet-tabstrip-list" data-testid="sheet-tabstrip">
        <ul>
          {tabs.map((tab) => (
            <li key={tab.key}>
              <button
                type="button"
                className="sheet-tabstrip-tab"
                aria-current={tab.key === current ? "true" : undefined}
                onClick={() => onChange(tab.key)}
              >
                {content(tab)}
              </button>
            </li>
          ))}
        </ul>
      </nav>
    );
  }

  return (
    <div role="tablist" aria-label={label} className="sheet-tabstrip" data-testid="sheet-tabstrip">
      {tabs.map((tab) => (
        <button
          key={tab.key}
          type="button"
          role="tab"
          id={stripTabId(prefix, tab.key)}
          ref={(node) => {
            if (node) {
              buttons.current.set(tab.key, node);
            } else {
              buttons.current.delete(tab.key);
            }
          }}
          aria-selected={tab.key === current}
          aria-controls={panelId}
          // Only the open tab is reached by Tab; the arrow keys move between the tabs (the roving tab stop of a tab list).
          tabIndex={tab.key === current ? 0 : -1}
          className="sheet-tabstrip-tab"
          onClick={() => onChange(tab.key)}
          onKeyDown={(event) => {
            const to = nextKey(keys, tab.key, event.key);
            if (to !== null) {
              event.preventDefault();
              buttons.current.get(to)?.focus();
            }
          }}
        >
          {content(tab)}
        </button>
      ))}
    </div>
  );
}
