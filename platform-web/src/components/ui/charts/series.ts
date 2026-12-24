/** The number of the series colour for the n-th series: 1 to 6, wrapping. */
export function seriesNumber(index: number): number {
  return (index % 6) + 1;
}

/** The pattern of the n-th series, so two series never differ by colour alone. */
export const PATTERNS = ["solid", "stripes", "dots", "cross", "wave", "grid"] as const;

const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];

/** "Oct 26" for {@code 2026-10}. */
export function monthLabel(month: string): string {
  const [year = "", number = "1"] = month.split("-");
  return `${MONTHS[Number(number) - 1] ?? ""} ${year.slice(2)}`;
}
