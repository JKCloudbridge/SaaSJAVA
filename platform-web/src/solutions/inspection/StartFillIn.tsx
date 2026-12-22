"use client";

import { useState } from "react";
import type { ApiFailure } from "@/lib/api/errors";
import { startFillIn, type FillInOptions, type FillInStarted } from "./fillIns";

/** The calendar year a financial year written `FY2026` starts in, or an empty text. */
function startYear(period: string | null | undefined): string {
  const match = /^FY(\d{4})$/.exec(period ?? "");
  return match?.[1] ?? "";
}

/**
 * The popup of "Start a fill-in" for a template whose context asks for a plant, a period or both (Functional track
 * MC2A, ADR-0260; generalised by L1, ADR-0306). The server says which plants the person may choose, which period is
 * the current one and how a person reads it (`2026-27`); this popup only carries the choice. A person of one plant is
 * shown the plant and asked for nothing; a person of several chooses. A month is chosen on a month input that stops at
 * this month; a financial year by the calendar year it starts in. An earlier period may be chosen to catch up and the
 * server refuses one that has not begun. When a fill-in exists for the plant and period, the server says so in its
 * words and nothing is made.
 */
export function StartFillIn({
  templateId,
  options,
  onClose,
  onStarted,
}: {
  templateId: string;
  options: FillInOptions;
  onClose: () => void;
  onStarted: (started: FillInStarted) => void;
}) {
  const asksForPlant = options.dimension === "PLANT";
  const yearly = options.grain === "YEAR";
  const asksForPeriod = options.grain === "MONTH" || yearly;
  const [plant, setPlant] = useState(options.plants.length === 1 ? options.plants[0]?.plant ?? "" : "");
  const [period, setPeriod] = useState(yearly ? startYear(options.currentPeriod) : options.currentPeriod ?? "");
  const [busy, setBusy] = useState(false);
  const [refusal, setRefusal] = useState<ApiFailure | undefined>();

  const start = async () => {
    setBusy(true);
    setRefusal(undefined);
    const chosenPeriod = period === "" ? undefined : yearly ? `FY${period}` : period;
    const outcome = await startFillIn(templateId, { plant: plant || undefined, period: chosenPeriod });
    setBusy(false);
    if (outcome.ok) {
      onStarted(outcome.data);
      return;
    }
    setRefusal(outcome.failure);
  };

  const fieldMessages = (field: string) => refusal?.fields?.[field] ?? [];
  const what = asksForPlant && asksForPeriod ? (yearly ? "plant and financial year" : "plant and month")
    : asksForPlant ? "plant" : yearly ? "financial year" : "month";

  return (
    <div className="stack" data-testid="start-fill-in">
      <p>
        One fill-in is made for each {what}.
        {asksForPeriod ? " Choose the period you are filling in; an earlier one can be started to catch up." : ""}
      </p>
      {asksForPlant && options.plants.length === 1 ? (
        <p>
          <strong>Plant:</strong> {options.plants[0]?.label}
        </p>
      ) : null}
      {asksForPlant && options.plants.length !== 1 ? (
        <label>
          Plant
          <select value={plant} onChange={(event) => setPlant(event.target.value)} aria-invalid={fieldMessages("plant").length > 0}>
            <option value="">Choose a plant</option>
            {options.plants.map((one) => (
              <option key={one.plant} value={one.plant}>
                {one.label}
              </option>
            ))}
          </select>
        </label>
      ) : null}
      {fieldMessages("plant").map((message) => (
        <p key={message} className="field-error">
          {message}
        </p>
      ))}
      {asksForPeriod && !yearly ? (
        <label>
          Month
          <input
            type="month"
            value={period}
            max={options.currentPeriod ?? undefined}
            onChange={(event) => setPeriod(event.target.value)}
            aria-invalid={fieldMessages("period").length > 0}
          />
        </label>
      ) : null}
      {yearly ? (
        <label>
          Financial year starts in
          <input
            type="number"
            inputMode="numeric"
            min={2000}
            max={startYear(options.currentPeriod) || undefined}
            value={period}
            onChange={(event) => setPeriod(event.target.value)}
            aria-invalid={fieldMessages("period").length > 0}
            aria-describedby="start-fill-in-year-hint"
          />
        </label>
      ) : null}
      {yearly && options.currentPeriodLabel ? (
        <p id="start-fill-in-year-hint" className="hint">
          Enter the calendar year the financial year starts in. The current one is {options.currentPeriodLabel}.
        </p>
      ) : null}
      {fieldMessages("period").map((message) => (
        <p key={message} className="field-error">
          {message}
        </p>
      ))}
      {refusal && Object.keys(refusal.fields ?? {}).length === 0 ? (
        <p role="alert" className="form-message">
          {refusal.message}
        </p>
      ) : null}
      <div className="split">
        <button
          type="button"
          className="button"
          onClick={() => void start()}
          disabled={busy || (asksForPlant && plant === "") || (asksForPeriod && period === "")}
          data-testid="start-fill-in-go"
        >
          {busy ? "Starting…" : "Start"}
        </button>
        <button type="button" className="button button-secondary" onClick={onClose} disabled={busy}>
          Cancel
        </button>
      </div>
    </div>
  );
}
