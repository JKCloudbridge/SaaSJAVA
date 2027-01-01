"use client";

import type { DragEvent, KeyboardEvent, ReactNode } from "react";
import { DropZone } from "@/components/builder/DropZone";
import { MoveButtons } from "@/components/builder/MoveButtons";
import type { components } from "@/lib/api/generated/schema";
import { startDrag, type DragPayload } from "@/lib/builder/dragPayload";
import { headerOf, partsAt, placeKey, placeName, stripOf, type Place } from "@/lib/builder/pageModel";
import { describeComponent } from "@/lib/builder/pageTabs";
import {
  ACTION_TEXT,
  ACTIONS,
  showable,
  TYPE_TEXT,
  type ComponentDraft,
  type RecordPageDraft,
} from "@/lib/builder/recordPageDraft";
import { placeholderOf } from "./LayoutPreview";

type FieldView = components["schemas"]["FieldView"];
type LayoutView = components["schemas"]["LayoutView"];

export const TABS_GROUP = "tabs";
/** How many fields stand for the details when no layout is there to show. */
const SAMPLE_FIELDS = 6;

export type Selection = { kind: "page" } | { kind: "tabs" } | { kind: "part"; key: string };

interface CanvasProps {
  draft: RecordPageDraft;
  objectLabel: string;
  fields: FieldView[];
  layouts: LayoutView[];
  fieldsOf: (objectApiName: string) => FieldView[];
  labelOfTab: (tabApiName: string) => string | undefined;
  /** Tabs of custom pages that will be made when the page is saved. */
  madeOnSave: ReadonlySet<string>;
  selection: Selection;
  /** The place a part added from the list goes to. */
  target: string;
  openTab: number;
  onSelect: (selection: Selection) => void;
  onTarget: (place: Place) => void;
  onOpenTab: (tab: number) => void;
  onAddTab: () => void;
  /** Something dropped into a place, before the part at `at` or at its end. */
  onDropAt: (place: Place, payload: DragPayload, at?: number) => void;
  onDropOnTab: (tab: number, payload: DragPayload) => void;
  onDropOnNewTab: (payload: DragPayload) => void;
  onNudge: (key: string, delta: -1 | 1) => void;
  onRemove: (key: string) => void;
}

/**
 * The record page as it will look, with sample values and no record (ADR-0325): the header card, the parts above the
 * tabs, the tabs (which open on a click), the parts below them and the side panel. Every place takes a drop, and every
 * part has buttons that do what a drag does. What a person will really see is decided by the server for each record.
 */
