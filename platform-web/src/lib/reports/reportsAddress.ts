import type { DatasetRef } from "./builderState";

/**
 * Where a person is on the Reports page, kept in the address so a reload, a link and the browser's Back button go to the
 * right place (B1): the list, a saved report that is open (`?report=<id>`), or a new report that is not saved yet and the
 * thing it is built on (`?new=<kind>:<what>`). The address says only what the person chose; the server judges all of it.
 */
export type ReportsRoute =
  | { page: "list" }
  | { page: "open"; id: string }
  | { page: "new"; dataset: DatasetRef };

const KINDS = ["TEMPLATE", "OBJECT", "APPROVAL", "SYSTEM"] as const;

/** The address value of what a new report is built on: `OBJECT:InspectionFill`, `TEMPLATE:<id>`. */
export function newParam(ref: DatasetRef): string {
  return `${ref.kind}:${ref.kind === "TEMPLATE" ? ref.templateId : ref.object}`;
}

/** What an address value names, or undefined when it names nothing this page can build on. */
export function parseNewParam(value: string | null | undefined): DatasetRef | undefined {
  if (!value) {
    return undefined;
  }
  const at = value.indexOf(":");
  const kind = at < 0 ? "" : value.slice(0, at);
  const what = at < 0 ? "" : value.slice(at + 1);
  if (what === "" || !(KINDS as readonly string[]).includes(kind)) {
    return undefined;
  }
  return kind === "TEMPLATE"
    ? { kind: "TEMPLATE", templateId: what }
    : { kind: kind as "OBJECT" | "APPROVAL" | "SYSTEM", object: what };
}

/** A saved report wins over a new one; an address that names neither is the list. */
export function routeOf(params: URLSearchParams): ReportsRoute {
  const id = params.get("report");
  if (id) {
    return { page: "open", id };
  }
  const dataset = parseNewParam(params.get("new"));
  return dataset ? { page: "new", dataset } : { page: "list" };
}

/** The address of a route for an application, keeping nothing else. */
export function addressOf(application: string, route: ReportsRoute): string {
  const params = new URLSearchParams();
  if (application) {
    params.set("application", application);
  }
  if (route.page === "open") {
    params.set("report", route.id);
  } else if (route.page === "new") {
    params.set("new", newParam(route.dataset));
  }
  return `?${params.toString()}`;
}
