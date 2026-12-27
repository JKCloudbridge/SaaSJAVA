import { useCallback, useEffect, useState } from "react";
import { api } from "@/lib/api/client";
import type { ApiFailure } from "@/lib/api/errors";
import type { components } from "@/lib/api/generated/schema";
import type { ListRequest } from "@/components/ui/lists/useListViews";
import { call, type Outcome } from "@/lib/records/call";
import type { ExternalTemplate } from "@/lib/sheets/formula/externals";
import { scopeQuery } from "./scope";

/**
 * The calls of the template lifecycle (Functional track FA4, ADR-0188): the master list, the lifecycle of one template and
 * the acts of publishing, taking back and retiring. Every call is made the way the record screens make theirs (`call`),
 * and what comes back is the API's own data or its own failure, in its own words. Nothing here decides a permission.
 */

export type TemplatePage = components["schemas"]["TemplatePage"];
export type TemplateRow = components["schemas"]["TemplateRow"];
export type TemplateLifecycle = components["schemas"]["TemplateLifecycle"];
export type TemplateLifecycleView = components["schemas"]["TemplateLifecycleView"];
export type AudienceOptions = components["schemas"]["AudienceOptionsView"];
export type AudiencePick = components["schemas"]["AudiencePick"];
export type NumberingInfo = components["schemas"]["NumberingInfoView"];

/** What the master list may be narrowed by; an empty text means no narrowing. */
export interface ListFilters {
  search: string;
  category: string;
  partA: string;
  state: string;
  retired: "" | "true" | "false";
  sort: "name" | "number" | "newest";
}

export const NO_FILTERS: ListFilters = { search: "", category: "", partA: "", state: "", retired: "", sort: "name" };

const UNREADABLE: ApiFailure = {
  code: "UNREADABLE_RESPONSE",
  message: "The server answered in a way this application does not understand.",
};

function unwrap<T>(answer: Promise<Outcome<{ data: T } | undefined>>): Promise<Outcome<T>> {
  return answer.then((outcome): Outcome<T> => {
    if (!outcome.ok) {
      return outcome;
    }
    return outcome.data?.data === undefined ? { ok: false, failure: UNREADABLE } : { ok: true, data: outcome.data.data };
  });
}

function blankToUndefined(value: string): string | undefined {
  return value.trim() === "" ? undefined : value.trim();
}

/** One page of the templates the member may see; `cursor` continues the same question. */
export function listTemplates(filters: ListFilters, cursor?: string): Promise<Outcome<TemplatePage>> {
  return unwrap(
    call(() =>
      api.GET("/api/v1/templates", {
        params: {
          query: {
            ...scopeQuery(),
            search: blankToUndefined(filters.search),
            category: blankToUndefined(filters.category),
            partA: blankToUndefined(filters.partA),
            state: blankToUndefined(filters.state),
            retired: filters.retired === "" ? undefined : filters.retired === "true",
            sort: filters.sort,
            cursor,
          },
        },
      }),
    ),
  );
}

/**
 * One page of the templates for the question of a list view: the search text, the conditions and the order, all judged by
 * the server (UI3A). `cursor` continues the same question; a different question starts again.
 */
export function queryTemplates(
  request: ListRequest,
  cursor?: string,
  state?: string,
): Promise<Outcome<TemplatePage>> {
  return unwrap(
    call(() =>
      api.POST("/api/v1/templates/query", {
        params: { query: scopeQuery() },
        body: {
          search: request.search === "" ? undefined : request.search,
          filter: request.filter,
          sort: request.sort,
          state: state === "" ? undefined : state,
          cursor,
        },
      }),
    ),
  );
}

export function getLifecycle(id: string): Promise<Outcome<TemplateLifecycleView>> {
  return unwrap(
    call(() => api.GET("/api/v1/templates/{templateId}/lifecycle", { params: { path: { templateId: id }, query: scopeQuery() } })),
  );
}

