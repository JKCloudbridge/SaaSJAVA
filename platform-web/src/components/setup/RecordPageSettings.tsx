"use client";

import { MoveButtons } from "@/components/builder/MoveButtons";
import type { components } from "@/lib/api/generated/schema";
import {
  accepts,
  addStripTab,
  changePart,
  locate,
  movePart,
  moveStripTab,
  placeKey,
  placeName,
  placeOfKey,
  placesOf,
  removePart,
  removeStripTab,
  renameStripTab,
  setTabsRule,
  stripOf,
} from "@/lib/builder/pageModel";
import { describeComponent } from "@/lib/builder/pageTabs";
import { ACTION_TEXT, ACTIONS, emptyActions, TYPE_TEXT, type RecordPageDraft } from "@/lib/builder/recordPageDraft";
import { PartSettings, RuleEditor, type Knowledge } from "./RecordPageEditors";

type LayoutView = components["schemas"]["LayoutView"];

interface SettingsProps {
  draft: RecordPageDraft;
  onDraft: (next: RecordPageDraft) => void;
  know: Knowledge;
}

/** The settings when nothing is selected: what the page is called, its layout and its buttons. */
export function PageSettings({
  draft,
  onDraft,
  know,
  layouts,
  apiName,
}: SettingsProps & {
  layouts: LayoutView[];
  /** None: the page is not made yet and takes a name. */
  apiName?: string;
}) {
  return (
    <>
      <h3>About this page</h3>
      {apiName ? (
        <p>
          <code>{apiName}</code>. The name of a record page never changes.
        </p>
      ) : (
        <div className="field">
          <label htmlFor="record-page-name">Name</label>
          <input
            id="record-page-name"
            value={draft.name}
            maxLength={40}
            onChange={(event) => onDraft({ ...draft, name: event.target.value })}
            aria-describedby="record-page-name-hint"
          />
          <p className="hint" id="record-page-name-hint">
            The permanent name, starting with a capital letter, for example Overview. The platform adds the ending __c.
          </p>
        </div>
      )}
      <div className="field">
        <label htmlFor="record-page-label">Label</label>
        <input
          id="record-page-label"
          value={draft.label}
          maxLength={80}
          onChange={(event) => onDraft({ ...draft, label: event.target.value })}
        />
      </div>
      <div className="field">
        <label htmlFor="record-page-description">Description</label>
        <input
          id="record-page-description"
          value={draft.description}
          maxLength={500}
          onChange={(event) => onDraft({ ...draft, description: event.target.value })}
        />
      </div>
      <div className="field">
        <label htmlFor="record-page-layout">Layout shown by the details</label>
        <select
          id="record-page-layout"
          value={draft.layout}
          onChange={(event) => onDraft({ ...draft, layout: event.target.value })}
        >
          <option value="">The one the person gets anyway</option>
          {layouts.map((layout) => (
            <option key={layout.apiName} value={layout.apiName}>
              {layout.label}
            </option>
          ))}
        </select>
      </div>
      <fieldset className="field">
        <legend>Buttons</legend>
        <label htmlFor="record-page-buttons" className="visually-hidden">
          Which buttons the page offers
        </label>
        <select
          id="record-page-buttons"
          value={draft.ownActions ? "own" : "standard"}
          onChange={(event) => {
            const own = event.target.value === "own";
            const actions = emptyActions();
            if (own) {
              // Start from what the page offers now, so that nothing disappears by choosing.
              ACTIONS.forEach((action) => (actions[action].on = true));
            }
            onDraft({ ...draft, ownActions: own, actions });
          }}
        >
          <option value="standard">The standard buttons</option>
          <option value="own">Choose the buttons</option>
        </select>
        {draft.ownActions
          ? ACTIONS.map((action) => (
              <div className="field" key={action}>
                <label>
                  <input
                    type="checkbox"
                    checked={draft.actions[action].on}
                    onChange={(event) =>
                      onDraft({
                        ...draft,
                        actions: { ...draft.actions, [action]: { ...draft.actions[action], on: event.target.checked } },
                      })
                    }
                  />{" "}
                  {ACTION_TEXT[action]}
                </label>
                {draft.actions[action].on ? (
                  <RuleEditor
                    id={`action-${action}`}
                    rule={draft.actions[action].rule}
                    fields={know.fields}
                    abilities={know.abilities}
                    onChange={(rule) =>
                      onDraft({ ...draft, actions: { ...draft.actions, [action]: { ...draft.actions[action], rule } } })
                    }
                  />
                ) : null}
              </div>
            ))
          : null}
        <p className="hint">A person sees a button only when their permission allows what it does.</p>
      </fieldset>
    </>
  );
}

