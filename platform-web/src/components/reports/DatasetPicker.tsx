"use client";

import type { DatasetRef } from "@/lib/reports/builderState";
import type { ReportDatasetEntry } from "@/lib/reports/types";

export type TemplateRow = { id: string; name?: string; number?: string };

/** What the person can build on: the server's registry of datasets and the templates they may see. */
export interface Sources {
  entries: ReportDatasetEntry[];
  templates: TemplateRow[];
}

export type Basis = "TEMPLATE" | "OBJECT" | "APPROVAL" | "SYSTEM";

/** The words of what a saved report stands on, as the list and the builder say them. */
export const KIND_WORDS: Record<string, string> = {
  TEMPLATE: "Values of a template",
  OBJECT: "Records",
  APPROVAL: "Approval requests",
  SYSTEM: "Platform tables",
};

/** The first thing to say a New report is waiting for, in words: what is still to choose. */
export function reasonToWait(basis: Basis, chosen: DatasetRef | null): string | undefined {
  if (chosen && chosen.kind === basis) {
    return undefined;
  }
  return basis === "TEMPLATE"
    ? "Choose a template to continue."
    : basis === "SYSTEM"
      ? "Choose the platform tables to continue."
      : "Choose an object to continue.";
}

/** What the report stands on: the values a template's labels keep, the records of an object, its approval requests, or a system table. */
export function DatasetPicker({
  sources,
  basis,
  onBasis,
  current,
  onChoose,
}: {
  sources: Sources | undefined;
  basis: Basis;
  onBasis: (basis: Basis) => void;
  current: DatasetRef | null;
  onChoose: (ref: DatasetRef) => void;
}) {
  const objects = (sources?.entries ?? []).filter((entry) => entry.kind === "OBJECT");
  const hasTemplates = (sources?.entries ?? []).some((entry) => entry.kind === "TEMPLATE");
  const hasApprovals = (sources?.entries ?? []).some((entry) => entry.kind === "APPROVAL");
  const systems = (sources?.entries ?? []).filter((entry) => entry.kind === "SYSTEM");
  const value = current ? (current.kind === "TEMPLATE" ? current.templateId : current.object) : "";
  return (
    <div className="stack report-dataset">
      <label className="field">
        Built on
        <select value={basis} onChange={(event) => onBasis(event.target.value as Basis)}>
          {hasTemplates ? <option value="TEMPLATE">The values the labels of a template keep</option> : null}
          <option value="OBJECT">The records of an object</option>
          {hasApprovals ? <option value="APPROVAL">The approval requests of an object</option> : null}
          {systems.length > 0 ? <option value="SYSTEM">A table the platform works out</option> : null}
        </select>
      </label>
      <label className="field">
        {basis === "TEMPLATE" ? "Template" : basis === "SYSTEM" ? "Tables of" : "Object"}
        <select
          value={current?.kind === basis ? value : ""}
          onChange={(event) => {
            const chosen = event.target.value;
            if (chosen === "") {
              return;
            }
            onChoose(basis === "TEMPLATE" ? { kind: "TEMPLATE", templateId: chosen } : { kind: basis, object: chosen });
          }}
        >
          <option value="">Choose…</option>
          {basis === "TEMPLATE"
            ? (sources?.templates ?? []).map((template) => (
                <option key={template.id} value={template.id}>
                  {[template.number, template.name].filter(Boolean).join(" ") || template.id}
                </option>
              ))
            : (basis === "SYSTEM" ? systems : objects).map((entry) => (
                <option key={entry.id} value={entry.id}>
                  {entry.label}
                </option>
              ))}
        </select>
      </label>
    </div>
  );
}
