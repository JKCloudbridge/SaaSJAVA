"use client";

import { useState } from "react";
import { ActionMenu } from "@/components/ui/ActionMenu";
import { startDrag } from "@/lib/builder/dragPayload";
import {
  removeDimension,
  removeMeasure,
  renameItem,
  type BuilderState,
} from "@/lib/reports/builderState";
import { dimensionChoices, measureChoices, type DatasetInfo, type FieldChoice } from "@/lib/reports/datasetFields";
import { actionsFor, type ItemActionId, type ItemZone } from "@/lib/reports/itemActions";
import { RenameBox } from "./RenameBox";

/**
 * The Fields tab (B2): the Measures and the Dimensions of the dataset, each a list that scrolls on its own. A chip is
 * dragged into the report, or added with a click or Enter; every item has a small down arrow that opens its menu (the list
 * of actions of `itemActions`: add, rename, remove). An item that is in the report is marked, and its menu also renames or
 * removes it. A search box narrows both lists.
 */
export function FieldList({
  state,
  info,
  titles,
  onAdd,
  onChange,
  most,
}: {
  state: BuilderState;
  info: DatasetInfo;
  titles: Record<string, string>;
  onAdd: (zone: ItemZone, key: string) => void;
  onChange: (next: BuilderState) => void;
  most: number;
}) {
  const [text, setText] = useState("");
  const [renaming, setRenaming] = useState<string | undefined>();
  const needle = text.trim().toLowerCase();
  const matches = (choice: FieldChoice) => needle === "" || choice.label.toLowerCase().includes(needle);

  const measures = measureChoices(info).filter(matches);
  const dimensions = dimensionChoices(info).filter(matches);

  /** Where a choice stands in the report: its first place, as the position in its own zone. */
  function placeOf(zone: ItemZone, choice: FieldChoice): number {
    if (zone === "dimensions") {
      return state.dimensions.findIndex((one) => one.field === choice.dimension?.field);
    }
    return state.measures.findIndex(
      (one) => one.ref === choice.measure?.ref && (one.part ?? "VALUE") === (choice.measure?.part ?? "VALUE"),
    );
  }

  function run(id: ItemActionId, zone: ItemZone, choice: FieldChoice, at: number) {
    if (id === "add") {
      onAdd(zone, choice.key);
    } else if (id === "rename") {
      setRenaming(`${zone}:${choice.key}`);
    } else if (id === "remove") {
      onChange(zone === "dimensions" ? removeDimension(state, at) : removeMeasure(state, at));
    }
  }

  function item(zone: ItemZone, choice: FieldChoice) {
    const at = placeOf(zone, choice);
    const placed = at >= 0;
    const key = `${zone}:${choice.key}`;
    const prefix = zone === "dimensions" ? "d:" : "m:";
    // A dimension is in the report once; a total may be added again with another way of totalling.
    const actions = actionsFor(
      placed ? { placed: true, index: at, count: (zone === "dimensions" ? state.dimensions : state.measures).length } : { placed: false, addable: true },
      false,
    );
    const items = [
      ...(placed && zone === "measures" ? actionsFor({ placed: false, addable: true }) : []),
      ...actions,
    ].map((action) => ({
      label: action.label,
      danger: action.id === "remove",
      onSelect: () => run(action.id, zone, choice, at),
    }));
    const used = placed && zone === "dimensions";
    const shown = placed ? (titles[columnOf(zone, at)] ?? choice.label) : choice.label;
    return (
      <li key={key} className="report-list-item" data-used={used ? "true" : undefined}>
        {renaming === key && placed ? (
          <RenameBox
            name={shown}
            value={(zone === "dimensions" ? state.dimensions[at]?.title : state.measures[at]?.title) ?? shown}
            most={most}
            onKeep={(words) => {
              onChange(renameItem(state, zone, at, words));
              setRenaming(undefined);
            }}
            onCancel={() => setRenaming(undefined)}
          />
        ) : (
          // A div with the role of a button: Firefox does not start a drag from a real button element.
          <div
            role="button"
            tabIndex={used ? -1 : 0}
            aria-disabled={used ? true : undefined}
            className="palette-chip report-field-chip"
            draggable={!used}
            title={used ? `${choice.label}: already in the report` : (choice.title ?? "Drag it in, or press Enter to add it")}
            onDragStart={(event) => startDrag(event, { origin: "palette", key: `${prefix}${choice.key}` })}
            onClick={() => {
              if (!used) {
                onAdd(zone, choice.key);
              }
            }}
            onKeyDown={(event) => {
              if ((event.key === "Enter" || event.key === " ") && !used) {
                event.preventDefault();
                onAdd(zone, choice.key);
              }
            }}
          >
            {choice.label}
          </div>
        )}
        <ActionMenu label={`Actions for the field ${choice.label}`} items={items} icon="chevron" />
      </li>
    );
  }

  function columnOf(zone: ItemZone, at: number): string {
    if (zone === "dimensions") {
      return info.kind === "OBJECT" ? `k${at}` : (state.dimensions[at]?.field ?? "");
    }
    return info.kind === "OBJECT" ? `t${at}` : info.kind === "APPROVAL" ? (state.measures[at]?.ref ?? "") : `m${at}`;
  }

  return (
    <div className="stack" data-testid="field-list">
      <label className="field">
        <span className="visually-hidden">Search fields</span>
        <input type="search" placeholder="Search fields…" value={text} onChange={(event) => setText(event.target.value)} />
      </label>
      <section aria-label="Measures" className="report-list-section">
        <h4>Measures</h4>
        {measures.length === 0 ? (
          <p className="hint">{needle ? "Nothing matches." : "This dataset has nothing to total."}</p>
        ) : (
          <ul className="report-list" data-testid="list-measures">
            {measures.map((choice) => item("measures", choice))}
          </ul>
        )}
      </section>
      <section aria-label="Dimensions" className="report-list-section">
        <h4>Dimensions</h4>
        {dimensions.length === 0 ? (
          <p className="hint">{needle ? "Nothing matches." : "This dataset has nothing to group by."}</p>
        ) : (
          <ul className="report-list" data-testid="list-dimensions">
            {dimensions.map((choice) => item("dimensions", choice))}
          </ul>
        )}
      </section>
    </div>
  );
}
