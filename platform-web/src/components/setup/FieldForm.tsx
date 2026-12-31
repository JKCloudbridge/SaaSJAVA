"use client";

import { useState, type FormEvent } from "react";
import type { components } from "@/lib/api/generated/schema";
import { pairsOf, ruleOf, type Pairs } from "@/lib/setup/pairs";
import { ExpressionCheck } from "./ExpressionCheck";
import { PairsEditor } from "./PairsEditor";
import type { FieldTypeView, FieldView } from "./objectText";

type CreateFieldRequest = components["schemas"]["CreateFieldRequest"];
type UpdateFieldRequest = components["schemas"]["UpdateFieldRequest"];
type FieldSettings = components["schemas"]["FieldSettings"];
type ObjectSummary = components["schemas"]["ObjectSummaryView"];

interface ValueRow {
  value: string;
  label: string;
  active: boolean;
  /** A value that exists already can be switched off but never removed (the API keeps every value). */
  existing: boolean;
}

interface Draft {
  name: string;
  label: string;
  description: string;
  type: string;
  required: boolean;
  unique: boolean;
  indexed: boolean;
  defaultValue: string;
  maxLength: string;
  digits: string;
  precision: string;
  scale: string;
  targetObject: string;
  /** For a lookup: the objects it may point to, in the order chosen (ADR-0326). */
  targets: string[];
  expression: string;
  resultType: string;
  prefix: string;
  startAt: string;
  width: string;
  onDelete: string;
  reparentable: boolean;
  listLabel: string;
  values: ValueRow[];
  /** The picklist this one depends on, or empty (FA2A). */
  controllingField: string;
  /** Which values go with which value of the controlling picklist. */
  pairs: Pairs;
}

const NUMBER_SETTINGS: Array<{ key: "maxLength" | "digits" | "precision" | "scale" | "startAt" | "width"; label: string }> = [
  { key: "maxLength", label: "Maximum length" },
  { key: "digits", label: "Digits" },
  { key: "precision", label: "Digits in all" },
  { key: "scale", label: "Digits after the point" },
  { key: "startAt", label: "First number" },
  { key: "width", label: "Number of digits" },
];

function emptyDraft(type: string): Draft {
  return {
    name: "",
    label: "",
    description: "",
    type,
    required: false,
    unique: false,
    indexed: false,
    defaultValue: "",
    maxLength: "",
    digits: "",
    precision: "",
    scale: "",
    targetObject: "",
    targets: [],
    expression: "",
    resultType: "",
    prefix: "",
    startAt: "",
    width: "",
    onDelete: "",
    reparentable: false,
    listLabel: "",
    values: [],
    controllingField: "",
    pairs: {},
  };
}

function draftOf(field: FieldView): Draft {
  const s = field.settings;
  return {
    name: field.apiName,
    label: field.label,
    description: field.description,
    type: field.type,
    required: field.required,
    unique: field.unique,
    indexed: field.indexed ?? false,
    defaultValue: field.defaultValue ?? "",
    maxLength: s.maxLength?.toString() ?? "",
    digits: s.digits?.toString() ?? "",
    precision: s.precision?.toString() ?? "",
    scale: s.scale?.toString() ?? "",
    targetObject: s.targetObject ?? "",
    targets: s.targetObjects ?? (s.targetObject ? [s.targetObject] : []),
    expression: s.expression ?? "",
    resultType: s.resultType ?? "",
    prefix: s.prefix ?? "",
    startAt: s.startAt?.toString() ?? "",
    width: s.width?.toString() ?? "",
    onDelete: s.onDelete ?? "",
    reparentable: s.reparentable ?? false,
    listLabel: s.listLabel ?? "",
    values: (s.values ?? []).map((value) => ({ ...value, existing: true })),
    controllingField: s.dependency?.controllingField ?? "",
    pairs: pairsOf(s.dependency),
  };
}

/** The objects a saved lookup points to. */
function targetsOf(field: FieldView): string[] {
  return field.settings.targetObjects ?? (field.settings.targetObject ? [field.settings.targetObject] : []);
}

