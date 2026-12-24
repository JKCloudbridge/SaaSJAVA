import { describe, expect, it } from "vitest";
import { createLimiter } from "./limiter";

const later = () => {
  let finish: (value: string) => void = () => undefined;
  let fail: (error: Error) => void = () => undefined;
  const promise = new Promise<string>((resolve, reject) => {
    finish = resolve;
    fail = reject;
  });
  return { promise, finish, fail };
};

describe("the limit on runs at the same time", () => {
  it("never lets more than the limit run, and starts the next as one finishes, first come first served", async () => {
    const limiter = createLimiter(2);
    const started: number[] = [];
    const gates = [later(), later(), later(), later()];
    const results = gates.map((gate, at) =>
      limiter.run(() => {
        started.push(at);
        return gate.promise;
      }),
    );
    await Promise.resolve();
    expect(started).toEqual([0, 1]);
    expect(limiter.counts()).toEqual({ running: 2, waiting: 2 });

    gates[1]?.finish("b");
    await results[1];
    await Promise.resolve();
    expect(started).toEqual([0, 1, 2]);
    expect(limiter.counts().running).toBe(2);

    gates[0]?.finish("a");
    gates[2]?.finish("c");
    gates[3]?.finish("d");
    expect(await Promise.all(results)).toEqual(["a", "b", "c", "d"]);
    expect(limiter.counts()).toEqual({ running: 0, waiting: 0 });
  });

  it("gives a failed ask's place to the next at once, and the failure is only its own", async () => {
    const limiter = createLimiter(1);
    const first = later();
    const second = later();
    const one = limiter.run(() => first.promise);
    const two = limiter.run(() => second.promise);
    first.fail(new Error("no"));
    await expect(one).rejects.toThrow("no");
    second.finish("fine");
    expect(await two).toBe("fine");
    expect(limiter.counts().running).toBe(0);
  });
});