/** What the number of a template is made of while the identity is typed (FA11B): advice, nothing is reserved. */
export function getNumberingInfo(body: {
  category?: string;
  partA?: string;
  partB?: string;
}): Promise<Outcome<NumberingInfo>> {
  return unwrap(call(() => api.POST("/api/v1/templates/numbering-info", { params: { query: scopeQuery() }, body })));
}

/**
 * What an author needs to point at a cell of another template (X1, ADR-0322): asks the server about a number typed in
 * square brackets. The answer is the template's tabs, rows and columns, or the server's own words when it cannot be read.
 */
export async function lookUpTemplate(number: string): Promise<ExternalTemplate | { refused: string }> {
  const answer = await unwrap(
    call(() => api.POST("/api/v1/templates/reference-layout", { params: { query: scopeQuery() }, body: { number } })),
  );
  if (!answer.ok) return { refused: answer.failure.message };
  const layout = answer.data;
  return {
    owner: layout.template,
    number: layout.number,
    tabs: layout.tabs.map((tab) => ({
      key: tab.key,
      name: tab.title,
      layout: {
        columnIds: tab.columns.map((one) => one.id),
        rowIds: tab.rows.map((one) => one.id),
        growing: tab.growing,
        bodyRows: 1,
      },
    })),
    labels: layout.labels,
  };
}

export function getAudienceOptions(): Promise<Outcome<AudienceOptions>> {
  return unwrap(call(() => api.GET("/api/v1/templates/audience-options", { params: { query: scopeQuery() } })));
}

/** The lists the popup of an approval step that asks for an audience offers (needs only that the template is visible). */
export function getSuggestionOptions(id: string): Promise<Outcome<AudienceOptions>> {
  return unwrap(
    call(() => api.GET("/api/v1/templates/{templateId}/suggestion-options", { params: { path: { templateId: id }, query: scopeQuery() } })),
  );
}

/** What publishing would take away from other templates that read this one (X1): counts only. */
export type PublishCheck = components["schemas"]["PublishCheckView"];

export function getPublishCheck(id: string): Promise<Outcome<PublishCheck>> {
  return unwrap(
    call(() => api.GET("/api/v1/templates/{templateId}/publish-check", { params: { path: { templateId: id }, query: scopeQuery() } })),
  );
}

export function publishTemplate(
  id: string,
  body: { versionNo?: number; audiences: AudiencePick[]; viewOnly?: boolean; allowDownload?: boolean },
): Promise<Outcome<TemplateLifecycleView>> {
  return unwrap(
    call(() => api.POST("/api/v1/templates/{templateId}/publish", { params: { path: { templateId: id }, query: scopeQuery() }, body })),
  );
}

/** Sets view only and allow download without publishing again (FA7); the server asks the right to publish. */
export function setSheetOptions(
  id: string,
  body: { viewOnly: boolean; allowDownload: boolean },
): Promise<Outcome<TemplateLifecycleView>> {
  return unwrap(
    call(() => api.PUT("/api/v1/templates/{templateId}/options", { params: { path: { templateId: id }, query: scopeQuery() }, body })),
  );
}

/**
 * The sheet of a template as an Excel file (FA7). The server decides again whether download is allowed and whether the
 * caller may read that revision; a refusal comes back in its own words.
 */
export function downloadTemplateSheet(id: string, versionNo: number): Promise<Outcome<Blob>> {
  return call(() =>
    api.GET("/api/v1/templates/{templateId}/download", {
      params: { path: { templateId: id }, query: { ...scopeQuery(), versionNo } },
      parseAs: "blob",
    }),
  ).then((outcome): Outcome<Blob> => (outcome.ok ? { ok: true, data: outcome.data as unknown as Blob } : outcome));
}

export function unpublishTemplate(id: string): Promise<Outcome<TemplateLifecycleView>> {
  return unwrap(
    call(() => api.POST("/api/v1/templates/{templateId}/unpublish", { params: { path: { templateId: id }, query: scopeQuery() } })),
  );
}

