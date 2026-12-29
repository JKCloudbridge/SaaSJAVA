"use client";

import { useId, useState } from "react";
import { DetailSection } from "@/components/ui/lists/DetailPage";
import type { ApiFailure } from "@/lib/api/errors";
import {
  setActionPlanRule,
  setLabelDetails,
  setTemplateContext,
  type LabelDetailView,
  type TemplateContextView,
  type TemplateReportingView,
} from "./api";

const DIMENSIONS = [
  { value: "NONE", label: "Nothing: any number of fill-ins" },
  { value: "PLANT", label: "A plant" },
] as const;
const GRAINS = [
  { value: "NONE", label: "No period" },
  { value: "MONTH", label: "A month" },
  { value: "YEAR", label: "A financial year" },
] as const;
const TOTALS = [
  { value: "", label: "Not chosen" },
  { value: "SUM", label: "Sum" },
  { value: "AVERAGE", label: "Average" },
  { value: "MIN", label: "Smallest" },
  { value: "MAX", label: "Largest" },
  { value: "LATEST", label: "Latest" },
] as const;

export interface TemplateReportingProps {
  templateId: string;
  context: TemplateContextView | undefined;
  reporting: TemplateReportingView | undefined;
  /** Called with what the server answered, so the page that holds both keeps its copies. */
  onContext(view: TemplateContextView): void;
  onReporting(view: TemplateReportingView): void;
}

/**
 * What the template says about its fill-ins and its labels outside the Revision (L1, ADR-0306): the context (what
 * identifies a fill-in and how its period is kept), the reporting details of each label (unit, how to total, which way is
 * better, a target, thresholds) and the Action plan rule. None of it is part of a Revision, so none needs an approval; the
 * people who may change the template change it, the server says so (`canChange`) and judges every change again, and its
 * words are shown for a refusal.
 */
export function TemplateReporting({ templateId, context, reporting, onContext, onReporting }: TemplateReportingProps) {
  return (
    <>
      {context ? <ContextSection templateId={templateId} view={context} onChanged={onContext} /> : null}
      {reporting && reporting.activeVersion > 0 ? (
        <>
          <DetailSection title="Reporting details of the labels" stack>
            {reporting.labels.length === 0 ? (
              <p className="hint">The revision in use has no labels.</p>
            ) : (
              reporting.labels.map((label) => (
                <LabelForm
                  key={label.labelId}
                  templateId={templateId}
                  label={label}
                  others={reporting.labels.filter((other) => other.labelId !== label.labelId)}
                  canChange={reporting.canChange}
                  onChanged={onReporting}
                />
              ))
            )}
          </DetailSection>
          <RuleSection templateId={templateId} view={reporting} onChanged={onReporting} />
        </>
      ) : null}
    </>
  );
}

function useAct() {
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | undefined>();
  const [done, setDone] = useState<string | undefined>();
  const run = async <T,>(work: () => Promise<{ ok: true; data: T } | { ok: false; failure: ApiFailure }>, ok: (data: T) => void, said: string) => {
    setBusy(true);
    setProblem(undefined);
    setDone(undefined);
    const outcome = await work();
    setBusy(false);
    if (outcome.ok) {
      ok(outcome.data);
      setDone(said);
    } else {
      setProblem(outcome.failure.message);
    }
  };
  return { busy, problem, done, run };
}

function ContextSection({ templateId, view, onChanged }: { templateId: string; view: TemplateContextView; onChanged(view: TemplateContextView): void }) {
  const id = useId();
  const [dimension, setDimension] = useState(view.dimension);
  const [grain, setGrain] = useState(view.grain);
  const act = useAct();
  const editable = view.canChange;
  return (
    <DetailSection title="Fill-in context" stack>
      <p className="hint">
        What identifies one fill-in of this template, and how its period is kept. One fill-in exists for each combination.
        {view.fromApplication ? " This is what the application gives; choose another to change it." : ""}
      </p>
      <form
        className="form form-two stack"
        onSubmit={(event) => {
          event.preventDefault();
          void act.run(
            () => setTemplateContext(templateId, { dimension: dimension as "NONE" | "PLANT", grain: grain as "NONE" | "MONTH" | "YEAR" }),
            onChanged,
            "The context was saved.",
          );
        }}
      >
        <div className="field">
          <label htmlFor={`${id}-dimension`}>A fill-in is for</label>
          <select id={`${id}-dimension`} value={dimension} disabled={!editable} onChange={(event) => setDimension(event.target.value)}>
            {DIMENSIONS.map((one) => (
              <option key={one.value} value={one.value}>
                {one.label}
              </option>
            ))}
          </select>
        </div>
        <div className="field">
          <label htmlFor={`${id}-grain`}>Its period is</label>
          <select id={`${id}-grain`} value={grain} disabled={!editable} onChange={(event) => setGrain(event.target.value)}>
            {GRAINS.map((one) => (
              <option key={one.value} value={one.value}>
                {one.label}
              </option>
            ))}
          </select>
        </div>
        {view.reason ? <p className="hint">{view.reason}</p> : null}
        {act.problem ? <p role="alert" className="form-message">{act.problem}</p> : null}
        {act.done ? <p role="status">{act.done}</p> : null}
        {editable ? (
          <div className="form-actions">
            <button type="submit" className="button" disabled={act.busy || (dimension === view.dimension && grain === view.grain)}>
              Save context
            </button>
          </div>
        ) : null}
      </form>
    </DetailSection>
  );
}

