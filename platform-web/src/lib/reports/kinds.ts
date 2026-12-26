/**
 * The kinds of chart this browser knows how to draw (R2, ADR-0314), by the keys of the server's registry
 * (`GET /api/v1/reports/chart-kinds`). The server says which kinds exist and what each needs; the browser holds only the
 * drawing of each, so a kind it does not draw falls back to the table instead of a blank. A test fails until this list and
 * the server's list are the same (the way `fieldValue.test.ts` fails until a field type is registered).
 */
export const DRAWN_KINDS = [
  "ACTUAL_VS_TARGET",
  "BAR",
  "LINE",
  "BAR_OR_LINE",
  "STACKED_BAR",
  "HEAT_MAP",
  "NUMBER_TILE",
  "TABLE",
] as const;

export function isDrawn(kind: string): boolean {
  return (DRAWN_KINDS as readonly string[]).includes(kind);
}
