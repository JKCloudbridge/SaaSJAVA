"use client";

import { useState, type DragEvent, type KeyboardEvent } from "react";
import { DropZone } from "@/components/builder/DropZone";
import { ActionMenu, type ActionMenuItem } from "@/components/ui/ActionMenu";
import { startDrag } from "@/lib/builder/dragPayload";
import {
  moveDimension,
  moveMeasure,
  removeDimension,
  removeMeasure,
  renameItem,
  type BuilderState,
} from "@/lib/reports/builderState";
import { aggregatesFor, grainsFor, type DatasetInfo } from "@/lib/reports/datasetFields";
import { actionsFor, type ItemActionId, type ItemZone } from "@/lib/reports/itemActions";
import { RenameBox } from "./RenameBox";

/**
 * What the report groups by and totals (R2, B2), at the top of the middle: the Dimensions on the first row, numbered in the
 * order they group (the first is the outer group and the axis of the chart, the second makes the series, the third is what
 * a heat map writes in a cell), and the Measures on the row below. A field chip is dropped on a row, or added from the list
 * of fields with a button or the keyboard. A dimension chip is moved earlier or later by a drag, by its menu or by Alt with
 * an arrow key. Every chip has the menu of actions of `itemActions`, and the options the dataset description gives it (how
 * a day is cut, how a number is totalled). The words for each column are the dataset's own, or the ones a person gave.
 */
export function SelectionStrip({
  state,
  info,
  titles,
  onChange,
  onDropField,
  canScale,
  most,
}: {
  state: BuilderState;
  info: DatasetInfo;
  titles: Record<string, string>;
  onChange: (next: BuilderState) => void;
  onDropField: (zone: ItemZone, key: string) => void;
  /** Whether a measure can be shown as percent points (a template report has the scale). */
  canScale: boolean;
  /** The most characters of a new name. */
  most: number;
}) {
  const template = info.kind === "TEMPLATE";
  const [renaming, setRenaming] = useState<{ zone: ItemZone; at: number } | undefined>();
  const name = (zone: ItemZone, at: number) => {
    const column =
      zone === "dimensions"
        ? info.kind === "OBJECT" ? `k${at}` : (state.dimensions[at]?.field ?? "")
        : info.kind === "OBJECT" ? `t${at}` : info.kind === "APPROVAL" ? (state.measures[at]?.ref ?? "") : `m${at}`;
    return titles[column] ?? column;
  };

  function run(id: ItemActionId, zone: ItemZone, at: number) {
    if (id === "rename") {
      setRenaming({ zone, at });
    } else if (id === "remove") {
      onChange(zone === "dimensions" ? removeDimension(state, at) : removeMeasure(state, at));
    } else if (id === "earlier" || id === "later") {
      const to = id === "earlier" ? at - 1 : at + 1;
      onChange(zone === "dimensions" ? moveDimension(state, at, to) : moveMeasure(state, at, to));
    }
  }

  function menu(zone: ItemZone, at: number, count: number): ActionMenuItem[] {
    return actionsFor({ placed: true, index: at, count }).map((action) => ({
      label: action.label,
      danger: action.id === "remove",
      onSelect: () => run(action.id, zone, at),
    }));
  }

  function title(zone: ItemZone, at: number, label: string) {
    if (renaming && renaming.zone === zone && renaming.at === at) {
      const own = zone === "dimensions" ? state.dimensions[at]?.title : state.measures[at]?.title;
      return (
        <RenameBox
          name={label}
          value={own ?? label}
          most={most}
          onKeep={(text) => {
            onChange(renameItem(state, zone, at, text));
            setRenaming(undefined);
          }}
          onCancel={() => setRenaming(undefined)}
        />
      );
    }
    return <span className="report-item-name">{label}</span>;
  }

  return (
    <div className="report-strip" data-testid="report-chosen">
      <DropZone
        as="section"
        className="report-zone"
        aria-label="Dimensions"
        data-testid="zone-dimensions"
        onDropPayload={(payload) => payload.origin === "palette" && payload.key.startsWith("d:") && onDropField("dimensions", payload.key.slice(2))}
      >
        <h3>Dimensions</h3>
        <ol className="report-chips">
          {state.dimensions.map((pick, at) => {
            const grains = grainsFor(info, pick);
            const label = name("dimensions", at);
            return (
              <DropZone
                key={`${pick.field}:${pick.grain ?? ""}`}
                as="li"
                className="report-chip"
                draggable
                tabIndex={0}
                aria-label={`${at + 1}. ${label}`}
                data-testid={`dimension-${at + 1}`}
                onDragStart={(event: DragEvent) => startDrag(event, { origin: "canvas", group: "dimensions", index: at })}
                onKeyDown={(event: KeyboardEvent) => {
                  if (event.altKey && event.target === event.currentTarget && (event.key === "ArrowLeft" || event.key === "ArrowRight")) {
                    event.preventDefault();
                    const to = event.key === "ArrowLeft" ? at - 1 : at + 1;
                    if (to >= 0 && to < state.dimensions.length) {
                      onChange(moveDimension(state, at, to));
                    }
                  }
                }}
                onDropPayload={(payload) => {
                  if (payload.origin === "canvas" && payload.group === "dimensions") {
                    onChange(moveDimension(state, payload.index, at));
                  } else if (payload.origin === "palette" && payload.key.startsWith("d:")) {
                    onDropField("dimensions", payload.key.slice(2));
                  }
                }}
              >
                <span className="report-chip-number" title={`Grouping order ${at + 1}`}>
                  {at + 1}
                </span>
                {title("dimensions", at, label)}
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
                <ActionMenu label={`Actions for ${label}`} items={menu("dimensions", at, state.dimensions.length)} icon="chevron" />
              </DropZone>
            );
          })}
        </ol>
      </DropZone>
      <DropZone
        as="section"
        className="report-zone"
        aria-label="Measures"
        data-testid="zone-measures"
        onDropPayload={(payload) => payload.origin === "palette" && payload.key.startsWith("m:") && onDropField("measures", payload.key.slice(2))}
      >
        <h3>Measures</h3>
        <ul className="report-chips">
          {state.measures.map((pick, at) => {
            const options = aggregatesFor(info, pick);
            const label = name("measures", at);
            return (
              <li key={`${pick.ref}:${pick.part ?? ""}:${at}`} className="report-chip" aria-label={label}>
                {title("measures", at, label)}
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
                <ActionMenu label={`Actions for ${label}`} items={menu("measures", at, state.measures.length)} icon="chevron" />
              </li>
            );
          })}
        </ul>
      </DropZone>
    </div>
  );
}
