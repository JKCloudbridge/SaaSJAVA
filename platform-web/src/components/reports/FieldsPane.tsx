"use client";

import { useState, type ReactNode } from "react";
import type { BuilderState, DatasetRef } from "@/lib/reports/builderState";
import { filterSentences } from "@/lib/reports/filterSentences";
import type { DatasetInfo } from "@/lib/reports/datasetFields";
import type { ItemZone } from "@/lib/reports/itemActions";
import type { SystemDataset } from "@/lib/reports/types";
import { AddedTemplate } from "./AddedTemplate";
import { ConditionsEditor } from "./ConditionsEditor";
import { DatasetPicker, KIND_WORDS, type Basis, type Sources } from "./DatasetPicker";
import { FieldList } from "./FieldList";
import { PaneTabs, paneTabId, panePanelId } from "./PaneTabs";

const TABS = [
  { key: "fields", label: "Fields" },
  { key: "filters", label: "Filters" },
] as const;

/** What the report stands on, in words a person reads: the name of the template or object and its kind. */
export function datasetName(ref: DatasetRef | null, sources: Sources | undefined): string {
  if (!ref) {
    return "";
  }
  if (ref.kind === "TEMPLATE") {
    const row = sources?.templates.find((one) => one.id === ref.templateId);
    return [row?.number, row?.name].filter(Boolean).join(" ") || ref.templateId;
  }
  return sources?.entries.find((one) => one.kind === ref.kind && one.id === ref.object)?.label ?? ref.object;
}

/**
 * The left pane of the builder (B2). At the top the dataset the report stands on, with a way to change it; below it the
 * "Add dataset" button, which opens the second template joined on plant and month (the only way there is; any other kind
 * says so, in words, and a report that already has one shows it at once); then two
 * tabs: Fields (measures and dimensions, each a list with an item menu) and Filters (the conditions in use, each removable,
 * and the editor that adds one). The browser decides nothing: the server judges every choice when the report is asked for.
 */
export function FieldsPane({
  application,
  state,
  info,
  system,
  sources,
  basis,
  titles,
  most,
  onBasis,
  onChoose,
  onAdd,
  onChange,
  onJoinTitles,
  systemTables,
}: {
  application: string;
  state: BuilderState;
  info: DatasetInfo | undefined;
  system: SystemDataset | undefined;
  sources: Sources | undefined;
  basis: Basis;
  titles: Record<string, string>;
  most: number;
  onBasis: (basis: Basis) => void;
  onChoose: (ref: DatasetRef) => void;
  onAdd: (zone: ItemZone, key: string) => void;
  onChange: (next: BuilderState) => void;
  onJoinTitles: (titles: Record<string, string>) => void;
  /** The tables of a system dataset, drawn by the builder, which owns the choice of a table. */
  systemTables: ReactNode;
}) {
  const [tab, setTab] = useState<string>("fields");
  const [changing, setChanging] = useState(false);
  const [adding, setAdding] = useState(false);
  const sentences = filterSentences(state, info);

  return (
    <div className="stack" data-testid="fields-pane">
      <section className="stack report-dataset-block" aria-label="Dataset">
        <h3>Dataset</h3>
        {state.dataset ? (
          <p className="report-dataset-name">
            <strong>{datasetName(state.dataset, sources)}</strong>
            <span className="hint"> {KIND_WORDS[state.dataset.kind] ?? ""}</span>
          </p>
        ) : (
          <p className="hint">Choose what the report is built on.</p>
        )}
        {changing || !state.dataset ? (
          <DatasetPicker
            sources={sources}
            basis={basis}
            onBasis={onBasis}
            current={state.dataset}
            onChoose={(ref) => {
              setChanging(false);
              onChoose(ref);
            }}
          />
        ) : null}
        {state.dataset ? (
          <button type="button" className="link-button" aria-expanded={changing} onClick={() => setChanging((value) => !value)}>
            {changing ? "Keep this dataset" : "Change dataset"}
          </button>
        ) : null}
      </section>
      {state.dataset ? (
        <section className="stack report-add-dataset" aria-label="Add dataset">
          {!adding && !state.join ? (
            <button type="button" className="button button-secondary" aria-expanded={false} onClick={() => setAdding(true)}>
              Add dataset
            </button>
          ) : info?.kind === "TEMPLATE" ? (
            <AddedTemplate
              application={application}
              state={state}
              templates={sources?.templates ?? []}
              onChange={onChange}
              onTitles={onJoinTitles}
            />
          ) : (
            <p className="hint">Another dataset cannot be added to this kind of report yet.</p>
          )}
        </section>
      ) : null}
      {state.dataset ? (
        <>
          <PaneTabs tabs={TABS} current={tab} onChange={setTab} label="Fields and filters" prefix="report-left" />
          <div
            role="tabpanel"
            id={panePanelId("report-left", tab)}
            aria-labelledby={paneTabId("report-left", tab)}
            className="stack"
          >
            {tab === "fields" ? (
              system ? (
                systemTables
              ) : info ? (
                <FieldList state={state} info={info} titles={titles} onAdd={onAdd} onChange={onChange} most={most} />
              ) : null
            ) : info ? (
              <div className="stack" data-testid="filters-tab">
                {sentences.length > 0 ? (
                  <ul className="report-filters-in-use" aria-label="Filters in use">
                    {sentences.map((sentence) => (
                      <li key={sentence.key}>
                        <span>{sentence.text}</span>
                        <button
                          type="button"
                          className="link-button"
                          aria-label={`Remove the filter ${sentence.text}`}
                          onClick={() => onChange(sentence.remove(state))}
                        >
                          Remove
                        </button>
                      </li>
                    ))}
                  </ul>
                ) : null}
                <ConditionsEditor state={state} info={info} onChange={onChange} />
              </div>
            ) : (
              <p className="hint">A platform table has no conditions to set.</p>
            )}
          </div>
        </>
      ) : null}
    </div>
  );
}
