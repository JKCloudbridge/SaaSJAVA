import { api } from "@/lib/api/client";
import type { ApiFailure } from "@/lib/api/errors";
import { FORGERY_COOKIE, FORGERY_HEADER, readCookie } from "@/lib/api/forgery";
import type { components } from "@/lib/api/generated/schema";
import { call, type Outcome } from "@/lib/records/call";
import { toApi } from "./adapter";
import type { GridDoc } from "./types";

/**
 * The calls of the sheet endpoints (FA3, ADR-0186). A sheet belongs to one record of one object, named by the address;
 * the browser never names the organization. Every call is made the way the record screens make theirs (`call`: the
 * forgery cookie first, one silent refresh on a 401), and what comes back is the API's own data or its own failure.
 */

export type VersionsView = components["schemas"]["SheetVersionsView"];
export type VersionSummary = components["schemas"]["SheetVersionSummaryView"];
export type VersionView = components["schemas"]["SheetVersionView"];
/** How the sheet is set up for paper: the description the file is written from and the print view is drawn from. */
export type PrintDescription = components["schemas"]["SheetPrintView"];
export type ImportResult = components["schemas"]["SheetImportResultView"];
export type ImportReport = components["schemas"]["SheetImportReportView"];
export type ImportNote = components["schemas"]["SheetImportNoteView"];
export type ImportWorksheet = components["schemas"]["SheetImportWorksheetView"];
export type ImportPlace = components["schemas"]["SheetImportPlaceView"];
export type ImportTab = components["schemas"]["SheetImportTabView"];
export type Calculation = components["schemas"]["SheetCalculationView"];

/** The record a sheet belongs to. */
export interface SheetOwner {
  object: string;
  id: string;
}

/** An answer that is a success but carries no body is not one this screen can use. */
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

export function listVersions(owner: SheetOwner): Promise<Outcome<VersionsView>> {
  return unwrap(
    call(() =>
      api.GET("/api/v1/sheets/{ownerObject}/{ownerId}/versions", {
        params: { path: { ownerObject: owner.object, ownerId: owner.id } },
      }),
    ),
  );
}

export function getVersion(owner: SheetOwner, versionNo: number): Promise<Outcome<VersionView>> {
  return unwrap(
    call(() =>
      api.GET("/api/v1/sheets/{ownerObject}/{ownerId}/versions/{versionNo}", {
        params: { path: { ownerObject: owner.object, ownerId: owner.id, versionNo } },
      }),
    ),
  );
}

/**
 * The server's answers of the formulas of a version, calculated from the sheet alone (SH2, ADR-0252). Computed when asked
 * and not stored; an error is its code. The author's grid shows these while the document is the saved one. `sheet` is the
 * key of the tab whose answers are wanted (SH7); left out, the first tab's. Every tab is calculated together either way.
 */
export function calculateVersion(owner: SheetOwner, versionNo: number, sheet?: string): Promise<Outcome<Calculation>> {
  return unwrap(
    call(() =>
      api.GET("/api/v1/sheets/{ownerObject}/{ownerId}/versions/{versionNo}/calculation", {
        params: { path: { ownerObject: owner.object, ownerId: owner.id, versionNo }, query: sheet ? { sheet } : {} },
      }),
    ),
  );
}

/** What a new draft is made from. The first version of a sheet names its shape; every later one is a copy. */
export interface NewVersion {
  basedOn?: number;
  dimension?: 1 | 2;
  rowsMode?: "FIXED" | "REPEATABLE" | "FIXED_AND_REPEATABLE";
}

export function startVersion(owner: SheetOwner, body: NewVersion): Promise<Outcome<VersionSummary>> {
  return unwrap(
    call(() =>
      api.POST("/api/v1/sheets/{ownerObject}/{ownerId}/versions", {
        params: { path: { ownerObject: owner.object, ownerId: owner.id } },
        body,
      }),
    ),
  );
}

/** Saves the grid of a draft. `version` is the row version that was read; a draft changed since is a conflict. */
export function saveGrid(
  owner: SheetOwner,
  versionNo: number,
  version: number,
  doc: GridDoc,
): Promise<Outcome<VersionSummary>> {
  return unwrap(
    call(() =>
      api.PUT("/api/v1/sheets/{ownerObject}/{ownerId}/versions/{versionNo}/grid", {
        params: { path: { ownerObject: owner.object, ownerId: owner.id, versionNo }, query: { version } },
        // The sheet is a document of format version 2; the server checks every part again.
        body: toApi(doc) as never,
      }),
    ),
  );
}

/** What an upload asks of the server. */
export interface ImportOptions {
  /** The kind of file, from its name; the server checks the bytes and does not trust it. */
  format: "xlsx" | "csv";
  /**
   * Whether the first row names the columns. Left out, the server decides (no when the first row is a title) and its
   * answer says which it applied (FA14): the screen never decides it.
   */
  firstRowLabels?: boolean;
  /** True to ask what the file would give and save nothing. */
  preview: boolean;
  /**
   * True to put the grid of the file in the draft that is held for a change request, in place, instead of making a draft
   * (FA8): only the people asked to decide that request may.
   */
  replace?: boolean;
  /**
   * The one worksheet of a workbook to read, as its number among the visible worksheets counted from zero (SH1B). Left out,
   * the server reads every visible worksheet that holds anything, each as a tab of the template (SH7), and its answer
   * lists them.
   */
  worksheet?: number;
  /**
   * The worksheets, by the same number, whose sheet is made so that the person who fills it in adds the rows (SH7). Only a
   * sheet that is new takes the choice: the server keeps the shape of a sheet the template already has.
   */
  fillerAddsRows?: number[];
}

/**
 * Sends a spreadsheet file to make a new draft version from it (UI3B, ADR-0195), or only to preview it. The file goes up as
 * it is, as one raw body: the server reads it and keeps it nowhere. It cannot be one of the generated client's typed calls
 * (the body is a file, not JSON), so the one raw request of the upload lives here, made the way every call is (`call`).
 */
export function importSpreadsheet(owner: SheetOwner, file: Blob, options: ImportOptions): Promise<Outcome<ImportResult>> {
  const address =
    `/api/v1/sheets/${encodeURIComponent(owner.object)}/${encodeURIComponent(owner.id)}/versions/import` +
    `?format=${options.format}` +
    (options.firstRowLabels === undefined ? "" : `&firstRowLabels=${options.firstRowLabels}`) +
    `&preview=${options.preview}` +
    (options.replace ? "&replace=true" : "") +
    (options.worksheet === undefined ? "" : `&worksheet=${options.worksheet}`) +
    (options.fillerAddsRows ?? []).map((index) => `&fillerAddsRows=${index}`).join("");
  return unwrap(
    call(async () => {
      const token = readCookie(FORGERY_COOKIE);
      const response = await fetch(address, {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/octet-stream", ...(token ? { [FORGERY_HEADER]: token } : {}) },
        body: file,
      });
      const body: unknown = await response.json().catch(() => undefined);
      return response.ok
        ? { data: body as { data: ImportResult } | undefined, response }
        : { error: body, response };
    }),
  );
}
