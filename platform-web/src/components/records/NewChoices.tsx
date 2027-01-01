"use client";

import { useEffect, useState, type FormEvent } from "react";
import { Modal } from "@/components/ui/Modal";
import { useObjectForm } from "@/lib/records/hooks";
import type { ObjectForm } from "@/lib/records/types";

/** What the person chose before the form: the record type, and the value of the picklist the server asks for. */
export type NewStart = { recordType?: string; values: Record<string, string> };

/**
 * The New box (ADR-0331): first the record type, then the picklist the form description names. Everything offered comes
 * from the server; a step with only one choice is skipped.
 *
 * @param form the description of the object for the member's default record type
 */
export function NewChoices({
  objectApiName,
  form,
  onStart,
  onCancel,
}: {
  objectApiName: string;
  form: ObjectForm;
  onStart: (start: NewStart) => void;
  onCancel: () => void;
}) {
  const types = form.recordTypes.filter((type) => type.selectable);
  const askType = types.length > 1;
  const [recordType, setRecordType] = useState(form.recordType ?? types[0]?.apiName);
  const [step, setStep] = useState<"type" | "value">(askType ? "type" : "value");
  const [picked, setPicked] = useState<string | undefined>();
  const { state } = useObjectForm(objectApiName, recordType);
  const field = state.status === "ready" ? state.form.fields.find((one) => one.apiName === form.newBoxField) : undefined;
  const values = (field?.values ?? []).filter((one) => one.active);
  const value = values.some((one) => one.value === picked) ? picked : values[0]?.value;
  // With one value or none there is nothing to ask; a description that cannot be read leaves it to the form.
  const nothingToAsk = step === "value" && (state.status === "failed" || (state.status === "ready" && values.length < 2));

  const start = () =>
    onStart({ recordType, values: field && value !== undefined ? { [field.apiName]: value } : {} });

  useEffect(() => {
    if (nothingToAsk) {
      start();
    }
    // Once for each time there turns out to be nothing to ask.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [nothingToAsk]);

  function next(event: FormEvent) {
    event.preventDefault();
    if (step === "type") {
      setStep("value");
    } else {
      start();
    }
  }

  if (nothingToAsk) {
    return null;
  }
  const options =
    step === "type"
      ? types.map((type) => ({ value: type.apiName, label: type.label }))
      : values.map((one) => ({ value: one.value, label: one.label }));
  const checked = step === "type" ? recordType : value;

  return (
    // Drawn again for each step, so that the popup puts the focus on the step's first choice.
    <Modal key={`${step}|${options.length}`} title={`New ${form.label.toLowerCase()}`} onClose={onCancel} testId="new-choices">
      <form className="choice-box" onSubmit={next}>
        <fieldset>
          <legend>{step === "type" ? "Choose the type" : `Choose the ${field?.label.toLowerCase() ?? "value"}`}</legend>
          {options.map((option) => (
            <label key={option.value}>
              <input
                type="radio"
                name="choice"
                value={option.value}
                checked={checked === option.value}
                onChange={() => (step === "type" ? setRecordType(option.value) : setPicked(option.value))}
              />
              {option.label}
            </label>
          ))}
        </fieldset>
        <div className="form-actions">
          <button type="submit" className="button" disabled={options.length === 0}>
            Next
          </button>
          <button
            type="button"
            className="button button-secondary"
            onClick={() => setStep("type")}
            disabled={step === "type" || !askType}
          >
            Back
          </button>
          <button type="button" className="button button-secondary" onClick={onCancel}>
            Cancel
          </button>
        </div>
      </form>
    </Modal>
  );
}
