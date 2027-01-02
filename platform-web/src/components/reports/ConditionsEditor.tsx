"use client";

import { useId } from "react";
import { OPERATOR_LABELS, takesNoValue } from "@/lib/records/queryModel";
import { valueKindOf, type BuilderState, type ConditionRow } from "@/lib/reports/builderState";
import { conditionFields, type DatasetInfo } from "@/lib/reports/datasetFields";

/**
 * The conditions of a report (R2): what the dataset description offers and nothing else. A template report has the
 * conditions its dataset lists (plants, months, financial years, states, a range of values); an object report has rows of
 * field, comparison and value, the comparisons being the ones the server says each field takes; an approval report picks
 * states. The server judges every one and the screen shows its words when it refuses.
 */
export function ConditionsEditor({ state, info, onChange }: { state: BuilderState; info: DatasetInfo; onChange: (next: BuilderState) => void }) {
  const id = useId();
  if (info.kind === "APPROVAL") {
    return (
      <fieldset className="report-conditions">
        <legend>Only requests that are</legend>
        {(info.description.statuses ?? []).map((status) => (
          <label key={status} className="report-inline">
            <input
              type="checkbox"
              checked={state.statuses.includes(status)}
              onChange={(event) =>
                onChange({
                  ...state,
                  statuses: event.target.checked ? [...state.statuses, status] : state.statuses.filter((one) => one !== status),
                })
              }
            />
            <span>{status.toLowerCase()}</span>
          </label>
        ))}
      </fieldset>
    );
  }
  if (info.kind === "TEMPLATE") {
    return <TemplateConditions state={state} info={info} onChange={onChange} idPrefix={id} />;
  }
  const fields = conditionFields(info);
  return (
    <fieldset className="report-conditions">
      <legend>Conditions</legend>
      {state.rawFilter ? <p className="hint">A condition this screen cannot edit is kept as it was.</p> : null}
      {state.rows.map((row, at) => {
        const field = fields.find((one) => one.name === row.field);
        const operators = field?.comparisons ?? [];
        // "is empty", "is me", "is today" and their like are whole conditions: there is nothing to type.
        const needsNone = takesNoValue(row.op);
        const change = (patch: Partial<ConditionRow>) =>
          onChange({ ...state, rows: state.rows.map((one, index) => (index === at ? { ...one, ...patch } : one)) });
        return (
          <div key={at} className="report-condition-row" role="group" aria-label={`Condition ${at + 1}`}>
            <select
              aria-label={`Field of condition ${at + 1}`}
              value={row.field}
              onChange={(event) => {
                const next = fields.find((one) => one.name === event.target.value);
                change({ field: event.target.value, op: next?.comparisons?.[0] ?? "EQ", valueKind: valueKindOf(next), text: "", text2: "" });
              }}
            >
              {fields.map((one) => (
                <option key={one.name} value={one.name}>
                  {one.label ?? one.name}
                </option>
              ))}
            </select>
            <select aria-label={`Comparison of condition ${at + 1}`} value={row.op} onChange={(event) => change({ op: event.target.value })}>
              {operators.map((op) => (
                <option key={op} value={op}>
                  {OPERATOR_LABELS[op] ?? op.toLowerCase()}
                </option>
              ))}
            </select>
            {needsNone ? null : (
              <input aria-label={`Value of condition ${at + 1}`} type="text" value={row.text} onChange={(event) => change({ text: event.target.value })} />
            )}
            {row.op === "BETWEEN" ? (
              <input aria-label={`Second value of condition ${at + 1}`} type="text" value={row.text2} onChange={(event) => change({ text2: event.target.value })} />
            ) : null}
            <button type="button" className="link-button" onClick={() => onChange({ ...state, rows: state.rows.filter((_, index) => index !== at) })}>
              Remove condition {at + 1}
            </button>
          </div>
        );
      })}
      {fields.length > 0 ? (
        <button
          type="button"
          className="button button-secondary"
          onClick={() => {
            const first = fields[0];
            onChange({
              ...state,
              rows: [...state.rows, { field: first?.name ?? "", op: first?.comparisons?.[0] ?? "EQ", text: "", text2: "", valueKind: valueKindOf(first) }],
            });
          }}
        >
          Add a condition
        </button>
      ) : null}
    </fieldset>
  );
}

