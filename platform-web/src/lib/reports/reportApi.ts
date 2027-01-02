import { api } from "@/lib/api/client";
import type { components } from "@/lib/api/generated/schema";
import { call, type Outcome } from "@/lib/records/call";
import { stringifyBody } from "@/lib/records/json";
import type {
  ApprovalDataset,
  ObjectDataset,
  ReportChartKinds,
  ReportDatasetEntry,
  ReportDefinitionBody,
  ReportDefinitionRequest,
  ReportDefinitionView,
  ReportNarrowed,
  ReportNarrowing,
  ReportResult,
  ReportTable,
  SystemDataset,
  TemplateDataset,
} from "./types";

/**
 * The calls of the report screens (R2). They carry nothing but what the API's words say: the screens read the datasets
 * and the registry from here and hold no list of their own. A body is written with `stringifyBody` so a number a person
 * typed in a condition reaches the server with exactly its digits.
 */

/** A chart asks for pages up to this many rows and says so when more exist (ADR-0314). */
export const DRAW_BOUND = 1000;
/** The page asked for; the server's own bound is at least this for every dataset kind. */
export const PAGE_SIZE = 200;

const JSON_BODY = { bodySerializer: stringifyBody } as const;

function app(application: string) {
  return { application };
}

export function chartKinds(application: string): Promise<Outcome<{ data: ReportChartKinds }>> {
  return call(() => api.GET("/api/v1/reports/chart-kinds", { params: { query: app(application) } }));
}

export function datasetRegistry(application: string): Promise<Outcome<{ data: ReportDatasetEntry[] }>> {
  return call(() => api.GET("/api/v1/reports/datasets", { params: { query: app(application) } }));
}

export function templateDataset(application: string, templateId: string): Promise<Outcome<{ data: TemplateDataset }>> {
  return call(() =>
    api.GET("/api/v1/reports/templates/{templateId}/dataset", {
      params: { path: { templateId }, query: app(application) },
    }),
  );
}

export function objectDataset(application: string, object: string): Promise<Outcome<{ data: ObjectDataset }>> {
  return call(() =>
    api.GET("/api/v1/reports/objects/{object}/dataset", { params: { path: { object }, query: app(application) } }),
  );
}

export function approvalDataset(application: string): Promise<Outcome<{ data: ApprovalDataset }>> {
  return call(() => api.GET("/api/v1/reports/approvals/dataset", { params: { query: app(application) } }));
}

/** What a system dataset offers: its tables in words and the columns each has (R4 follow-up, ADR-0318). */
export function systemDataset(application: string, dataset: string): Promise<Outcome<{ data: SystemDataset }>> {
  return call(() =>
    api.GET("/api/v1/reports/system/{dataset}/dataset", { params: { path: { dataset }, query: app(application) } }),
  );
}

/** The templates of the application the person may see, for the dataset of "the values the labels keep". */
export function templatesOf(application: string) {
  return call(() =>
    api.POST("/api/v1/templates/query", { params: { query: app(application) }, body: { size: 200 }, ...JSON_BODY }),
  );
}

/** One page of the reports the person sees across every dataset of the application, or of one template. */
export function reportsPage(application: string, cursor?: string, templateId?: string) {
  // The paging parameters of the API are plain query parameters (`cursor`), whatever the generated type says of them.
  const query = { ...app(application), ...(templateId ? { templateId } : {}), ...(cursor ? { cursor } : {}) };
  return call(() => api.GET("/api/v1/reports/definitions", { params: { query: query as never } }));
}

/** Every report the person sees, a page at a time up to a few pages; says when it stopped short. */
export async function allReports(application: string): Promise<Outcome<{ reports: ReportDefinitionView[]; more: boolean }>> {
  const reports: ReportDefinitionView[] = [];
  let cursor: string | undefined;
  for (let page = 0; page < 5; page++) {
    const outcome = await reportsPage(application, cursor);
    if (!outcome.ok) {
      return outcome;
    }
    reports.push(...outcome.data.data);
    cursor = outcome.data.pagination.hasMore ? outcome.data.pagination.nextCursor : undefined;
    if (!cursor) {
      return { ok: true, data: { reports, more: false } };
    }
  }
  return { ok: true, data: { reports, more: true } };
}

export function readReport(application: string, definitionId: string) {
  return call(() =>
    api.GET("/api/v1/reports/definitions/{definitionId}", {
      params: { path: { definitionId }, query: app(application) },
    }),
  );
}

export function createReport(application: string, request: ReportDefinitionRequest, templateId?: string) {
  return call(() =>
    api.POST("/api/v1/reports/definitions", {
      params: { query: { ...app(application), ...(templateId ? { templateId } : {}) } as never },
      body: request,
      ...JSON_BODY,
    }),
  );
}

export function changeReport(application: string, definitionId: string, request: ReportDefinitionRequest) {
  return call(() =>
    api.PUT("/api/v1/reports/definitions/{definitionId}", {
      params: { path: { definitionId }, query: app(application) },
      body: request,
      ...JSON_BODY,
    }),
  );
}

