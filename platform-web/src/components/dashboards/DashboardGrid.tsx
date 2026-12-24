"use client";

import type { CSSProperties, KeyboardEvent, ReactNode } from "react";
import { readingOrder } from "@/lib/dashboards/gridModel";
import type { TileDraft } from "@/lib/dashboards/dashboardState";

/**
 * The grid itself (R3, ADR-0316): twelve columns of fixed rows, each tile placed by its own column, row, width and height,
 * set as properties the stylesheet reads. The tiles are drawn in reading order (top to bottom, then left to right), so a
 * narrow screen, where the stylesheet stacks them in one column, and a screen reader read them in the same order.
 * It draws what it is given; the controls of the builder come in through `controls`.
 */
export function DashboardGrid({
  tiles,
  tile,
  name,
  controls,
  selected,
  onSelect,
  onTileKey,
  testId = "dashboard-grid",
}: {
  tiles: readonly TileDraft[];
  tile: (draft: TileDraft) => ReactNode;
  name: (draft: TileDraft) => string;
  controls?: (draft: TileDraft) => ReactNode;
  selected?: string;
  onSelect?: (key: string) => void;
  onTileKey?: (draft: TileDraft, event: KeyboardEvent<HTMLElement>) => void;
  testId?: string;
}) {
  return (
    <div className="dashboard-grid" role="list" aria-label="Dashboard tiles" data-testid={testId}>
      {readingOrder(tiles).map((draft) => (
        <section
          key={draft.key}
          role="listitem"
          className={`dashboard-cell${selected === draft.key ? " dashboard-cell-selected" : ""}`}
          style={{ "--tile-col": draft.x + 1, "--tile-row": draft.y + 1, "--tile-w": draft.w, "--tile-h": draft.h } as CSSProperties}
          aria-label={name(draft)}
          tabIndex={onSelect ? 0 : undefined}
          onFocus={onSelect ? () => onSelect(draft.key) : undefined}
          onClick={onSelect ? () => onSelect(draft.key) : undefined}
          onKeyDown={onTileKey ? (event) => onTileKey(draft, event) : undefined}
          data-testid={`dashboard-cell-${draft.key}`}
        >
          {tile(draft)}
          {controls ? <div className="dashboard-controls">{controls(draft)}</div> : null}
        </section>
      ))}
    </div>
  );
}
