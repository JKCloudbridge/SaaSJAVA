"use client";

import type { CSSProperties } from "react";
import { PickList } from "@/components/ui/PickList";
import { incompleteRanges, type FilterValues } from "@/lib/dashboards/filterModel";
import { CHOICE_FILTER, FILTER_DEFAULT_SPAN, PICK_FILTER, RANGE_FILTER, type DashboardFilterView } from "@/lib/dashboards/shape";

/**
 * The filters of a dashboard (R3, ADR-0316), drawn from what the server describes: a choice of values it offers, a first
 * and a last month. It holds nothing but the choice a person makes and tells the page; the numbers change because the
 * server runs each tile again with them added, never because this bar filters anything.
 *
 * <p>A filter of values is a list to pick from with a search box, one at a time or several; a filter of months is a first and
 * a last month. Each takes the number of the twelve columns the dashboard gives it (`widths`), so a filter can be as wide
 * as a chart.
 *
 * @param shown the filters the dashboard offers (by key); others are not drawn
 * @param widths how many columns each filter takes, by key; one with none takes the usual width
 */
export function DashboardFilterBar({
  offered,
  shown,
  widths = {},
  values,
  onChange,
  legend = "Filters",
  testId = "dashboard-filters",
}: {
  offered: readonly DashboardFilterView[];
  shown: readonly string[];
  widths?: Readonly<Record<string, number | undefined>>;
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
        const style = { "--filter-span": widths[key] ?? FILTER_DEFAULT_SPAN } as CSSProperties;
        if (view.kind === CHOICE_FILTER || view.kind === PICK_FILTER) {
          const several = view.kind === CHOICE_FILTER;
          return (
            <fieldset key={key} className="dashboard-filter" style={style}>
              <legend>{view.label}</legend>
              <PickList
                label={String(view.label ?? "")}
                options={(view.options ?? []).map((option) => ({ code: option.code ?? "", label: String(option.label ?? "") }))}
                value={values.choices[key] ?? []}
                multiple={several}
                emptyWords={several ? "All" : "Default"}
                onChange={(next) => onChange({ ...values, choices: { ...values.choices, [key]: next } })}
              />
            </fieldset>
          );
        }
        if (view.kind === RANGE_FILTER) {
          const range = values.ranges[key] ?? { from: "", to: "" };
          const set = (next: { from: string; to: string }) => onChange({ ...values, ranges: { ...values.ranges, [key]: next } });
          return (
            <fieldset key={key} className="dashboard-filter" style={style}>
              <legend>{view.label}</legend>
              <div className="dashboard-filter-range">
                <label className="dashboard-filter-part">
                  <span>From</span>
                  <input
                    type="month"
                    aria-label="First month"
                    value={range.from}
                    onChange={(event) => set({ ...range, from: event.target.value })}
                  />
                </label>
                <label className="dashboard-filter-part">
                  <span>To</span>
                  <input
                    type="month"
                    aria-label="Last month"
                    value={range.to}
                    onChange={(event) => set({ ...range, to: event.target.value })}
                  />
                </label>
              </div>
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