/** The settings the type takes, from what is typed; empty boxes are left out so the API applies its defaults. */
function settingsOf(spec: FieldTypeView, draft: Draft, controllingValues: readonly string[]): FieldSettings {
  const settings: FieldSettings = {};
  for (const { key } of NUMBER_SETTINGS) {
    if (spec.settings.includes(key) && draft[key] !== "") {
      settings[key] = Number(draft[key]);
    }
  }
  if (spec.settings.includes("values")) {
    settings.values = draft.values.map(({ value, label, active }) => ({ value, label, active }));
  }
  if (spec.settings.includes("dependency") && draft.controllingField !== "") {
    settings.dependency = ruleOf(
      draft.controllingField,
      controllingValues,
      draft.values.map((row) => row.value).filter((value) => value !== ""),
      draft.pairs,
    );
  }
  if (spec.settings.includes("targetObjects")) {
    settings.targetObject = draft.targets[0] ?? "";
    if (draft.targets.length > 1) {
      settings.targetObjects = draft.targets;
    }
  } else if (spec.settings.includes("targetObject")) {
    settings.targetObject = draft.targetObject;
  }
  if (spec.settings.includes("expression")) {
    settings.expression = draft.expression;
  }
  if (spec.settings.includes("resultType")) {
    settings.resultType = draft.resultType;
  }
  if (spec.settings.includes("prefix")) {
    settings.prefix = draft.prefix;
  }
  if (spec.settings.includes("onDelete") && draft.onDelete !== "") {
    settings.onDelete = draft.onDelete;
  }
  if (spec.settings.includes("reparentable")) {
    settings.reparentable = draft.reparentable;
  }
  if (spec.settings.includes("listLabel") && draft.listLabel !== "") {
    settings.listLabel = draft.listLabel;
  }
  return settings;
}

/**
 * The form that adds a custom field or changes one. What it offers for a type comes from the field types the API listed
 * (the settings, whether required, unique and a default make sense); every rule is checked by the API, which answers in
 * its own words. The type and the permanent name of an existing field are shown and cannot be changed.
 */