export function retireTemplate(id: string): Promise<Outcome<TemplateLifecycleView>> {
  return unwrap(
    call(() => api.POST("/api/v1/templates/{templateId}/retire", { params: { path: { templateId: id }, query: scopeQuery() } })),
  );
}

export type LifecycleState =
  | { status: "loading" }
  | { status: "ready"; view: TemplateLifecycleView }
  | { status: "failed"; failure: ApiFailure };

/**
 * The lifecycle of one template, read again whenever `refresh` changes (after the approval panel or an act changed
 * something). A failure keeps the page usable: the lifecycle section says so and the rest of the page goes on.
 */
export function useLifecycle(id: string, refresh: number): { state: LifecycleState; reload: () => void } {
  const [attempt, setAttempt] = useState(0);
  const [loaded, setLoaded] = useState<{ key: string; outcome: Outcome<TemplateLifecycleView> } | null>(null);
  const key = `${id}|${refresh}|${attempt}`;

  useEffect(() => {
    let live = true;
    void getLifecycle(id).then((outcome) => {
      if (live) {
        setLoaded({ key, outcome });
      }
    });
    return () => {
      live = false;
    };
  }, [id, key]);

  const reload = useCallback(() => setAttempt((value) => value + 1), []);
  if (!loaded || loaded.key !== key) {
    return { state: { status: "loading" }, reload };
  }
  return {
    state: loaded.outcome.ok
      ? { status: "ready", view: loaded.outcome.data }
      : { status: "failed", failure: loaded.outcome.failure },
    reload,
  };
}

// ---- the context, the reporting details of the labels and the Action plan rule (L1, ADR-0306) ----

export type TemplateContextView = components["schemas"]["TemplateContextView"];
export type TemplateReportingView = components["schemas"]["TemplateReportingView"];
export type LabelDetailView = components["schemas"]["LabelDetailView"];
export type ChangeLabelDetailBody = components["schemas"]["ChangeLabelDetailRequest"];
export type ChangeActionPlanRuleBody = components["schemas"]["ChangeActionPlanRuleRequest"];

/** What identifies one fill-in of the template and how its period is kept; the server says whether the caller may change it. */
export function getTemplateContext(id: string): Promise<Outcome<TemplateContextView>> {
  return unwrap(
    call(() => api.GET("/api/v1/templates/{templateId}/context", { params: { path: { templateId: id }, query: scopeQuery() } })),
  );
}

export function setTemplateContext(
  id: string,
  body: { dimension: "NONE" | "PLANT"; grain: "NONE" | "MONTH" | "YEAR" },
): Promise<Outcome<TemplateContextView>> {
  return unwrap(
    call(() => api.PUT("/api/v1/templates/{templateId}/context", { params: { path: { templateId: id }, query: scopeQuery() }, body })),
  );
}

/** The labels of the revision in use with their reporting details, and the Action plan rule. */
export function getTemplateReporting(id: string): Promise<Outcome<TemplateReportingView>> {
  return unwrap(
    call(() => api.GET("/api/v1/templates/{templateId}/reporting", { params: { path: { templateId: id }, query: scopeQuery() } })),
  );
}

export function setLabelDetails(id: string, labelId: string, body: ChangeLabelDetailBody): Promise<Outcome<TemplateReportingView>> {
  return unwrap(
    call(() =>
      api.PUT("/api/v1/templates/{templateId}/labels/{labelId}/details", {
        params: { path: { templateId: id, labelId }, query: scopeQuery() },
        body,
      }),
    ),
  );
}

export function setActionPlanRule(id: string, body: ChangeActionPlanRuleBody): Promise<Outcome<TemplateReportingView>> {
  return unwrap(
    call(() =>
      api.PUT("/api/v1/templates/{templateId}/action-plan-rule", { params: { path: { templateId: id }, query: scopeQuery() }, body }),
    ),
  );
}