/** The settings of the tabs: add, rename, reorder and take out, and when they are shown. */
export function TabsSettings({
  draft,
  onDraft,
  know,
  onOpenTab,
}: SettingsProps & { onOpenTab: (tab: number) => void }) {
  const strip = stripOf(draft);
  const owners = [...new Set(strip.map((one) => one.owner))];
  return (
    <>
      <h3>Tabs</h3>
      {strip.length === 0 ? <p className="hint">This page has no tabs.</p> : null}
      {strip.map(({ tab }, index) => {
        const name = `tab ${tab.label || index + 1}`;
        return (
          <div className="field" key={index} data-testid="tab-setting">
            <label htmlFor={`tab-label-${index}`}>Label of tab {index + 1}</label>
            <input
              id={`tab-label-${index}`}
              value={tab.label}
              maxLength={40}
              onFocus={() => onOpenTab(index)}
              onChange={(event) => onDraft(renameStripTab(draft, index, event.target.value))}
            />
            <MoveButtons
              name={name}
              upLabel="earlier"
              downLabel="later"
              onUp={index > 0 ? () => onDraft(moveStripTab(draft, index, index - 1)) : undefined}
              onDown={index < strip.length - 1 ? () => onDraft(moveStripTab(draft, index, index + 1)) : undefined}
              onRemove={() => onDraft(removeStripTab(draft, index))}
            />
          </div>
        );
      })}
      <button
        type="button"
        className="link-button"
        onClick={() => {
          onDraft(addStripTab(draft));
          onOpenTab(strip.length);
        }}
      >
        Add a tab
      </button>
      <p className="hint">Taking a tab out takes its parts off the page with it.</p>
      {owners.map((owner, at) => (
        <RuleEditor
          key={owner}
          id={`tabs-${at}`}
          rule={draft.components[owner]?.rule ?? { kind: "none" }}
          fields={know.fields}
          abilities={know.abilities}
          onChange={(rule) => onDraft(setTabsRule(draft, owner, rule))}
        />
      ))}
    </>
  );
}

/** The settings of the selected part: where it stands, what it shows and when. */
export function SelectedPartSettings({
  draft,
  onDraft,
  know,
  partKey,
  labelOfTab,
  onMoved,
  onRemove,
}: SettingsProps & {
  partKey: string;
  labelOfTab: (tabApiName: string) => string | undefined;
  onMoved: (place: string) => void;
  onRemove: () => void;
}) {
  const found = locate(draft, partKey);
  if (!found) {
    return null;
  }
  const { part, place } = found;
  const name = part.type === "HEADER" ? "Header" : describeComponent(part, labelOfTab);
  return (
    <>
      <h3>{TYPE_TEXT[part.type] ?? part.type}</h3>
      {part.type === "HEADER" ? null : (
        <div className="field">
          <label htmlFor="part-place">Place</label>
          <select
            id="part-place"
            value={placeKey(place)}
            onChange={(event) => {
              const to = placeOfKey(event.target.value);
              if (to) {
                onDraft(movePart(draft, partKey, to));
                onMoved(event.target.value);
              }
            }}
          >
            {placesOf(draft)
              .filter((one) => accepts(one, part.type))
              .map((one) => (
                <option key={placeKey(one)} value={placeKey(one)}>
                  {placeName(draft, one)}
                </option>
              ))}
          </select>
        </div>
      )}
      <PartSettings id="part" draft={part} know={know} onChange={(next) => onDraft(changePart(draft, partKey, next))} />
      <button
        type="button"
        className="link-button"
        onClick={() => {
          onDraft(removePart(draft, partKey));
          onRemove();
        }}
      >
        Take {name} off the page
      </button>
    </>
  );
}