export function FieldForm({
  types,
  objects,
  editing,
  busy,
  check,
  onCreate,
  onUpdate,
  onCancel,
  formId,
  hideActions = false,
  siblings = [],
  ownsList = false,
}: {
  types: FieldTypeView[];
  objects: ObjectSummary[];
  editing?: FieldView;
  busy: boolean;
  /** Where a formula is checked: the object whose fields it may use. Without it the form offers no check. */
  check?: { objectApiName: string; fields: FieldView[] };
  onCreate: (request: CreateFieldRequest) => void;
  onUpdate: (request: UpdateFieldRequest) => void;
  onCancel: () => void;
  /** The id of the form, so a button in the title band can submit it (`<button form=...>`, UA2). */
  formId?: string;
  /** The page puts Save and Cancel in its title band; the form then draws none of its own. */
  hideActions?: boolean;
  /** The other fields of the object, so a picklist can be made to depend on another one (FA2A). */
  siblings?: FieldView[];
  /**
   * The field is the platform's and the organization owns its list of values and its pairs: only those can be changed,
   * and the rest is shown (FA2A, ADR-0182).
   */
  ownsList?: boolean;
}) {
  const [draft, setDraft] = useState<Draft>(() => (editing ? draftOf(editing) : emptyDraft(types[0]?.type ?? "TEXT")));
  const spec = types.find((candidate) => candidate.type === draft.type);
  if (!spec) {
    return null;
  }

  // The picklists this one may depend on: the object's other single-value picklists (the API checks the rest).
  const controllers = siblings
    .filter((other) => other.type === "PICKLIST" && other.apiName !== draft.name && !other.retired)
    .map((other) => ({
      apiName: other.apiName,
      label: other.label,
      values: (other.settings.values ?? []).map((value) => ({ value: value.value, label: value.label })),
    }));
  const controller = controllers.find((candidate) => candidate.apiName === draft.controllingField);

  const set = <K extends keyof Draft>(key: K, value: Draft[K]) => setDraft((current) => ({ ...current, [key]: value }));
  const setRow = (index: number, change: Partial<ValueRow>) =>
    set(
      "values",
      draft.values.map((row, at) => (at === index ? { ...row, ...change } : row)),
    );

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!spec) {
      return;
    }
    const common = {
      label: draft.label,
      description: draft.description,
      required: spec.allowsRequired ? draft.required : false,
      unique: spec.allowsUnique ? draft.unique : false,
      defaultValue: spec.allowsDefault && draft.defaultValue !== "" ? draft.defaultValue : undefined,
      settings: settingsOf(spec, draft, controller?.values.map((value) => value.value) ?? []),
    };
    // A flag that is left out of a request is read as off, so every flag the form holds or has no control for travels.
    const indexed = ownsList && editing ? editing.indexed : spec.allowsIndexed && draft.indexed;
    if (editing) {
      const kept = { indexed, externalId: editing.externalId, searchable: editing.searchable };
      onUpdate({ ...common, ...kept, version: editing.version });
    } else {
      onCreate({ ...common, indexed, name: draft.name, type: draft.type });
    }
  }

  const activeValues = draft.values.filter((row) => row.active && row.value !== "");

  return (
    <form
      id={formId}
      className="form form-two"
      onSubmit={submit}
      noValidate
      aria-label={editing ? "Change the field" : "Add a field"}
    >
      {editing ? (
        <p>
          <code>{editing.apiName}</code> · {spec.label}. The name and the type of a field never change.
        </p>
      ) : (
        <>
          <div className="field">
            <label htmlFor="field-name">Name</label>
            <input
              id="field-name"
              value={draft.name}
              maxLength={40}
              onChange={(event) => set("name", event.target.value)}
              required
              aria-describedby="field-name-hint"
            />
            <p className="hint" id="field-name-hint">
              The permanent name used by code and integrations, for example salary. The platform adds the ending __c.
            </p>
          </div>
          <div className="field">
            <label htmlFor="field-type">Type</label>
            <select id="field-type" value={draft.type} onChange={(event) => set("type", event.target.value)}>
              {types.map((type) => (
                <option key={type.type} value={type.type}>
                  {type.label}
                </option>
              ))}
            </select>
            <p className="hint">{spec.description}</p>
          </div>
        </>
      )}
      <div className="field">
        <label htmlFor="field-label">Label</label>
        <input
          id="field-label"
          value={draft.label}
          maxLength={80}
          onChange={(event) => set("label", event.target.value)}
          disabled={ownsList}
          required
        />
      </div>
      <div className="field">
        <label htmlFor="field-description">Description</label>
        <input
          id="field-description"
          value={draft.description}
          maxLength={500}
          onChange={(event) => set("description", event.target.value)}
          disabled={ownsList}
        />
      </div>

      {NUMBER_SETTINGS.filter(({ key }) => spec.settings.includes(key)).map(({ key, label }) => (
        <div className="field" key={key}>
          <label htmlFor={`field-${key}`}>{label}</label>
          <input
            id={`field-${key}`}
            type="number"
            value={draft[key]}
            onChange={(event) => set(key, event.target.value)}
          />
        </div>
      ))}
      {spec.settings.includes("prefix") ? (
        <div className="field">
          <label htmlFor="field-prefix">Prefix</label>
          <input id="field-prefix" value={draft.prefix} maxLength={10} onChange={(event) => set("prefix", event.target.value)} />
        </div>
      ) : null}
      {spec.settings.includes("expression") ? (
        <>
          <div className="field">
            <label htmlFor="field-expression">Formula</label>
            <textarea
              id="field-expression"
              value={draft.expression}
              maxLength={4000}
              onChange={(event) => set("expression", event.target.value)}
              aria-describedby="field-expression-hint"
            />
            <p className="hint" id="field-expression-hint">
              Write the formula with the API names of fields of this object, for example quantity__c * unitPrice__c. It is
              checked when it is saved; the values are worked out when records are saved, in a later release.
            </p>
          </div>
          {check ? (
            <ExpressionCheck
              objectApiName={check.objectApiName}
              expression={draft.expression}
              purpose="FORMULA"
              resultType={draft.resultType}
              fields={check.fields}
              testId="formula-check"
            />
          ) : null}
          <div className="field">
            <label htmlFor="field-result">Result</label>
            <select id="field-result" value={draft.resultType} onChange={(event) => set("resultType", event.target.value)}>
              <option value="">Choose…</option>
              {types
                .filter((type) => type.formulaResult)
                .map((type) => (
                  <option key={type.type} value={type.type}>
                    {type.label}
                  </option>
                ))}
            </select>
          </div>
        </>
      ) : null}
      {spec.settings.includes("targetObjects") ? (
        <div className="field">
          <span id="field-targets-label" className="dl-label">
            Points to
          </span>
          <div className="check-list" role="group" aria-labelledby="field-targets-label" aria-describedby="field-targets-hint">
            {objects.map((object) => {
              const chosen = draft.targets.includes(object.apiName);
              // An object the field already points to stays: records may hold one of its records.
              const kept = editing ? targetsOf(editing).includes(object.apiName) : false;
              return (
                <label key={object.apiName}>
                  <input
                    type="checkbox"
                    checked={chosen}
                    disabled={kept}
                    onChange={(event) =>
                      set(
                        "targets",
                        event.target.checked
                          ? [...draft.targets, object.apiName]
                          : draft.targets.filter((name) => name !== object.apiName),
                      )
                    }
                  />
                  {object.label} ({object.apiName})
                </label>
              );
            })}
          </div>
          <p className="hint" id="field-targets-hint">
            Choose one object, or several so that a record can be linked to any one of them. Objects can be added later but
            not taken away. A link to several objects cannot be unique, and users and groups need a field of their own.
          </p>
        </div>
      ) : spec.settings.includes("targetObject") ? (
        <div className="field">
          <label htmlFor="field-target">Points to</label>
          <select
            id="field-target"
            value={draft.targetObject}
            disabled={Boolean(editing)}
            onChange={(event) => set("targetObject", event.target.value)}
          >
            <option value="">Choose an object…</option>
            {objects.map((object) => (
              <option key={object.apiName} value={object.apiName}>
                {object.label} ({object.apiName})
              </option>
            ))}
          </select>
        </div>
      ) : null}
      {spec.settings.includes("onDelete") ? (
        <div className="field">
          <label htmlFor="field-on-delete">When the other record is removed</label>
          <select id="field-on-delete" value={draft.onDelete} disabled={ownsList} onChange={(event) => set("onDelete", event.target.value)}>
            <option value="">The usual: empty the link (refuse the removal when required)</option>
            <option value="CLEAR">Empty the link and keep the record</option>
            <option value="REFUSE">Refuse the removal while records point to it</option>
          </select>
        </div>
      ) : null}
      {spec.settings.includes("reparentable") ? (
        <label>
          <input
            type="checkbox"
            checked={draft.reparentable}
            onChange={(event) => set("reparentable", event.target.checked)}
          />{" "}
          A record may be moved to another master
        </label>
      ) : null}
      {spec.settings.includes("listLabel") ? (
        <div className="field">
          <label htmlFor="field-list-label">Label of the list on the other object</label>
          <input
            id="field-list-label"
            value={draft.listLabel}
            maxLength={80}
            disabled={ownsList}
            onChange={(event) => set("listLabel", event.target.value)}
            aria-describedby="field-list-label-hint"
          />
          <p className="hint" id="field-list-label-hint">
            Empty means the plural label of this object. The records that point to a record are listed on it under this name.
          </p>
        </div>
      ) : null}
      {spec.settings.includes("values") ? (
        <fieldset className="field">
          <legend>Values</legend>
          {draft.values.map((row, index) => (
            <div key={index} data-testid="value-row">
              <input
                aria-label={`Value ${index + 1}`}
                value={row.value}
                maxLength={editing?.codeValues ? 10 : 80}
                disabled={row.existing}
                onChange={(event) => setRow(index, { value: event.target.value })}
              />{" "}
              <input
                aria-label={`Label of value ${index + 1}`}
                value={row.label}
                maxLength={80}
                onChange={(event) => setRow(index, { label: event.target.value })}
              />{" "}
              <label>
                <input
                  type="checkbox"
                  checked={row.active}
                  onChange={(event) => setRow(index, { active: event.target.checked })}
                />{" "}
                Offered
              </label>{" "}
              {row.existing ? null : (
                <button
                  type="button"
                  className="link-button"
                  onClick={() => set("values", draft.values.filter((_, at) => at !== index))}
                >
                  Remove
                </button>
              )}
            </div>
          ))}
          <button
            type="button"
            className="link-button"
            onClick={() => set("values", [...draft.values, { value: "", label: "", active: true, existing: false }])}
          >
            Add a value
          </button>
          <p className="hint">A value that exists can be switched off, never removed.</p>
          {editing?.codeValues ? (
            <p className="hint">
              A value is a short code of up to 10 letters, digits, hyphens or underscores; the label can say more.
            </p>
          ) : null}
        </fieldset>
      ) : null}
      {spec.settings.includes("dependency") && (controllers.length > 0 || draft.controllingField !== "") ? (
        <PairsEditor
          controllers={controllers}
          controllingField={draft.controllingField}
          onControllingField={(apiName) => setDraft((current) => ({ ...current, controllingField: apiName, pairs: {} }))}
          ownValues={draft.values.map((row) => ({ value: row.value, label: row.label }))}
          pairs={draft.pairs}
          onPairs={(pairs) => set("pairs", pairs)}
          locked={ownsList}
        />
      ) : null}

      {spec.allowsRequired && !ownsList ? (
        <label>
          <input type="checkbox" checked={draft.required} onChange={(event) => set("required", event.target.checked)} /> Required
        </label>
      ) : null}
      {spec.allowsUnique && !ownsList ? (
        <label>
          <input type="checkbox" checked={draft.unique} onChange={(event) => set("unique", event.target.checked)} /> Unique
          {spec.settings.includes("targetObject") ? " (makes the link one-to-one)" : ""}
        </label>
      ) : null}
      {spec.allowsIndexed && !draft.unique && !ownsList ? (
        <label>
          <input type="checkbox" checked={draft.indexed} onChange={(event) => set("indexed", event.target.checked)} />{" "}
          Indexed (for filtering large lists and for record level policies)
        </label>
      ) : null}
      {spec.allowsDefault && !ownsList ? (
        <div className="field">
          <label htmlFor="field-default">Default value</label>
          {draft.type === "BOOLEAN" ? (
            <select id="field-default" value={draft.defaultValue} onChange={(event) => set("defaultValue", event.target.value)}>
              <option value="">None</option>
              <option value="true">Checked</option>
              <option value="false">Not checked</option>
            </select>
          ) : draft.type === "PICKLIST" ? (
            <select id="field-default" value={draft.defaultValue} onChange={(event) => set("defaultValue", event.target.value)}>
              <option value="">None</option>
              {activeValues.map((row) => (
                <option key={row.value} value={row.value}>
                  {row.label || row.value}
                </option>
              ))}
            </select>
          ) : (
            <input id="field-default" value={draft.defaultValue} onChange={(event) => set("defaultValue", event.target.value)} />
          )}
        </div>
      ) : null}

      {hideActions ? null : (
        <>
          <button type="submit" className="button" disabled={busy}>
            {editing ? "Save the field" : "Add the field"}
          </button>{" "}
          {editing ? (
            <button type="button" className="link-button" onClick={onCancel}>
              Cancel
            </button>
          ) : null}
        </>
      )}
    </form>
  );
}
