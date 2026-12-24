/**
 * The grid of a dashboard as pure functions (R3, ADR-0316, ADR-0132): where a tile goes, how it moves and grows, and the
 * order a narrow screen reads them in. A screen only calls these; a drag, a button and a key all end in the same call.
 * They say "no" in plain words at once so a person is not left guessing, and the server judges the same shape again at
 * save, so nothing here is a rule the server does not hold. The columns and the rows come from the server's description
 * of the bounds, never from this file.
 */
export interface GridBounds {
  columns: number;
  maxTileRows: number;
  maxTiles: number;
}

/** The place and the size of one tile; nothing else of it matters to the grid. */
export interface Placed {
  key: string;
  x: number;
  y: number;
  w: number;
  h: number;
}

export type Change<T extends Placed> = { ok: true; tiles: T[] } | { ok: false; reason: string };

/** The most rows a dashboard's rows may start at: the server's own limit, used only to stop a key held down. */
export const LAST_ROW = 199;

export function overlap(a: Placed, b: Placed): boolean {
  return a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h;
}

function hits<T extends Placed>(tiles: readonly T[], one: Placed, except?: string): boolean {
  return tiles.some((other) => other.key !== except && overlap(one, other));
}

/** The first free place, reading left to right then top to bottom, for a tile of this size; none when it cannot fit. */
export function firstFree<T extends Placed>(tiles: readonly T[], w: number, h: number, bounds: GridBounds): { x: number; y: number } | undefined {
  if (w < 1 || h < 1 || w > bounds.columns || h > bounds.maxTileRows) {
    return undefined;
  }
  const lowest = tiles.reduce((most, tile) => Math.max(most, tile.y + tile.h), 0);
  for (let y = 0; y <= Math.min(lowest, LAST_ROW); y++) {
    for (let x = 0; x + w <= bounds.columns; x++) {
      if (!hits(tiles, { key: "", x, y, w, h })) {
        return { x, y };
      }
    }
  }
  return undefined;
}

/** A key no tile has: `t` and the next number above every number in use, at most ten characters. */
export function nextKey(tiles: readonly Placed[]): string {
  const used = tiles.map((tile) => /^t([0-9]+)$/.exec(tile.key)).map((found) => (found ? Number(found[1]) : 0));
  return `t${Math.max(0, ...used) + 1}`;
}

/** Puts a new tile in the first free place. */
export function place<T extends Placed>(tiles: readonly T[], tile: Omit<T, "x" | "y">, bounds: GridBounds): Change<T> {
  if (tiles.length >= bounds.maxTiles) {
    return { ok: false, reason: `A dashboard holds at most ${bounds.maxTiles} tiles.` };
  }
  const spot = firstFree(tiles, tile.w, tile.h, bounds);
  if (!spot) {
    return { ok: false, reason: "There is no room for a tile of this size." };
  }
  return { ok: true, tiles: [...tiles, { ...tile, ...spot } as T] };
}

function replaced<T extends Placed>(tiles: readonly T[], key: string, next: Placed, bounds: GridBounds): Change<T> {
  const current = tiles.find((tile) => tile.key === key);
  if (!current) {
    return { ok: false, reason: "That tile is no longer there." };
  }
  if (![next.x, next.y, next.w, next.h].every(Number.isInteger)) {
    return { ok: false, reason: "A tile is placed by whole cells." };
  }
  if (next.w < 1 || next.h < 1 || next.w > bounds.columns || next.h > bounds.maxTileRows) {
    return { ok: false, reason: `A tile is 1 to ${bounds.columns} columns wide and 1 to ${bounds.maxTileRows} rows high.` };
  }
  if (next.x < 0 || next.y < 0 || next.x + next.w > bounds.columns || next.y > LAST_ROW) {
    return { ok: false, reason: "A tile stays inside the grid." };
  }
  if (hits(tiles, next, key)) {
    return { ok: false, reason: "Another tile is there." };
  }
  return { ok: true, tiles: tiles.map((tile) => (tile.key === key ? { ...tile, x: next.x, y: next.y, w: next.w, h: next.h } : tile)) };
}

function change<T extends Placed>(tiles: readonly T[], key: string, next: (tile: T) => Placed, bounds: GridBounds): Change<T> {
  const current = tiles.find((tile) => tile.key === key);
  return current ? replaced(tiles, key, next(current), bounds) : { ok: false, reason: "That tile is no longer there." };
}

/** Moves a tile to a place (a drop). */
export function moveTo<T extends Placed>(tiles: readonly T[], key: string, x: number, y: number, bounds: GridBounds): Change<T> {
  return change(tiles, key, (tile) => ({ ...tile, x, y }), bounds);
}

/** Moves a tile by whole cells (an arrow key, a button). */
export function nudge<T extends Placed>(tiles: readonly T[], key: string, dx: number, dy: number, bounds: GridBounds): Change<T> {
  return change(tiles, key, (tile) => ({ ...tile, x: tile.x + dx, y: tile.y + dy }), bounds);
}

/** Makes a tile wider or higher by whole cells (a key with Shift, a button); a negative number makes it smaller. */
export function grow<T extends Placed>(tiles: readonly T[], key: string, dw: number, dh: number, bounds: GridBounds): Change<T> {
  return change(tiles, key, (tile) => ({ ...tile, w: tile.w + dw, h: tile.h + dh }), bounds);
}

/** Sets the size of a tile to what a person typed. */
export function resize<T extends Placed>(tiles: readonly T[], key: string, w: number, h: number, bounds: GridBounds): Change<T> {
  return change(tiles, key, (tile) => ({ ...tile, w, h }), bounds);
}

export function remove<T extends Placed>(tiles: readonly T[], key: string): T[] {
  return tiles.filter((tile) => tile.key !== key);
}

/** The order a narrow screen stacks the tiles in, and a screen reader reads them in: top to bottom, then left to right. */
export function readingOrder<T extends Placed>(tiles: readonly T[]): T[] {
  return [...tiles].sort((a, b) => a.y - b.y || a.x - b.x || a.key.localeCompare(b.key));
}

/** How many rows the grid needs to hold every tile. */
export function rowsNeeded(tiles: readonly Placed[]): number {
  return tiles.reduce((most, tile) => Math.max(most, tile.y + tile.h), 0);
}
