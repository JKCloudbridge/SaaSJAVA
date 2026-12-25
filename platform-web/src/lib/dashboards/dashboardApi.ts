import { api } from "@/lib/api/client";
import { call, type Outcome } from "@/lib/records/call";
import { stringifyBody } from "@/lib/records/json";
import type { DashboardListView, DashboardRequest } from "./shape";

/**
 * The calls of the dashboard screens (R3). They carry nothing but what the API's words say: the filters a dashboard may
 * offer, the bounds of the grid and every refusal come from the server. A body is written with `stringifyBody` as every
 * report body is.
 */
const JSON_BODY = { bodySerializer: stringifyBody } as const;

function app(application: string) {
  return { application };
}

export function dashboardFilters(application: string) {
  return call(() => api.GET("/api/v1/reports/dashboards/filters", { params: { query: app(application) } }));
}

/** One page of the dashboards the person sees. */
export function dashboardsPage(application: string, cursor?: string) {
  // The paging parameters of the API are plain query parameters (`cursor`), whatever the generated type says of them.
  const query = { ...app(application), ...(cursor ? { cursor } : {}) };
  return call(() => api.GET("/api/v1/reports/dashboards", { params: { query: query as never } }));
}

/** Every dashboard the person sees, a page at a time up to a few pages; says when it stopped short. */
export async function allDashboards(application: string): Promise<Outcome<{ dashboards: DashboardListView[]; more: boolean }>> {
  const dashboards: DashboardListView[] = [];
  let cursor: string | undefined;
  for (let page = 0; page < 5; page++) {
    const outcome = await dashboardsPage(application, cursor);
    if (!outcome.ok) {
      return outcome;
    }
    dashboards.push(...outcome.data.data);
    cursor = outcome.data.pagination.hasMore ? outcome.data.pagination.nextCursor : undefined;
    if (!cursor) {
      return { ok: true, data: { dashboards, more: false } };
    }
  }
  return { ok: true, data: { dashboards, more: true } };
}

export function readDashboard(application: string, dashboardId: string) {
  return call(() =>
    api.GET("/api/v1/reports/dashboards/{dashboardId}", { params: { path: { dashboardId }, query: app(application) } }),
  );
}

export function createDashboard(application: string, request: DashboardRequest) {
  return call(() =>
    api.POST("/api/v1/reports/dashboards", { params: { query: app(application) }, body: request, ...JSON_BODY }),
  );
}

export function changeDashboard(application: string, dashboardId: string, request: DashboardRequest) {
  return call(() =>
    api.PUT("/api/v1/reports/dashboards/{dashboardId}", {
      params: { path: { dashboardId }, query: app(application) },
      body: request,
      ...JSON_BODY,
    }),
  );
}

/** The dashboard that is the Home page of the application, if any, and whether the person may choose it. */
export function homeDashboard(application: string) {
  return call(() => api.GET("/api/v1/reports/dashboards/home", { params: { query: app(application) } }));
}

/** Chooses a dashboard as the Home page, or (naming none) goes back to the default. The server judges it. */
export function chooseHome(application: string, dashboardId: string | undefined, version: number | undefined) {
  return call(() =>
    api.PUT("/api/v1/reports/dashboards/home", {
      params: { query: app(application) },
      body: { dashboardId, version },
      ...JSON_BODY,
    }),
  );
}

export function removeDashboard(application: string, dashboardId: string, version: number) {
  return call(() =>
    api.DELETE("/api/v1/reports/dashboards/{dashboardId}", {
      params: { path: { dashboardId }, query: { ...app(application), version } },
    }),
  );
}
