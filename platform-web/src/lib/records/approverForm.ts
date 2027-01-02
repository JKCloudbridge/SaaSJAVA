import type { ObjectForm } from "./types";

/**
 * The form of a locked record as its current approver sees it (ADR-0335): the fields the API opens to them can be typed,
 * everything else is text, and a field that must hold a value before the step is approved says so. An open field the layout
 * does not place is put in a block of its own. Presentation only: the API judges every save again.
 */
export function approverForm(
  form: ObjectForm,
  open: readonly { field: string; requiredToApprove?: boolean }[],
): ObjectForm {
  const required = new Map(open.map((one) => [one.field, one.requiredToApprove === true]));
  const placed = new Set(form.layout.sections.flatMap((section) => section.fields));
  const unplaced = form.fields.filter((field) => required.has(field.apiName) && !placed.has(field.apiName));
  return {
    ...form,
    recordTypes: [],
    fields: form.fields.map((field) => ({
      ...field,
      editable: required.has(field.apiName),
      label: required.get(field.apiName) ? `${field.label} (needed to approve)` : field.label,
    })),
    layout:
      unplaced.length === 0
        ? form.layout
        : {
            ...form.layout,
            sections: [
              ...form.layout.sections,
              { label: "For you to fill in", columns: 2, fields: unplaced.map((field) => field.apiName) },
            ],
          },
  };
}
