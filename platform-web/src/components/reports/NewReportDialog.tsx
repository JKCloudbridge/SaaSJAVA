"use client";

import { useEffect, useState } from "react";
import { Modal } from "@/components/ui/Modal";
import type { DatasetRef } from "@/lib/reports/builderState";
import { datasetRegistry, templatesOf } from "@/lib/reports/reportApi";
import { DatasetPicker, reasonToWait, type Basis, type Sources } from "./DatasetPicker";

/**
 * New report (B1): asks only what the report is built on, with the same choices and words the builder always had. Next
 * opens the builder for a new report on that choice; nothing is created or saved here. The registry and the templates
 * come from the server, so the popup holds no list of kinds of its own.
 */
export function NewReportDialog({
  application,
  onNext,
  onClose,
}: {
  application: string;
  onNext: (dataset: DatasetRef) => void;
  onClose: () => void;
}) {
  const [sources, setSources] = useState<Sources | undefined>();
  const [failure, setFailure] = useState<string | undefined>();
  const [basis, setBasis] = useState<Basis>("OBJECT");
  const [chosen, setChosen] = useState<DatasetRef | null>(null);

  useEffect(() => {
    let current = true;
    void (async () => {
      const [registry, templates] = await Promise.all([datasetRegistry(application), templatesOf(application)]);
      if (!current) {
        return;
      }
      if (!registry.ok) {
        setFailure(registry.failure.message);
      }
      setSources({
        entries: registry.ok ? registry.data.data : [],
        templates: templates.ok ? templates.data.data.rows.map((row) => ({ id: row.id, name: row.name, number: row.number })) : [],
      });
    })();
    return () => {
      current = false;
    };
  }, [application]);

  const reason = reasonToWait(basis, chosen);
  return (
    <Modal title="New report" onClose={onClose} testId="new-report">
      <div className="stack">
        {failure ? (
          <p role="alert" className="form-message">
            {failure}
          </p>
        ) : null}
        <DatasetPicker
          sources={sources}
          basis={basis}
          onBasis={(next) => {
            setBasis(next);
            setChosen(null);
          }}
          current={chosen}
          onChoose={setChosen}
        />
        {reason ? (
          <p className="hint" data-testid="new-report-reason">
            {reason}
          </p>
        ) : null}
        <div className="form-actions">
          <button type="button" className="button button-secondary" onClick={onClose}>
            Cancel
          </button>
          <button type="button" className="button" disabled={Boolean(reason)} onClick={() => chosen && onNext(chosen)}>
            Next
          </button>
        </div>
      </div>
    </Modal>
  );
}