export function removeReport(application: string, definitionId: string, version: number) {
  return call(() =>
    api.DELETE("/api/v1/reports/definitions/{definitionId}", {
      params: { path: { definitionId }, query: { ...app(application), version } },
    }),
  );
}

/** The filters of the object's list, one for each row of a run (AP6); null means every record. */
type Opens = NonNullable<components["schemas"]["ReportDefinitionRunView"]["opens"]>;

/** What one request of a run or a preview gives, and which totals read a label the Revision in use no longer has. */
export interface RunPage {
  result: ReportResult;
  missing: string[];
  /** What the filters of a dashboard did to this answer (none asked: nothing). */
  narrowed?: ReportNarrowed;
  opens?: Opens;
}

/** Looks at choices that are not saved: the same answer a saved report gives, for the person who asks. */
export async function previewPage(
  application: string,
  body: ReportDefinitionBody,
  templateId: string | undefined,
  cursor?: string,
): Promise<Outcome<RunPage>> {
  const outcome = await call(() =>
    api.POST("/api/v1/reports/definitions/preview", {
      params: { query: app(application) },
      body: { definition: body, templateId, run: { pageSize: PAGE_SIZE, cursor } },
      ...JSON_BODY,
    }),
  );
  return outcome.ok ? { ok: true, data: runPageOf(outcome.data.data) } : outcome;
}

/** Runs a saved report: the same answer as writing its question out, for the person who runs it. */
export async function runPage(
  application: string,
  definitionId: string,
  cursor?: string,
  narrowing?: ReportNarrowing,
): Promise<Outcome<RunPage>> {
  const outcome = await call(() =>
    api.POST("/api/v1/reports/definitions/{definitionId}/run", {
      params: { path: { definitionId }, query: app(application) },
      body: { pageSize: PAGE_SIZE, cursor, ...(narrowing ? { narrowing } : {}) },
      ...JSON_BODY,
    }),
  );
  return outcome.ok ? { ok: true, data: runPageOf(outcome.data.data) } : outcome;
}

function runPageOf(view: { result?: ReportResult; missingLabels?: string[]; narrowed?: ReportNarrowed; opens?: Opens }): RunPage {
  return {
    result: view.result ?? { columns: [], rows: [] },
    missing: view.missingLabels ?? [],
    narrowed: view.narrowed,
    opens: view.opens,
  };
}

/** Everything a chart draws: the rows of as many pages as the bound allows, and what is left out of them. */
export interface Collected {
  table: ReportTable;
  missing: string[];
  /** More rows exist than are drawn (past the bound, or the engine's own bound was reached). */
  incomplete: boolean;
  atLeast: boolean;
  narrowed?: ReportNarrowed;
  /** For each row, the filter of the object's list that shows its records (AP6); absent when none can be opened. */
  opens?: Opens;
}

/**
 * Follows the pages of a run until there are no more or the bound is reached. Never a cut in silence: the answer says
 * whether it is incomplete, and {@link incompleteNote} puts that in words.
 *
 * @param fetchPage asks one page, from the place to continue from (none for the first)
 */
export async function collectPages(
  fetchPage: (cursor?: string) => Promise<Outcome<RunPage>>,
  bound: number = DRAW_BOUND,
): Promise<Outcome<Collected>> {
  const rows: (string | null)[][] = [];
  let columns: ReportResult["columns"] = [];
  let missing: string[] = [];
  let narrowed: ReportNarrowed | undefined;
  let opens: Opens | undefined;
  let cursor: string | undefined;
  for (;;) {
    const page = await fetchPage(cursor);
    if (!page.ok) {
      return page;
    }
    const result = page.data.result;
    columns = result.columns ?? columns;
    missing = page.data.missing;
    narrowed = page.data.narrowed;
    if (page.data.opens) {
      opens = [...(opens ?? []), ...page.data.opens];
    }
    rows.push(...(result.rows ?? []));
    if (rows.length >= bound || !result.more || !result.next) {
      const cut = rows.length > bound || (rows.length >= bound && Boolean(result.more));
      return {
        ok: true,
        data: {
          table: { columns: columns ?? [], rows: rows.slice(0, bound) },
          missing,
          incomplete: cut || Boolean(result.atLeast),
          atLeast: Boolean(result.atLeast),
          narrowed,
          ...(opens ? { opens: opens.slice(0, bound) } : {}),
        },
      };
    }
    cursor = result.next;
  }
}

/** The words that go under a chart that did not draw everything; none when it did. */
export function incompleteNote(collected: Pick<Collected, "incomplete" | "atLeast" | "table">, bound: number = DRAW_BOUND): string | null {
  if (!collected.incomplete) {
    return null;
  }
  const drawn = collected.table.rows.length;
  return collected.atLeast
    ? `Drawn: ${drawn} groups. There are more than a report can give at once. Add a condition to narrow it.`
    : `Drawn: the first ${Math.min(drawn, bound)} groups, and more exist. Add a condition to narrow it.`;
}
