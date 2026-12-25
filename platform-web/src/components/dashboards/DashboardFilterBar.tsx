"use client";

import { incompleteRanges, type FilterValues } from "@/lib/dashboards/filterModel";
import { CHOICE_FILTER, PICK_FILTER, RANGE_FILTER, type DashboardFilterView } from "@/lib/dashboards/shape";

/**
 * The filters of a dashboard (R3, ADR-0316), drawn from what the server describes: a choice of values it offers, a first
 * and a last month. It holds nothing but the choice a person makes and tells the page; the numbers change because the
 * server runs each tile again with them added, never because this bar filters anything.
 *
 * @param shown the filters the dashboard offers (by key); others are not drawn
 */
export function DashboardFilterBar({
  offered,
  shown,
  values,
  onChange,
  legend = "Filters",
  testId = "dashboard-filters",
}: {
  offered: readonly DashboardFilterView[];
  shown: readonly string[];
  values: FilterValues;
  onChange: (values: FilterValues) => void;
  legend?: string;
  testId?: string;
}) {
  const bars = offered.filter((view) => shown.includes(view.key ?? ""));
  if (bars.length === 0) {
    return null;
  }
  const half = incompleteRanges(values);
  return (
    <form className="dashboard-filters" aria-label={legend} data-testid={testId} onSubmit={(event) => event.preventDefault()}>
      {bars.map((view) => {
        const key = view.key ?? "";
        if (view.kind === CHOICE_FILTER) {
          const chosen = values.choices[key] ?? [];
          return (
            <fieldset key={key} className="dashboard-filter">
              <legend>{view.label}</legend>
              {(view.options ?? []).length === 0 ? <p className="hint">Nothing to choose from.</p> : null}
              {(view.options ?? []).map((option) => (
                <label key={option.code} className="check">
                  <input
                    type="checkbox"
                    checked={chosen.includes(option.code ?? "")}
                    onChange={(event) => {
                      const next = event.target.checked ? [...chosen, option.code ?? ""] : chosen.filter((code) => code !== option.code);
                      onChange({ ...values, choices: { ...values.choices, [key]: next } });
                    }}
                  />
                  {option.label}
                </label>
              ))}
            </fieldset>
          );
        }
        if (view.kind === PICK_FILTER) {
          const chosen = values.choices[key]?.[0] ?? "";
          return (
            <fieldset key={key} className="dashboard-filter">
              <legend>{view.label}</legend>
              <select
                aria-label={view.label}
                value={chosen}
                onChange={(event) =>
                  onChange({ ...values, choices: { ...values.choices, [key]: event.target.value ? [event.target.value] : [] } })
                }
              >
                <option value="">Default</option>
                {(view.options ?? []).map((option) => (
                  <option key={option.code} value={option.code}>
                    {option.label}
                  </option>
                ))}
              </select>
            </fieldset>
          );
        }
        if (view.kind === RANGE_FILTER) {
          const range = values.ranges[key] ?? { from: "", to: "" };
          const set = (next: { from: string; to: string }) => onChange({ ...values, ranges: { ...values.ranges, [key]: next } });
          return (
            <fieldset key={key} className="dashboard-filter">
              <legend>{view.label}</legend>
              <label className="field">
                First month
                <input type="month" value={range.from} onChange={(event) => set({ ...range, from: event.target.value })} />
              </label>
              <label className="field">
                Last month
                <input type="month" value={range.to} onChange={(event) => set({ ...range, to: event.target.value })} />
              </label>
              {half.includes(key) ? (
                <p className="hint" role="status">
                  Choose both months for the period to count.
                </p>
              ) : null}
              {range.from || range.to ? (
                <button type="button" className="link-button" onClick={() => set({ from: "", to: "" })}>
                  Clear {String(view.label ?? "").toLowerCase()}
                </button>
              ) : null}
            </fieldset>
          );
        }
        return null;
      })}
    </form>
  );
}