export function RecordPageCanvas(props: CanvasProps) {
  const { draft, selection, openTab, onSelect, onOpenTab } = props;
  const strip = stripOf(draft);
  const header = headerOf(draft);
  const buttons = draft.ownActions ? ACTIONS.filter((action) => draft.actions[action].on) : ACTIONS;

  return (
    <div className="stack page-canvas" data-testid="record-page-canvas">
      <DropZone
        as="section"
        className="card page-zone"
        aria-label="Header"
        data-testid="page-zone"
        data-place="header"
        onDropPayload={(payload: DragPayload) => props.onDropAt({ area: "header" }, payload)}
      >
        <div className="list-head">
          <strong>{header?.titleField ? sampleOf(props.fields, header.titleField) : `${props.objectLabel} name`}</strong>
          <span className="builder-actions">
            {buttons.map((action) => (
              <button type="button" className="button button-secondary" key={action} disabled>
                {ACTION_TEXT[action]}
              </button>
            ))}
          </span>
        </div>
        {header ? (
          <PartCard {...props} part={header} index={0} count={1} place={{ area: "header" }} />
        ) : (
          <p className="hint">
            The card shows the record&apos;s name. Drag Header here to choose the title and the highlighted fields.
          </p>
        )}
      </DropZone>

      <div className="record-body record-body-side">
        <div className="stack record-main">
          <Zone {...props} place={{ area: "above" }} />
          <div className="page-tabs-row">
            <div className="control-tabs" role="tablist" aria-label="Tabs of the page">
              {strip.map(({ tab }, index) => (
                // A div with the role of a tab: Firefox does not start a drag from a real button element.
                <DropZone
                  key={index}
                  className="page-tab-handle"
                  role="tab"
                  tabIndex={0}
                  aria-selected={index === openTab}
                  draggable
                  data-testid="page-tab"
                  onDragStart={(event: DragEvent) =>
                    startDrag(event, { origin: "canvas", group: TABS_GROUP, index })
                  }
                  onClick={() => {
                    onOpenTab(index);
                    onSelect({ kind: "tabs" });
                  }}
                  onKeyDown={(event: KeyboardEvent) => {
                    if (event.key === "Enter" || event.key === " ") {
                      event.preventDefault();
                      onOpenTab(index);
                      onSelect({ kind: "tabs" });
                    }
                  }}
                  onDropPayload={(payload: DragPayload) => props.onDropOnTab(index, payload)}
                >
                  {tab.label || `Tab ${index + 1}`}
                </DropZone>
              ))}
            </div>
            <button
              type="button"
              className="link-button"
              aria-pressed={selection.kind === "tabs"}
              onClick={() => onSelect({ kind: "tabs" })}
            >
              Tab settings
            </button>
            <DropZone
              as="button"
              type="button"
              className="add-dashed"
              onClick={props.onAddTab}
              onDropPayload={props.onDropOnNewTab}
            >
              + Add a tab
            </DropZone>
          </div>
          {strip.length > 0 ? (
            <div role="tabpanel" aria-label={strip[openTab]?.tab.label || `Tab ${openTab + 1}`}>
              <Zone {...props} place={{ area: "tab", tab: openTab }} />
            </div>
          ) : null}
          {strip.length > 0 ? <Zone {...props} place={{ area: "below" }} /> : null}
        </div>
        <aside className="stack record-side" aria-label="Side panel">
          <Zone {...props} place={{ area: "side" }} />
        </aside>
      </div>
    </div>
  );
}

function Zone(props: CanvasProps & { place: Place }) {
  const { draft, place, target } = props;
  const parts = partsAt(draft, place);
  const name = placeName(draft, place);
  const isTarget = placeKey(place) === target;
  return (
    <DropZone
      as="section"
      className={["canvas-card", "page-zone", isTarget ? "is-target" : ""].filter(Boolean).join(" ")}
      aria-label={name}
      data-testid="page-zone"
      data-place={placeKey(place)}
      onDropPayload={(payload: DragPayload) => props.onDropAt(place, payload)}
    >
      <div className="canvas-card-head">
        <button type="button" className="link-button" aria-pressed={isTarget} onClick={() => props.onTarget(place)}>
          {name}
        </button>
        {isTarget ? <span className="badge badge-on">Adds go here</span> : null}
      </div>
      <div className="canvas-items is-list">
        {parts.length === 0 ? (
          <p className="canvas-empty">
            {place.area === "tab"
              ? "Drag parts here. A tab needs at least one part to be saved."
              : "Drag parts here."}
          </p>
        ) : null}
        {parts.map((part, index) => (
          <PartCard {...props} key={part.key} part={part} index={index} count={parts.length} place={place} />
        ))}
      </div>
    </DropZone>
  );
}

