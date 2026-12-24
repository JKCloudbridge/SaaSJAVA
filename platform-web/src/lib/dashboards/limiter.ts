/**
 * Lets at most `limit` asks run at once and the rest wait their turn, first come first served (R3, ADR-0316): a
 * dashboard of many tiles asks the server for one run each, and the server (and the person's connection) should not
 * be given them all in one breath. An ask that fails only fails itself, and its place is handed on at once, so one tile
 * can never hold the others back.
 */
export interface Limiter {
  run<T>(task: () => Promise<T>): Promise<T>;
  /** How many asks are running and how many wait, for the tests and nothing else. */
  counts(): { running: number; waiting: number };
}

/** The most runs of one dashboard at the same time. */
export const RUNS_AT_ONCE = 4;

export function createLimiter(limit: number): Limiter {
  let running = 0;
  const waiting: Array<() => void> = [];
  return {
    async run<T>(task: () => Promise<T>): Promise<T> {
      if (running >= limit) {
        // The place is handed over by the one who leaves, so no newcomer can slip in between.
        await new Promise<void>((resolve) => waiting.push(resolve));
      } else {
        running++;
      }
      try {
        return await task();
      } finally {
        const next = waiting.shift();
        if (next) {
          next();
        } else {
          running--;
        }
      }
    },
    counts: () => ({ running, waiting: waiting.length }),
  };
}