function LabelForm({ templateId, label, others, canChange, onChanged }: {
  templateId: string;
  label: LabelDetailView;
  others: LabelDetailView[];
  canChange: boolean;
  onChanged(view: TemplateReportingView): void;
}) {
  const id = useId();
  const [unit, setUnit] = useState(label.unit ?? "");
  const [totalBy, setTotalBy] = useState(label.totalBy ?? "");
  const [better, setBetter] = useState(label.better ?? "");
  const [target, setTarget] = useState(label.targetLabelId ?? "");
  const [low, setLow] = useState(label.thresholdLow ?? "");
  const [high, setHigh] = useState(label.thresholdHigh ?? "");
  const act = useAct();
  return (
    <form
      className="form form-two stack"
      aria-label={`Details of ${label.display}`}
      onSubmit={(event) => {
        event.preventDefault();
        void act.run(
          () =>
            setLabelDetails(templateId, label.labelId, {
              unit: unit.trim() || undefined,
              totalBy: (totalBy || undefined) as never,
              better: (better || undefined) as never,
              targetLabelId: target || undefined,
              thresholdLow: low.trim() || undefined,
              thresholdHigh: high.trim() || undefined,
            }),
          onChanged,
          "The details were saved.",
        );
      }}
    >
      <h4>{label.display}</h4>
      <div className="field">
        <label htmlFor={`${id}-unit`}>Unit</label>
        <input id={`${id}-unit`} value={unit} maxLength={20} disabled={!canChange} onChange={(event) => setUnit(event.target.value)} />
      </div>
      <div className="field">
        <label htmlFor={`${id}-total`}>How to total</label>
        <select id={`${id}-total`} value={totalBy} disabled={!canChange} onChange={(event) => setTotalBy(event.target.value)}>
          {TOTALS.map((one) => (
            <option key={one.value} value={one.value}>
              {one.label}
            </option>
          ))}
        </select>
      </div>
      <div className="field">
        <label htmlFor={`${id}-better`}>Better when it goes</label>
        <select id={`${id}-better`} value={better} disabled={!canChange} onChange={(event) => setBetter(event.target.value)}>
          <option value="">Not chosen</option>
          <option value="UP">Up</option>
          <option value="DOWN">Down</option>
        </select>
      </div>
      <div className="field">
        <label htmlFor={`${id}-target`}>Target label</label>
        <select id={`${id}-target`} value={target} disabled={!canChange} onChange={(event) => setTarget(event.target.value)}>
          <option value="">None</option>
          {others.map((one) => (
            <option key={one.labelId} value={one.labelId}>
              {one.display}
            </option>
          ))}
        </select>
      </div>
      <div className="field">
        <label htmlFor={`${id}-low`}>Lower threshold</label>
        <input id={`${id}-low`} inputMode="decimal" value={low} disabled={!canChange} onChange={(event) => setLow(event.target.value)} />
      </div>
      <div className="field">
        <label htmlFor={`${id}-high`}>Upper threshold</label>
        <input id={`${id}-high`} inputMode="decimal" value={high} disabled={!canChange} onChange={(event) => setHigh(event.target.value)} />
      </div>
      {act.problem ? <p role="alert" className="form-message">{act.problem}</p> : null}
      {act.done ? <p role="status">{act.done}</p> : null}
      {canChange ? (
        <div className="form-actions">
          <button type="submit" className="button" disabled={act.busy}>
            Save details of {label.display}
          </button>
        </div>
      ) : null}
    </form>
  );
}

function RuleSection({ templateId, view, onChanged }: { templateId: string; view: TemplateReportingView; onChanged(view: TemplateReportingView): void }) {
  const id = useId();
  const rule = view.rule;
  const [enabled, setEnabled] = useState(rule.enabled);
  const [labelId, setLabelId] = useState(rule.labelId ?? "");
  const [limit, setLimit] = useState(rule.limit ?? "");
  const act = useAct();
  const cells = view.labels.filter((label) => label.kind === "CELL");
  return (
    <DetailSection title="Action plan rule" stack>
      <p className="hint">
        {rule.chosen
          ? "This template chose its rule."
          : "This template keeps the score the sheet marks and the application's limit. Save to choose a rule of its own."}
        {rule.applicationLimit != null ? ` The application's limit is ${rule.applicationLimit}.` : ""}
      </p>
      <form
        className="form form-two stack"
        onSubmit={(event) => {
          event.preventDefault();
          void act.run(
            () => setActionPlanRule(templateId, { enabled, labelId: labelId || undefined, limit: limit.trim() || undefined }),
            onChanged,
            "The rule was saved.",
          );
        }}
      >
        <label className="field-inline">
          <input type="checkbox" checked={enabled} disabled={!view.canChange} onChange={(event) => setEnabled(event.target.checked)} /> When
          a fill-in is approved and its score is below the limit, an Action plan is needed
        </label>
        {enabled ? (
          <>
            <div className="field">
              <label htmlFor={`${id}-label`}>The score is</label>
              <select id={`${id}-label`} value={labelId} disabled={!view.canChange} onChange={(event) => setLabelId(event.target.value)}>
                <option value="">The score the sheet marks</option>
                {cells.map((one) => (
                  <option key={one.labelId} value={one.labelId}>
                    {one.display}
                  </option>
                ))}
              </select>
            </div>
            <div className="field">
              <label htmlFor={`${id}-limit`}>Limit (0 to 100)</label>
              <input id={`${id}-limit`} inputMode="decimal" value={limit} placeholder="The application's limit" disabled={!view.canChange}
                onChange={(event) => setLimit(event.target.value)} />
            </div>
          </>
        ) : (
          <p className="hint">With the rule off, no score and no result are written for this template.</p>
        )}
        {act.problem ? <p role="alert" className="form-message">{act.problem}</p> : null}
        {act.done ? <p role="status">{act.done}</p> : null}
        {view.canChange ? (
          <div className="form-actions">
            <button type="submit" className="button" disabled={act.busy}>
              Save rule
            </button>
          </div>
        ) : null}
      </form>
    </DetailSection>
  );
}
