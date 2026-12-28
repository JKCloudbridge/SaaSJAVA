/**
 * A small picture for a kind of chart in the chart list (B2). The registry names the kinds; the pictures are the
 * browser's, keyed by the kind, and a kind with no picture still gets a plain chart mark, so a kind the server adds is
 * never left out of the list. Lines are drawn with the current text colour; the picture says nothing the name does not
 * (it is hidden from a screen reader).
 */
const PICTURES: Record<string, string> = {
  BAR: "M5 20V11h4v9ZM10 20V5h4v15ZM15 20v-6h4v6Z",
  STACKED_BAR: "M5 20v-5h4v5ZM5 15V10h4v5ZM10 20v-7h4v7ZM10 13V6h4v7ZM15 20v-4h4v4ZM15 16v-3h4v3Z",
  LINE: "M3 20h18M4 16l5-6 4 3 7-9",
  ACTUAL_VS_TARGET: "M5 20V12h4v8ZM10 20V8h4v12ZM15 20v-6h4v6ZM3 9h18",
  HEAT_MAP: "M4 4h5v5H4ZM10 4h5v5h-5ZM16 4h4v5h-4ZM4 10h5v5H4ZM10 10h5v5h-5ZM16 10h4v5h-4ZM4 16h5v4H4ZM10 16h5v4h-5ZM16 16h4v4h-4Z",
  NUMBER_TILE: "M4 5h16v14H4ZM8 15l3-6 3 4 2-3",
  TABLE: "M3 5h18v14H3ZM3 10h18M9 5v14",
  BAR_OR_LINE: "M5 20V13h3v7ZM10 20V9h3v11ZM3 8l5-3 5 3 6-4",
};

const GENERIC = "M4 20V10h4v10ZM10 20V4h4v16ZM16 20v-7h4v7Z";

export function ChartKindIcon({ kind }: { kind: string }) {
  return (
    <svg className="report-kind-icon" viewBox="0 0 24 24" aria-hidden="true" focusable="false">
      <path d={PICTURES[kind] ?? GENERIC} fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  );
}