function PartCard(props: CanvasProps & { part: ComponentDraft; place: Place; index: number; count: number }) {
  const { part, place, index, count, selection, onSelect, onTarget } = props;
  const name = part.type === "HEADER" ? "Header" : describeComponent(part, props.labelOfTab);
  const selected = selection.kind === "part" && selection.key === part.key;
  const select = () => {
    onSelect({ kind: "part", key: part.key });
    if (place.area !== "header") {
      onTarget(place);
    }
  };
  return (
    <DropZone
      className={["canvas-card", "page-part", selected ? "is-selected" : ""].filter(Boolean).join(" ")}
      data-testid="page-part"
      onDropPayload={(payload: DragPayload) => props.onDropAt(place, payload, index)}
    >
      <div className="canvas-card-head">
        {place.area === "header" ? null : (
          <span
            className="drag-handle"
            draggable
            title="Drag to move the part"
            aria-hidden="true"
            onDragStart={(event) => startDrag(event, { origin: "canvas", group: placeKey(place), index })}
          >
            ⠿
          </span>
        )}
        <span className="entry-fields">
          <button type="button" className="link-button" aria-pressed={selected} onClick={select}>
            {name}
          </button>
          <span className="badge">{TYPE_TEXT[part.type] ?? part.type}</span>
          {part.rule.kind === "none" || part.type === "HEADER" ? null : <span className="badge">Conditional</span>}
          {part.type === "TAB" && props.madeOnSave.has(part.tab) ? (
            <span className="badge badge-on">Made when saved</span>
          ) : null}
        </span>
        <MoveButtons
          name={name}
          upLabel="earlier"
          downLabel="later"
          onUp={index > 0 ? () => props.onNudge(part.key, -1) : undefined}
          onDown={index < count - 1 ? () => props.onNudge(part.key, 1) : undefined}
          onRemove={() => props.onRemove(part.key)}
        />
      </div>
      {/* The sample is a picture of the part; a click on it selects the part, as its name does for the keyboard. */}
      <div className="page-part-body" onClick={select}>
        <Sample {...props} />
      </div>
    </DropZone>
  );
}

function sampleOf(fields: FieldView[], apiName: string): string {
  return placeholderOf(fields.find((field) => field.apiName === apiName));
}

function values(fields: FieldView[], names: string[]): ReactNode {
  return (
    <dl className="record-grid record-grid-two">
      {names.map((name) => (
        <div key={name}>
          <dt className="hint">{fields.find((field) => field.apiName === name)?.label ?? name}</dt>
          <dd>{sampleOf(fields, name)}</dd>
        </div>
      ))}
    </dl>
  );
}

/** What a part will look like, with made-up values taken from the kind of each field. */
function Sample({
  part,
  draft,
  fields,
  layouts,
  fieldsOf,
  labelOfTab,
}: CanvasProps & { part: ComponentDraft }) {
  switch (part.type) {
    case "HEADER":
      return part.highlightFields.length > 0 ? (
        values(fields, part.highlightFields)
      ) : (
        <p className="hint">No highlighted fields yet.</p>
      );
    case "DETAILS": {
      const layout = layouts.find((one) => one.apiName === draft.layout);
      if (!layout) {
        return (
          <>
            <p className="hint">The details, in the layout the person gets.</p>
            {values(
              fields,
              showable({ fields })
                .slice(0, SAMPLE_FIELDS)
                .map((field) => field.apiName),
            )}
          </>
        );
      }
      return (
        <>
          {layout.definition.sections.map((section, at) => (
            <div key={at}>
              <h5>{section.label}</h5>
              {values(
                fields,
                section.fields.filter((entry) => entry.behaviour !== "HIDDEN").map((entry) => entry.field),
              )}
            </div>
          ))}
        </>
      );
    }
    case "RELATED_LIST": {
      const related = fieldsOf(part.object);
      return part.columns.length === 0 ? (
        <p className="hint">Choose the object, the field and the columns of this list.</p>
      ) : (
        <table className="table" aria-label={`Sample of ${describeComponent(part, labelOfTab)}`}>
          <thead>
            <tr>
              {part.columns.map((column) => (
                <th key={column}>{related.find((field) => field.apiName === column)?.label ?? column}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            <tr>
              {part.columns.map((column) => (
                <td key={column}>{sampleOf(related, column)}</td>
              ))}
            </tr>
          </tbody>
        </table>
      );
    }
    case "ATTACHMENTS":
      return <p className="hint">The files attached to the record, for example sample-file.pdf.</p>;
    case "TAB":
      return (
        <p className="hint">The custom page of the tab {labelOfTab(part.tab) ?? part.tab} appears here.</p>
      );
    case "FILL":
      return <p className="hint">The form of the fill-in tab {part.fillTab} is filled in here.</p>;
    default:
      return <p className="hint">Not drawn on the record screen yet.</p>;
  }
}
