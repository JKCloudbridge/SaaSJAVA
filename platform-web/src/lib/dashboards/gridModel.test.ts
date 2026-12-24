import { describe, expect, it } from "vitest";
import {
  firstFree,
  grow,
  moveTo,
  nextKey,
  nudge,
  overlap,
  place,
  readingOrder,
  remove,
  resize,
  rowsNeeded,
  type GridBounds,
  type Placed,
} from "./gridModel";

const bounds: GridBounds = { columns: 12, maxTileRows: 8, maxTiles: 24 };
const tile = (key: string, x: number, y: number, w: number, h: number): Placed => ({ key, x, y, w, h });

describe("where a tile goes", () => {
  it("takes the first free place, left to right and then down", () => {
    const first = place<Placed>([], { key: "t1", w: 6, h: 4 }, bounds);
    expect(first.ok && first.tiles).toEqual([tile("t1", 0, 0, 6, 4)]);
    const second = place<Placed>(first.ok ? first.tiles : [], { key: "t2", w: 6, h: 4 }, bounds);
    expect(second.ok && second.tiles[1]).toMatchObject({ x: 6, y: 0 });
    const third = place<Placed>(second.ok ? second.tiles : [], { key: "t3", w: 12, h: 1 }, bounds);
    expect(third.ok && third.tiles[2]).toMatchObject({ x: 0, y: 4 });
  });

  it("fills a hole a removed tile left", () => {
    const tiles = [tile("t1", 0, 0, 6, 2), tile("t3", 0, 2, 12, 1)];
    expect(firstFree(tiles, 6, 2, bounds)).toEqual({ x: 6, y: 0 });
  });

  it("refuses in plain words when the dashboard is full or the tile cannot fit", () => {
    const full = Array.from({ length: 24 }, (_, at) => tile(`t${at + 1}`, at % 12, Math.floor(at / 12), 1, 1));
    expect(place<Placed>(full, { key: "t25", w: 1, h: 1 }, bounds)).toEqual({ ok: false, reason: "A dashboard holds at most 24 tiles." });
    expect(place<Placed>([], { key: "t1", w: 13, h: 1 }, bounds).ok).toBe(false);
    expect(place<Placed>([], { key: "t1", w: 1, h: 9 }, bounds).ok).toBe(false);
  });

  it("never gives a key that is in use", () => {
    expect(nextKey([])).toBe("t1");
    expect(nextKey([tile("t1", 0, 0, 1, 1), tile("t7", 1, 0, 1, 1), tile("other", 2, 0, 1, 1)])).toBe("t8");
  });
});

describe("moving and growing", () => {
  const tiles = [tile("t1", 0, 0, 6, 2), tile("t2", 6, 0, 6, 2)];

  it("moves by whole cells, a key at a time", () => {
    const moved = nudge(tiles, "t1", 0, 1, bounds);
    expect(moved.ok && moved.tiles[0]).toMatchObject({ x: 0, y: 1 });
  });

  it("will not move a tile onto another or out of the grid, and says why", () => {
    expect(nudge(tiles, "t1", 1, 0, bounds)).toEqual({ ok: false, reason: "Another tile is there." });
    expect(nudge(tiles, "t1", -1, 0, bounds)).toEqual({ ok: false, reason: "A tile stays inside the grid." });
    expect(nudge(tiles, "t2", 1, 0, bounds)).toEqual({ ok: false, reason: "A tile stays inside the grid." });
    expect(nudge(tiles, "t1", 0, -1, bounds).ok).toBe(false);
  });

  it("drops a tile on a place, as a drag does", () => {
    const moved = moveTo(tiles, "t2", 0, 2, bounds);
    expect(moved.ok && moved.tiles[1]).toMatchObject({ x: 0, y: 2 });
    expect(moveTo(tiles, "t2", 3, 1, bounds).ok).toBe(false);
  });

  it("makes a tile wider or higher and smaller, inside the bounds", () => {
    const high = grow(tiles, "t1", 0, 2, bounds);
    expect(high.ok && high.tiles[0]).toMatchObject({ h: 4 });
    expect(grow(tiles, "t1", 1, 0, bounds).ok).toBe(false);
    expect(grow(tiles, "t1", 0, 7, bounds).ok).toBe(false);
    expect(grow(tiles, "t1", -6, 0, bounds).ok).toBe(false);
    const narrower = grow(tiles, "t1", -3, 0, bounds);
    expect(narrower.ok && narrower.tiles[0]).toMatchObject({ w: 3 });
  });

  it("sets a size a person typed and refuses one that covers another tile", () => {
    expect(resize(tiles, "t1", 3, 1, bounds).ok).toBe(true);
    expect(resize(tiles, "t1", 7, 2, bounds)).toEqual({ ok: false, reason: "Another tile is there." });
    expect(resize(tiles, "t1", Number.NaN, 2, bounds).ok).toBe(false);
  });

  it("says a tile that is gone is gone", () => {
    expect(nudge(tiles, "nope", 1, 0, bounds)).toEqual({ ok: false, reason: "That tile is no longer there." });
  });

  it("takes a tile out", () => {
    expect(remove(tiles, "t1")).toEqual([tile("t2", 6, 0, 6, 2)]);
  });
});

describe("the order a narrow screen reads", () => {
  it("is top to bottom, then left to right, whatever order the tiles were added in", () => {
    const shuffled = [tile("c", 6, 2, 6, 1), tile("a", 0, 0, 12, 1), tile("d", 0, 2, 6, 1), tile("b", 6, 1, 6, 1)];
    expect(readingOrder(shuffled).map((one) => one.key)).toEqual(["a", "b", "d", "c"]);
    expect(rowsNeeded(shuffled)).toBe(3);
  });
});

describe("whatever is done, no two tiles ever cover each other", () => {
  it("holds over a long run of seeded random changes", () => {
    let seed = 20261224;
    const random = (count: number) => {
      seed = (seed * 1664525 + 1013904223) % 4294967296;
      return Math.floor((seed / 4294967296) * count);
    };
    let tiles: Placed[] = [];
    for (let step = 0; step < 600; step++) {
      const key = tiles[random(tiles.length)]?.key ?? "t0";
      const which = random(5);
      const result =
        which === 0
          ? place<Placed>(tiles, { key: nextKey(tiles), w: 1 + random(12), h: 1 + random(4) }, bounds)
          : which === 1
            ? nudge(tiles, key, random(3) - 1, random(3) - 1, bounds)
            : which === 2
              ? grow(tiles, key, random(3) - 1, random(3) - 1, bounds)
              : which === 3
                ? moveTo(tiles, key, random(14) - 1, random(10), bounds)
                : { ok: true as const, tiles: random(6) === 0 ? remove(tiles, key) : tiles };
      if (result.ok) {
        tiles = result.tiles;
      } else {
        expect(result.reason.length).toBeGreaterThan(0);
      }
      for (const one of tiles) {
        expect(one.x).toBeGreaterThanOrEqual(0);
        expect(one.x + one.w).toBeLessThanOrEqual(12);
        for (const other of tiles) {
          if (one !== other) {
            expect(overlap(one, other), `${one.key} and ${other.key} at step ${step}`).toBe(false);
          }
        }
      }
    }
    expect(new Set(tiles.map((one) => one.key)).size).toBe(tiles.length);
  });
});
