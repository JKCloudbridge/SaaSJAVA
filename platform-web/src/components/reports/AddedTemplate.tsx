"use client";

import { useEffect, useState } from "react";
import type { BuilderState, JoinChoice } from "@/lib/reports/builderState";
import { aggregatesFor, measureChoices, type DatasetInfo } from "@/lib/reports/datasetFields";
import { templateDataset } from "@/lib/reports/reportApi";
import type { TemplateDataset } from "@/lib/reports/types";

/** What the server allows an added template to bring; the server judges every choice again when the report runs. */
const MOST_TOTALS = 4;

export interface TemplateOption {
  id: string;
  name?: string;
  number?: string;
}

/**
 * "Add template" (Data Structuring): a second template whose totals are matched to the groups of the first one on the
 * plant and the month, so one chart can draw a score of one form beside a number of another, and write the word of the
 * plan under a heat map cell.
 *
 * <p>The browser holds no rule of the match: the template list and the labels are what the API answers, the keys
 * (plant and month) are told to the person in words, and the server refuses a choice it does not accept.
 */
export function AddedTemplate({
  application,
  state,
  templates,
  onChange,
  onTitles,
}: {
  application: string;
  state: BuilderState;
  templates: TemplateOption[];
  onChange: (next: BuilderState) => void;
  /** Told the words of the added measures once the added template is read, so a chart can name them. */
  onTitles?: (titles: Record<string, string>) => void;
}) {
  const join = state.join;
  // What was read, with the template it was read for: an answer for another template is never shown.
  const [read, setRead] = useState<{ id: string; description?: TemplateDataset; failure?: string } | undefined>();
  const first = state.dataset?.kind === "TEMPLATE" ? state.dataset.templateId : "";
  const addedId = join?.templateId ?? "";

  useEffect(() => {
    if (addedId === "") {
      return;
    }
    let current = true;
    void templateDataset(application, addedId).then((outcome) => {
      if (!current) {
        return;
      }
      setRead(outcome.ok ? { id: addedId, description: outcome.data.data } : { id: addedId, failure: outcome.failure.message });
    });
    return () => {
      current = false;
    };
  }, [application, addedId]);

  const description = read?.id === addedId ? read.description : undefined;
  const failure = read?.id === addedId ? read.failure : undefined;
  const info: DatasetInfo | undefined = description ? { kind: "TEMPLATE", description } : undefined;
  const choices = info ? measureChoices(info) : [];

  useEffect(() => {
    if (!onTitles || !join) {
      return;
    }
    const words: Record<string, string> = {};
    join.measures.forEach((pick, at) => {
      const choice = choices.find((one) => one.measure?.ref === pick.ref && (one.measure?.part ?? "VALUE") === (pick.part ?? "VALUE"));
      words[`j${at}`] = pick.title || choice?.label || pick.ref;
    });
    onTitles(words);
    // The words follow the choices and the description; the callback is only a setter.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [join, description]);

  function change(next: JoinChoice | null) {
    onChange({ ...state, join: next });
  }

  function choose(id: string) {
    change(id === "" ? null : { templateId: id, measures: [], words: false });
  }

  function toggle(key: string) {
    if (!join) {
      return;
    }
    const choice = choices.find((one) => one.key === key);
    if (!choice?.measure) {
      return;
    }
    const at = join.measures.findIndex((pick) => pick.ref === choice.measure?.ref && (pick.part ?? "VALUE") === (choice.measure?.part ?? "VALUE"));
    if (at >= 0) {
      change({ ...join, measures: join.measures.filter((_, index) => index !== at) });
    } else if (join.measures.length < MOST_TOTALS) {
      change({ ...join, measures: [...join.measures, { ...choice.measure }] });
    }
  }

  const others = templates.filter((template) => template.id !== first);
  return (
    <section className="stack report-added" aria-label="Add template">
      <h4>Add template</h4>
      <p className="hint">
        The totals of a second template are put beside the first one&apos;s, matched on the plant and the month. Group by plant and month to use it.
      </p>
      <label className="field">
        Template to add
        <select value={addedId} onChange={(event) => choose(event.target.value)}>
          <option value="">None</option>
          {others.map((template) => (
            <option key={template.id} value={template.id}>
              {[template.number, template.name].filter(Boolean).join(" ") || template.id}
            </option>
          ))}
        </select>
      </label>
      {failure ? (
        <p className="form-message" role="alert">
          {failure}
        </p>
      ) : null}
      {join && info ? (
        <>
          <fieldset className="stack">
            <legend>Totals to bring</legend>
            {choices.length === 0 ? <p className="hint">This template keeps no values.</p> : null}
            {choices.map((choice) => {
              const at = join.measures.findIndex(
                (pick) => pick.ref === choice.measure?.ref && (pick.part ?? "VALUE") === (choice.measure?.part ?? "VALUE"),
              );
              const mine = join.measures[at];
              const ways = mine ? aggregatesFor(info, mine) : [];
              return (
                <div key={choice.key} className="report-inline">
                  <label className="report-inline">
                    <input type="checkbox" checked={at >= 0} onChange={() => toggle(choice.key)} disabled={at < 0 && join.measures.length >= MOST_TOTALS} />
                    <span>{choice.label}</span>
                  </label>
                  {mine && ways.length > 0 ? (
                    <select
                      aria-label={`How to total ${choice.label}`}
                      value={mine.aggregate ?? ""}
                      onChange={(event) =>
                        change({
                          ...join,
                          measures: join.measures.map((pick, index) => (index === at ? { ...pick, aggregate: event.target.value || undefined } : pick)),
                        })
                      }
                    >
                      <option value="">As the server totals it</option>
                      {ways.map((way) => (
                        <option key={way} value={way}>
                          {way.toLowerCase().replaceAll("_", " ")}
                        </option>
                      ))}
                    </select>
                  ) : null}
                </div>
              );
            })}
          </fieldset>
          <label className="report-inline">
            <input type="checkbox" checked={join.words} onChange={(event) => change({ ...join, words: event.target.checked })} />
            <span>Show the word of the action plan for each plant and month</span>
          </label>
        </>
      ) : null}
    </section>
  );
}
