import { describe, expect, it } from "vitest";
import { actionsFor } from "./itemActions";

const ids = (place: Parameters<typeof actionsFor>[0], ordering?: boolean) => actionsFor(place, ordering).map((one) => one.id);

describe("the actions of an item", () => {
  it("offers only Add to an item that is in the list of fields and not in the report", () => {
    expect(ids({ placed: false, addable: true })).toEqual(["add"]);
    expect(ids({ placed: false, addable: false })).toEqual([]);
  });

  it("offers Rename, the moves that make sense and Remove to an item in the report", () => {
    expect(ids({ placed: true, index: 0, count: 3 })).toEqual(["rename", "later", "remove"]);
    expect(ids({ placed: true, index: 1, count: 3 })).toEqual(["rename", "earlier", "later", "remove"]);
    expect(ids({ placed: true, index: 2, count: 3 })).toEqual(["rename", "earlier", "remove"]);
    expect(ids({ placed: true, index: 0, count: 1 })).toEqual(["rename", "remove"]);
  });

  it("leaves the moves out where the order cannot be changed", () => {
    expect(ids({ placed: true, index: 1, count: 3 }, false)).toEqual(["rename", "remove"]);
  });
});