/** Words for the plants, months and so on: the lists are one value per comma, as a person types them. */
function list(text: string): string[] {
  return text.split(",").map((part) => part.trim()).filter((part) => part !== "");
}

function TemplateConditions({ state, info, onChange, idPrefix }: { state: BuilderState; info: Extract<DatasetInfo, { kind: "TEMPLATE" }>; onChange: (next: BuilderState) => void; idPrefix: string }) {
  const names = new Set((info.description.fields ?? []).map((field) => field.name));
  const set = (patch: Partial<BuilderState["filters"]>) => onChange({ ...state, filters: { ...state.filters, ...patch } });
  return (
    <fieldset className="report-conditions">
      <legend>Conditions</legend>
      {names.has("PLANT") ? (
        <label htmlFor={`${idPrefix}-plants`} className="field">
          Plants (separated by commas)
          <input id={`${idPrefix}-plants`} type="text" value={(state.filters.plants ?? []).join(", ")} onChange={(event) => set({ plants: list(event.target.value) })} />
        </label>
      ) : null}
      {names.has("MONTH") ? (
        <div className="report-condition-row">
          <label htmlFor={`${idPrefix}-from`} className="field">
            From month
            <input id={`${idPrefix}-from`} type="text" placeholder="2026-04" value={state.filters.fromMonth ?? ""} onChange={(event) => set({ fromMonth: event.target.value || undefined })} />
          </label>
          <label htmlFor={`${idPrefix}-to`} className="field">
            To month
            <input id={`${idPrefix}-to`} type="text" placeholder="2027-03" value={state.filters.toMonth ?? ""} onChange={(event) => set({ toMonth: event.target.value || undefined })} />
          </label>
        </div>
      ) : null}
      {names.has("FINANCIAL_YEAR") ? (
        <label htmlFor={`${idPrefix}-years`} className="field">
          Financial years (for example FY2026)
          <input id={`${idPrefix}-years`} type="text" value={(state.filters.financialYears ?? []).join(", ")} onChange={(event) => set({ financialYears: list(event.target.value) })} />
        </label>
      ) : null}
      {names.has("VALUE") ? (
        <div className="report-condition-row">
          <label htmlFor={`${idPrefix}-vfrom`} className="field">
            Smallest value
            <input id={`${idPrefix}-vfrom`} type="text" value={state.filters.valueFrom ?? ""} onChange={(event) => set({ valueFrom: event.target.value || undefined })} />
          </label>
          <label htmlFor={`${idPrefix}-vto`} className="field">
            Largest value
            <input id={`${idPrefix}-vto`} type="text" value={state.filters.valueTo ?? ""} onChange={(event) => set({ valueTo: event.target.value || undefined })} />
          </label>
        </div>
      ) : null}
      {names.has("STATUS") ? (
        <div className="report-condition-row" role="group" aria-label="Fill-ins in the state">
          {(info.description.statuses ?? []).map((status) => (
            <label key={status} className="report-inline">
              <input
                type="checkbox"
                checked={(state.filters.statuses ?? []).includes(status)}
                onChange={(event) =>
                  set({ statuses: event.target.checked ? [...(state.filters.statuses ?? []), status] : (state.filters.statuses ?? []).filter((one) => one !== status) })
                }
              />
              <span>{status.toLowerCase()}</span>
            </label>
          ))}
          {(state.filters.statuses ?? []).length === 0 ? <span className="hint">None chosen: approved only.</span> : null}
        </div>
      ) : null}
      {names.has("STATUS") && info.description.statusNote ? (
        <div>
          <p className="hint">{info.description.statusNote}</p>
          {(state.filters.statuses ?? []).includes("DRAFT") ? null : (
            <button type="button" className="button button-secondary" onClick={() => set({ statuses: [...new Set([...(state.filters.statuses ?? []), "APPROVED", "DRAFT"])] })}>
              Count drafts too
            </button>
          )}
        </div>
      ) : null}
    </fieldset>
  );
}
