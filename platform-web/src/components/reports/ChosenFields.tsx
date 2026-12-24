"use client";

import { DropZone } from "@/components/builder/DropZone";
import { MoveButtons } from "@/components/builder/MoveButtons";
import {
  moveDimension,
  moveMeasure,
  removeDimension,
  removeMeasure,
  type BuilderState,
} from "@/lib/reports/builderState";
import { aggregatesFor, grainsFor, type DatasetInfo } from "@/lib/reports/datasetFields";

/**
 * What the report groups by and totals (R2): two lists a field chip is dropped on, or added to with a button or the
 * keyboard from the fields panel. Every item has move and take-out buttons named after it, and the options the dataset
 * description gives it (how a day is cut, how a number is totalled). The words for each column are the dataset's own.
 */
export function ChosenFields({
  state,
  info,
  titles,
  onChange,
  onDropField,
  canScale,
}: {
  state: BuilderState;
  info: DatasetInfo;
  titles: Record<string, string>;
  onChange: (next: BuilderState) => void;
  onDropField: (zone: "dimensions" | "measures", key: string) => void;
  /** Whether a measure can be shown as percent points (a template report has the scale). */
  canScale: boolean;
}) {
  const template = info.kind === "TEMPLATE";
  const name = (zone: "dimensions" | "measures", at: number) => {
    const column =
      zone === "dimensions"
        ? info.kind === "OBJECT" ? `k${at}` : (state.dimensions[at]?.field ?? "")
        : info.kind === "OBJECT" ? `t${at}` : info.kind === "APPROVAL" ? (state.measures[at]?.ref ?? "") : `m${at}`;
    return titles[column] ?? column;
  };

  return (
    <div className="report-chosen" data-testid="report-chosen">
      <DropZone
        as="section"
        className="report-zone"
        aria-label="Group by"
        data-testid="zone-dimensions"
        onDropPayload={(payload) => payload.origin === "palette" && payload.key.startsWith("d:") && onDropField("dimensions", payload.key.slice(2))}
      >
        <h3>Group by</h3>
        {state.dimensions.length === 0 ? <p className="hint">Add a dimension from the fields panel, or drop one here.</p> : null}
        <ul className="report-items">
          {state.dimensions.map((pick, at) => {
            const grains = grainsFor(info, pick);
            const label = name("dimensions", at);
            return (
              <li key={`${pick.field}:${pick.grain ?? ""}`} className="report-item">
                <span className="report-item-name">{label}</span>
                {grains.length > 0 ? (
                  <label className="report-inline">
                    <span className="visually-hidden">How {label} is cut</span>
                    <select
                      value={pick.grain ?? ""}
                      onChange={(event) =>
                        onChange({
                          ...state,
                          dimensions: state.dimensions.map((one, index) => (index === at ? { ...one, grain: event.target.value || undefined } : one)),
                        })
                      }
                    >
                      {grains.map((grain) => (
                        <option key={grain} value={grain}>
                          {grain.toLowerCase()}
                        </option>
                      ))}
                    </select>
                  </label>
                ) : null}
                <MoveButtons
                  name={label}
                  onUp={at > 0 ? () => onChange(moveIn(state, "dimensions", at, at - 1)) : undefined}
                  onDown={at < state.dimensions.length - 1 ? () => onChange(moveIn(state, "dimensions", at, at + 1)) : undefined}
                  onRemove={() => onChange(removeIn(state, "dimensions", at))}
                />
              </li>
            );
          })}
        </ul>
      </DropZone>
      <DropZone
        as="section"
        className="report-zone"
        aria-label="Totals"
        data-testid="zone-measures"
        onDropPayload={(payload) => payload.origin === "palette" && payload.key.startsWith("m:") && onDropField("measures", payload.key.slice(2))}
      >
        <h3>Totals</h3>
        {state.measures.length === 0 ? <p className="hint">Add a measure from the fields panel, or drop one here.</p> : null}
        <ul className="report-items">
          {state.measures.map((pick, at) => {
            const options = aggregatesFor(info, pick);
            const label = name("measures", at);
            return (
              <li key={`${pick.ref}:${pick.part ?? ""}:${at}`} className="report-item">
                <span className="report-item-name">{label}</span>
                {options.length > 0 ? (
                  <label className="report-inline">
                    <span className="visually-hidden">How {label} is totalled</span>
                    <select
                      value={pick.aggregate ?? ""}
                      onChange={(event) =>
                        onChange({
                          ...state,
                          measures: state.measures.map((one, index) => (index === at ? { ...one, aggregate: event.target.value || undefined } : one)),
                        })
                      }
                    >
                      {template ? <option value="">As the label says</option> : null}
                      {options.map((option) => (
                        <option key={option} value={option}>
                          {option.toLowerCase().replaceAll("_", " ")}
                        </option>
                      ))}
                    </select>
                  </label>
                ) : null}
                {canScale ? (
                  <label className="report-inline">
                    <input
                      type="checkbox"
                      checked={pick.scale === 100}
                      onChange={(event) =>
                        onChange({
                          ...state,
                          measures: state.measures.map((one, index) => (index === at ? { ...one, scale: event.target.checked ? 100 : undefined } : one)),
                        })
                      }
                    />
                    <span>As percent</span>
                  </label>
                ) : null}
                {template ? (
                  <label className="report-inline">
                    <span className="visually-hidden">Title of {label}</span>
                    <input
                      type="text"
                      placeholder="Title"
                      value={pick.title ?? ""}
                      onChange={(event) =>
                        onChange({
                          ...state,
                          measures: state.measures.map((one, index) => (index === at ? { ...one, title: event.target.value } : one)),
                        })
                      }
                    />
                  </label>
                ) : null}
                <MoveButtons
                  name={label}
                  onUp={at > 0 ? () => onChange(moveIn(state, "measures", at, at - 1)) : undefined}
                  onDown={at < state.measures.length - 1 ? () => onChange(moveIn(state, "measures", at, at + 1)) : undefined}
                  onRemove={() => onChange(removeIn(state, "measures", at))}
                />
              </li>
            );
          })}
        </ul>
      </DropZone>
    </div>
  );
}

function moveIn(state: BuilderState, zone: "dimensions" | "measures", from: number, to: number): BuilderState {
  return zone === "dimensions" ? moveDimension(state, from, to) : moveMeasure(state, from, to);
}

function removeIn(state: BuilderState, zone: "dimensions" | "measures", at: number): BuilderState {
  return zone === "dimensions" ? removeDimension(state, at) : removeMeasure(state, at);
}
