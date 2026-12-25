"use client";

import { useEffect, useState } from "react";
import { Modal } from "@/components/ui/Modal";
import { allReports } from "@/lib/reports/reportApi";
import type { ReportDefinitionView } from "@/lib/reports/types";

const KIND_WORDS: Record<string, string> = {
  TEMPLATE: "Values of a template",
  OBJECT: "Records",
  APPROVAL: "Approval requests",
  SYSTEM: "Platform tables",
};

/**
 * The reports the person may open (R2), across every dataset of the application: the shared ones and their own, with
 * what each stands on and whether it still passes the server's checks. A report on something the person cannot read is not
 * listed (the server leaves it out). Opening one only asks the server for it; removing one asks first and the server
 * decides whether the person may.
 */
export function OpenReportDialog({
  application,
  canBuild,
  onOpen,
  onRemove,
  onClose,
}: {
  application: string;
  canBuild: boolean;
  onOpen: (report: ReportDefinitionView) => void;
  onRemove: (report: ReportDefinitionView) => Promise<string | undefined>;
  onClose: () => void;
}) {
  const [reports, setReports] = useState<ReportDefinitionView[] | undefined>();
  const [more, setMore] = useState(false);
  const [failure, setFailure] = useState<string | undefined>();
  const [asking, setAsking] = useState<string | undefined>();

  useEffect(() => {
    let current = true;
    void allReports(application).then((outcome) => {
      if (!current) {
        return;
      }
      if (outcome.ok) {
        setReports(outcome.data.reports);
        setMore(outcome.data.more);
      } else {
        setFailure(outcome.failure.message);
      }
    });
    return () => {
      current = false;
    };
  }, [application]);

  return (
    <Modal title="Open a report" onClose={onClose} testId="open-report" wide>
      {failure ? (
        <p role="alert" className="form-message">
          {failure}
        </p>
      ) : null}
      {reports === undefined && !failure ? <p role="status">Loading the reports…</p> : null}
      {reports && reports.length === 0 ? <p className="hint">There are no saved reports yet.</p> : null}
      {reports && reports.length > 0 ? (
        <table className="table" aria-label="Saved reports">
          <thead>
            <tr>
              <th scope="col">Name</th>
              <th scope="col">Stands on</th>
              <th scope="col">Shared with</th>
              <th scope="col">
                <span className="visually-hidden">Actions</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {reports.map((report) => (
              <tr key={report.id}>
                <th scope="row">
                  {report.name} {report.status === "BROKEN" ? <span className="badge">Cannot be drawn</span> : null}
                </th>
                <td>{KIND_WORDS[report.definition?.dataset?.kind ?? "TEMPLATE"] ?? "A dataset"}</td>
                <td>{report.scope === "SHARED" ? "Everyone who may read it" : "Only you"}</td>
                <td>
                  {asking === report.id ? (
                    <span className="inline-confirm" role="group" aria-label={`Remove ${report.name}?`}>
                      Remove it for good?
                      <button
                        type="button"
                        className="button button-danger"
                        onClick={async () => {
                          const words = await onRemove(report);
                          if (words) {
                            setFailure(words);
                          } else {
                            setReports((list) => list?.filter((one) => one.id !== report.id));
                          }
                          setAsking(undefined);
                        }}
                      >
                        Yes, remove
                      </button>
                      <button type="button" className="link-button" onClick={() => setAsking(undefined)}>
                        Keep it
                      </button>
                    </span>
                  ) : (
                    <>
                      <button type="button" className="button button-secondary" aria-label={`Open ${report.name}`} onClick={() => onOpen(report)}>
                        Open
                      </button>
                      {canBuild ? (
                        <button type="button" className="link-button" aria-label={`Remove ${report.name}`} onClick={() => setAsking(report.id)}>
                          Remove
                        </button>
                      ) : null}
                    </>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      ) : null}
      {more ? <p className="hint">Only the first reports are listed. Remove one you no longer need to see the others.</p> : null}
    </Modal>
  );
}
