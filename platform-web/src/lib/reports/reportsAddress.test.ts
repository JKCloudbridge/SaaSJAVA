import { describe, expect, it } from "vitest";
import { addressOf, newParam, parseNewParam, routeOf } from "./reportsAddress";

describe("the address of the Reports page", () => {
  it("is the list when it names no report and nothing new", () => {
    expect(routeOf(new URLSearchParams("application=core"))).toEqual({ page: "list" });
    expect(routeOf(new URLSearchParams(""))).toEqual({ page: "list" });
  });

  it("opens a saved report by its identifier, and that wins over a new one", () => {
    expect(routeOf(new URLSearchParams("application=core&report=r-1"))).toEqual({ page: "open", id: "r-1" });
    expect(routeOf(new URLSearchParams("report=r-1&new=OBJECT:Fill"))).toEqual({ page: "open", id: "r-1" });
  });

  it("starts a new report on what the address names, for every kind of dataset", () => {
    expect(routeOf(new URLSearchParams("new=OBJECT:Fill"))).toEqual({ page: "new", dataset: { kind: "OBJECT", object: "Fill" } });
    expect(routeOf(new URLSearchParams("new=TEMPLATE:t-1"))).toEqual({ page: "new", dataset: { kind: "TEMPLATE", templateId: "t-1" } });
    expect(routeOf(new URLSearchParams("new=APPROVAL:Fill"))).toEqual({ page: "new", dataset: { kind: "APPROVAL", object: "Fill" } });
    expect(routeOf(new URLSearchParams("new=SYSTEM:QUALITY"))).toEqual({ page: "new", dataset: { kind: "SYSTEM", object: "QUALITY" } });
  });

  it("goes to the list for an address it cannot read, never to a half-made report", () => {
    for (const bad of ["", "OBJECT", "OBJECT:", ":x", "NOPE:x", "object:x"]) {
      expect(parseNewParam(bad)).toBeUndefined();
    }
    expect(routeOf(new URLSearchParams("new=NOPE:x"))).toEqual({ page: "list" });
  });

  it("writes a route and reads it back, with an identifier that holds a colon", () => {
    const route = { page: "new", dataset: { kind: "OBJECT", object: "A:B" } } as const;
    const params = new URLSearchParams(addressOf("core", route).slice(1));
    expect(params.get("application")).toBe("core");
    expect(routeOf(params)).toEqual(route);
    expect(newParam({ kind: "TEMPLATE", templateId: "t-1" })).toBe("TEMPLATE:t-1");
    expect(addressOf("core", { page: "list" })).toBe("?application=core");
    expect(addressOf("core", { page: "open", id: "r 1" })).toBe("?application=core&report=r+1");
  });
});
